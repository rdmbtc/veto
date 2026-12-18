import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import {
  formatMicroUsdc,
  loadConfig,
  parseX402Challenge,
  requestX402Approval,
  saveConfig,
  waitAndUnlockX402,
} from '../lib/core.mjs';
import { describeWmoCode, startLocalX402Gate } from '../lib/providers.mjs';
import { installSkills } from '../lib/skill.mjs';

const execFileAsync = promisify(execFile);
const CLI_BIN = fileURLToPath(new URL('../bin/veto-x402.mjs', import.meta.url));

async function createMockVetoBackend({ frozen = false, autoDecision = 'APPROVED', pollsBeforeResolve = 1 } = {}) {
  const approvals = new Map();
  let nextId = 3001;
  let pollCounts = new Map();
  let unlockedWithToken = false;

  const server = createServer(async (req, res) => {
    const url = new URL(req.url ?? '/', 'http://127.0.0.1');
    const path = url.pathname;
    const method = req.method;

    const send = (status, body, extraHeaders = {}) => {
      res.writeHead(status, { 'content-type': 'application/json', ...extraHeaders });
      res.end(JSON.stringify(body));
    };

    if (method === 'GET' && path === '/x402/agent/wallet') {
      if (req.headers['x-veto-agent-key'] !== 'test_key_123') {
        return send(401, { error: 'Unauthorized' });
      }
      return send(200, {
        agent: { walletId: 'w-agent', address: '0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b', name: 'Codex-x402-Agent' },
        network: 'arc-testnet',
        chainId: 5042002,
        blockNumber: '77862999',
        ownerAddress: '0x5e41130e512f5937806803fdb5076d2efe85d374',
        ownerUsdcBalance: '40',
        frozen,
        merchantPayTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
      });
    }

    if (method === 'GET' && path === '/x402/catalog') {
      return send(200, {
        protocol: 'x402',
        chainId: 5042002,
        resources: [
          {
            slug: 'arc-market-intel',
            title: 'Arc Real-Time Market & Liquidity Intel',
            host: 'api.perplexity.ai',
            amountMicro: '850000',
            amountUsdc: '0.85',
            payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
          },
        ],
      });
    }

    if (method === 'GET' && path === '/x402/resource/arc-market-intel') {
      const payment = req.headers['x-payment'];
      const match = [...approvals.values()].find((a) => a.status === 'APPROVED' && a.receiptToken === payment);
      if (match) {
        unlockedWithToken = true;
        return send(200, {
          ok: true,
          resource: path,
          x402Receipt: {
            settled: true,
            approvalId: match.id,
            txHash: match.txHash,
            explorerUrl: match.explorerUrl,
            biometricVerified: true,
          },
          data: { intelligenceSummary: 'Mock Arc liquidity healthy', block: '77862999' },
        });
      }
      return send(402, {
        x402Version: 1,
        accepts: [
          {
            scheme: 'exact',
            network: 'arc-testnet',
            chainId: 5042002,
            maxAmountRequired: '850000',
            amountUsdc: '0.85',
            payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
            host: 'api.perplexity.ai',
            resource: path,
            description: 'Arc Real-Time Market & Liquidity Intel',
            requiresBiometric: true,
          },
        ],
      });
    }

    if (method === 'POST' && path === '/x402/approvals/request') {
      if (req.headers['x-veto-agent-key'] !== 'test_key_123') {
        return send(401, { error: 'Unauthorized' });
      }
      const chunks = [];
      for await (const ch of req) chunks.push(ch);
      const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      const id = nextId++;
      const rec = {
        id,
        status: 'PENDING',
        agentName: body.agentName,
        agentAddress: body.agentAddress,
        host: body.host,
        resource: body.resource,
        description: body.description,
        amountMicro: String(body.amountMicro),
        amountUsdc: formatMicroUsdc(body.amountMicro),
        payTo: body.payTo,
        requiresBiometric: true,
        expiresAt: Date.now() + 900_000,
      };
      approvals.set(id, rec);
      pollCounts.set(id, 0);
      return send(202, rec);
    }

    const pollMatch = path.match(/^\/x402\/approvals\/(\d+)$/);
    if (method === 'GET' && pollMatch) {
      if (req.headers['x-veto-agent-key'] !== 'test_key_123') {
        return send(401, { error: 'Unauthorized' });
      }
      const id = Number(pollMatch[1]);
      const rec = approvals.get(id);
      if (!rec) return send(404, { error: 'Not found' });
      const count = (pollCounts.get(id) ?? 0) + 1;
      pollCounts.set(id, count);
      if (rec.status === 'PENDING' && autoDecision !== 'PENDING' && count > pollsBeforeResolve) {
        rec.status = autoDecision;
        rec.resolvedAt = Date.now();
        if (autoDecision === 'APPROVED') {
          rec.biometricVerified = true;
          rec.txHash = '0xabc123def4560000000000000000000000000000000000000000000000000001';
          rec.explorerUrl = `https://explorer.testnet.arc.io/tx/${rec.txHash}`;
          rec.receiptToken = `x402_v1.valid_receipt_${id}`;
        }
      }
      return send(200, rec);
    }

    return send(404, { error: `Not found: ${path}` });
  });

  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  return {
    baseUrl: `http://127.0.0.1:${port}`,
    approvals,
    wasUnlocked: () => unlockedWithToken,
    close: () => new Promise((resolve) => server.close(() => resolve())),
  };
}

