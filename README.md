# Veto — AI Agent Guardrails & x402 Wallet Control

**Veto** is an Android companion app, smart-contract guardrail vault, and agent CLI for monitoring and controlling autonomous AI agent payments in **USDC on Arc Testnet**.

Give AI coding agents (such as **Codex** or **Claude Code**) a Veto-protected wallet via `veto-x402`: small whitelisted x402 requests can flow under your rules, while out-of-policy or high-value payments pause automatically and send a real-time **Biometric Approval Notification** and **Home Screen Widget** alert to your phone.

---

## Download Android App

- **Latest Release (APK):** [GitHub Releases (`v1.0.0`)](https://github.com/rdmbtc/veto/releases/latest)
- **Requirements:** Android 7.0+ (API 24+), Fingerprint / Face Unlock recommended for live owner approvals.

---

## Built on Arc, Circle & x402

If you are new to this stack, here is how the three core technologies fit together in Veto:

- **Arc ([Arc Testnet](https://explorer.testnet.arc.io), Chain ID `5042002`)** — An EVM-compatible Layer-1 blockchain purpose-built for stablecoin finance and AI-agent commerce, with sub-second finality and **USDC as native gas**. Every guardrail policy, budget cap, and agent payment in Veto settles transparently on Arc Testnet via [`AgentGuard.sol`](web3/contracts/AgentGuard.sol).
- **Circle ([Circle Wallets / W3S](https://www.circle.com/wallets))** — Provides the custody and signing layer:
  - **User-Controlled Wallet (Owner MPC):** lives on your phone; you authorize high-value payments, guardrail updates, and unfreezing using **Android BiometricPrompt + Circle Security PIN** without managing raw seed phrases.
  - **Developer-Controlled Wallets (Agent & Guardian SCA):** smart contract accounts with **Circle Gas Station** support for autonomous AI agent identities and instant 1-swipe emergency `freezeAll()`.
- **x402 (HTTP 402 Payment Required)** — An open web-native payment protocol for AI agents. When an agent hits a paywalled API (`402 Payment Required`), it requests approval from Veto, waits for your biometric confirmation on mobile, and unlocks the resource with on-chain proof of payment.

---

## How It Works

1. **AI Agent requests an x402 paid resource** (weather forecast, financial/market intel, web extraction, compute) using the [`veto-x402`](cli/veto-x402) CLI.
2. **Guardrails evaluate the payment** against your policy (`AgentGuard.sol` on Arc Testnet: daily budget, per-transaction cap, domain whitelist, velocity brake, and emergency freeze).
3. **Human-in-the-Loop Biometric Approval:** when approval is required, Veto wakes your phone with a heads-up notification and switches the **Veto Guard** Home Screen Widget to alert mode.
4. **Approve or Veto in 1 tap:** confirm with **Fingerprint / Face Scan + Circle PIN** to settle USDC on Arc Testnet — or tap **Veto** / slide the **Kill Switch** to block immediately.

---

## App Screens

| Tab | Purpose |
| :--- | :--- |
| **Pulse** | Live USDC vault balance, active fleet status, `x402 Spend` dot-matrix chart, 28-day **Spend Calendar**, **Kill Switch**, pending approval cards, and real-time activity feed |
| **Agents** | Fleet overview, per-agent budget rings, hourly spend charts, enable/pause toggles, and new agent deployment |
| **Rules** | Interactive 270° draggable **Guardrail Dial** + 5-stop posture slider (`Frozen` → `Strict` → `Balanced` → `Auto` → `Max`), spending limit steppers, and `keccak256` domain whitelist |
| **Vault** | 3-ring **Daily Runway** concentric gauge, owner QR code, deposit/withdraw flows, network selector (`Arc`, `Base`, `Starknet`), and interactive **x402 Sandbox** |
| **Profile** | Customizable display name, biometric & notification preferences, Home Screen Widget shortcut, and collapsible **Advanced & Network** diagnostics |

---

## Project Structure

```text
Veto/
├── app/                     # Kotlin + Jetpack Compose + Compose Unstyled Android app
│   ├── src/main/            # UI screens, motion components, BiometricPrompt, Widget, Foreground SSE monitor
│   ├── src/test/            # JVM unit tests (ViewModel, GuardrailEngine, ABI/Keccak-256, live signing)
│   └── src/androidTest/     # Compose UI, responsive (320dp / 2.0x font), RTL, and Widget layout tests
├── cli/veto-x402/           # Node.js CLI & Codex/Claude Code skill for x402 agent payments
└── web3/                    # Foundry smart contracts (AgentGuard.sol) & Bun/Circle W3S backend
```

---

## Quick Start for Developers

### 1. Android App
```bash
# Run JVM unit tests
./gradlew testDebugUnitTest

# Build Release APK
./gradlew assembleRelease
```

### 2. `veto-x402` Agent CLI
```bash
# Install CLI globally
npm install -g ./cli/veto-x402

# Install agent skill for Codex & Claude Code
veto-x402 skills install --tool all

# Configure your Veto Agent key
veto-x402 login --url <YOUR_BACKEND_URL> --key <YOUR_VETO_AGENT_KEY>

# Inspect wallet & available x402 services
veto-x402 wallet
veto-x402 services
```

### 3. Smart Contracts & Backend (`web3/`)
Configure `web3/.env` (never commit `.env` or `.circle/`):
```bash
cd web3
bun install
bun run server
```

---

## Tech Stack

- **Android:** Kotlin, Jetpack Compose, Compose Unstyled, Material 3, AndroidX Biometric (`BiometricPrompt`), AppWidget (`RemoteViews`), ZXing QR
- **Web3 & Contracts:** Solidity (Foundry, OpenZeppelin `AgentGuard.sol`), Arc Testnet (`Chain ID 5042002`), USDC ERC-20, Circle User-Controlled & Developer-Controlled Wallets
- **Backend & CLI:** Bun, TypeScript, Node.js (`veto-x402`), Server-Sent Events (SSE)
