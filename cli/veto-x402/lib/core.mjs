import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import {
  fetchLiveFinanceIntel,
  fetchLiveWeatherForecast,
  formatMicroUsdc,
  startLocalX402Gate,
} from './providers.mjs';

export { formatMicroUsdc };

export const DEFAULT_BACKEND_URL = 'https://veto.mercenta.xyz';
export const DEFAULT_USER_AGENT = 'VetoAgent/1.0 (ArcTestnet)';
export const ARC_TESTNET_CHAIN_ID = 5042002;
export const ARC_TESTNET_USDC_ADDRESS = '0x3600000000000000000000000000000000000000';
export const ARC_TESTNET_EXPLORER = 'https://explorer.testnet.arc.io';
const DEFAULT_HTTP_TIMEOUT_MS = 20_000;

function isValidEvmAddress(addr) {
  return /^0x[0-9a-fA-F]{40}$/.test(String(addr ?? '').trim());
}

function assertValidHttpUrl(rawUrl, label = 'URL') {
  const cleaned = String(rawUrl ?? '').trim();
  let parsed;
  try {
    parsed = new URL(cleaned);
  } catch {
    throw new Error(`Invalid ${label}: "${cleaned}". Must be a valid http(s) URL.`);
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error(`Invalid ${label}: "${cleaned}". Only http:// and https:// URLs are supported.`);
  }
  return cleaned.replace(/\/+$/, '');
}

function fetchWithTimeout(fetchImpl, url, options = {}, timeoutMs = DEFAULT_HTTP_TIMEOUT_MS) {
  if (options.signal || typeof AbortSignal === 'undefined' || typeof AbortSignal.timeout !== 'function') {
    return fetchImpl(url, options);
  }
  return fetchImpl(url, { ...options, signal: AbortSignal.timeout(timeoutMs) });
}

export const BUILTIN_SERVICES = {
  weather: {
    slug: 'weather-forecast',
    alias: 'weather',
    title: 'Arc x402 Live Weather Forecast',
    host: 'weather.arc.x402',
    amountMicro: '150000',
    amountUsdc: '0.15',
    description: "Tomorrow's live weather forecast settled via Arc Testnet USDC",
  },
  finance: {
    slug: 'crypto-finance',
    alias: 'finance',
    title: 'Arc x402 Financial & PulsMarket Intel',
    host: 'finance.arc.x402',
    amountMicro: '250000',
    amountUsdc: '0.25',
    description: 'Live crypto quote & PulsMarket Arc prediction odds settled via Arc Testnet USDC',
  },
};

export function getStateRoot(env = process.env) {
  return env.VETO_STATE_DIR?.trim() || join(homedir(), '.veto-x402');
}

export function getConfigPath(env = process.env) {
  return join(getStateRoot(env), 'config.json');
}

export function loadConfig(env = process.env) {
  let fileCfg = {};
  const cfgPath = getConfigPath(env);
  if (existsSync(cfgPath)) {
    try {
      fileCfg = JSON.parse(readFileSync(cfgPath, 'utf8'));
    } catch {
      fileCfg = {};
    }
  }
  const backendUrl = (env.VETO_BACKEND_URL || fileCfg.backendUrl || DEFAULT_BACKEND_URL)
    .trim()
    .replace(/\/+$/, '');
  const agentApiKey = (env.VETO_AGENT_KEY || fileCfg.agentApiKey || '').trim();
  const agentName = (env.VETO_AGENT_NAME || fileCfg.agentName || 'Codex-x402-Agent').trim();
  return { backendUrl, agentApiKey, agentName, configPath: cfgPath };
}

export function saveConfig({ backendUrl, agentApiKey, agentName }, env = process.env) {
  const cfgPath = getConfigPath(env);
  const existing = loadConfig(env);
  const resolvedUrl = assertValidHttpUrl(
    backendUrl ?? existing.backendUrl ?? DEFAULT_BACKEND_URL,
    'backend URL',
  );
  const next = {
    backendUrl: resolvedUrl,
    agentApiKey: (agentApiKey ?? existing.agentApiKey ?? '').trim(),
    agentName: (agentName ?? existing.agentName ?? 'Codex-x402-Agent').trim(),
    updatedAt: new Date().toISOString(),
  };
  mkdirSync(dirname(cfgPath), { recursive: true });
  writeFileSync(cfgPath, `${JSON.stringify(next, null, 2)}\n`, { mode: 0o600 });
  return { ...next, configPath: cfgPath };
}

