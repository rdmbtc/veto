#!/usr/bin/env node
import {
  BUILTIN_SERVICES,
  DEFAULT_BACKEND_URL,
  getCatalog,
  getWalletStatus,
  loadConfig,
  probeX402Url,
  requestX402Approval,
  saveConfig,
  waitAndUnlockX402,
} from '../lib/core.mjs';
import { AGENT_GUIDE_TEXT, installSkills } from '../lib/skill.mjs';

const BOOLEAN_FLAGS = new Set(['json', 'help', 'version']);
const VALUE_FLAGS = new Set(['key', 'url', 'name', 'tool', 'dir', 'city', 'symbol', 'reason', 'timeout', 'interval']);

function parseArgs(argv) {
  const positionals = [];
  const flags = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--') {
      positionals.push(...argv.slice(i + 1));
      break;
    }
    if (arg.startsWith('--')) {
      const eq = arg.indexOf('=');
      if (eq > 0) {
        const key = arg.slice(2, eq);
        const val = arg.slice(eq + 1);
        flags[key] = BOOLEAN_FLAGS.has(key) ? val !== 'false' && val !== '0' : val;
      } else {
        const key = arg.slice(2);
        if (BOOLEAN_FLAGS.has(key)) {
          flags[key] = true;
        } else if (VALUE_FLAGS.has(key)) {
          const next = argv[i + 1];
          if (next === undefined || next.startsWith('--')) {
            throw new Error(`Missing value for flag --${key}`);
          }
          flags[key] = next;
          i++;
        } else {
          const next = argv[i + 1];
          if (next !== undefined && !next.startsWith('--')) {
            flags[key] = next;
            i++;
          } else {
            flags[key] = true;
          }
        }
      }
    } else if (arg === '-h') {
      flags.help = true;
    } else if (arg === '-v') {
      flags.version = true;
    } else {
      positionals.push(arg);
    }
  }
  return { positionals, flags };
}

function parsePositiveNumberFlag(raw, name, { min = 0.001, fallback } = {}) {
  if (raw === undefined) return fallback;
  const n = Number(raw);
  if (!Number.isFinite(n) || n < min) {
    throw new Error(`Invalid --${name} value "${raw}". Expected a number >= ${min}.`);
  }
  return n;
}

function printHelp() {
  console.log(`veto-x402 v1.0.0 — Veto AI Agent x402 CLI (Arc Testnet · Chain ID 5042002)

Usage:
  veto-x402 agent-guide                              Print concise agent workflow guide
  veto-x402 login --key <KEY> [--url <URL>]          Save Veto agent credentials locally
  veto-x402 skills install --tool <codex|claude-code|all>
  veto-x402 wallet [--json]                          Check agent wallet, USDC balance & Kill Switch
  veto-x402 services [--json]                        List available Arc Testnet x402 services
  veto-x402 probe <url> [--json]                     Inspect any HTTP 402 x402 endpoint (v1 & v2)
  veto-x402 request <service|url> [--city <C>] [--symbol <S>] [--json]
                                                     Hit HTTP 402 & dispatch Veto phone alert
  veto-x402 wait <approvalId> [--timeout 180] [--json]
                                                     Wait for Approve/Veto & unlock x402 data
  veto-x402 pay <service|url> [--city <C>] [--symbol <S>] [--timeout 180] [--json]
                                                     1-step request + wait + unlock

Built-in services:
  weather --city Almaty         $0.15 USDC · Tomorrow's live weather forecast
  finance --symbol BTC          $0.25 USDC · Live crypto quote + PulsMarket Arc odds
  arc-market-intel              $0.85 USDC · Arc Real-Time Market & Liquidity Intel
  firecrawl-deep-scrape         $0.65 USDC · Firecrawl x402 Deep Web Extraction
  compute-gpu-credits           $1.25 USDC · Autonomous Research & Compute Pack`);
}

