package com.example.veto

import androidx.compose.ui.geometry.Offset
import com.example.veto.model.AgentRules
import com.example.veto.model.AgentStatus
import com.example.veto.model.FeedEventPair
import com.example.veto.model.FeedItem
import com.example.veto.model.GlobalRules
import com.example.veto.model.GuardrailEngine
import com.example.veto.model.GuardrailTier
import com.example.veto.model.GuardrailVerdict
import com.example.veto.model.IslandState
import com.example.veto.model.PaymentKind
import com.example.veto.model.SandboxVerdictKind
import com.example.veto.state.InMemoryVetoPreferences
import com.example.veto.state.VetoUiState
import com.example.veto.state.VetoViewModel
import com.example.veto.ui.components.guardrailStopToTier
import com.example.veto.ui.components.progressToGuardrailStop
import com.example.veto.ui.components.radialTouchToProgress
import com.example.veto.web3.AgentGuardAbi
import com.example.veto.web3.ArcRpcClient
import com.example.veto.web3.Domains
import com.example.veto.web3.Keccak256
import com.example.veto.web3.Usdc
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.net.InetSocketAddress
import java.util.Locale

class VetoViewModelTest {

    @Test
    fun keccak256_matchesCanonicalEthereumTestVectors() {
        assertEquals(
            "0xc5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470",
            Keccak256.hashHex(""),
        )
        assertEquals("0xa9059cbb", Keccak256.selector("transfer(address,uint256)"))
        assertEquals("0x70a08231", Keccak256.selector("balanceOf(address)"))
        assertEquals("0x18160ddd", Keccak256.selector("totalSupply()"))
    }

    @Test
    fun agentGuardAbi_encodesCalldataAndDecodesResponses() {
        val approve = AgentGuardAbi.approveRequest(42L)
        assertTrue(approve.startsWith("0x"))
        assertEquals(2 + 8 + 64, approve.length)
        assertTrue(approve.endsWith("2a"))

        val balCall = AgentGuardAbi.erc20BalanceOfCall("0x7a3F2c9d41b8E6A05c9F1d3B7e2C4A8f6D105bE9")
        assertTrue(balCall.startsWith("0x70a08231"))
        assertEquals(2 + 8 + 64, balCall.length)

        val domainCall = AgentGuardAbi.setDomainAllowed(Domains.hashBytes("api.perplexity.ai"), true)
        assertEquals(2 + 8 + 64 + 64, domainCall.length)
        assertTrue(domainCall.endsWith("1"))

        assertEquals(BigInteger.valueOf(42_800_000L), AgentGuardAbi.decodeUint256("0x00000000000000000000000000000000000000000000000000000000028d1380"))
        assertTrue(AgentGuardAbi.decodeBool("0x0000000000000000000000000000000000000000000000000000000000000001"))
        assertFalse(AgentGuardAbi.decodeBool("0x0000000000000000000000000000000000000000000000000000000000000000"))
    }