function requestStorePath(approvalId, env = process.env) {
  const id = Number(approvalId);
  if (!Number.isInteger(id) || id <= 0) {
    throw new Error(`Invalid approval ID: ${approvalId}`);
  }
  return join(getStateRoot(env), 'requests', `${id}.json`);
}

export function savePendingRequest(record, env = process.env) {
  const p = requestStorePath(record.approvalId, env);
  mkdirSync(dirname(p), { recursive: true });
  writeFileSync(p, `${JSON.stringify(record, null, 2)}\n`, { mode: 0o600 });
  return p;
}

export function loadPendingRequest(approvalId, env = process.env) {
  const p = requestStorePath(approvalId, env);
  if (!existsSync(p)) return null;
  try {
    return JSON.parse(readFileSync(p, 'utf8'));
  } catch {
    return null;
  }
}

function requireAgentKey(cfg) {
  if (!cfg.agentApiKey) {
    throw new Error(
      'Veto Agent API key not configured. Run: veto-x402 login --url https://veto.mercenta.xyz --key <YOUR_AGENT_KEY>',
    );
  }
}

function agentHeaders(cfg, extra = {}) {
  return {
    'User-Agent': DEFAULT_USER_AGENT,
    Accept: 'application/json',
    ...(cfg.agentApiKey ? { 'X-Veto-Agent-Key': cfg.agentApiKey } : {}),
    ...extra,
  };
}

export async function getWalletStatus(cfg, fetchImpl = fetch) {
  requireAgentKey(cfg);
  const res = await fetchWithTimeout(fetchImpl, `${cfg.backendUrl}/x402/agent/wallet`, {
    headers: agentHeaders(cfg),
  });
  const text = await res.text();
  let data;
  try {
    data = JSON.parse(text);
  } catch {
    throw new Error(`Wallet endpoint returned HTTP ${res.status}: ${text.slice(0, 160)}`);
  }
  if (!res.ok) {
    throw new Error(data?.error || `Wallet check failed (HTTP ${res.status})`);
  }
  return data;
}

export async function getCatalog(cfg, fetchImpl = fetch) {
  const res = await fetchWithTimeout(fetchImpl, `${cfg.backendUrl}/x402/catalog`, {
    headers: { 'User-Agent': DEFAULT_USER_AGENT, Accept: 'application/json' },
  });
  if (!res.ok) {
    throw new Error(`Catalog fetch failed (HTTP ${res.status})`);
  }
  return res.json();
}

function parseChainId(accept, network) {
  if (typeof accept?.chainId === 'number' && Number.isInteger(accept.chainId) && accept.chainId > 0) {
    return accept.chainId;
  }
  const eipMatch = /^eip155:(\d+)$/i.exec(network);
  if (eipMatch) {
    const n = Number(eipMatch[1]);
    return Number.isSafeInteger(n) && n > 0 ? n : null;
  }
  if (network.toLowerCase() === 'arc-testnet') {
    return ARC_TESTNET_CHAIN_ID;
  }
  return null;
}

