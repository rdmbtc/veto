package io.arc.agentguard.data

import io.arc.agentguard.core.ArcConfig
import io.arc.agentguard.core.Usdc
import io.arc.agentguard.domain.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Signs and submits owner transactions (Circle user-controlled wallet challenge: PIN / biometrics). */
fun interface OwnerSigner {
    suspend fun execute(to: String, callData: String): Result<String> // returns txHash or challenge id
}

/**
 * Single source of truth for all four tabs. Runs in DEMO mode until AGENT_GUARD_ADDRESS is set,
 * so you can record the video before the contract is deployed.
 */
class GuardRepository(
    private val backend: Backend,
    private val signer: OwnerSigner,
    private val reader: GuardReader = GuardReader(),
    private val engine: GuardrailEngine = GuardrailEngine(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sim = SimulatedX402Feed()
    private val live: X402Feed = SseX402Feed { "" /* TODO: session token */ }
    val demo = ArcConfig.DEMO_MODE

    private val _pulse = MutableStateFlow(PulseState())
    val pulse: StateFlow<PulseState> = _pulse.asStateFlow()

    private val _agents = MutableStateFlow<List<Agent>>(emptyList())
    val agents: StateFlow<List<Agent>> = _agents.asStateFlow()

    private val _rules = MutableStateFlow(GlobalRules())
    val rules: StateFlow<GlobalRules> = _rules.asStateFlow()

    private val _ownerAddress = MutableStateFlow("0x0000000000000000000000000000000000000000")
    val ownerAddress: StateFlow<String> = _ownerAddress.asStateFlow()

    fun start() {
        if (demo) seedDemo()
        scope.launch { pollChain() }
        scope.launch { (if (demo) sim else live).stream().catch { }.collect(::onFeed) }
    }

    // ---- Pulse actions -------------------------------------------------------------------

    /** One swipe. Guardian key freezes the vault; UI reflects FROZEN immediately (optimistic). */
    fun killSwitch() {
        _pulse.update { it.copy(frozen = true, island = IslandState.FROZEN) }
        _agents.update { list -> list.map { it.copy(status = AgentStatus.FROZEN) } }
        if (!demo) scope.launch { runCatching { backend.freezeAll() } }
    }

    fun unfreeze() {
        _pulse.update { it.copy(frozen = false, island = IslandState.CALM) }
        _agents.update { list -> list.map { it.copy(status = if (it.enabled) AgentStatus.LIVE else AgentStatus.PAUSED) } }
        if (!demo) scope.launch { signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.unfreeze()) }
    }

    fun approve(alert: GuardrailAlert) = resolve(alert) {
        if (!demo) signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.approve(alert.requestId))
    }

    fun veto(alert: GuardrailAlert) = resolve(alert) {
        if (!demo) signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.veto(alert.requestId))
    }

    private fun resolve(alert: GuardrailAlert, send: suspend () -> Unit) {
        _pulse.update { p ->
            val rest = p.alerts.filterNot { it.requestId == alert.requestId }
            p.copy(alerts = rest, island = if (rest.isEmpty() && !p.frozen) IslandState.CALM else p.island)
        }
        scope.launch { runCatching { send() } }
    }

    // ---- Agents --------------------------------------------------------------------------

    fun setAgentEnabled(agent: Agent, on: Boolean) {
        _agents.update { l ->
            l.map { if (it.address == agent.address) it.copy(enabled = on, status = if (on) AgentStatus.LIVE else AgentStatus.PAUSED) else it }
        }
        recountLive()
        if (!demo) scope.launch { signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.setEnabled(agent.address, on)) }
    }

    suspend fun createAgent(name: String): Result<Agent> = runCatching {
        val w = backend.createAgentWallet(name)
        val agent = Agent(
            address = w.address, name = name, walletId = w.walletId, enabled = true,
            rules = defaultAgentRules(), spentToday = Usdc.ZERO, callsToday = 0, totalSpent = Usdc.ZERO,
            status = AgentStatus.LIVE,
        )
        if (!demo) signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.register(w.address, name, agent.rules))
        _agents.update { it + agent }
        recountLive()
        agent
    }

    /** Hidden demo button on the agent profile. */
    fun simulateBurst(agent: Agent) {
        scope.launch { sim.burst(agent.name).collect(::onFeed) }
    }

    // ---- Rules ---------------------------------------------------------------------------

    fun updateRules(r: GlobalRules) {
        _rules.value = r
        // Push the policy to every agent on-chain (owner-signed). Whitelist toggle is one tx.
        if (!demo) scope.launch {
            _agents.value.forEach { a ->
                val ar = a.rules.copy(
                    dailyBudget = r.dailyBudget, perTxCap = r.perTxCap,
                    autoApproveBelow = r.autoApproveBelow, maxPaymentsPerMinute = r.velocityPerMinute,
                )
                signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.setRules(a.address, ar))
            }
            signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.setWhitelistEnforced(r.whitelistEnforced))
        }
        _agents.update { l -> l.map { it.copy(rules = it.rules.copy(
            dailyBudget = r.dailyBudget, perTxCap = r.perTxCap,
            autoApproveBelow = r.autoApproveBelow, maxPaymentsPerMinute = r.velocityPerMinute,
        )) } }
    }

    fun addDomain(host: String) {
        _rules.update { it.copy(whitelist = it.whitelist + host.lowercase()) }
        if (!demo) scope.launch { signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.setDomainAllowed(io.arc.agentguard.core.Domains.hash(host), true)) }
    }

    fun removeDomain(host: String) {
        _rules.update { it.copy(whitelist = it.whitelist - host.lowercase()) }
        if (!demo) scope.launch { signer.execute(ArcConfig.AGENT_GUARD_ADDRESS, GuardCalls.setDomainAllowed(io.arc.agentguard.core.Domains.hash(host), false)) }
    }

    // ---- Vault ---------------------------------------------------------------------------

    /** "+10 Test USDC": real Circle faucet via backend, or a local simulated top-up in demo mode. */
    suspend fun topUp(): Result<Unit> = runCatching {
        if (demo) _pulse.update { it.copy(vaultBalance = it.vaultBalance + Usdc.fromDollars("10")) }
        else backend.faucet(_ownerAddress.value)
    }

    // ---- Internals -----------------------------------------------------------------------

    private fun onFeed(item: FeedItem) {
        val a = _agents.value.firstOrNull { it.name == item.agentName }
        if (item.kind == PaymentKind.X402 && a != null) {
            val host = hostFor(item.label)
            when (val v = engine.evaluate(a, host, item.amount, _rules.value, _pulse.value.frozen)) {
                is Verdict.Deny -> return
                Verdict.Brake -> { setAgentEnabled(a, false); flashLimit(); return }
                is Verdict.NeedsApproval -> { raiseAlert(a, host, item.amount, v.biometric); return }
                Verdict.Allow -> Unit
            }
        } else if (_pulse.value.frozen) return

        _pulse.update { p ->
            p.copy(
                feed = (listOf(item) + p.feed).take(60),
                spentToday = p.spentToday + item.amount,
                vaultBalance = (p.vaultBalance - item.amount).let { if (it.micro < 0) Usdc.ZERO else it },
                spendByHour = p.spendByHour.dropLast(1) + (p.spendByHour.lastOrNull() ?: Usdc.ZERO).let { it + item.amount },
            )
        }
        a?.let { ag ->
            _agents.update { l -> l.map {
                if (it.address != ag.address) it else it.copy(
                    spentToday = it.spentToday + item.amount,
                    callsToday = it.callsToday + if (item.kind == PaymentKind.X402) 1 else 0,
                    totalSpent = it.totalSpent + item.amount,
                    apisPaid = it.apisPaid + (hostFor(item.label) to ((it.apisPaid[hostFor(item.label)] ?: Usdc.ZERO) + item.amount)),
                )
            } }
        }
    }

    private fun raiseAlert(a: Agent, host: String, amount: Usdc, biometric: Boolean) {
        val alert = GuardrailAlert(
            requestId = System.nanoTime(), agentName = a.name, agentAddress = a.address, host = host,
            amount = amount, limit = a.rules.autoApproveBelow, requiresBiometric = biometric,
            expiresAtMs = System.currentTimeMillis() + 3_600_000,
        )
        _pulse.update { it.copy(alerts = it.alerts + alert, island = IslandState.LIMIT_HIT) }
    }

    /** Demo helper used by the hidden button to show the Guardrail Alert card. */
    fun demoAlert() {
        _agents.value.firstOrNull()?.let { raiseAlert(it, "firecrawl.dev", Usdc.fromDollars("0.85"), false) }
    }

    private fun flashLimit() = _pulse.update { it.copy(island = IslandState.LIMIT_HIT) }

    private fun recountLive() = _pulse.update { p -> p.copy(liveAgents = _agents.value.count { it.enabled && !p.frozen }) }

    private fun hostFor(label: String) = when {
        label.startsWith("Perplexity") -> "api.perplexity.ai"
        label.startsWith("CoinGecko") -> "api.coingecko.com"
        label.startsWith("Firecrawl") -> "api.firecrawl.dev"
        label.startsWith("Exa") -> "api.exa.ai"
        else -> label.lowercase()
    }

    private fun defaultAgentRules() = AgentRules(
        dailyBudget = _rules.value.dailyBudget, perTxCap = _rules.value.perTxCap,
        autoApproveBelow = _rules.value.autoApproveBelow, maxPaymentsPerMinute = _rules.value.velocityPerMinute,
    )

    private suspend fun pollChain() {
        while (true) {
            if (!demo) runCatching {
                val (bal, frozen, block) = withContext(Dispatchers.IO) {
                    Triple(reader.vaultBalance(), reader.isFrozen(), reader.blockNumber())
                }
                _pulse.update { it.copy(vaultBalance = bal, frozen = frozen, blockNumber = block) }
            }
            _pulse.update { it.copy(finalityMs = 380 + (0..90).random()) } // replace with measured block time
            recountLive()
            delay(4_000)
        }
    }

    private fun seedDemo() {
        val r = defaultAgentRules()
        _agents.value = listOf(
            Agent("0xA11ce00000000000000000000000000000000001", "Scraper-01", "w-demo-1", true,
                r.copy(autoApproveBelow = Usdc.fromDollars("0.50")), Usdc.fromDollars("1.12"), 148, Usdc.fromDollars("9.40"), AgentStatus.LIVE,
                spendByHour = List(24) { Usdc((20_000..90_000).random().toLong()) },
                apisPaid = mapOf("api.firecrawl.dev" to Usdc.fromDollars("0.62"), "api.perplexity.ai" to Usdc.fromDollars("0.50"))),
            Agent("0xB0b0000000000000000000000000000000000002", "Trader-02", "w-demo-2", true,
                r, Usdc.fromDollars("0.30"), 61, Usdc.fromDollars("3.10"), AgentStatus.LIVE,
                spendByHour = List(24) { Usdc((5_000..40_000).random().toLong()) },
                apisPaid = mapOf("api.coingecko.com" to Usdc.fromDollars("0.30"))),
        )
        _pulse.value = PulseState(
            vaultBalance = Usdc.fromDollars("42.80"), spentToday = Usdc.fromDollars("1.42"),
            dailyBudget = _rules.value.dailyBudget, liveAgents = 2, finalityMs = 420,
            spendByHour = List(24) { Usdc((10_000..120_000).random().toLong()) },
        )
        // DEMO ONLY placeholder shown in the Vault QR. Live mode takes the address from Backend.ownerSession().
        _ownerAddress.value = "0x7a3F2c9d41b8E6A05c9F1d3B7e2C4A8f6D105bE9"
    }
}