    @Test
    fun usdcFormatting_isLocaleInvariantAndHandlesSubCentAndLargeAmounts() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            assertEquals("$42.80", Usdc.fromDollars("42.80").format())
            assertEquals("$1,240.00", Usdc.fromDollars("1240").format())
            assertEquals("$0.0040", Usdc(4_000L).format())
            assertEquals("$0.0001", Usdc(100L).format())
            assertEquals("$0.00", Usdc.ZERO.format())
            assertEquals("$0.00", Usdc(-500L).format())
            assertEquals("$43", Usdc.fromDollars("42.80").format(showCents = false))
            assertEquals("$5", Usdc.fromDollars("5.00").format(showCents = false))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun guardrailEngine_enforcesFrozenWhitelistVelocityBudgetAndApprovalTiers() {
        val engine = GuardrailEngine()
        val rules = GlobalRules(
            autoApproveBelow = Usdc.fromDollars("0.05"),
            perTxCap = Usdc.fromDollars("1.00"),
            dailyBudget = Usdc.fromDollars("5.00"),
            velocityPerMinute = 3,
            whitelistEnforced = true,
            whitelist = setOf("api.perplexity.ai", "api.firecrawl.dev"),
        )
        val agent = VetoUiState.defaultAgents().first().copy(
            rules = rules.toAgentRules(),
            spentToday = Usdc.fromDollars("1.00"),
            enabled = true,
        )

        // 1. Frozen vault denies
        assertTrue(engine.evaluate(agent, "api.perplexity.ai", Usdc(4_000L), rules, frozen = true, nowMs = 1_000L) is GuardrailVerdict.Deny)

        // 2. Paused agent denies
        assertTrue(engine.evaluate(agent.copy(enabled = false), "api.perplexity.ai", Usdc(4_000L), rules, frozen = false, nowMs = 1_000L) is GuardrailVerdict.Deny)

        // 3. Unwhitelisted host denies when whitelist enforced
        assertTrue(engine.evaluate(agent, "evil.example.com", Usdc(4_000L), rules, frozen = false, nowMs = 1_000L) is GuardrailVerdict.Deny)

        // 4. Below auto-approve allows (consumes velocity slots 1, 2, 3)
        assertEquals(GuardrailVerdict.Allow, engine.evaluate(agent, "api.perplexity.ai", Usdc(4_000L), rules, frozen = false, nowMs = 10_000L))
        assertEquals(GuardrailVerdict.Allow, engine.evaluate(agent, "api.perplexity.ai", Usdc(4_000L), rules, frozen = false, nowMs = 20_000L))
        assertEquals(GuardrailVerdict.Allow, engine.evaluate(agent, "api.perplexity.ai", Usdc(4_000L), rules, frozen = false, nowMs = 30_000L))

        // 5. 4th call within rolling 60s window trips Velocity Brake
        assertEquals(GuardrailVerdict.Brake, engine.evaluate(agent, "api.perplexity.ai", Usdc(4_000L), rules, frozen = false, nowMs = 40_000L))

        // 6. After 60s elapses past first call, window frees up -> approval tiers evaluated
        val needsNormal = engine.evaluate(agent, "api.firecrawl.dev", Usdc.fromDollars("0.85"), rules, frozen = false, nowMs = 75_000L)
        assertTrue(needsNormal is GuardrailVerdict.NeedsApproval && !needsNormal.biometric)

        val needsBio = engine.evaluate(agent, "api.firecrawl.dev", Usdc.fromDollars("1.50"), rules, frozen = false, nowMs = 95_000L)
        assertTrue(needsBio is GuardrailVerdict.NeedsApproval && needsBio.biometric)

        // 7. Exceeding daily budget ($1.00 spent + $4.50 > $5.00) denies
        val overBudget = engine.evaluate(agent, "api.firecrawl.dev", Usdc.fromDollars("4.50"), rules, frozen = false, nowMs = 160_000L)
        assertTrue(overBudget is GuardrailVerdict.Deny)
    }

    @Test
    fun initialState_seedsDemoAgentsAlertsAndMetrics() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val state = vm.uiState.value