function evaluateAccept({ accept, parsedUrl, envelope, parsedBody, status }) {
  const amountMicro = String(
    accept?.maxAmountRequired ??
      accept?.amount ??
      (typeof parsedBody?.priceUsdc === 'number' && Number.isFinite(parsedBody.priceUsdc)
        ? Math.round(parsedBody.priceUsdc * 1_000_000)
        : ''),
  ).trim();

  const network = String(accept?.network ?? '').trim() || 'unknown';
  const chainId = parseChainId(accept, network);
  const payTo = String(accept?.payTo ?? parsedBody?.payTo ?? '').trim() || null;
  const asset = String(accept?.asset ?? '').trim() || null;
  const host = String(accept?.host ?? parsedUrl.host).trim().toLowerCase();
  const resource = String(accept?.resource ?? envelope?.resource?.url ?? parsedUrl.pathname + parsedUrl.search).trim();
  const description = String(
    accept?.description ??
      envelope?.resource?.description ??
      parsedBody?.signal?.title ??
      `x402 Paid Resource (${host})`,
  ).trim();
  const title = String(accept?.title ?? parsedBody?.signal?.title ?? description).trim();
  const extraName = accept?.extra?.name ?? null;
  const verifyingContract = accept?.extra?.verifyingContract ?? null;

  const isArcUsdc =
    !asset ||
    asset.toLowerCase() === ARC_TESTNET_USDC_ADDRESS ||
    asset.toUpperCase() === 'USDC';

  let compatibility = 'veto-direct';
  let compatibilityNote = 'Compatible with Veto Arc Testnet biometric USDC approval.';

  if (status !== 402) {
    compatibility = 'not-402';
    compatibilityNote = `Endpoint returned HTTP ${status}, not HTTP 402 Payment Required.`;
  } else if (chainId !== ARC_TESTNET_CHAIN_ID) {
    compatibility = 'incompatible-network';
    compatibilityNote =
      `Endpoint demands network ${network}${chainId !== null ? ` (Chain ID ${chainId})` : ''}, while Veto is on Arc Testnet (eip155:${ARC_TESTNET_CHAIN_ID}).` +
      (extraName ? ` Also requires ${extraName} (${verifyingContract ?? 'gateway'}).` : '');
  } else if (extraName === 'GatewayWalletBatched') {
    compatibility = 'requires-gateway-batched';
    compatibilityNote =
      `Endpoint is on Arc Testnet (eip155:${ARC_TESTNET_CHAIN_ID}), but requires Circle GatewayWalletBatched EIP-712 signature ` +
      `(contract ${verifyingContract}) from a pre-deposited Circle Gateway balance rather than direct ERC-20 USDC transfer.`;
  } else if (!isArcUsdc) {
    compatibility = 'incompatible-asset';
    compatibilityNote =
      `Endpoint demands asset ${asset} on Arc Testnet, while Veto direct approvals settle native Arc Testnet USDC (${ARC_TESTNET_USDC_ADDRESS}).`;
  } else if (!payTo || !isValidEvmAddress(payTo)) {
    compatibility = 'invalid-payment-details';
    compatibilityNote = 'HTTP 402 challenge did not specify a valid Arc Testnet EVM payTo recipient address.';
  } else if (!/^\d+$/.test(amountMicro) || BigInt(amountMicro) <= 0n) {
    compatibility = 'invalid-payment-details';
    compatibilityNote = 'HTTP 402 challenge did not specify a valid positive USDC micro-amount.';
  }

  return {
    network,
    chainId,
    asset,
    amountMicro,
    amountUsdc: /^\d+$/.test(amountMicro) ? formatMicroUsdc(amountMicro) : null,
    payTo,
    host,
    resource,
    title,
    description,
    scheme: accept?.scheme ?? 'exact',
    settlementMechanism: extraName ?? 'direct-usdc',
    verifyingContract,
    requiresBiometric: accept?.requiresBiometric !== false,
    compatibility,
    compatibilityNote,
  };
}

/**
 * Decodes both x402 v1 (JSON body accepts[]) and x402 v2 (Base64 Payment-Required header),
 * picks the best Arc Testnet accept option when multiple are advertised, and evaluates Veto compatibility.
 */