function printUnlockedResult(res) {
  console.log(`\nAPPROVED & SETTLED ON ARC TESTNET`);
  console.log(`  Approval ID : #${res.approvalId}`);
  console.log(`  Amount Paid : $${res.amountUsdc} USDC`);
  console.log(`  Merchant    : ${res.host} (${res.payTo})`);
  console.log(`  Biometric   : ${res.biometricVerified ? 'Verified (Fingerprint/Face + Circle PIN)' : 'PIN Verified'}`);
  if (res.txHash) console.log(`  Tx Hash     : ${res.txHash}`);
  if (res.explorerUrl) console.log(`  Explorer    : ${res.explorerUrl}`);
  console.log(`\n--- UNLOCKED x402 DATA ---`);
  console.log(JSON.stringify(res.data, null, 2));
}

async function main() {
  const { positionals, flags } = parseArgs(process.argv.slice(2));
  const [cmd, sub, ...rest] = positionals;

  if (flags.version) {
    console.log('1.0.0');
    return;
  }
  if (!cmd || flags.help || cmd === 'help') {
    printHelp();
    return;
  }

  if (cmd === 'agent-guide') {
    console.log(AGENT_GUIDE_TEXT);
    return;
  }

  if (cmd === 'login') {
    const key = typeof flags.key === 'string' ? flags.key : sub;
    const url = typeof flags.url === 'string' ? flags.url : undefined;
    const name = typeof flags.name === 'string' ? flags.name : undefined;
    if (!key) {
      throw new Error('Usage: veto-x402 login --key <VETO_AGENT_KEY> [--url https://veto.mercenta.xyz]');
    }
    const saved = saveConfig({ backendUrl: url, agentApiKey: key, agentName: name });
    if (flags.json) {
      console.log(JSON.stringify({ ok: true, backendUrl: saved.backendUrl, agentName: saved.agentName, configPath: saved.configPath }, null, 2));
    } else {
      console.log(`Saved Veto agent config -> ${saved.configPath}`);
      console.log(`Backend: ${saved.backendUrl} | Agent: ${saved.agentName}`);
    }
    return;
  }

  if (cmd === 'skills') {
    if (sub !== 'install') {
      throw new Error('Usage: veto-x402 skills install --tool <codex|claude-code|all>');
    }
    const tool = typeof flags.tool === 'string' ? flags.tool : 'all';
    const homeDir = typeof flags.dir === 'string' ? flags.dir : undefined;
    const installed = installSkills({ tool, ...(homeDir ? { homeDir } : {}) });
    if (flags.json) {
      console.log(JSON.stringify({ ok: true, installed }, null, 2));
    } else {
      for (const item of installed) {
        console.log(`Installed veto-x402 skill for ${item.tool} -> ${item.path}`);
      }
      console.log('Restart Claude Code or Codex to activate the skill automatically.');
    }
    return;
  }

  const cfg = loadConfig();

  if (cmd === 'wallet') {
    const w = await getWalletStatus(cfg);
    if (flags.json) {
      console.log(JSON.stringify(w, null, 2));
    } else {
      console.log(`Agent Wallet : ${w.agent?.name} (${w.agent?.address})`);
      console.log(`Owner Wallet : ${w.ownerAddress} (${w.ownerUsdcBalance} USDC)`);
      console.log(`Vault Status : ${w.frozen ? 'FROZEN (Kill Switch active)' : 'ACTIVE (Biometric guardrails ON)'}`);
      console.log(`Network      : Arc Testnet (Chain ID ${w.chainId}) · Block #${w.blockNumber}`);
      console.log(`AgentGuard   : ${w.agentGuardContract}`);
    }
    return;
  }

  if (cmd === 'services') {
    const catalog = await getCatalog(cfg);
    const remoteResources = Array.isArray(catalog.resources) ? catalog.resources : [];
    const remoteWeather = remoteResources.find((r) => r.slug === 'weather-forecast');
    const remoteFinance = remoteResources.find((r) => r.slug === 'crypto-finance');
    const otherRemote = remoteResources.filter(
      (r) => r.slug !== 'weather-forecast' && r.slug !== 'crypto-finance',
    );
    const list = [
      {
        slug: 'weather',
        title: remoteWeather?.title ?? BUILTIN_SERVICES.weather.title,
        host: remoteWeather?.host ?? BUILTIN_SERVICES.weather.host,
        amountUsdc: remoteWeather?.amountUsdc ?? BUILTIN_SERVICES.weather.amountUsdc,
        example: 'veto-x402 request weather --city Almaty',
      },
      {
        slug: 'finance',
        title: remoteFinance?.title ?? BUILTIN_SERVICES.finance.title,
        host: remoteFinance?.host ?? BUILTIN_SERVICES.finance.host,
        amountUsdc: remoteFinance?.amountUsdc ?? BUILTIN_SERVICES.finance.amountUsdc,
        example: 'veto-x402 request finance --symbol BTC',
      },
      ...otherRemote.map((r) => ({
        slug: r.slug,
        title: r.title,
        host: r.host,
        amountUsdc: r.amountUsdc,
        example: `veto-x402 request ${r.slug}`,
      })),
    ];
    if (flags.json) {
      console.log(JSON.stringify({ network: 'arc-testnet', chainId: 5042002, services: list }, null, 2));
    } else {
      console.log('Available Veto x402 Services (Arc Testnet · Chain ID 5042002):');
      for (const s of list) {
        console.log(`  - ${s.slug.padEnd(22)} $${String(s.amountUsdc).padEnd(6)} USDC  (${s.host})  — ${s.title}`);
      }
    }
    return;
  }

  if (cmd === 'probe') {
    const url = sub;
    if (!url || !/^https?:\/\//i.test(url)) {
      throw new Error('Usage: veto-x402 probe <https://...>');
    }
    const info = await probeX402Url(url);
    if (flags.json) {
      console.log(JSON.stringify(info, null, 2));
    } else {
      console.log(`URL           : ${info.url}`);
      console.log(`HTTP Status   : ${info.status} (x402 v${info.x402Version})`);
      console.log(`Network       : ${info.network} (Chain ID: ${info.chainId ?? 'unknown'})`);
      console.log(`Price         : ${info.amountUsdc ? `$${info.amountUsdc} USDC (${info.amountMicro} micro)` : 'unknown'}`);
      console.log(`PayTo         : ${info.payTo ?? 'unknown'}`);
      console.log(`Mechanism     : ${info.settlementMechanism}${info.verifyingContract ? ` (${info.verifyingContract})` : ''}`);
      console.log(`Compatibility : ${info.compatibility} — ${info.compatibilityNote}`);
    }
    return;
  }

  if (cmd === 'request') {
    const target = sub;
    const positionalArg = rest.length > 0 ? rest.join(' ') : undefined;
    const reqResult = await requestX402Approval({
      target,
      city: typeof flags.city === 'string' ? flags.city : positionalArg,
      symbol: typeof flags.symbol === 'string' ? flags.symbol : rest[0],
      reason: typeof flags.reason === 'string' ? flags.reason : undefined,
      cfg,
    });
    if (flags.json) {
      console.log(
        JSON.stringify(
          {
            ok: true,
            approvalId: reqResult.approvalId,
            status: reqResult.status,
            amountUsdc: reqResult.amountUsdc,
            amountMicro: reqResult.amountMicro,
            host: reqResult.host,
            payTo: reqResult.payTo,
            resource: reqResult.resource,
            description: reqResult.description,
            agentAddress: reqResult.wallet.agentAddress,
            ownerUsdcBalance: reqResult.wallet.ownerUsdcBalance,
            nextCommand: `veto-x402 wait ${reqResult.approvalId} --json`,
            userPrompt: `Approval #${reqResult.approvalId} sent to Veto ($${reqResult.amountUsdc} USDC -> ${reqResult.host}). Please open Veto on your phone and tap Approve.`,
          },
          null,
          2,
        ),
      );
    } else {
      console.log(`Wallet: ${reqResult.wallet.agentName} (${reqResult.wallet.agentAddress}) | Owner: ${reqResult.wallet.ownerUsdcBalance} USDC`);
      console.log(`HTTP 402 Payment Required: $${reqResult.amountUsdc} USDC -> ${reqResult.host}`);
      console.log(`Approval #${reqResult.approvalId} sent to Veto Android app.`);
      console.log(`ACTION REQUIRED: Open Veto on your phone and tap Approve (or Veto to block).`);
      console.log(`Next: veto-x402 wait ${reqResult.approvalId}`);
    }
    return;
  }

  if (cmd === 'wait') {
    const id = sub;
    if (!id) {
      throw new Error('Usage: veto-x402 wait <approvalId> [--timeout 180] [--json]');
    }
    const timeoutSec = parsePositiveNumberFlag(flags.timeout, 'timeout', { min: 1, fallback: 180 });
    const intervalSec = parsePositiveNumberFlag(flags.interval, 'interval', { min: 0.2, fallback: 2 });
    const res = await waitAndUnlockX402({ approvalId: id, timeoutSec, intervalMs: Math.round(intervalSec * 1000), cfg });
    if (flags.json) {
      console.log(JSON.stringify(res, null, 2));
    } else {
      printUnlockedResult(res);
    }
    return;
  }

  if (cmd === 'pay') {
    const target = sub;
    const positionalArg = rest.length > 0 ? rest.join(' ') : undefined;
    const timeoutSec = parsePositiveNumberFlag(flags.timeout, 'timeout', { min: 1, fallback: 180 });
    const intervalSec = parsePositiveNumberFlag(flags.interval, 'interval', { min: 0.2, fallback: 2 });
    const reqResult = await requestX402Approval({
      target,
      city: typeof flags.city === 'string' ? flags.city : positionalArg,
      symbol: typeof flags.symbol === 'string' ? flags.symbol : rest[0],
      reason: typeof flags.reason === 'string' ? flags.reason : undefined,
      cfg,
    });
    if (!flags.json) {
      console.log(`Wallet: ${reqResult.wallet.agentName} (${reqResult.wallet.agentAddress}) | Owner: ${reqResult.wallet.ownerUsdcBalance} USDC`);
      console.log(`HTTP 402 Payment Required: $${reqResult.amountUsdc} USDC on Arc Testnet (${reqResult.host})`);
      console.log(`------------------------------------------------------------`);
      console.log(`ACTION REQUIRED: Open Veto on your phone and tap APPROVE`);
      console.log(`Request #${reqResult.approvalId} · $${reqResult.amountUsdc} USDC · ${reqResult.description}`);
      console.log(`Waiting for Biometric + Circle PIN approval (up to ${timeoutSec}s)...`);
      console.log(`------------------------------------------------------------`);
    }
    const unlocked = await waitAndUnlockX402({
      approvalId: reqResult.approvalId,
      timeoutSec,
      intervalMs: Math.round(intervalSec * 1000),
      cfg,
    });
    if (flags.json) {
      console.log(JSON.stringify(unlocked, null, 2));
    } else {
      printUnlockedResult(unlocked);
    }
    return;
  }

  throw new Error(`Unknown command "${cmd}". Run "veto-x402 --help".`);
}

main().catch((err) => {
  const exitCode = Number.isInteger(err?.exitCode) ? err.exitCode : 1;
  const wantsJson = process.argv.some((a) => a === '--json' || a === '--json=true');
  if (wantsJson) {
    console.error(
      JSON.stringify(
        {
          ok: false,
          code: err?.code ?? 'ERROR',
          error: err instanceof Error ? err.message : String(err),
        },
        null,
        2,
      ),
    );
  } else {
    console.error(`Error: ${err instanceof Error ? err.message : String(err)}`);
  }
  process.exit(exitCode);
});