        assertEquals(Usdc.fromDollars("42.80"), state.pulse.vaultBalance)
        assertEquals(Usdc.fromDollars("1.42"), state.pulse.spentToday)
        assertEquals(2, state.agents.size)
        assertEquals(2, state.pulse.liveAgents)
        assertEquals(1, state.pulse.alerts.size)
        assertEquals(GuardrailTier.BALANCED, state.selectedGuardrailTier)
        assertFalse(state.pulse.frozen)
    }

    @Test
    fun killSwitchAndUnfreeze_haltAndRestoreFleet() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val alertId = vm.uiState.value.pulse.alerts.first().requestId

        vm.tripKillSwitch()
        assertTrue(vm.uiState.value.pulse.frozen)
        assertEquals(IslandState.FROZEN, vm.uiState.value.pulse.island)
        assertEquals(0, vm.uiState.value.pulse.liveAgents)
        assertTrue(vm.uiState.value.agents.all { it.status == AgentStatus.FROZEN })

        // Approving while frozen must be rejected
        assertFalse(vm.approveAlert(alertId))

        // Withdrawals MUST remain allowed while frozen (AgentGuard.sol invariant)
        assertTrue(vm.withdrawFromVault(Usdc.fromDollars("5.00")))
        assertEquals(Usdc.fromDollars("37.80"), vm.uiState.value.pulse.vaultBalance)

        vm.unfreezeVault()
        assertFalse(vm.uiState.value.pulse.frozen)
        assertEquals(2, vm.uiState.value.pulse.liveAgents)
        assertTrue(vm.uiState.value.agents.all { it.status == AgentStatus.LIVE })
    }

    @Test
    fun approveAndVetoAlerts_updateBalanceSpendAndIslandState() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val alertId = vm.uiState.value.pulse.alerts.first().requestId

        assertTrue(vm.approveAlert(alertId))
        assertTrue(vm.uiState.value.pulse.alerts.isEmpty())
        assertEquals(IslandState.CALM, vm.uiState.value.pulse.island)
        assertEquals(Usdc.fromDollars("41.95"), vm.uiState.value.pulse.vaultBalance)
        assertEquals(Usdc.fromDollars("2.27"), vm.uiState.value.pulse.spentToday)

        // Trigger new demo alert and veto it
        vm.triggerDemoAlert()
        assertEquals(1, vm.uiState.value.pulse.alerts.size)
        val newAlertId = vm.uiState.value.pulse.alerts.first().requestId
        assertTrue(vm.vetoAlert(newAlertId))
        assertTrue(vm.uiState.value.pulse.alerts.isEmpty())
        assertEquals(Usdc.fromDollars("41.95"), vm.uiState.value.pulse.vaultBalance)
    }

    @Test
    fun agentLifecycle_createToggleRemoveAndRulesClamping() {
        val vm = VetoViewModel(enableAutoFeed = false)

        assertFalse(vm.createAgent("   "))
        assertTrue(vm.createAgent("Research-03", "Deep Search", GuardrailTier.STRICT))
        assertEquals(3, vm.uiState.value.agents.size)
        assertEquals(3, vm.uiState.value.pulse.liveAgents)

        val created = vm.uiState.value.agents.last()
        vm.setAgentEnabled(created.address, false)
        assertEquals(2, vm.uiState.value.pulse.liveAgents)
        assertEquals(AgentStatus.PAUSED, vm.uiState.value.agents.last().status)

        assertTrue(vm.removeAgent(created.address))
        assertEquals(2, vm.uiState.value.agents.size)

        // Rule clamping enforces autoApprove <= perTxCap <= dailyBudget and velocity in 1..100
        assertTrue(
            vm.updateGlobalRules(
                GlobalRules(
                    autoApproveBelow = Usdc.fromDollars("50.00"),
                    perTxCap = Usdc.fromDollars("20.00"),
                    dailyBudget = Usdc.fromDollars("10.00"),
                    velocityPerMinute = 999,
                )
            )
        )
        val r = vm.uiState.value.rules
        assertTrue(r.toAgentRules().isValid())
        assertEquals(100, r.velocityPerMinute)
        assertEquals(Usdc.fromDollars("10.00"), r.dailyBudget)
        assertEquals(Usdc.fromDollars("10.00"), r.perTxCap)
        assertEquals(Usdc.fromDollars("10.00"), r.autoApproveBelow)
    }

    @Test
    fun whitelistFaucetSandboxAndReset_workEndToEnd() {
        val vm = VetoViewModel(enableAutoFeed = false)

        assertFalse(vm.addDomain("invalidhost"))
        assertTrue(vm.addDomain("https://API.EXA.AI/search"))
        assertTrue("api.exa.ai" in vm.uiState.value.rules.whitelist)
        assertTrue(vm.removeDomain("api.exa.ai"))
        assertFalse("api.exa.ai" in vm.uiState.value.rules.whitelist)

        vm.topUpTestUsdc()
        assertEquals(Usdc.fromDollars("52.80"), vm.uiState.value.pulse.vaultBalance)

        // Sandbox: unwhitelisted domain is denied
        val firstAddr = vm.uiState.value.agents.first().address
        val deny = vm.simulateX402Payment(firstAddr, "untrusted.xyz", Usdc(4_000L))
        assertEquals(SandboxVerdictKind.DENY, deny.kind)

        // Sandbox: sub-cent on whitelisted host is auto-approved
        val allow = vm.simulateX402Payment(firstAddr, "api.perplexity.ai", Usdc(4_000L))
        assertEquals(SandboxVerdictKind.ALLOW, allow.kind)
        assertNotNull(vm.uiState.value.lastSandboxResult)

        // Reset restores defaults
        vm.resetDemoWorkspace()
        assertEquals(Usdc.fromDollars("42.80"), vm.uiState.value.pulse.vaultBalance)
        assertEquals(1, vm.uiState.value.pulse.alerts.size)
    }

    @Test
    fun guardrailEngine_deniedOverBudgetDoesNotConsumeVelocitySlots() {
        val engine = GuardrailEngine()
        val rules = GlobalRules(
            autoApproveBelow = Usdc.fromDollars("0.05"),
            perTxCap = Usdc.fromDollars("1.00"),
            dailyBudget = Usdc.fromDollars("5.00"),
            velocityPerMinute = 2,
            whitelistEnforced = true,
            whitelist = setOf("api.perplexity.ai"),
        )
        val agent = VetoUiState.defaultAgents().first().copy(
            rules = rules.toAgentRules(),
            spentToday = Usdc.fromDollars("4.95"),
            enabled = true,
        )

        // Two over-budget calls must Deny WITHOUT consuming velocity window slots
        assertTrue(engine.evaluate(agent, "api.perplexity.ai", Usdc.fromDollars("0.50"), rules, false, 10_000L) is GuardrailVerdict.Deny)
        assertTrue(engine.evaluate(agent, "api.perplexity.ai", Usdc.fromDollars("0.50"), rules, false, 11_000L) is GuardrailVerdict.Deny)

        // A valid $0.05 call right after must Allow (NOT trip Velocity Brake!)
        assertEquals(
            GuardrailVerdict.Allow,
            engine.evaluate(agent, "api.perplexity.ai", Usdc.fromDollars("0.05"), rules, false, 12_000L),
        )
    }

    @Test
    fun approveAlert_enforcesDisabledExpiredBudgetWhitelistAndUpdatesAgentHourlySpend() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val alert = vm.uiState.value.pulse.alerts.first()
        val agentAddr = alert.agentAddress

        // 1. Paused agent must not allow alert approval
        vm.setAgentEnabled(agentAddr, false)
        assertFalse("Approving alert for paused agent must fail", vm.approveAlert(alert.requestId))
        vm.setAgentEnabled(agentAddr, true)

        // 2. Removed whitelist domain must block approval while whitelistEnforced = true
        assertTrue(vm.removeDomain(alert.host))
        assertFalse("Approving alert for unwhitelisted host must fail", vm.approveAlert(alert.requestId))
        assertTrue(vm.addDomain(alert.host))

        // 3. Budget exceeded must block approval
        assertTrue(
            vm.updateGlobalRules(
                vm.uiState.value.rules.copy(
                    dailyBudget = Usdc.fromDollars("1.50"),
                    perTxCap = Usdc.fromDollars("1.00"),
                    autoApproveBelow = Usdc.fromDollars("0.05"),
                )
            )
        )
        assertFalse("Approving alert exceeding daily budget must fail", vm.approveAlert(alert.requestId))

        // Restore budget and approve -> must succeed and bump agent's spendByHour.last()
        assertTrue(vm.updateGlobalRules(GlobalRules()))
        val beforeLastHour = vm.uiState.value.agents.first { it.address.equals(agentAddr, true) }.spendByHour.last()
        assertTrue(vm.approveAlert(alert.requestId))
        val afterLastHour = vm.uiState.value.agents.first { it.address.equals(agentAddr, true) }.spendByHour.last()
        assertEquals(beforeLastHour + alert.amount, afterLastHour)
    }

    @Test
    fun addDomain_rejectsMalformedHostnames() {
        val vm = VetoViewModel(enableAutoFeed = false)
        assertFalse(vm.addDomain(".."))
        assertFalse(vm.addDomain(".com"))
        assertFalse(vm.addDomain("api."))
        assertFalse(vm.addDomain("bad host.com"))
        assertFalse(vm.addDomain("-bad.example.com"))
    }

    @Test
    fun agentGuardAbi_matchesCanonicalViemSelectorsAndRegisterAgentEncoding() {
        assertEquals("0x0bf6cc08", AgentGuardAbi.vaultBalanceCall())
        assertEquals("0x054f7d9c", AgentGuardAbi.frozenCall())
        assertEquals("0x89f91ece", AgentGuardAbi.whitelistEnforcedCall())
        assertEquals("0x8da5cb5b", AgentGuardAbi.ownerCall())
        assertEquals("0x3e413bee", AgentGuardAbi.usdcCall())
        assertEquals("0x99464c89", AgentGuardAbi.freezeAll())
        assertEquals("0x66c5c4a0", AgentGuardAbi.unfreezeAll())
        assertTrue(AgentGuardAbi.approveRequest(1L).startsWith("0xd7d1bbdb"))
        assertTrue(AgentGuardAbi.vetoRequest(1L).startsWith("0x4cbb63aa"))
        assertTrue(AgentGuardAbi.deposit(Usdc.fromDollars("1")).startsWith("0xb6b55f25"))
        assertTrue(AgentGuardAbi.withdraw("0xa11ce00000000000000000000000000000000001", Usdc.fromDollars("1")).startsWith("0xf3fef3a3"))
        assertTrue(AgentGuardAbi.removeAgent("0xa11ce00000000000000000000000000000000001").startsWith("0x97a6278e"))
        assertTrue(AgentGuardAbi.setGuardian("0xa11ce00000000000000000000000000000000001").startsWith("0x8a0dac4a"))
        assertEquals(
            "0xf23833f31d8b7093ebbdd4f94649b5645c15b859557c20cdd8a502c873ebfe9d",
            Domains.hashHex("api.perplexity.ai"),
        )

        val expectedRegisterCalldata =
            "0xca2b64f9000000000000000000000000a11ce00000000000000000000000000000000001" +
                "00000000000000000000000000000000000000000000000000000000000000c0" +
                "00000000000000000000000000000000000000000000000000000000004c4b40" +
                "00000000000000000000000000000000000000000000000000000000000f4240" +
                "000000000000000000000000000000000000000000000000000000000000c350" +
                "0000000000000000000000000000000000000000000000000000000000000014" +
                "000000000000000000000000000000000000000000000000000000000000000a" +
                "536372617065722d303100000000000000000000000000000000000000000000"
        val encoded = AgentGuardAbi.registerAgent(
            agent = "0xa11ce00000000000000000000000000000000001",
            name = "Scraper-01",
            rules = AgentRules(
                dailyBudget = Usdc.fromDollars("5.00"),
                perTxCap = Usdc.fromDollars("1.00"),
                autoApproveBelow = Usdc.fromDollars("0.05"),
                maxPaymentsPerMinute = 20,
            ),
        )
        assertEquals(expectedRegisterCalldata, encoded)
        assertEquals(
            "0x3600000000000000000000000000000000000000",
            AgentGuardAbi.decodeAddress("0x0000000000000000000000003600000000000000000000000000000000000000"),
        )
    }

    @Test
    fun ingestFeedPair_neverLeaksOrphanedSettlementForPausedOrDeniedCalls() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val agent = vm.uiState.value.agents.first()
        val startBalance = vm.uiState.value.pulse.vaultBalance
        val startSpent = vm.uiState.value.pulse.spentToday
        val startFeedSize = vm.uiState.value.pulse.feed.size

        // Unwhitelisted pair must deduct neither x402 nor Arc settlement
        val deniedPair = FeedEventPair(
            x402 = FeedItem("x1", agent.name, "evil.xyz", "Evil API", PaymentKind.X402, Usdc(4_000L), 1_000L),
            settlement = FeedItem("s1", agent.name, "arc.testnet", "Arc Settlement", PaymentKind.SETTLEMENT, Usdc(100L), 1_000L),
        )
        vm.ingestFeedPair(deniedPair)
        assertEquals(startBalance, vm.uiState.value.pulse.vaultBalance)
        assertEquals(startSpent, vm.uiState.value.pulse.spentToday)
        assertEquals(startFeedSize, vm.uiState.value.pulse.feed.size)

        // Paused agent pair must deduct neither x402 nor Arc settlement
        vm.setAgentEnabled(agent.address, false)
        val pausedPair = FeedEventPair(
            x402 = FeedItem("x2", agent.name, "api.perplexity.ai", "Perplexity API", PaymentKind.X402, Usdc(4_000L), 2_000L),
            settlement = FeedItem("s2", agent.name, "arc.testnet", "Arc Settlement", PaymentKind.SETTLEMENT, Usdc(100L), 2_000L),
        )
        vm.ingestFeedPair(pausedPair)
        assertEquals(startBalance, vm.uiState.value.pulse.vaultBalance)
        assertEquals(startSpent, vm.uiState.value.pulse.spentToday)
    }

    @Test
    fun frozenVault_blocksAgentToggleMutationAndExpiredAlertIsRejected() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val firstAgent = vm.uiState.value.agents.first()
        assertTrue(firstAgent.enabled)

        // Attempting to toggle agent while frozen must keep enabled=true untouched
        vm.tripKillSwitch()
        vm.setAgentEnabled(firstAgent.address, false)
        assertTrue(
            "Frozen vault must not silently mutate agent.enabled",
            vm.uiState.value.agents.first().enabled,
        )
        vm.unfreezeVault()
        assertEquals(AgentStatus.LIVE, vm.uiState.value.agents.first().status)

        // Expired alert must fail approval and be evicted from pending alerts
        val alert = vm.uiState.value.pulse.alerts.first()
        assertFalse(vm.approveAlert(alert.requestId, nowMs = alert.expiresAtMs + 1_000L))
        assertTrue(vm.uiState.value.pulse.alerts.isEmpty())
    }

    @Test
    fun pulseFilters_scopeCallsHourlySeriesAndAlertsPerAgent() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val trader = vm.uiState.value.agents.first { it.name == "Trader-02" }

        vm.selectPulseFilter("Trader-02")
        val state = vm.uiState.value
        assertEquals(trader.callsToday, state.selectedFilterCallsToday)
        assertEquals(trader.spentToday, state.selectedFilterSpent)
        assertEquals(trader.spendByHour, state.selectedFilterSpendByHour)
        assertTrue("Trader-02 has no seeded alerts", state.filteredAlerts.isEmpty())
    }

    @Test
    fun pulseQuickActions_scopeAlertAndBurstToActiveAgentFilter() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val scraper = vm.uiState.value.agents.first { it.name == "Scraper-01" }
        val trader = vm.uiState.value.agents.first { it.name == "Trader-02" }

        // Selecting Trader-02 scopes both demo alert and burst target to Trader-02
        vm.selectPulseFilter(trader.name)
        assertEquals(trader.address, vm.uiState.value.selectedFilterAgent?.address)
        assertEquals(trader.address, vm.resolvePulseBurstTarget()?.address)

        vm.triggerPulseDemoAlert()
        val raised = vm.uiState.value.pulse.alerts.first()
        assertEquals(trader.name, raised.agentName)
        assertEquals(trader.address, raised.agentAddress)
        assertEquals(1, vm.uiState.value.filteredAlerts.size)

        // Even when the selected filtered agent is paused, burst stays scoped to it and surfaces a paused notice
        vm.setAgentEnabled(trader.address, false)
        assertEquals(trader.address, vm.resolvePulseBurstTarget()?.address)
        vm.simulatePulseBurst()
        assertTrue(
            "Expected paused notice for Trader-02, got: ${vm.uiState.value.statusNotice}",
            vm.uiState.value.statusNotice?.contains("Trader-02 is paused") == true,
        )

        // Under ALL filter, burst picks first enabled agent; alert falls back to default first agent
        vm.setAgentEnabled(trader.address, true)
        vm.setAgentEnabled(scraper.address, false)
        vm.selectPulseFilter(VetoUiState.PULSE_FILTER_ALL)
        assertEquals(null, vm.uiState.value.selectedFilterAgent)
        assertEquals(trader.address, vm.resolvePulseBurstTarget()?.address)

        vm.selectPulseFilter(VetoUiState.PULSE_FILTER_ALERTS)
        assertEquals(null, vm.uiState.value.selectedFilterAgent)
        vm.triggerPulseDemoAlert()
        assertEquals(scraper.name, vm.uiState.value.pulse.alerts.first().agentName)
    }

    @Test
    fun duplicateAgentNamesAndSentinelNames_routeFiltersAlertsBurstsAndFeedByAddress() {
        val vm = VetoViewModel(enableAutoFeed = false)
        assertTrue(vm.createAgent("Alpha", "Worker A"))
        assertTrue(vm.createAgent("Alpha", "Worker B"))
        assertTrue(vm.createAgent("ALL", "Sentinel Name"))

        val alphas = vm.uiState.value.agents.filter { it.name == "Alpha" }
        assertEquals(2, alphas.size)
        val alpha1 = alphas[0]
        val alpha2 = alphas[1]
        val namedAll = vm.uiState.value.agents.first { it.name == "ALL" }

        // Pause Alpha #1 while Alpha #2 stays live
        vm.setAgentEnabled(alpha1.address, false)

        // Select Alpha #2 by address: metrics, alerts, feed, and burst target must isolate to Alpha #2
        vm.selectPulseFilter(alpha2.address)
        assertEquals(alpha2.address, vm.uiState.value.selectedFilterAgent?.address)
        assertEquals(alpha2.address, vm.resolvePulseBurstTarget()?.address)

        vm.triggerPulseDemoAlert()
        assertEquals(1, vm.uiState.value.filteredAlerts.size)
        assertEquals(alpha2.address, vm.uiState.value.filteredAlerts.first().agentAddress)

        // Feed pair addressed to Alpha #2 must execute and credit Alpha #2 (not blocked by paused Alpha #1)
        val pair = FeedEventPair(
            x402 = FeedItem("dup-x", "Alpha", "api.perplexity.ai", "Perplexity API", PaymentKind.X402, Usdc(4_000L), 1_000L, agentAddress = alpha2.address),
            settlement = FeedItem("dup-s", "Alpha", "arc.testnet", "Arc Settlement", PaymentKind.SETTLEMENT, Usdc(100L), 1_000L, agentAddress = alpha2.address),
        )
        vm.ingestFeedPair(pair)
        assertEquals(0, vm.uiState.value.agents.first { it.address == alpha1.address }.callsToday)
        assertEquals(1, vm.uiState.value.agents.first { it.address == alpha2.address }.callsToday)
        assertEquals(2, vm.uiState.value.filteredFeed.size)

        // Selecting an agent literally named "ALL" by EVM address must NOT collide with PULSE_FILTER_ALL
        vm.selectPulseFilter(namedAll.address)
        assertEquals(namedAll.address, vm.uiState.value.selectedFilterAgent?.address)
        assertTrue(vm.uiState.value.filteredAlerts.isEmpty())

        // Removing Alpha #1 must preserve Alpha #2 selection if Alpha #2 is selected
        vm.selectPulseFilter(alpha2.address)
        assertTrue(vm.removeAgent(alpha1.address))
        assertEquals(alpha2.address, vm.uiState.value.selectedFilterAgent?.address)
    }

    @Test
    fun triggerDemoAlert_setsAccuratePerTxCapReasonAndHandlesEmptyFleet() {
        val vm = VetoViewModel(enableAutoFeed = false)
        vm.selectGuardrailTier(GuardrailTier.STRICT) // perTxCap = $0.50

        vm.triggerDemoAlert()
        val bioAlert = vm.uiState.value.pulse.alerts.first()
        assertTrue("Expected biometric flag under STRICT $0.50 per-tx cap", bioAlert.requiresBiometric)
        assertEquals(GuardrailTier.STRICT.perTxCap, bioAlert.limit)
        assertTrue("Expected per-tx cap reason, got: ${bioAlert.reason}", bioAlert.reason.contains("per-tx cap"))

        // Removing all agents must surface a clean notice on alert/burst rather than silently failing
        vm.uiState.value.agents.map { it.address }.forEach { vm.removeAgent(it) }
        vm.triggerPulseDemoAlert()
        assertEquals("Deploy an agent first", vm.uiState.value.statusNotice)
        vm.dismissNotice()
        vm.simulatePulseBurst()
        assertEquals("Deploy an agent first", vm.uiState.value.statusNotice)
    }

    @Test
    fun arcRpcClient_handlesHttpErrorWithNullErrorStreamWithoutCrashing() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
        }
        server.start()
        try {
            val client = ArcRpcClient(rpcUrl = "http://127.0.0.1:${server.address.port}/")
            val result = client.fetchSnapshot(VetoUiState.DEFAULT_OWNER_ADDRESS)
            assertTrue(result.isFailure)
            assertTrue(
                "Expected HTTP 503 error, got: ${result.exceptionOrNull()}",
                result.exceptionOrNull()?.message?.contains("503") == true,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun arcRpcClient_parsesFullJsonRpcSnapshotAndRpcErrorResponses() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val expectedOwner = "0x5e41130e512f5937806803fdb5076d2efe85d374"
        server.createContext("/") { exchange ->
            val req = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val resultHex = when {
                req.contains("\"eth_blockNumber\"") -> "0x4a2aac4"
                req.contains(AgentGuardAbi.vaultBalanceCall()) -> "0x" + "028d1380".padStart(64, '0')
                req.contains(AgentGuardAbi.frozenCall()) -> "0x" + "0".padStart(64, '0')
                req.contains(AgentGuardAbi.whitelistEnforcedCall()) -> "0x" + "1".padStart(64, '0')
                req.contains(AgentGuardAbi.ownerCall()) -> "0x" + expectedOwner.removePrefix("0x").padStart(64, '0')
                req.contains(AgentGuardAbi.guardianCall()) -> "0x" + "0".padStart(64, '0')
                req.contains("0x70a08231") -> "0x" + "00989680".padStart(64, '0')
                else -> "0x0"
            }
            val resp = """{"jsonrpc":"2.0","id":1,"result":"$resultHex"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.start()
        try {
            val client = ArcRpcClient(rpcUrl = "http://127.0.0.1:${server.address.port}/")
            val snap = client.fetchSnapshot(VetoUiState.DEFAULT_OWNER_ADDRESS).getOrThrow()
            assertEquals(0x4a2aac4L, snap.blockNumber)
            assertEquals(Usdc.fromDollars("42.80"), snap.vaultBalance)
            assertFalse(snap.frozen)
            assertTrue(snap.whitelistEnforced)
            assertEquals(Usdc.fromDollars("10.00"), snap.ownerUsdcBalance)
            assertEquals(expectedOwner, snap.onChainOwner)
            assertEquals(null, snap.onChainGuardian)
            assertEquals("0x452a9320", AgentGuardAbi.guardianCall())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun displayName_updatesTrimsRejectsBlankPersistsAndSurvivesReset() {
        val prefs = InMemoryVetoPreferences(displayName = "Veto Owner")
        val vm = VetoViewModel(enableAutoFeed = false, preferences = prefs)
        assertEquals("Veto Owner", vm.uiState.value.displayName)

        // Blank or whitespace-only names must fail cleanly without mutating state
        assertTrue(vm.updateDisplayName("    ").isFailure)
        assertEquals("Veto Owner", vm.uiState.value.displayName)

        // Valid name normalizes extra spaces, persists to preferences, and survives reset
        val res = vm.updateDisplayName("  Alex   Rivera  ")
        assertTrue(res.isSuccess)
        assertEquals("Alex Rivera", res.getOrNull())
        assertEquals("Alex Rivera", vm.uiState.value.displayName)
        assertEquals("Alex Rivera", prefs.displayName)

        // Names longer than 28 chars are capped cleanly
        val longName = vm.updateDisplayName("A".repeat(45)).getOrThrow()
        assertEquals(28, longName.length)

        vm.updateDisplayName("Maya")
        vm.resetDemoWorkspace()
        assertEquals("Maya", vm.uiState.value.displayName)
    }

    @Test
    fun spendHistory_generates28DaysAndSyncsTodaySpendOnApproveAndSandbox() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val initialHistory = vm.uiState.value.spendHistory
        assertEquals(28, initialHistory.size)
        assertTrue("Last cell must be today", initialHistory.last().isToday)
        assertEquals(vm.uiState.value.pulse.spentToday, initialHistory.last().spent)
        assertEquals(vm.uiState.value.totalCallsToday, initialHistory.last().calls)

        val alertId = vm.uiState.value.pulse.alerts.first().requestId
        assertTrue(vm.approveAlert(alertId))
        val updatedToday = vm.uiState.value.spendHistory.last()
        assertEquals(Usdc.fromDollars("2.27"), updatedToday.spent)
        assertEquals(vm.uiState.value.totalCallsToday, updatedToday.calls)
    }

    @Test
    fun dailyRunwayMetrics_computesThreeConcentricRingsAndAverageScore() {
        val vm = VetoViewModel(enableAutoFeed = false)
        val m = vm.uiState.value.dailyRunwayMetrics
        assertTrue("Budget left should be ~72%", m.budgetRemainingPercent in 70..73)
        assertEquals(100, m.vaultLiquidityPercent)
        assertTrue("Safety score should be high with whitelist+biometric enabled", m.safetyScorePercent in 85..100)
        val expectedAvg = (((m.budgetRemainingFraction + m.vaultLiquidityFraction + m.safetyScoreFraction) / 3f) * 100f).toInt()
        assertTrue(kotlin.math.abs(m.averageScorePercent - expectedAvg) <= 1)

        // Freezing drops budget remaining to 0% while safety reaches 100%
        vm.tripKillSwitch()
        val frozenMetrics = vm.uiState.value.dailyRunwayMetrics
        assertEquals(0, frozenMetrics.budgetRemainingPercent)
        assertEquals(100, frozenMetrics.safetyScorePercent)
    }

    @Test
    fun radialGaugeMath_mapsAllFiveStopsAndBottomDeadZoneCleanly() {
        val center = Offset(100f, 100f)
        // 135 deg = bottom-left (Frozen = 0)
        val pFrozen = radialTouchToProgress(Offset(50f, 150f), center)
        assertEquals(0, progressToGuardrailStop(pFrozen))
        assertEquals(null, guardrailStopToTier(0))

        // ~202.5 deg = upper-left (Strict = 1)
        val pStrict = radialTouchToProgress(Offset(20f, 67f), center)
        assertEquals(1, progressToGuardrailStop(pStrict))
        assertEquals(GuardrailTier.STRICT, guardrailStopToTier(1))

        // 270 deg = top-center (Balanced = 2)
        val pBalanced = radialTouchToProgress(Offset(100f, 20f), center)
        assertEquals(2, progressToGuardrailStop(pBalanced))
        assertEquals(GuardrailTier.BALANCED, guardrailStopToTier(2))

        // ~337.5 deg = upper-right (Autonomous = 3)
        val pAuto = radialTouchToProgress(Offset(180f, 67f), center)
        assertEquals(3, progressToGuardrailStop(pAuto))
        assertEquals(GuardrailTier.AUTONOMOUS, guardrailStopToTier(3))

        // 45 deg = bottom-right (High Flow = 4)
        val pHigh = radialTouchToProgress(Offset(150f, 150f), center)
        assertEquals(4, progressToGuardrailStop(pHigh))
        assertEquals(GuardrailTier.HIGH_FLOW, guardrailStopToTier(4))

        // Bottom dead-zone clamps smoothly without teleporting: right of straight down -> 1f, left -> 0f
        assertEquals(1f, radialTouchToProgress(Offset(115f, 180f), center), 0.001f)
        assertEquals(0f, radialTouchToProgress(Offset(85f, 180f), center), 0.001f)
    }

    @Test
    fun displayName_truncatesUnicodeEmojiAndCyrillicWithoutSplittingSurrogates() {
        val prefs = InMemoryVetoPreferences()
        val vm = VetoViewModel(enableAutoFeed = false, preferences = prefs)

        // Cyrillic name saves cleanly
        val cyrillic = vm.updateDisplayName("  Тимур   Владелец  ").getOrThrow()
        assertEquals("Тимур Владелец", cyrillic)

        // 35 rocket emojis (70 UTF-16 code units) must truncate at 28 code points with zero lone surrogates
        val manyEmojis = "🚀".repeat(35)
        val truncated = vm.updateDisplayName(manyEmojis).getOrThrow()
        assertEquals(28, truncated.codePointCount(0, truncated.length))
        assertEquals(56, truncated.length)
        var i = 0
        while (i < truncated.length) {
            val ch = truncated[i]
            if (Character.isHighSurrogate(ch)) {
                assertTrue("Lone high surrogate at index $i", i + 1 < truncated.length && Character.isLowSurrogate(truncated[i + 1]))
                i += 2
            } else {
                assertFalse("Lone low surrogate at index $i", Character.isLowSurrogate(ch))
                i++
            }
        }
    }
}