export function parseX402Challenge({ url, status, headers, bodyText }) {
  const parsedUrl = new URL(url);
  const getHeader = (name) => {
    if (!headers) return null;
    if (typeof headers.get === 'function') return headers.get(name);
    const key = Object.keys(headers).find((k) => k.toLowerCase() === name.toLowerCase());
    return key ? headers[key] : null;
  };

  let decodedHeader = null;
  const rawPayReq = getHeader('payment-required') || getHeader('x-payment-required');
  if (rawPayReq) {
    try {
      decodedHeader = JSON.parse(Buffer.from(String(rawPayReq).trim(), 'base64').toString('utf8'));
    } catch {
      decodedHeader = null;
    }
  }

  let parsedBody = null;
  if (bodyText) {
    try {
      parsedBody = JSON.parse(bodyText);
    } catch {
      parsedBody = null;
    }
  }

  const envelope = decodedHeader ?? parsedBody ?? {};
  const acceptsList = Array.isArray(envelope.accepts) && envelope.accepts.length > 0 ? envelope.accepts : [null];
  const evaluated = acceptsList.map((accept) => evaluateAccept({ accept, parsedUrl, envelope, parsedBody, status }));
  const selected =
    evaluated.find((c) => c.compatibility === 'veto-direct') ??
    evaluated.find((c) => c.chainId === ARC_TESTNET_CHAIN_ID) ??
    evaluated[0];

  return {
    url,
    status,
    x402Version: envelope.x402Version ?? (decodedHeader ? 2 : 1),
    ...selected,
  };
}

export async function probeX402Url(url, fetchImpl = fetch) {
  assertValidHttpUrl(url, 'target URL');
  const res = await fetchWithTimeout(fetchImpl, url, {
    method: 'GET',
    headers: { 'User-Agent': DEFAULT_USER_AGENT, Accept: 'application/json' },
  });
  const bodyText = await res.text();
  return parseX402Challenge({ url, status: res.status, headers: res.headers, bodyText });
}

