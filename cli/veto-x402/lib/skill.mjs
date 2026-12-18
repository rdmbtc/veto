import { mkdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';

export const AGENT_GUIDE_TEXT = `# Veto x402 Agent Guide (Arc Testnet · Chain ID 5042002)

You are an AI agent equipped with a **Veto-protected Arc Testnet USDC wallet**.
You **CANNOT** spend USDC autonomously. Every x402 paid request MUST be approved by the human owner inside the **Veto Android app** (Biometric + Circle Security PIN).

## Standard 2-Step x402 Flow (Use This Every Time)

1. **Request payment approval** (hits HTTP 402 and sends an instant push notification to Veto):
   - Weather forecast:   \`veto-x402 request weather --city "<City>" --json\`
   - Finance / Puls:     \`veto-x402 request finance --symbol "<BTC|ETH|SOL>" --json\`
   - Arc Market Intel:   \`veto-x402 request arc-market-intel --json\`
   - Deep Web Scrape:    \`veto-x402 request firecrawl-deep-scrape --json\`
   - Compute Credits:    \`veto-x402 request compute-gpu-credits --json\`

2. **Immediately tell the user to approve in Veto, AND start waiting in the same turn**:
   - Write a short, clear message in the user's language (Russian or English) including the price and approval ID, e.g.:
     - RU: "Для получения данных через x402 требуется оплата $<amountUsdc> USDC (Arc Testnet). Мой кошелёк не может платить сам — я отправил запрос #<approvalId> в приложение Veto. Пожалуйста, зайдите в Veto и нажмите Approve. Жду подтверждения..."
     - EN: "This x402 request costs $<amountUsdc> USDC on Arc Testnet. My wallet cannot pay autonomously — I sent request #<approvalId> to your Veto app. Please open Veto on your phone and tap Approve. Waiting..."
   - Immediately call: \`veto-x402 wait <approvalId> --json\`

3. **Handle the result**:
   - If \`status == "APPROVED"\`: present the unlocked data clearly together with the USDC amount paid, biometric verification status, and clickable Arc Testnet explorer link (\`explorerUrl\`).
   - If \`VETOED\` (exit code 2): stop immediately and confirm that the owner blocked the payment in Veto and 0 USDC was spent.
   - If \`TIMEOUT\` (exit code 4) or your shell tool times out while the user is still approving: **do NOT create a duplicate payment request** — simply re-run \`veto-x402 wait <approvalId> --json\` to pick up the existing approval.
   - If \`VAULT_FROZEN\`: inform the user that the Veto Kill Switch is active and no payments are permitted.

## Useful Commands
- \`veto-x402 wallet\`          — inspect your Veto agent wallet, owner USDC balance & Kill Switch status
- \`veto-x402 services\`        — list available Arc Testnet x402 paid services
- \`veto-x402 probe <url>\`     — inspect any external x402 URL (v1 & v2 headers) for compatibility
- \`veto-x402 pay <service>\`   — single-command request + wait + unlock shortcut
`;

export const SKILL_MD_CONTENT = `---
name: veto-x402
description: Use when the user asks to check weather, market/financial data, or buy any paid resource via x402 using their Veto-protected Arc Testnet wallet (human-in-the-loop biometric approval on Veto Android app).
---

${AGENT_GUIDE_TEXT}`;

export function installSkills({ tool = 'all', homeDir = homedir() } = {}) {
  const normalized = String(tool).trim().toLowerCase();
  const targets = [];
  if (normalized === 'claude-code' || normalized === 'claude' || normalized === 'all') {
    targets.push({
      tool: 'claude-code',
      path: join(homeDir, '.claude', 'skills', 'veto-x402', 'SKILL.md'),
    });
  }
  if (normalized === 'codex' || normalized === 'all') {
    targets.push({
      tool: 'codex',
      path: join(homeDir, '.codex', 'skills', 'veto-x402', 'SKILL.md'),
    });
  }
  if (targets.length === 0) {
    throw new Error(`Unsupported --tool "${tool}". Use: claude-code, codex, or all.`);
  }

  for (const t of targets) {
    mkdirSync(join(t.path, '..'), { recursive: true });
    writeFileSync(t.path, SKILL_MD_CONTENT, 'utf8');
  }
  return targets;
}