describe('veto-x402 CLI & Core Engine', () => {
  it('parses x402 v2 Base64 Payment-Required headers from AuraGate (Arc Testnet GatewayBatched) and PulsMarket (Arc Mainnet)', () => {
    const auragateHeader = Buffer.from(
      JSON.stringify({
        x402Version: 2,
        resource: { url: '/api/premium/weather', description: 'Paid resource' },
        accepts: [
          {
            scheme: 'exact',
            network: 'eip155:5042002',
            asset: '0x3600000000000000000000000000000000000000',
            amount: '1000',
            payTo: '0xB52D1D41DAf8c87c8709bc79be41c4C424aD36F1',
            extra: {
              name: 'GatewayWalletBatched',
              version: '1',
              verifyingContract: '0x0077777d7eba4688bdef3e311b846f25870a19b9',
            },
          },
        ],
      }),
    ).toString('base64');

    const aura = parseX402Challenge({
      url: 'https://auragate.app/api/premium/weather',
      status: 402,
      headers: { 'Payment-Required': auragateHeader },
      bodyText: '{}',
    });
    assert.equal(aura.chainId, 5042002);
    assert.equal(aura.amountMicro, '1000');
    assert.equal(aura.amountUsdc, '0.001');
    assert.equal(aura.compatibility, 'requires-gateway-batched');

    const pulsHeader = Buffer.from(
      JSON.stringify({
        x402Version: 2,
        resource: { url: '/api/signals/abc', description: 'Encrypted Signal on Walrus' },
        accepts: [
          {
            scheme: 'exact',
            network: 'eip155:5042',
            amount: '15000',
            asset: '0x3600000000000000000000000000000000000000',
            payTo: '0xa93FFcC230d1bd6f6b0a23a7f8BEcc2C9ECD894e',
          },
        ],
      }),
    ).toString('base64');

    const puls = parseX402Challenge({
      url: 'https://puls-api.mercenta.xyz/api/x402/signals/abc',
      status: 402,
      headers: { 'payment-required': pulsHeader },
      bodyText: '{"ok":false,"locked":true,"priceUsdc":0.015}',
    });
    assert.equal(puls.chainId, 5042);
    assert.equal(puls.amountUsdc, '0.015');
    assert.equal(puls.compatibility, 'incompatible-network');
  });

  it('completes full remote-veto 402 -> approval -> poll -> 200 unlock flow', async () => {
    const mock = await createMockVetoBackend({ autoDecision: 'APPROVED', pollsBeforeResolve: 1 });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-test-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      const cfg = saveConfig({ backendUrl: mock.baseUrl, agentApiKey: 'test_key_123' }, env);
      const loaded = loadConfig(env);
      assert.equal(loaded.backendUrl, mock.baseUrl);
      assert.equal(loaded.agentApiKey, 'test_key_123');

      const req = await requestX402Approval({ target: 'arc-market-intel', cfg, env });
      assert.equal(req.approvalId, 3001);
      assert.equal(req.amountUsdc, '0.85');
      assert.equal(req.host, 'api.perplexity.ai');
      assert.equal(mock.wasUnlocked(), false);

      const unlocked = await waitAndUnlockX402({
        approvalId: req.approvalId,
        timeoutSec: 10,
        intervalMs: 25,
        cfg,
        env,
      });
      assert.equal(unlocked.ok, true);
      assert.equal(unlocked.status, 'APPROVED');
      assert.equal(unlocked.biometricVerified, true);
      assert.equal(mock.wasUnlocked(), true);
      assert.equal(unlocked.data.intelligenceSummary, 'Mock Arc liquidity healthy');
      assert.match(unlocked.explorerUrl, /^https:\/\/explorer\.testnet\.arc\.io\/tx\/0x/);
    } finally {
      await mock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('aborts with exitCode 2 and unlocks NOTHING when owner taps VETO', async () => {
    const mock = await createMockVetoBackend({ autoDecision: 'VETOED', pollsBeforeResolve: 0 });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-vetoed-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      const cfg = { backendUrl: mock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };
      const req = await requestX402Approval({ target: 'arc-market-intel', cfg, env });
      await assert.rejects(
        () => waitAndUnlockX402({ approvalId: req.approvalId, timeoutSec: 5, intervalMs: 20, cfg, env }),
        (err) => err.code === 'VETOED' && err.exitCode === 2,
      );
      assert.equal(mock.wasUnlocked(), false);
    } finally {
      await mock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('aborts with exitCode 3 on EXPIRED and exitCode 4 on TIMEOUT', async () => {
    const expiredMock = await createMockVetoBackend({ autoDecision: 'EXPIRED', pollsBeforeResolve: 0 });
    const pendingMock = await createMockVetoBackend({ autoDecision: 'PENDING' });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-exp-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      const cfg1 = { backendUrl: expiredMock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };
      const req1 = await requestX402Approval({ target: 'arc-market-intel', cfg: cfg1, env });
      await assert.rejects(
        () => waitAndUnlockX402({ approvalId: req1.approvalId, timeoutSec: 5, intervalMs: 20, cfg: cfg1, env }),
        (err) => err.code === 'EXPIRED' && err.exitCode === 3,
      );

      const cfg2 = { backendUrl: pendingMock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };
      const req2 = await requestX402Approval({ target: 'arc-market-intel', cfg: cfg2, env });
      await assert.rejects(
        () => waitAndUnlockX402({ approvalId: req2.approvalId, timeoutSec: 1, intervalMs: 100, cfg: cfg2, env }),
        (err) => err.code === 'TIMEOUT' && err.exitCode === 4,
      );
    } finally {
      await expiredMock.close();
      await pendingMock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('immediately blocks when Veto Kill Switch (frozen=true) is active', async () => {
    const mock = await createMockVetoBackend({ frozen: true });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-frozen-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      const cfg = { backendUrl: mock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };
      await assert.rejects(
        () => requestX402Approval({ target: 'weather', city: 'Almaty', cfg, env }),
        (err) => err.code === 'VAULT_FROZEN',
      );
      assert.equal(mock.approvals.size, 0);
    } finally {
      await mock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('enforces strict receipt verification on local weather x402 gate and rejects forged tokens', async () => {
    let payloadCalled = false;
    const gate = await startLocalX402Gate({
      spec: {
        resourcePath: '/x402/resource/weather-forecast',
        title: 'Test Weather',
        host: 'weather.arc.x402',
        amountMicro: '150000',
        amountUsdc: '0.15',
        description: 'Weather test',
      },
      payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
      verifyApproval: async (id) =>
        id === 4001
          ? {
              id: 4001,
              status: 'APPROVED',
              receiptToken: 'x402_v1.real_secret_token',
              amountMicro: '150000',
              payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
              txHash: '0x1234',
              biometricVerified: true,
            }
          : null,
      fetchPayload: async () => {
        payloadCalled = true;
        return { tomorrow: { condition: describeWmoCode(0), tempMaxC: 22 } };
      },
    });
    try {
      // 1. No payment header -> HTTP 402
      const r402 = await fetch(gate.url);
      assert.equal(r402.status, 402);
      assert.equal(payloadCalled, false);

      // 2. Forged receipt token -> HTTP 402
      const rForged = await fetch(gate.url, {
        headers: { 'X-PAYMENT': 'x402_v1.forged_token', 'X-Veto-Approval-Id': '4001' },
      });
      assert.equal(rForged.status, 402);
      assert.equal(payloadCalled, false);

      // 3. Genuine server-verified receipt token -> HTTP 200
      const rOk = await fetch(gate.url, {
        headers: { 'X-PAYMENT': 'x402_v1.real_secret_token', 'X-Veto-Approval-Id': '4001' },
      });
      assert.equal(rOk.status, 200);
      assert.equal(payloadCalled, true);
      const body = await rOk.json();
      assert.equal(body.data.tomorrow.condition, 'Clear sky');
      assert.equal(body.x402Receipt.biometricVerified, true);
    } finally {
      await gate.close();
    }
  });

  it('runs local-weather full request -> approve -> unlock with mocked Open-Meteo', async () => {
    const mock = await createMockVetoBackend({ autoDecision: 'APPROVED', pollsBeforeResolve: 0 });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-weather-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      const cfg = { backendUrl: mock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };

      const customFetch = async (url, opts) => {
        const s = String(url);
        if (s.includes('geocoding-api.open-meteo.com')) {
          assert.match(s, /language=ru/);
          return new Response(
            JSON.stringify({
              results: [{ name: 'Алматы', country: 'Казахстан', latitude: 43.25, longitude: 76.91, timezone: 'Asia/Almaty' }],
            }),
            { status: 200, headers: { 'content-type': 'application/json' } },
          );
        }
        if (s.includes('api.open-meteo.com/v1/forecast')) {
          return new Response(
            JSON.stringify({
              timezone: 'Asia/Almaty',
              current: { time: '2026-12-17T20:00', temperature_2m: -2.5, apparent_temperature: -5.1, relative_humidity_2m: 68, weather_code: 2, wind_speed_10m: 8.4 },
              daily: {
                time: ['2026-12-17', '2026-12-18'],
                weather_code: [2, 1],
                temperature_2m_min: [-6.0, -4.2],
                temperature_2m_max: [1.5, 4.8],
                precipitation_probability_max: [10, 5],
                wind_speed_10m_max: [12.0, 9.5],
              },
            }),
            { status: 200, headers: { 'content-type': 'application/json' } },
          );
        }
        return fetch(url, opts);
      };

      const req = await requestX402Approval({ target: 'weather', city: 'Алматы', cfg, env, fetchImpl: customFetch });
      assert.equal(req.mode, 'local-weather');
      assert.equal(req.amountUsdc, '0.15');

      const unlocked = await waitAndUnlockX402({
        approvalId: req.approvalId,
        timeoutSec: 5,
        intervalMs: 20,
        cfg,
        env,
        fetchImpl: customFetch,
      });
      assert.equal(unlocked.ok, true);
      assert.equal(unlocked.data.location.name, 'Алматы');
      assert.equal(unlocked.data.tomorrow.date, '2026-12-18');
      assert.equal(unlocked.data.tomorrow.condition, 'Mainly clear');
      assert.equal(unlocked.data.tomorrow.tempMaxC, 4.8);
    } finally {
      await mock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('installs skills into custom directory for claude-code and codex, and executes CLI subcommands cleanly', async () => {
    const fakeHome = mkdtempSync(join(tmpdir(), 'veto-home-'));
    const mock = await createMockVetoBackend({ autoDecision: 'APPROVED', pollsBeforeResolve: 0 });
    try {
      const installed = installSkills({ tool: 'all', homeDir: fakeHome });
      assert.equal(installed.length, 2);
      assert.ok(existsSync(join(fakeHome, '.claude', 'skills', 'veto-x402', 'SKILL.md')));
      assert.ok(existsSync(join(fakeHome, '.codex', 'skills', 'veto-x402', 'SKILL.md')));
      assert.match(readFileSync(installed[0].path, 'utf8'), /veto-x402 request weather/);

      // CLI end-to-end process test with boolean --json BEFORE positional argument
      const env = {
        ...process.env,
        VETO_STATE_DIR: join(fakeHome, '.veto-x402'),
        VETO_BACKEND_URL: mock.baseUrl,
        VETO_AGENT_KEY: 'test_key_123',
      };
      const { stdout: guideOut } = await execFileAsync(process.execPath, [CLI_BIN, 'agent-guide'], { env });
      assert.match(guideOut, /Veto x402 Agent Guide/);

      const { stdout: payOut } = await execFileAsync(process.execPath, [CLI_BIN, 'pay', '--json', 'arc-market-intel'], { env });
      const parsed = JSON.parse(payOut);
      assert.equal(parsed.ok, true);
      assert.equal(parsed.amountUsdc, '0.85');
      assert.equal(parsed.data.intelligenceSummary, 'Mock Arc liquidity healthy');
    } finally {
      await mock.close();
      rmSync(fakeHome, { recursive: true, force: true });
    }
  });

  it('rejects external GatewayWalletBatched & Arc Mainnet URLs before requesting payment, and handles finance + missing key cleanly', async () => {
    const mock = await createMockVetoBackend({ autoDecision: 'APPROVED', pollsBeforeResolve: 0 });
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-edge-'));
    try {
      const env = { VETO_STATE_DIR: stateDir };
      // Missing API key -> clear error
      await assert.rejects(
        () => requestX402Approval({ target: 'weather', cfg: { backendUrl: mock.baseUrl, agentApiKey: '' }, env }),
        /not configured/i,
      );

      const cfg = { backendUrl: mock.baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex-x402-Agent' };

      // Mock external AuraGate GatewayWalletBatched 402 response
      const extFetch = async (url, opts) => {
        if (String(url) === 'https://auragate.app/api/premium/weather') {
          const hdr = Buffer.from(
            JSON.stringify({
              x402Version: 2,
              accepts: [
                {
                  scheme: 'exact',
                  network: 'eip155:5042002',
                  amount: '1000',
                  payTo: '0xB52D1D41DAf8c87c8709bc79be41c4C424aD36F1',
                  extra: { name: 'GatewayWalletBatched', verifyingContract: '0x0077777d7eba4688bdef3e311b846f25870a19b9' },
                },
              ],
            }),
          ).toString('base64');
          return new Response('{}', { status: 402, headers: { 'Payment-Required': hdr } });
        }
        if (String(url).includes('coingecko.com')) {
          return new Response(JSON.stringify({ bitcoin: { usd: 94250, usd_24h_change: 2.45, usd_24h_vol: 31000000000 } }), {
            status: 200,
            headers: { 'content-type': 'application/json' },
          });
        }
        if (String(url).includes('puls-api.mercenta.xyz/api/stats')) {
          return new Response(JSON.stringify({ marketsDeployed: 169, totalTradesOnChain: 1542, totalVolumeUsdc: 1566.58 }), {
            status: 200,
            headers: { 'content-type': 'application/json' },
          });
        }
        if (String(url).includes('puls-api.mercenta.xyz/api/markets')) {
          return new Response(
            JSON.stringify([{ active: true, closed: false, question: 'BTC > $100k?', yesPrice: 0.62, noPrice: 0.38, pulsVolume: 420.5, arcChainId: 5042002 }]),
            { status: 200, headers: { 'content-type': 'application/json' } },
          );
        }
        return fetch(url, opts);
      };

      await assert.rejects(
        () => requestX402Approval({ target: 'https://auragate.app/api/premium/weather', cfg, env, fetchImpl: extFetch }),
        (err) => err.code === 'REQUIRES-GATEWAY-BATCHED',
      );
      assert.equal(mock.approvals.size, 0);

      // Finance flow with mocked CoinGecko + PulsMarket
      const finReq = await requestX402Approval({ target: 'finance', symbol: 'btc', cfg, env, fetchImpl: extFetch });
      assert.equal(finReq.mode, 'local-finance');
      assert.equal(finReq.amountUsdc, '0.25');
      const finUnlocked = await waitAndUnlockX402({
        approvalId: finReq.approvalId,
        timeoutSec: 5,
        intervalMs: 20,
        cfg,
        env,
        fetchImpl: extFetch,
      });
      assert.equal(finUnlocked.ok, true);
      assert.equal(finUnlocked.data.assetQuote.priceUsd, 94250);
      assert.equal(finUnlocked.data.pulsMarketTelemetry.activeMarketsCount, 169);
    } finally {
      await mock.close();
      rmSync(stateDir, { recursive: true, force: true });
    }
  });

  it('rejects non-EVM/unknown networks, non-USDC assets, invalid payTo, and selects Arc Testnet from multi-accepts[]', () => {
    const sol = parseX402Challenge({
      url: 'https://example.com/sol',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 1,
        accepts: [{ scheme: 'exact', network: 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp', maxAmountRequired: '10000', payTo: 'So11111111111111111111111111111111111111112' }],
      }),
    });
    assert.equal(sol.compatibility, 'incompatible-network');
    assert.equal(sol.chainId, null);

    const baseSep = parseX402Challenge({
      url: 'https://example.com/base',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 1,
        accepts: [{ scheme: 'exact', network: 'base-sepolia', maxAmountRequired: '10000', payTo: '0x1111111111111111111111111111111111111111' }],
      }),
    });
    assert.equal(baseSep.compatibility, 'incompatible-network');

    const badEip = parseX402Challenge({
      url: 'https://example.com/badeip',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 2,
        accepts: [{ scheme: 'exact', network: 'eip155:abc', amount: '10000', payTo: '0x1111111111111111111111111111111111111111' }],
      }),
    });
    assert.equal(badEip.chainId, null);
    assert.equal(badEip.compatibility, 'incompatible-network');

    const eurc = parseX402Challenge({
      url: 'https://example.com/eurc',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 2,
        accepts: [{
          scheme: 'exact',
          network: 'eip155:5042002',
          amount: '10000',
          asset: '0x89B50855Aa3bE2F677cD6303Cec089B5F319D72a',
          payTo: '0x2222222222222222222222222222222222222222',
        }],
      }),
    });
    assert.equal(eurc.compatibility, 'incompatible-asset');

    const noPayTo = parseX402Challenge({
      url: 'https://example.com/nopayto',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 2,
        accepts: [{
          scheme: 'exact',
          network: 'eip155:5042002',
          amount: '10000',
          asset: '0x3600000000000000000000000000000000000000',
        }],
      }),
    });
    assert.equal(noPayTo.compatibility, 'invalid-payment-details');

    const multi = parseX402Challenge({
      url: 'https://example.com/multi',
      status: 402,
      headers: {},
      bodyText: JSON.stringify({
        x402Version: 2,
        accepts: [
          { scheme: 'exact', network: 'eip155:8453', amount: '10000', payTo: '0x1111111111111111111111111111111111111111' },
          {
            scheme: 'exact',
            network: 'eip155:5042002',
            amount: '15000',
            asset: '0x3600000000000000000000000000000000000000',
            payTo: '0x2222222222222222222222222222222222222222',
          },
        ],
      }),
    });
    assert.equal(multi.network, 'eip155:5042002');
    assert.equal(multi.chainId, 5042002);
    assert.equal(multi.compatibility, 'veto-direct');
    assert.equal(multi.amountUsdc, '0.015');
  });

  it('prevents cross-resource & underpaid receipt replay on local gate and formats sub-cent USDC accurately', async () => {
    let payloadCalled = false;
    const gate = await startLocalX402Gate({
      spec: {
        slug: 'crypto-finance',
        resourcePath: '/x402/resource/crypto-finance',
        title: 'Finance',
        host: 'finance.arc.x402',
        amountMicro: '250000',
        amountUsdc: '0.25',
        description: 'Finance',
      },
      payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
      verifyApproval: async (id) => {
        if (id === 1) {
          return {
            id: 1,
            status: 'APPROVED',
            receiptToken: 'tok_wrong_resource',
            resource: '/x402/resource/weather-forecast',
            amountMicro: '250000',
            payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
          };
        }
        if (id === 2) {
          return {
            id: 2,
            status: 'APPROVED',
            receiptToken: 'tok_underpaid',
            resource: '/x402/resource/crypto-finance',
            amountMicro: '1000',
            payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
          };
        }
        return {
          id: 3,
          status: 'APPROVED',
          receiptToken: 'tok_valid',
          resource: '/x402/resource/crypto-finance?symbol=BTC',
          amountMicro: '250500',
          payTo: '0xe36aefb7520fffb84ab14db4284670850da3a179',
          biometricVerified: true,
        };
      },
      fetchPayload: async () => {
        payloadCalled = true;
        return { ok: true };
      },
    });
    try {
      const rWrong = await fetch(gate.url, { headers: { 'X-PAYMENT': 'tok_wrong_resource', 'X-Veto-Approval-Id': '1' } });
      assert.equal(rWrong.status, 402);
      assert.equal(payloadCalled, false);

      const rUnder = await fetch(gate.url, { headers: { 'X-PAYMENT': 'tok_underpaid', 'X-Veto-Approval-Id': '2' } });
      assert.equal(rUnder.status, 402);
      assert.equal(payloadCalled, false);

      const rValid = await fetch(gate.url, { headers: { 'X-PAYMENT': 'tok_valid', 'X-Veto-Approval-Id': '3' } });
      assert.equal(rValid.status, 200);
      assert.equal(payloadCalled, true);
      const body = await rValid.json();
      assert.equal(body.x402Receipt.amountUsdc, '0.2505');
    } finally {
      await gate.close();
    }
  });

  it('rejects external URLs missing payTo, retries transient 502s during polling, deduplicates services, and validates CLI flags', async () => {
    const stateDir = mkdtempSync(join(tmpdir(), 'veto-hardening-'));
    let pollAttempts = 0;
    const srv = createServer(async (req, res) => {
      const send = (s, b) => {
        res.writeHead(s, { 'content-type': 'application/json' });
        res.end(JSON.stringify(b));
      };
      if (req.url === '/x402/agent/wallet') {
        return send(200, {
          agent: { address: '0x1111111111111111111111111111111111111111', name: 'Codex' },
          ownerAddress: '0x2222222222222222222222222222222222222222',
          ownerUsdcBalance: '40',
          frozen: false,
          merchantPayTo: '0x3333333333333333333333333333333333333333',
        });
      }
      if (req.url === '/x402/catalog') {
        return send(200, {
          resources: [
            { slug: 'weather-forecast', title: 'Arc x402 Live Weather Forecast', host: 'weather.arc.x402', amountUsdc: '0.15' },
            { slug: 'crypto-finance', title: 'Arc x402 Financial & PulsMarket Intel', host: 'finance.arc.x402', amountUsdc: '0.25' },
            { slug: 'arc-market-intel', title: 'Arc Market Intel', host: 'api.perplexity.ai', amountUsdc: '0.85' },
          ],
        });
      }
      if (req.url === '/ext-missing-payto') {
        return send(402, {
          x402Version: 1,
          accepts: [{ scheme: 'exact', network: 'eip155:5042002', maxAmountRequired: '100000', asset: '0x3600000000000000000000000000000000000000' }],
        });
      }
      if (req.url === '/x402/approvals/request' && req.method === 'POST') {
        const chunks = [];
        for await (const c of req) chunks.push(c);
        const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
        return send(202, { id: 8001, status: 'PENDING', ...body });
      }
      if (req.url === '/x402/approvals/8001') {
        pollAttempts += 1;
        if (pollAttempts <= 2) {
          res.writeHead(502, { 'content-type': 'text/plain' });
          return res.end('Bad Gateway');
        }
        return send(200, {
          id: 8001,
          status: 'APPROVED',
          receiptToken: 'tok_8001',
          resource: '/x402/resource/arc-market-intel',
          amountMicro: '850000',
          host: 'api.perplexity.ai',
          payTo: '0x3333333333333333333333333333333333333333',
          biometricVerified: true,
        });
      }
      if (req.url === '/x402/resource/arc-market-intel') {
        if (req.headers['x-payment'] === 'tok_8001') {
          return send(200, { ok: true, data: { recovered: true } });
        }
        return send(402, {
          x402Version: 1,
          accepts: [{ scheme: 'exact', network: 'arc-testnet', chainId: 5042002, maxAmountRequired: '850000', payTo: '0x3333333333333333333333333333333333333333', host: 'api.perplexity.ai', resource: req.url }],
        });
      }
      return send(404, { error: 'Not found' });
    });
    await new Promise((r) => srv.listen(0, '127.0.0.1', r));
    const baseUrl = `http://127.0.0.1:${srv.address().port}`;
    const cfg = { backendUrl: baseUrl, agentApiKey: 'test_key_123', agentName: 'Codex' };
    const env = { ...process.env, VETO_STATE_DIR: stateDir, VETO_BACKEND_URL: baseUrl, VETO_AGENT_KEY: 'test_key_123' };

    try {
      // 1. External 402 URL missing payTo must reject instead of diverting to merchantPayTo
      await assert.rejects(
        () => requestX402Approval({ target: `${baseUrl}/ext-missing-payto`, cfg, env }),
        (err) => err.code === 'INVALID-PAYMENT-DETAILS',
      );

      // 2. Transient 502s during wait polling recover cleanly
      const unlocked = await waitAndUnlockX402({ approvalId: 8001, timeoutSec: 5, intervalMs: 25, cfg, env });
      assert.equal(unlocked.ok, true);
      assert.equal(unlocked.data.recovered, true);
      assert.equal(pollAttempts, 3);

      // 3. Invalid --timeout fails with exit code 1 (not TIMEOUT exit 4)
      await assert.rejects(
        () => execFileAsync(process.execPath, [CLI_BIN, 'wait', '8001', '--timeout', 'abc'], { env }),
        (err) => err.code === 1 && /Invalid --timeout/i.test(err.stderr),
      );

      // 4. Missing --city flag value fails cleanly
      await assert.rejects(
        () => execFileAsync(process.execPath, [CLI_BIN, 'request', 'weather', '--city', '--json'], { env }),
        (err) => err.code === 1 && /Missing value for flag --city/i.test(err.stderr),
      );

      // 5. Multi-word positional city preserves all words
      const { stdout: nyOut } = await execFileAsync(process.execPath, [CLI_BIN, 'request', 'weather', 'New', 'York', '--json'], { env });
      assert.match(JSON.parse(nyOut).description, /New York/);

      // 6. Services list deduplicates weather-forecast / crypto-finance
      const { stdout: svcOut } = await execFileAsync(process.execPath, [CLI_BIN, 'services', '--json'], { env });
      const slugs = JSON.parse(svcOut).services.map((s) => s.slug);
      assert.deepEqual(slugs, ['weather', 'finance', 'arc-market-intel']);

      // 7. login preserves existing custom backendUrl when --url omitted, and rejects bad URL
      const loginEnv = { ...process.env, VETO_STATE_DIR: stateDir };
      await execFileAsync(process.execPath, [CLI_BIN, 'login', '--key', 'k1', '--url', 'https://custom.example.com'], { env: loginEnv });
      await execFileAsync(process.execPath, [CLI_BIN, 'login', '--key', 'k2'], { env: loginEnv });
      const reloaded = loadConfig(loginEnv);
      assert.equal(reloaded.backendUrl, 'https://custom.example.com');
      assert.equal(reloaded.agentApiKey, 'k2');
      await assert.rejects(
        () => execFileAsync(process.execPath, [CLI_BIN, 'login', '--key', 'k3', '--url', 'ftp://bad.example.com'], { env: loginEnv }),
        (err) => err.code === 1 && /Invalid backend URL/i.test(err.stderr),
      );
    } finally {
      await new Promise((r) => srv.close(r));
      rmSync(stateDir, { recursive: true, force: true });
    }
  });
});
