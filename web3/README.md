# Arc Agent Guard

Guardrails for AI agents that pay with USDC on Arc: a vault contract with daily budgets, per-transaction caps, a domain whitelist, a velocity brake, owner approvals and a kill switch, plus reference Kotlin and Jetpack Compose code for an Android companion app.

Built with [Arc Studio](https://studio.arc.io)

## Tech stack

- Solidity (OpenZeppelin, Foundry) for `contracts/AgentGuard.sol`
- Kotlin, Jetpack Compose and web3j for the Android reference code in `android-kotlin/`
- Bun backend (`server/`) using Circle Wallets for the Android app
- Vite, React and TypeScript web scaffold (preview shell)

## Development

Prerequisites: Bun, Foundry.

```
bun install
bun run dev
bun run server
forge build
```

`bun run server` starts the backend on port 3001 (`/health` shows its status).

Android code: see `android-kotlin/README.md` and `android-kotlin/gradle-snippets.md`.

### Environment variables

- `CIRCLE_API_KEY`: Circle API key (server only).
- `CIRCLE_ENTITY_SECRET`: registered entity secret for agent wallets and the kill switch (server only).
- `CIRCLE_APP_ID`: Circle App ID for user-controlled wallets (public).
- `VITE_AGENT_GUARD_ADDRESS`: deployed AgentGuard contract address.
- `PORT`: backend port, default 3001 (optional).
- `FIREBASE_SERVICE_ACCOUNT_JSON`: enables push notifications (optional, server only).
- `RPC_PROXY_BASE_URL`, `RPC_PROXY_TOKEN`, `RPC_PROXY_CHAINS`, `RPC_URL_Arc_Testnet`: RPC overrides (optional outside Arc Studio).
