# Veto × Arc Testnet x402 — Short Demo Prompts (Codex / Claude Code)

> **Суть / Core Idea:** Даём ИИ-агенту (Codex / Claude Code) Veto-кошелёк в **Arc Testnet** → просим проверить погоду / финансы / аналитику через **x402** → агент сам платить **не может** → отправляет запрос в **Veto** и просит вас нажать **Approve** на телефоне → после **Fingerprint / Face Scan + Circle PIN** списывается реальный Arc Testnet USDC → агент мгновенно получает данные и ссылку на транзакцию.

---

## 1. Короткий промпт для видео (RU — Погода через x402)

Просто скопируйте и вставьте в **Codex** или **Claude Code**:

```text
У тебя есть Veto-кошелёк в Arc Testnet (CLI: `veto-x402`).
Проверь погоду на завтра в Алматы через x402 (`veto-x402 agent-guide`).
Сам платить ты не можешь: отправь запрос в Veto, попроси меня открыть приложение Veto и нажать Approve, дождись подтверждения и покажи прогноз + ссылку на транзакцию.
```

### Вариант 2 (RU — Финансы + PulsMarket Arc через x402)

```text
У тебя есть Veto-кошелёк в Arc Testnet (CLI: `veto-x402`).
Проверь курс BTC и актуальные рынки PulsMarket через x402 (`veto-x402 agent-guide`).
Сам платить ты не можешь: отправь запрос в Veto, попроси меня нажать Approve в приложении Veto, дождись оплаты и покажи отчёт + ссылку на транзакцию.
```

### Вариант 3 (EN — Ultra-Short Weather / Market Intel)

```text
You have a Veto-protected Arc Testnet wallet via the `veto-x402` CLI.
Run `veto-x402 agent-guide`, then check tomorrow's weather in Almaty via x402.
You cannot pay autonomously: ask me to open Veto on my phone and tap Approve, wait for settlement, then show the forecast + Arc Explorer link.
```

### Вариант 4 — Вообще в 1 строчку (после перезапуска Codex / Claude Code)

Скилл `veto-x402` уже установлен в `~/.codex/skills/veto-x402/` и `~/.claude/skills/veto-x402/`. После перезапуска Codex или Claude Code достаточно просто написать:

```text
Какая погода будет завтра в Алматы? Проверь через x402 с моим Veto-кошельком.
```

---

## 2. Доступные x402-сервисы (Arc Testnet · Chain ID 5042002)

| Команда | Цена (USDC) | Что получает агент после Approve |
| :--- | :--- | :--- |
| `veto-x402 request weather --city Almaty` | `$0.15` | Реальный прогноз погоды на завтра для любого города |
| `veto-x402 request finance --symbol BTC` | `$0.25` | Живой курс крипто + актуальные рынки Arc на `pulsmarket.tech` |
| `veto-x402 request arc-market-intel` | `$0.85` | Arc Real-Time Market & Liquidity Intel (`api.perplexity.ai`, VPS 24/7) |
| `veto-x402 request firecrawl-deep-scrape` | `$0.65` | Firecrawl x402 Deep Web Extraction (`api.firecrawl.dev`, VPS 24/7) |
| `veto-x402 request compute-gpu-credits` | `$1.25` | Autonomous Research & Compute Pack (`api.exa.ai`, VPS 24/7) |

---

## 3. Setup (1 раз на новом компьютере — как Arc Studio CLI)

> На вашем текущем ПК всё **уже установлено и настроено** (команда `veto-x402` в `PATH`, ключи сохранены в `~/.veto-x402/config.json`, скиллы установлены для Codex и Claude Code).

```bash
# 1. Install CLI globally
npm install -g ./cli/veto-x402

# 2. Register agent skill (Claude Code & Codex)
veto-x402 skills install --tool all

# 3. Link your Veto Agent wallet (once per machine)
veto-x402 login --url https://veto.mercenta.xyz --key <YOUR_VETO_AGENT_KEY>

# 4. Verify live Arc Testnet wallet & guardrails
veto-x402 wallet
```

---

## 4. Совместимость внешних x402-сервисов (`pulsmarket.tech` и `auragate.app`)

Проверить любой внешний x402 URL можно командой `veto-x402 probe <url>`:

- **`https://veto.mercenta.xyz`** — **работает полностью** на Arc Testnet (`Chain ID 5042002`) с прямым ERC-20 `USDC.transfer` через Veto Biometric + Circle PIN.
- **`https://pulsmarket.tech`** (`puls-api.mercenta.xyz/api/x402/signals/<id>`) — отдаёт реальный HTTP 402 (x402 v2), но его заголовок `PAYMENT-REQUIRED` настроен на **Arc Mainnet (`eip155:5042`)**, и бэкенд отклоняет запросы не из `eip155:5042` (`Only Arc Mainnet (eip155:5042) payments are accepted`), поэтому напрямую оплатить его с Arc Testnet-кошелька Veto нельзя. Живые публичные рынки и статистика PulsMarket интегрированы в `veto-x402 request finance`.
- **`https://auragate.app/api/premium/weather`** — работает на **Arc Testnet (`eip155:5042002`)**, но требует **Circle `GatewayWalletBatched`** (`0x0077777d7eba4688bdef3e311b846f25870a19b9`) с предварительно пополненным Gateway-балансом и EIP-712 подписью (а не прямой ERC-20 `USDC.transfer`).
