# Arc Agent Guard: Android (Kotlin + Jetpack Compose)

Reference code for the four tabs (Pulse, Agents, Rules, Vault). Copy `app/src/main/java/io/arc/agentguard/`
into your project and change the package name. Dependencies and manifest entries: `gradle-snippets.md`.

The app runs in DEMO mode while `ArcConfig.DEMO_MODE` is `true`. `AGENT_GUARD_ADDRESS` already points at a
test deployment on Arc Testnet, but its owner is the shared Arc Studio deployer wallet, so you cannot
administer it. Before turning demo mode off, redeploy `AgentGuard` with your own owner address. Demo mode seeds two agents,
a live x402 feed, a Guardrail Alert, and the hidden burst button, so you can record the video before
anything is deployed.

## Layers

| Folder | What it does |
| --- | --- |
| `core/` | Arc Testnet facts, `Usdc` money type (6 decimals, never mixed with the 18-decimal native view), domain hashing |
| `domain/` | Models and `GuardrailEngine` (offchain mirror of the contract rules for sub-cent x402 payments) |
| `data/GuardContract.kt` | ABI calldata builders and `eth_call` readers for `AgentGuard.sol` (web3j) |
| `data/Backend.kt` | Client for your backend (Circle wallets, faucet, kill switch, push registration) |
| `data/X402Feed.kt` | `SseX402Feed` (real) and `SimulatedX402Feed` (demo + burst) |
| `data/GuardRepository.kt` | One source of truth for all tabs |
| `ui/` | Compose screens, KillSwitch, SwipeToApprove, DotMatrixChart, BudgetRing |
| `push/` | FCM service with Veto / Review actions |

## Who holds which key

| Key | Where | Used for |
| --- | --- | --- |
| Circle API key + entity secret | Your backend only | Create agent wallets (developer-controlled), sign agent `pay()` calls, guardian freeze |
| Owner wallet | Phone, Circle user-controlled wallet (PIN / biometrics) | Approve, rules, whitelist, unfreeze, withdraw |
| Guardian wallet | Backend (developer-controlled), set with `setGuardian` | `freezeAll()` only. This is the one-swipe KILL SWITCH, no PIN prompt |

Never put the API key or entity secret in the APK.

## Backend

The backend lives in `server/` of this project (`bun run server`). Run it on a host your phone can reach
and set `ArcConfig.BACKEND_BASE_URL`. First launch: `Backend.login(deviceId)`, then
`CircleOwnerSigner.createOwnerWallet()` (PIN setup). The address it returns is your owner wallet.

## Backend endpoints the app expects

`POST /auth/login {deviceId} -> {token, userId}` comes first; every other call sends `Authorization: Bearer <token>`.


```
POST /agents              {name}                -> {walletId, address, name}      createWallets on ARC-TESTNET
POST /owner/session                             -> {userToken, encryptionKey, appId, walletAddress}
POST /owner/execute       {to, callData}        -> {challengeId}                  createUserTransactionContractExecutionChallenge
POST /guardian/freeze                           -> {txHash, state}                guardian wallet calls AgentGuard.freezeAll()
POST /faucet              {address}             -> {state}                        testnet USDC drip
POST /push/register       {token}               -> {state}
GET  /feed/recent                               -> [FeedEventDto]
GET  /feed/stream         (Server-Sent Events)  -> FeedEventDto per event
```

The feed endpoint relays x402 payments your agents make (Circle Gateway Nanopayments / x402 facilitator)
plus `PaymentExecuted` and `ApprovalRequested` logs from `AgentGuard`.

## How payments are split

- Micropayments (sub-cent x402 through Gateway Nanopayments) are batched offchain. `GuardrailEngine`
  meters them against the same rules (auto-approve, cap, whitelist, velocity, daily budget).
- Anything above the auto-approve threshold settles through `AgentGuard.pay()`: it either executes
  or creates a pending request, the backend sends a push, and the owner approves or vetoes onchain.

## Deploy checklist

1. Deploy `contracts/AgentGuard.sol` on Arc Testnet with `(owner, 0x3600000000000000000000000000000000000000)`.
2. Put the address in `ArcConfig.AGENT_GUARD_ADDRESS`.
3. From the owner wallet: `setGuardian(<guardian wallet>)`, `deposit(...)` (approve USDC first), `registerAgent(...)`,
   `setDomainAllowed(...)` and `setDomainRecipient(...)` for each x402 host.
4. Verify the web3j struct decoding (`AgentStruct`, `RequestStruct`) against your web3j version.