export async function requestX402Approval({
  target,
  city,
  symbol,
  reason,
  cfg = loadConfig(),
  env = process.env,
  fetchImpl = fetch,
}) {
  requireAgentKey(cfg);
  const cleanTarget = String(target ?? '').trim();
  if (!cleanTarget) {
    throw new Error('Missing target service or URL. Try: veto-x402 request weather --city Almaty');
  }

  // 1. Verify wallet & Veto Kill Switch before attempting any paid call
  const wallet = await getWalletStatus(cfg, fetchImpl);
  if (wallet.frozen) {
    const err = new Error('BLOCKED BY VETO KILL SWITCH: Vault is frozen on-chain. Owner must unfreeze in Veto app.');
    err.code = 'VAULT_FROZEN';
    throw err;
  }

  let challenge;
  let mode;
  let meta = {};

  if (/^https?:\/\//i.test(cleanTarget)) {
    challenge = await probeX402Url(cleanTarget, fetchImpl);
    if (challenge.status !== 402) {
      throw new Error(`Target URL returned HTTP ${challenge.status} (expected HTTP 402 Payment Required).`);
    }
    if (challenge.compatibility !== 'veto-direct') {
      const err = new Error(
        `${challenge.compatibilityNote}\n` +
          `Tip: Use a Veto-compatible Arc Testnet service instead (e.g. "veto-x402 request weather --city Almaty", ` +
          `"veto-x402 request finance --symbol BTC", or "veto-x402 request arc-market-intel").`,
      );
      err.code = challenge.compatibility.toUpperCase();
      err.challenge = challenge;
      throw err;
    }
    mode = 'remote-url';
    meta = { url: cleanTarget };
  } else if (cleanTarget === 'weather' || cleanTarget === 'weather-forecast') {
    const targetCity = String(city ?? '').trim() || 'Almaty';
    const remoteUrl = `${cfg.backendUrl}/x402/resource/weather-forecast?city=${encodeURIComponent(targetCity)}`;
    const remoteProbe = await probeX402Url(remoteUrl, fetchImpl);
    if (remoteProbe.status === 402) {
      challenge = remoteProbe;
      mode = 'remote-veto';
      meta = { url: remoteUrl, city: targetCity };
    } else {
      const spec = {
        ...BUILTIN_SERVICES.weather,
        resourcePath: `/x402/resource/weather-forecast`,
        description: `Tomorrow's weather forecast for ${targetCity} (Arc Testnet x402)`,
      };
      const gate = await startLocalX402Gate({
        spec,
        payTo: wallet.merchantPayTo,
        verifyApproval: async () => null,
        fetchPayload: async () => ({}),
      });
      try {
        challenge = await probeX402Url(gate.url, fetchImpl);
      } finally {
        await gate.close();
      }
      mode = 'local-weather';
      meta = { city: targetCity, spec };
    }
  } else if (cleanTarget === 'finance' || cleanTarget === 'crypto-finance') {
    const targetSymbol = String(symbol ?? '').trim().toUpperCase() || 'BTC';
    const remoteUrl = `${cfg.backendUrl}/x402/resource/crypto-finance?symbol=${encodeURIComponent(targetSymbol)}`;
    const remoteProbe = await probeX402Url(remoteUrl, fetchImpl);
    if (remoteProbe.status === 402) {
      challenge = remoteProbe;
      mode = 'remote-veto';
      meta = { url: remoteUrl, symbol: targetSymbol };
    } else {
      const spec = {
        ...BUILTIN_SERVICES.finance,
        resourcePath: `/x402/resource/crypto-finance`,
        description: `Live ${targetSymbol} market & PulsMarket Arc odds (Arc Testnet x402)`,
      };
      const gate = await startLocalX402Gate({
        spec,
        payTo: wallet.merchantPayTo,
        verifyApproval: async () => null,
        fetchPayload: async () => ({}),
      });
      try {
        challenge = await probeX402Url(gate.url, fetchImpl);
      } finally {
        await gate.close();
      }
      mode = 'local-finance';
      meta = { symbol: targetSymbol, spec };
    }
  } else {
    const slug = cleanTarget.replace(/^\/x402\/resource\//, '');
    const remoteUrl = `${cfg.backendUrl}/x402/resource/${encodeURIComponent(slug)}`;
    const remoteProbe = await probeX402Url(remoteUrl, fetchImpl);
    if (remoteProbe.status !== 402) {
      throw new Error(
        `Unknown or unavailable x402 service "${cleanTarget}" (HTTP ${remoteProbe.status}). Run "veto-x402 services" to see available services.`,
      );
    }
    challenge = remoteProbe;
    mode = 'remote-veto';
    meta = { url: remoteUrl, slug };
  }

  if (!challenge.amountMicro || !/^\d+$/.test(challenge.amountMicro) || BigInt(challenge.amountMicro) <= 0n) {
    throw new Error('HTTP 402 response did not specify a valid positive USDC amount.');
  }

  const resolvedPayTo = mode === 'remote-url' ? challenge.payTo : challenge.payTo || wallet.merchantPayTo;
  if (!isValidEvmAddress(resolvedPayTo)) {
    throw new Error('HTTP 402 response did not specify a valid Arc Testnet EVM recipient address (payTo).');
  }

  // 2. Dispatch biometric approval request to Veto Android app
  const approvalPayload = {
    agentName: cfg.agentName || wallet.agent?.name || 'Codex-x402-Agent',
    agentAddress: wallet.agent?.address,
    host: challenge.host,
    resource: challenge.resource,
    description: challenge.description,
    amountMicro: challenge.amountMicro,
    payTo: resolvedPayTo,
    requiresBiometric: true,
    reason: reason || `x402 Purchase · ${challenge.description}`,
  };

  const apprRes = await fetchWithTimeout(fetchImpl, `${cfg.backendUrl}/x402/approvals/request`, {
    method: 'POST',
    headers: agentHeaders(cfg, { 'Content-Type': 'application/json' }),
    body: JSON.stringify(approvalPayload),
  });
  const apprJson = await apprRes.json().catch(() => ({}));
  const approvalIdNum = Number(apprJson?.id);
  if (!apprRes.ok || !Number.isInteger(approvalIdNum) || approvalIdNum <= 0) {
    throw new Error(apprJson?.error || `Failed to create Veto approval request (HTTP ${apprRes.status})`);
  }

  const saved = {
    approvalId: approvalIdNum,
    status: apprJson.status || 'PENDING',
    mode,
    meta,
    challenge,
    wallet: {
      agentName: approvalPayload.agentName,
      agentAddress: approvalPayload.agentAddress,
      ownerAddress: wallet.ownerAddress,
      ownerUsdcBalance: wallet.ownerUsdcBalance,
      blockNumber: wallet.blockNumber,
    },
    amountMicro: apprJson.amountMicro ?? challenge.amountMicro,
    amountUsdc: apprJson.amountUsdc ?? formatMicroUsdc(challenge.amountMicro),
    host: apprJson.host ?? challenge.host,
    payTo: apprJson.payTo ?? approvalPayload.payTo,
    resource: apprJson.resource ?? challenge.resource,
    description: challenge.description,
    expiresAt: apprJson.expiresAt,
    createdAt: Date.now(),
  };
  savePendingRequest(saved, env);
  return saved;
}

export async function fetchApprovalRecord(approvalId, cfg = loadConfig(), fetchImpl = fetch) {
  requireAgentKey(cfg);
  const res = await fetchWithTimeout(fetchImpl, `${cfg.backendUrl}/x402/approvals/${approvalId}`, {
    headers: agentHeaders(cfg),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = new Error(data?.error || `Approval #${approvalId} check failed (HTTP ${res.status})`);
    err.httpStatus = res.status;
    throw err;
  }
  return data;
}

function isRetryablePollError(err) {
  const status = err?.httpStatus;
  if (typeof status === 'number') {
    return status === 429 || status >= 500;
  }
  return true;
}

export async function waitAndUnlockX402({
  approvalId,
  timeoutSec = 180,
  intervalMs = 2000,
  cfg = loadConfig(),
  env = process.env,
  fetchImpl = fetch,
  onPoll,
}) {
  requireAgentKey(cfg);
  const id = Number(approvalId);
  if (!Number.isInteger(id) || id <= 0) {
    throw new Error(`Invalid approval ID: ${approvalId}`);
  }
  if (!Number.isFinite(timeoutSec) || timeoutSec <= 0) {
    throw new Error(`Invalid --timeout value: ${timeoutSec}. Must be a positive number of seconds.`);
  }
  if (!Number.isFinite(intervalMs) || intervalMs <= 0) {
    throw new Error(`Invalid --interval value. Must be a positive number of seconds.`);
  }

  const saved = loadPendingRequest(id, env);
  const deadline = Date.now() + timeoutSec * 1000;
  let record = null;
  let consecutivePollErrors = 0;

  while (true) {
    try {
      record = await fetchApprovalRecord(id, cfg, fetchImpl);
      consecutivePollErrors = 0;
      if (typeof onPoll === 'function') onPoll(record);
      if (record.status !== 'PENDING') break;
    } catch (err) {
      consecutivePollErrors += 1;
      if (!isRetryablePollError(err) || consecutivePollErrors >= 5 || Date.now() >= deadline) {
        throw err;
      }
    }
    const remaining = deadline - Date.now();
    if (remaining <= 0) break;
    await new Promise((r) => setTimeout(r, Math.min(intervalMs, remaining)));
  }

  if (!record || record.status === 'PENDING') {
    const err = new Error(`Timed out after ${timeoutSec}s waiting for owner approval on Veto (#${id}).`);
    err.code = 'TIMEOUT';
    err.exitCode = 4;
    throw err;
  }

  if (record.status === 'VETOED') {
    const err = new Error(`VETOED by owner in Veto Android app (Request #${id}). No USDC was spent.`);
    err.code = 'VETOED';
    err.exitCode = 2;
    err.approval = record;
    throw err;
  }

  if (record.status === 'EXPIRED') {
    const err = new Error(`Approval request #${id} EXPIRED before confirmation. No USDC was spent.`);
    err.code = 'EXPIRED';
    err.exitCode = 3;
    err.approval = record;
    throw err;
  }

  if (record.status !== 'APPROVED' || !record.receiptToken) {
    const err = new Error(`Unexpected approval state for #${id}: status=${record.status}`);
    err.code = 'INVALID_STATE';
    err.exitCode = 1;
    throw err;
  }

  // Unlock the x402 resource using the cryptographic receiptToken minted after on-chain settlement
  let unlocked;
  let mode = saved?.mode ?? 'remote-veto';

  const unlockViaLocalGate = async (localMode, spec, cityOrSymbol) => {
    const gate = await startLocalX402Gate({
      spec,
      payTo: record.payTo,
      verifyApproval: async (apprId) => fetchApprovalRecord(apprId, cfg, fetchImpl),
      fetchPayload: async () =>
        localMode === 'local-weather'
          ? fetchLiveWeatherForecast(cityOrSymbol, fetchImpl)
          : fetchLiveFinanceIntel(cityOrSymbol, fetchImpl),
    });
    try {
      const unlockRes = await fetchWithTimeout(fetchImpl, gate.url, {
        method: 'GET',
        headers: {
          'User-Agent': DEFAULT_USER_AGENT,
          Accept: 'application/json',
          'X-PAYMENT': record.receiptToken,
          'X-Veto-Approval-Id': String(record.id),
        },
      });
      const body = await unlockRes.json().catch(() => ({}));
      if (!unlockRes.ok) {
        throw new Error(body?.error || `x402 unlock failed (HTTP ${unlockRes.status})`);
      }
      return body;
    } finally {
      await gate.close();
    }
  };

  if (mode === 'local-weather' || mode === 'local-finance') {
    const fallbackSpec =
      mode === 'local-weather'
        ? { ...BUILTIN_SERVICES.weather, resourcePath: '/x402/resource/weather-forecast' }
        : { ...BUILTIN_SERVICES.finance, resourcePath: '/x402/resource/crypto-finance' };
    const spec = saved?.meta?.spec ?? fallbackSpec;
    unlocked = await unlockViaLocalGate(
      mode,
      spec,
      mode === 'local-weather' ? (saved?.meta?.city ?? 'Almaty') : (saved?.meta?.symbol ?? 'BTC'),
    );
  } else {
    const unlockUrl =
      saved?.meta?.url ||
      (record.resource?.startsWith('http')
        ? record.resource
        : `${cfg.backendUrl}${record.resource?.startsWith('/') ? '' : '/'}${record.resource}`);

    const unlockRes = await fetchWithTimeout(fetchImpl, unlockUrl, {
      method: 'GET',
      headers: {
        'User-Agent': DEFAULT_USER_AGENT,
        Accept: 'application/json',
        'X-PAYMENT': record.receiptToken,
      },
    });
    const body = await unlockRes.json().catch(() => ({}));
    const resourceUrl = new URL(
      record.resource?.startsWith('http')
        ? record.resource
        : `http://localhost${record.resource?.startsWith('/') ? '' : '/'}${record.resource ?? ''}`,
    );
    if (unlockRes.status === 404 && resourceUrl.pathname === '/x402/resource/weather-forecast') {
      const city = saved?.meta?.city || resourceUrl.searchParams.get('city') || 'Almaty';
      unlocked = await unlockViaLocalGate(
        'local-weather',
        { ...BUILTIN_SERVICES.weather, resourcePath: '/x402/resource/weather-forecast' },
        city,
      );
    } else if (unlockRes.status === 404 && resourceUrl.pathname === '/x402/resource/crypto-finance') {
      const symbol = saved?.meta?.symbol || resourceUrl.searchParams.get('symbol') || 'BTC';
      unlocked = await unlockViaLocalGate(
        'local-finance',
        { ...BUILTIN_SERVICES.finance, resourcePath: '/x402/resource/crypto-finance' },
        symbol,
      );
    } else if (!unlockRes.ok) {
      throw new Error(body?.error || `x402 unlock failed at ${unlockUrl} (HTTP ${unlockRes.status})`);
    } else {
      unlocked = body;
    }
  }

  const explorerUrl =
    record.explorerUrl ||
    unlocked?.x402Receipt?.explorerUrl ||
    (record.txHash ? `${ARC_TESTNET_EXPLORER}/tx/${record.txHash}` : null);

  return {
    ok: true,
    approvalId: record.id,
    status: 'APPROVED',
    amountUsdc: formatMicroUsdc(record.amountMicro),
    amountMicro: record.amountMicro,
    host: record.host,
    payTo: record.payTo,
    biometricVerified: Boolean(record.biometricVerified),
    txHash: record.txHash ?? unlocked?.x402Receipt?.txHash ?? null,
    explorerUrl,
    receipt: unlocked?.x402Receipt ?? null,
    data: unlocked?.data ?? unlocked,
  };
}
