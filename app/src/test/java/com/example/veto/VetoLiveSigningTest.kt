package com.example.veto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.veto.model.CircleChallengeOutcome
import com.example.veto.model.GuardrailAlert
import com.example.veto.model.IslandState
import com.example.veto.notifications.VetoNotificationHelper
import com.example.veto.security.BiometricAuthResult
import com.example.veto.security.BiometricAuthenticator
import com.example.veto.security.BiometricCapability
import com.example.veto.state.InMemoryVetoPreferences
import com.example.veto.state.VetoDeviceBridge
import com.example.veto.state.VetoViewModel
import com.example.veto.state.VetoWidgetSnapshot
import com.example.veto.ui.components.formatChallengeWebError
import com.example.veto.ui.components.isTrustedCircleSubframeHost
import com.example.veto.ui.theme.VetoColors
import com.example.veto.web3.AgentGuardAbi
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.ArcRpcClient
import com.example.veto.web3.BackendApiException
import com.example.veto.web3.BackendLiveEvent
import com.example.veto.web3.Usdc
import com.example.veto.web3.VetoBackendClient
import com.sun.net.httpserver.HttpServer
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class VetoLiveSigningTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val vmKeyCounter = AtomicInteger(0)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        // Cancel all VetoViewModel.viewModelScope coroutines cleanly before resetting Dispatchers.Main
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        preferences: InMemoryVetoPreferences = InMemoryVetoPreferences(),
        rpcClient: ArcRpcClient = ArcRpcClient(rpcUrl = "http://127.0.0.1:1/"),
    ): VetoViewModel {
        val key = "vm-${vmKeyCounter.incrementAndGet()}"
        return ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    VetoViewModel(
                        enableAutoFeed = false,
                        rpcClient = rpcClient,
                        preferences = preferences,
                    ) as T
            },
        )[key, VetoViewModel::class.java]
    }

    private class FakeBiometricAuthenticator(
        var capability: BiometricCapability = BiometricCapability.AVAILABLE,
        var nextResult: BiometricAuthResult = BiometricAuthResult.Success,
    ) : BiometricAuthenticator {
        var calls: Int = 0
        override fun checkCapability(): BiometricCapability = capability
        override suspend fun authenticate(title: String, subtitle: String, description: String): BiometricAuthResult {
            calls++
            return nextResult
        }
    }

    @Test
    fun arcConfig_defaultsToLiveModeAndEnforcesContractAllowlist() {
        assertFalse("ArcConfig.DEMO_MODE must default to false (live signing)", ArcConfig.DEMO_MODE)
        assertTrue(ArcConfig.isAllowedExecutionTarget(ArcConfig.AGENT_GUARD_ADDRESS))
        assertTrue(ArcConfig.isAllowedExecutionTarget(ArcConfig.AGENT_GUARD_ADDRESS.uppercase()))
        assertTrue(ArcConfig.isAllowedExecutionTarget(ArcConfig.USDC_ADDRESS))
        assertFalse(ArcConfig.isAllowedExecutionTarget("0x000000000000000000000000000000000000dead"))
    }

    @Test
    fun backendClient_handlesAuthOwnerExecuteFaucetSseAndErrors() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            val body = """{"ok":true,"apiKey":true,"entitySecret":false,"appId":"app-123","guard":"${ArcConfig.AGENT_GUARD_ADDRESS}","watcher":{"running":true,"head":"910000","cursor":"910000","behind":"0"}}"""
            ex.respondJson(200, body)
        }
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"jwt-test-1","userId":"arcguard-dev1"}""")
        }
        server.createContext("/owner/session") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            if (auth != "Bearer jwt-test-1") {
                ex.respondJson(401, """{"error":"Invalid or expired session"}""")
            } else {
                ex.respondJson(200, """{"userToken":"ut-1","encryptionKey":"ek-1","appId":"app-123","walletId":"w-1","walletAddress":"0x1111111111111111111111111111111111111111"}""")
            }
        }
        server.createContext("/owner/execute") { ex ->
            ex.respondJson(200, """{"challengeId":"ch-exec-1","userToken":"ut-1","encryptionKey":"ek-1","appId":"app-123"}""")
        }
        server.createContext("/guardian/freeze") { ex ->
            ex.respondJson(503, """{"error":"Entity secret is not registered yet."}""")
        }
        server.createContext("/faucet") { ex ->
            ex.respondJson(200, """{"state":"REQUESTED"}""")
        }
        server.createContext("/feed/stream") { ex ->
            val sse = "data: {\"id\":\"e1\",\"agent\":\"Scraper-01\",\"host\":\"api.firecrawl.dev\",\"label\":\"Firecrawl\",\"amountMicro\":4000,\"ts\":1700000000000,\"kind\":\"x402\"}\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = VetoBackendClient()

            val health = client.health(baseUrl).getOrThrow()
            assertTrue(health.ok)
            assertTrue(health.apiKey)
            assertFalse(health.entitySecret)
            assertEquals(910000L, health.watcherHead)

            val login = client.login(baseUrl, "veto-dev-0001").getOrThrow()
            assertEquals("jwt-test-1", login.token)

            val session = client.ownerSession(baseUrl, login.token).getOrThrow()
            assertEquals("0x1111111111111111111111111111111111111111", session.walletAddress)

            val ch = client.ownerExecute(baseUrl, login.token, ArcConfig.AGENT_GUARD_ADDRESS, AgentGuardAbi.unfreezeAll()).getOrThrow()
            assertEquals("ch-exec-1", ch.challengeId)

            // Unknown contract must be rejected client-side before sending
            val badTarget = client.ownerExecute(baseUrl, login.token, "0x000000000000000000000000000000000000dead", AgentGuardAbi.unfreezeAll())
            assertTrue(badTarget.isFailure)

            // 503 preserves BackendApiException statusCode & message
            val freezeErr = client.freezeAll(baseUrl, login.token).exceptionOrNull()
            assertTrue(freezeErr is BackendApiException)
            assertEquals(503, (freezeErr as BackendApiException).statusCode)

            val drip = client.faucet(baseUrl, login.token, "0x1111111111111111111111111111111111111111").getOrThrow()
            assertEquals("REQUESTED", drip.state)

            val events = client.streamFeed(baseUrl, login.token).take(1).toList()
            assertEquals(1, events.size)
            assertEquals("Scraper-01", events.first().agent)
            assertEquals(4000L, events.first().amountMicro)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun liveSigning_enforcesBiometricGateAndOnlyCommitsAfterCircleCompletion() {
        val executeHits = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-live","userId":"arcguard-u1"}""")
        }
        server.createContext("/owner/execute") { ex ->
            executeHits.incrementAndGet()
            ex.respondJson(200, """{"challengeId":"ch-approve-1042","userToken":"ut-live","encryptionKey":"ek-live","appId":"app-live"}""")
        }
        server.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = false,
                backendBaseUrl = "http://127.0.0.1:${server.address.port}",
                demoMode = false,
            )
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Cancelled)
            val vm = createViewModel(preferences = prefs)
            vm.attachBiometricAuthenticator(bio)

            // Onboarding persistence starts false when prefs.onboardingCompleted == false
            assertFalse(vm.uiState.value.onboardingCompleted)
            vm.completeOnboarding()
            assertTrue(vm.uiState.value.onboardingCompleted)
            assertTrue(prefs.onboardingCompleted)
            vm.replayOnboarding()
            assertFalse(vm.uiState.value.onboardingCompleted)
            vm.completeOnboarding()

            val alertId = vm.uiState.value.pulse.alerts.first().requestId
            val startBal = vm.uiState.value.pulse.vaultBalance

            // 1. Biometric cancelled -> backend MUST NOT be called, challenge MUST NOT open, alert stays pending
            vm.submitApproveAlert(alertId)
            waitUntil { bio.calls == 1 && vm.uiState.value.signingStatus == null }
            assertEquals(0, executeHits.get())
            assertNull(vm.uiState.value.activeCircleChallenge)
            assertEquals(1, vm.uiState.value.pulse.alerts.size)
            assertEquals(startBal, vm.uiState.value.pulse.vaultBalance)

            // 2. Biometric succeeds -> Circle challenge opens; cancelling Circle challenge MUST NOT commit approval
            bio.nextResult = BiometricAuthResult.Success
            vm.submitApproveAlert(alertId)
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            assertEquals(1, executeHits.get())
            assertEquals("ch-approve-1042", vm.uiState.value.activeCircleChallenge?.challengeId)

            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Cancelled)
            assertNull(vm.uiState.value.activeCircleChallenge)
            assertEquals(1, vm.uiState.value.pulse.alerts.size)
            assertEquals(startBal, vm.uiState.value.pulse.vaultBalance)

            // 3. Biometric succeeds -> Circle challenge completes -> approval commits & records lastSignedTx
            vm.submitApproveAlert(alertId)
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            vm.onCircleChallengeOutcome(
                CircleChallengeOutcome.Completed(status = "COMPLETE", type = "CREATE_TRANSACTION", txHash = "0xabc123")
            )
            assertNull(vm.uiState.value.activeCircleChallenge)
            assertTrue(vm.uiState.value.pulse.alerts.isEmpty())
            assertEquals(IslandState.CALM, vm.uiState.value.pulse.island)
            assertEquals(Usdc.fromDollars("41.95"), vm.uiState.value.pulse.vaultBalance)
            assertEquals("0xabc123", vm.uiState.value.lastSignedTx?.txHash)
            assertEquals("ch-approve-1042", vm.uiState.value.lastSignedTx?.challengeId)
            assertTrue(vm.uiState.value.lastSignedTx?.viaBiometric == true)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun liveKillSwitch_escalates503ToOwnerCircleSignAnd409TriggersWalletSetup() {
        val sessionCalls = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-2","userId":"arcguard-u2"}""")
        }
        server.createContext("/guardian/freeze") { ex ->
            ex.respondJson(503, """{"error":"Entity secret is not registered yet."}""")
        }
        server.createContext("/owner/execute") { ex ->
            val call = sessionCalls.get()
            if (call == 0) {
                ex.respondJson(409, """{"error":"Owner wallet not created yet. Finish PIN setup first."}""")
            } else {
                ex.respondJson(200, """{"challengeId":"ch-freeze-owner","userToken":"ut-2","encryptionKey":"ek-2","appId":"app-2"}""")
            }
        }
        server.createContext("/owner/session") { ex ->
            val n = sessionCalls.incrementAndGet()
            if (n == 1) {
                ex.respondJson(200, """{"userToken":"ut-2","encryptionKey":"ek-2","appId":"app-2","challengeId":"ch-pin-setup"}""")
            } else {
                ex.respondJson(200, """{"userToken":"ut-2","encryptionKey":"ek-2","appId":"app-2","walletId":"w-owner-2","walletAddress":"0x2222222222222222222222222222222222222222"}""")
            }
        }
        server.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${server.address.port}",
                demoMode = false,
            )
            val vm = createViewModel(preferences = prefs)

            // 1. Kill switch hits 503 (no entity secret) -> escalates to owner execute -> hits 409 -> opens Circle PIN setup!
            vm.submitTripKillSwitch()
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            assertEquals("ch-pin-setup", vm.uiState.value.activeCircleChallenge?.challengeId)
            assertTrue(vm.uiState.value.activeCircleChallenge?.isWalletSetup == true)
            assertFalse("Vault must NOT freeze while wallet PIN setup is still incomplete", vm.uiState.value.pulse.frozen)

            // 2. Completing PIN setup refreshes /owner/session and persists real owner address
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed(status = "COMPLETE", type = "INITIALIZE"))
            waitUntil { vm.uiState.value.ownerAddress.equals("0x2222222222222222222222222222222222222222", true) }
            assertTrue(vm.uiState.value.backendState.ownerWalletReady)
            assertEquals("0x2222222222222222222222222222222222222222", prefs.ownerAddress)

            // 3. Now Kill Switch escalates 503 -> owner /owner/execute returns ch-freeze-owner -> completion freezes vault!
            vm.submitTripKillSwitch()
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-freeze-owner" }
            assertNotNull(vm.uiState.value.activeCircleChallenge)
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed(status = "COMPLETE", type = "CREATE_TRANSACTION", txHash = "0xfreeze99"))
            assertTrue(vm.uiState.value.pulse.frozen)
            assertEquals(IslandState.FROZEN, vm.uiState.value.pulse.island)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun erc20AllowanceAbi_matchesCanonicalSelector() {
        val call = AgentGuardAbi.erc20AllowanceCall(
            owner = "0x1111111111111111111111111111111111111111",
            spender = ArcConfig.AGENT_GUARD_ADDRESS,
        )
        assertTrue("Expected ERC-20 allowance(address,address) selector 0xdd62ed3e, got $call", call.startsWith("0xdd62ed3e"))
        assertEquals(2 + 8 + 64 + 64, call.length)
    }

    @Test
    fun liveDeposit_chainsErc20ApproveThenDepositWhenAllowanceInsufficient() {
        val executedBodies = CopyOnWriteArrayList<String>()
        val rpcServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        rpcServer.createContext("/") { ex ->
            // Return 0 USDC allowance
            val hexZero = "0x" + "0".padStart(64, '0')
            ex.respondJson(200, """{"jsonrpc":"2.0","id":1,"result":"$hexZero"}""")
        }
        val backendServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        backendServer.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-dep","userId":"arcguard-dep"}""")
        }
        backendServer.createContext("/owner/execute") { ex ->
            val reqBody = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            executedBodies.add(reqBody)
            val idx = executedBodies.size
            ex.respondJson(200, """{"challengeId":"ch-dep-$idx","userToken":"ut-dep","encryptionKey":"ek-dep","appId":"app-dep"}""")
        }
        rpcServer.start()
        backendServer.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${backendServer.address.port}",
                demoMode = false,
            )
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Success)
            val vm = createViewModel(
                rpcClient = ArcRpcClient(rpcUrl = "http://127.0.0.1:${rpcServer.address.port}/"),
                preferences = prefs,
            )
            vm.attachBiometricAuthenticator(bio)
            val startBal = vm.uiState.value.pulse.vaultBalance

            // 1. Trigger $10 deposit when allowance is 0 -> Step 1/2 must target USDC.approve(AgentGuard, 10_000_000)
            vm.submitDepositToVault(Usdc.fromDollars("10.00"))
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-dep-1" }
            val step1 = vm.uiState.value.activeCircleChallenge!!
            assertTrue(step1.targetContract.equals(ArcConfig.USDC_ADDRESS, ignoreCase = true))
            assertTrue(step1.callData!!.startsWith("0x095ea7b3"))
            assertTrue(step1.biometricVerified)
            assertEquals(1, bio.calls)
            assertEquals("Balance must not change before deposit completes", startBal, vm.uiState.value.pulse.vaultBalance)

            // 2. Complete Step 1/2 -> automatically chains Step 2/2 AgentGuard.deposit(10_000_000) without re-prompting biometrics
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CREATE_TRANSACTION", "0xapprove1"))
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-dep-2" }
            val step2 = vm.uiState.value.activeCircleChallenge!!
            assertTrue(step2.targetContract.equals(ArcConfig.AGENT_GUARD_ADDRESS, ignoreCase = true))
            assertTrue(step2.callData!!.startsWith("0xb6b55f25"))
            assertFalse(step2.biometricVerified)
            assertEquals("Step 2 must not re-prompt BiometricPrompt", 1, bio.calls)
            assertEquals("Balance must still wait for Step 2 completion", startBal, vm.uiState.value.pulse.vaultBalance)

            // 3. Complete Step 2/2 -> vault balance increments by $10.00
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CREATE_TRANSACTION", "0xdeposit2"))
            assertNull(vm.uiState.value.activeCircleChallenge)
            assertEquals(startBal + Usdc.fromDollars("10.00"), vm.uiState.value.pulse.vaultBalance)
            assertEquals("0xdeposit2", vm.uiState.value.lastSignedTx?.txHash)
        } finally {
            rpcServer.stop(0)
            backendServer.stop(0)
        }
    }

    @Test
    fun liveDeposit_skipsApproveWhenAllowanceAlreadySufficient() {
        val executedTargets = CopyOnWriteArrayList<String>()
        val rpcServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        rpcServer.createContext("/") { ex ->
            // Return 50_000_000 ($50.00) allowance (0x2faf080)
            val hexFifty = "0x" + "02faf080".padStart(64, '0')
            ex.respondJson(200, """{"jsonrpc":"2.0","id":1,"result":"$hexFifty"}""")
        }
        val backendServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        backendServer.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-dep2","userId":"arcguard-dep2"}""")
        }
        backendServer.createContext("/owner/execute") { ex ->
            val reqBody = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            executedTargets.add(reqBody)
            ex.respondJson(200, """{"challengeId":"ch-direct-dep","userToken":"ut-d2","encryptionKey":"ek-d2","appId":"app-d2"}""")
        }
        rpcServer.start()
        backendServer.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${backendServer.address.port}",
                demoMode = false,
            )
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Success)
            val vm = createViewModel(
                rpcClient = ArcRpcClient(rpcUrl = "http://127.0.0.1:${rpcServer.address.port}/"),
                preferences = prefs,
            )
            vm.attachBiometricAuthenticator(bio)
            val startBal = vm.uiState.value.pulse.vaultBalance

            vm.submitDepositToVault(Usdc.fromDollars("10.00"))
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-direct-dep" }
            val ch = vm.uiState.value.activeCircleChallenge!!
            assertTrue("Should jump directly to AgentGuard.deposit when allowance >= amount", ch.targetContract.equals(ArcConfig.AGENT_GUARD_ADDRESS, true))
            assertTrue(ch.callData!!.startsWith("0xb6b55f25"))

            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CREATE_TRANSACTION", "0xdepdirect"))
            assertEquals(startBal + Usdc.fromDollars("10.00"), vm.uiState.value.pulse.vaultBalance)
            assertEquals(1, executedTargets.size)
        } finally {
            rpcServer.stop(0)
            backendServer.stop(0)
        }
    }

    @Test
    fun nonBiometricAction_recordsViaBiometricFalseAndRefreshCapabilityUpdatesOnResume() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-nb","userId":"arcguard-nb"}""")
        }
        server.createContext("/owner/execute") { ex ->
            ex.respondJson(200, """{"challengeId":"ch-veto-1","userToken":"ut-nb","encryptionKey":"ek-nb","appId":"app-nb"}""")
        }
        server.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${server.address.port}",
                demoMode = false,
            )
            val bio = FakeBiometricAuthenticator(capability = BiometricCapability.NOT_ENROLLED)
            val vm = createViewModel(preferences = prefs)
            vm.attachBiometricAuthenticator(bio)
            assertEquals(BiometricCapability.NOT_ENROLLED, vm.uiState.value.biometricCapability)

            // Simulates user enrolling biometrics in Android Settings and returning to Activity (onResume)
            bio.capability = BiometricCapability.AVAILABLE
            vm.refreshBiometricCapability()
            assertEquals(BiometricCapability.AVAILABLE, vm.uiState.value.biometricCapability)

            // Veto does not require biometric prompt -> must NOT call authenticate() and must record viaBiometric == false
            val alertId = vm.uiState.value.pulse.alerts.first().requestId
            vm.submitVetoAlert(alertId)
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-veto-1" }
            assertEquals(0, bio.calls)
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CREATE_TRANSACTION", "0xveto1"))
            assertEquals("0xveto1", vm.uiState.value.lastSignedTx?.txHash)
            assertFalse("Non-biometric action must record viaBiometric = false", vm.uiState.value.lastSignedTx?.viaBiometric == true)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun setupCircleOwnerWallet_pollsAsyncWalletProvisioningAfterInitialize() {
        val sessionCalls = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-poll","userId":"arcguard-poll"}""")
        }
        server.createContext("/owner/session") { ex ->
            val n = sessionCalls.incrementAndGet()
            when (n) {
                1 -> ex.respondJson(200, """{"userToken":"ut-p","encryptionKey":"ek-p","appId":"app-p","challengeId":"ch-init-poll"}""")
                2 -> ex.respondJson(200, """{"userToken":"ut-p","encryptionKey":"ek-p","appId":"app-p"}""") // wallet still provisioning
                else -> ex.respondJson(200, """{"userToken":"ut-p","encryptionKey":"ek-p","appId":"app-p","walletId":"w-poll","walletAddress":"0x3333333333333333333333333333333333333333"}""")
            }
        }
        server.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${server.address.port}",
                demoMode = false,
            )
            val vm = createViewModel(preferences = prefs)
            vm.setupCircleOwnerWallet()
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-init-poll" }

            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "INITIALIZE"))
            waitUntil(timeoutMs = 5_000L) {
                vm.uiState.value.ownerAddress.equals("0x3333333333333333333333333333333333333333", ignoreCase = true)
            }
            assertTrue(vm.uiState.value.backendState.ownerWalletReady)
            assertTrue("Expected retry poll after initial empty wallet response", sessionCalls.get() >= 3)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun normalizeBaseUrl_handlesCaseInsensitiveSchemesAndDefaultsRemoteHostsToHttps() {
        // Blank falls back to default emulator URL
        assertEquals(ArcConfig.BACKEND_BASE_URL, VetoBackendClient.normalizeBaseUrl("   "))

        // Case-insensitive scheme normalization (mobile auto-capitalization)
        assertEquals("http://127.0.0.1:3001", VetoBackendClient.normalizeBaseUrl("Http://127.0.0.1:3001/"))
        assertEquals("https://api.veto.app", VetoBackendClient.normalizeBaseUrl("HTTPS://api.veto.app/"))

        // Local dev hosts without scheme default to http:// (matching network_security_config.xml)
        assertEquals("http://localhost:3001", VetoBackendClient.normalizeBaseUrl("localhost:3001/"))
        assertEquals("http://127.0.0.1:3001", VetoBackendClient.normalizeBaseUrl("127.0.0.1:3001"))
        assertEquals("http://10.0.2.2:3001", VetoBackendClient.normalizeBaseUrl("10.0.2.2:3001"))

        // Remote hosts without scheme default to https:// (complying with cleartextTrafficPermitted="false")
        assertEquals("https://api.veto.app", VetoBackendClient.normalizeBaseUrl("api.veto.app"))
        assertEquals("https://veto.example.com:8443/v1", VetoBackendClient.normalizeBaseUrl("veto.example.com:8443/v1/"))

        // Explicit http:// is preserved so Android enforces policy and surfaces actionable error
        assertEquals("http://192.168.1.50:3001", VetoBackendClient.normalizeBaseUrl("http://192.168.1.50:3001"))
    }

    @Test
    fun formatNetworkError_translatesCleartextAndNetworkErrorsCleanly() {
        val vm = createViewModel()

        val cleartextMsg = vm.formatNetworkError(
            java.io.IOException("Cleartext HTTP traffic to 192.168.1.50 not permitted")
        )
        assertTrue("Expected HTTPS guidance, got: $cleartextMsg", cleartextMsg.contains("HTTPS required"))
        assertTrue("Expected ADB fallback hint, got: $cleartextMsg", cleartextMsg.contains("127.0.0.1"))

        val uppercaseCleartext = vm.formatNetworkError(
            java.io.IOException("CLEARTEXT communication to example.com not permitted by network security policy")
        )
        assertTrue(uppercaseCleartext.contains("HTTPS required"))

        val timeoutMsg = vm.formatNetworkError(java.net.SocketTimeoutException("connect timed out"))
        assertFalse("Timeout hint must not recommend blocked LAN HTTP IPs", timeoutMsg.contains("LAN IP"))
        assertTrue(timeoutMsg.contains("HTTPS"))

        val refusedMsg = vm.formatNetworkError(java.net.ConnectException("failed to connect: ECONNREFUSED"))
        assertTrue(refusedMsg.contains("ADB reverse"))

        val fwMsg = vm.formatNetworkError(java.net.SocketException("socket failed: EPERM (Operation not permitted)"))
        assertTrue(fwMsg.contains("firewall"))
    }

    @Test
    fun circleChallengeHelpers_trustCircleSubframeAndTranslateCleartextWebError() {
        assertTrue(isTrustedCircleSubframeHost("pw-auth.circle.com"))
        assertTrue(isTrustedCircleSubframeHost("PW-AUTH.CIRCLE.COM"))
        assertTrue(isTrustedCircleSubframeHost("auth.circle.com"))
        assertFalse(isTrustedCircleSubframeHost("evilcircle.com"))
        assertFalse(isTrustedCircleSubframeHost("circle.com.attacker.io"))
        assertFalse(isTrustedCircleSubframeHost(null))

        val cleartextWeb = formatChallengeWebError("net::ERR_CLEARTEXT_NOT_PERMITTED")
        assertTrue(cleartextWeb.contains("HTTPS is required"))
        assertEquals("Unable to reach Circle challenge host", formatChallengeWebError(null))
        assertEquals("net::ERR_CONNECTION_REFUSED", formatChallengeWebError("net::ERR_CONNECTION_REFUSED"))
    }

    @Test
    fun killSwitch_fallsBackToOwnerFreezeOnHttp409UnboundGuardianAndBindGuardianSignsSetGuardian() {
        val executeBodies = CopyOnWriteArrayList<String>()
        val guardianAddr = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val ownerAddr = "0x5e41130e512f5937806803fdb5076d2efe85d374"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            ex.respondJson(
                200,
                """{"ok":true,"apiKey":true,"entitySecret":true,"appId":"app-live","guard":"${ArcConfig.AGENT_GUARD_ADDRESS}","watcher":{"running":true,"head":"77805651","cursor":"77805652","behind":"0"}}""",
            )
        }
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-409","userId":"arcguard-u409"}""")
        }
        server.createContext("/owner/session") { ex ->
            ex.respondJson(200, """{"userToken":"ut-409","encryptionKey":"ek-409","appId":"app-live","walletId":"w-owner","walletAddress":"$ownerAddr"}""")
        }
        server.createContext("/guardian") { ex ->
            ex.respondJson(200, """{"walletId":"w-guard","address":"$guardianAddr","bound":false}""")
        }
        server.createContext("/agents") { ex ->
            ex.respondJson(200, "[]")
        }
        server.createContext("/feed/recent") { ex ->
            ex.respondJson(200, "[]")
        }
        server.createContext("/guardian/freeze") { ex ->
            ex.respondJson(409, """{"error":"Guardian wallet is not bound on AgentGuard yet."}""")
        }
        server.createContext("/owner/execute") { ex ->
            executeBodies.add(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
            ex.respondJson(200, """{"challengeId":"ch-owner-${executeBodies.size}","userToken":"ut-409","encryptionKey":"ek-409","appId":"app-live"}""")
        }
        server.createContext("/rpc") { ex ->
            val req = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val resultHex = when {
                req.contains("\"eth_blockNumber\"") -> "0x4a34153"
                req.contains(AgentGuardAbi.ownerCall()) -> "0x" + ownerAddr.removePrefix("0x").padStart(64, '0')
                req.contains(AgentGuardAbi.guardianCall()) -> "0x" + guardianAddr.removePrefix("0x").padStart(64, '0')
                else -> "0x0"
            }
            ex.respondJson(200, """{"jsonrpc":"2.0","id":1,"result":"$resultHex"}""")
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val bio = FakeBiometricAuthenticator()
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = baseUrl,
                demoMode = false,
                ownerAddress = ownerAddr,
            )
            val vm = createViewModel(
                rpcClient = ArcRpcClient(rpcUrl = "$baseUrl/rpc"),
                preferences = prefs,
            )
            vm.attachBiometricAuthenticator(bio)
            vm.connectLiveBackend(silent = true)
            waitUntil { vm.uiState.value.guardianAddress.equals(guardianAddr, ignoreCase = true) }

            // 1. Kill Switch hits HTTP 409 (unbound guardian) -> seamlessly escalates to Owner freezeAll() W3S challenge
            vm.submitTripKillSwitch()
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            val freezeCh = vm.uiState.value.activeCircleChallenge!!
            assertEquals(ArcConfig.AGENT_GUARD_ADDRESS, freezeCh.targetContract)
            assertEquals(AgentGuardAbi.freezeAll(), freezeCh.callData)
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Cancelled)
            waitUntil { vm.uiState.value.activeCircleChallenge == null }

            // 2. Bind Guardian triggers BiometricPrompt + Owner setGuardian(guardianAddr) challenge
            vm.submitBindGuardian()
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            val bindCh = vm.uiState.value.activeCircleChallenge!!
            assertEquals(1, bio.calls)
            assertEquals(ArcConfig.AGENT_GUARD_ADDRESS, bindCh.targetContract)
            assertEquals(AgentGuardAbi.setGuardian(guardianAddr), bindCh.callData)
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CONTRACT_EXECUTION", "0xabc123"))
            waitUntil { vm.uiState.value.rpcSyncInfo.onChainGuardian.equals(guardianAddr, ignoreCase = true) }

            // 3. Reset workspace preserves live guardianAddress so Bind Guardian stays functional
            vm.resetDemoWorkspace()
            assertEquals(guardianAddr, vm.uiState.value.guardianAddress)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun bindGuardian_preservesOptimisticGuardianAcrossMiningLagAndHydratesFromBackend() {
        val guardianAddr = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val ownerAddr = "0x5e41130e512f5937806803fdb5076d2efe85d374"
        val rpcGuardianReady = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            ex.respondJson(
                200,
                """{"ok":true,"apiKey":true,"entitySecret":true,"appId":"app-live","guard":"${ArcConfig.AGENT_GUARD_ADDRESS}","watcher":{"running":true,"head":"77805651","cursor":"77805652","behind":"0"}}""",
            )
        }
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-lag","userId":"arcguard-lag"}""")
        }
        server.createContext("/owner/session") { ex ->
            ex.respondJson(200, """{"userToken":"ut-lag","encryptionKey":"ek-lag","appId":"app-live","walletId":"w-owner","walletAddress":"$ownerAddr"}""")
        }
        server.createContext("/guardian") { ex ->
            ex.respondJson(200, """{"walletId":"w-guard","address":"$guardianAddr","onChainGuardian":"$guardianAddr","bound":true}""")
        }
        server.createContext("/agents") { ex -> ex.respondJson(200, "[]") }
        server.createContext("/feed/recent") { ex -> ex.respondJson(200, "[]") }
        server.createContext("/owner/execute") { ex ->
            ex.respondJson(200, """{"challengeId":"ch-bind-lag","userToken":"ut-lag","encryptionKey":"ek-lag","appId":"app-live"}""")
        }
        server.createContext("/rpc") { ex ->
            val req = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            val resultHex = when {
                req.contains("\"eth_blockNumber\"") -> "0x4a34153"
                req.contains(AgentGuardAbi.ownerCall()) -> "0x" + ownerAddr.removePrefix("0x").padStart(64, '0')
                req.contains(AgentGuardAbi.guardianCall()) -> {
                    if (rpcGuardianReady.get() == 0) {
                        "0x" + "0".padStart(64, '0')
                    } else {
                        "0x" + guardianAddr.removePrefix("0x").padStart(64, '0')
                    }
                }
                else -> "0x0"
            }
            ex.respondJson(200, """{"jsonrpc":"2.0","id":1,"result":"$resultHex"}""")
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val bio = FakeBiometricAuthenticator()
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = baseUrl,
                demoMode = false,
                ownerAddress = ownerAddr,
            )
            val vm = createViewModel(
                rpcClient = ArcRpcClient(rpcUrl = "$baseUrl/rpc"),
                preferences = prefs,
            )
            vm.attachBiometricAuthenticator(bio)
            vm.connectLiveBackend(silent = true)
            waitUntil { vm.uiState.value.rpcSyncInfo.onChainGuardian.equals(guardianAddr, ignoreCase = true) }

            // Immediate post-signing RPC returning 0x0 (tx not mined yet) must NOT clobber optimistic bound guardian
            vm.submitBindGuardian()
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-bind-lag" }
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CONTRACT_EXECUTION", "0xtxlag"))
            waitUntil { vm.uiState.value.rpcSyncInfo.syncedBlock == 0x4a34153L }
            assertEquals(guardianAddr, vm.uiState.value.rpcSyncInfo.onChainGuardian)

            // Once mined on-chain, RPC confirms bound guardian cleanly
            rpcGuardianReady.set(1)
            vm.syncArcTestnetRpc(silent = true)
            waitUntil { !vm.uiState.value.rpcSyncInfo.syncing }
            assertEquals(guardianAddr, vm.uiState.value.rpcSyncInfo.onChainGuardian)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun demoApproveAlert_animatesMultiStepApprovalProgressToCompletionAndDismissesCleanly() {
        val prefs = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true)
        val vm = createViewModel(preferences = prefs)
        val alert = vm.uiState.value.pulse.alerts.first()

        vm.submitApproveAlert(alert.requestId)
        // Alert clears immediately while multi-step progress starts at step 0
        assertTrue(vm.uiState.value.pulse.alerts.isEmpty())
        val started = vm.uiState.value.approvalProgress
        assertNotNull("Expected approvalProgress to start right after approve", started)
        assertEquals(alert.requestId, started!!.requestId)
        assertEquals(0, started.currentStepIndex)

        // Advancing virtual coroutine time completes all 4 steps
        testDispatcher.scheduler.advanceTimeBy(2_000L)
        testDispatcher.scheduler.runCurrent()
        val done = vm.uiState.value.approvalProgress
        assertNotNull(done)
        assertTrue("Expected multi-step approval to reach completion", done!!.isComplete)

        vm.dismissApprovalProgress()
        assertNull(vm.uiState.value.approvalProgress)
    }

    @Test
    fun liveApproveAlert_tracksMultiStepFromStep0AndUnrelatedCancelDoesNotCorruptCompletedCard() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-prog","userId":"arcguard-prog"}""")
        }
        server.createContext("/owner/execute") { ex ->
            ex.respondJson(200, """{"challengeId":"ch-prog","userToken":"ut-p","encryptionKey":"ek-p","appId":"app-p"}""")
        }
        server.start()
        try {
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = "http://127.0.0.1:${server.address.port}",
                demoMode = false,
            )
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Success)
            val vm = createViewModel(preferences = prefs)
            vm.attachBiometricAuthenticator(bio)

            val alertId = vm.uiState.value.pulse.alerts.first().requestId
            vm.submitApproveAlert(alertId)
            waitUntil { vm.uiState.value.activeCircleChallenge != null }

            // While Circle challenge is open, approvalProgress is at step 2 ("Signed") with matching approvalRequestId
            assertEquals(alertId, vm.uiState.value.activeCircleChallenge?.approvalRequestId)
            assertEquals(2, vm.uiState.value.approvalProgress?.currentStepIndex)

            // Trying to approve another alert while busy must NOT clobber the active approvalProgress
            vm.triggerDemoAlert()
            val secondAlertId = vm.uiState.value.pulse.alerts.first().requestId
            vm.submitApproveAlert(secondAlertId)
            assertEquals(alertId, vm.uiState.value.approvalProgress?.requestId)

            // Completing the Circle challenge finishes live approval progress to Settled
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CONTRACT_EXECUTION", "0xsettled77"))
            assertTrue(vm.uiState.value.approvalProgress?.isComplete == true)
            assertEquals("0xsettled77", vm.uiState.value.approvalProgress?.txHash)

            // Cancelling a later UNRELATED challenge (veto) must NOT wipe or mark failed the settled approval card!
            vm.submitVetoAlert(secondAlertId)
            waitUntil { vm.uiState.value.activeCircleChallenge != null }
            assertNull(vm.uiState.value.activeCircleChallenge?.approvalRequestId)
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Cancelled)
            assertTrue(
                "Unrelated challenge cancel must preserve completed approval progress",
                vm.uiState.value.approvalProgress?.isComplete == true,
            )
            assertNull(vm.uiState.value.approvalProgress?.failedMessage)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun asyncSheetSubmissions_returnFailuresOfflineAndRejectDuplicatesCleanly() = runBlocking {
        // Point to an unused local port so live backend calls fail cleanly
        val tempServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val closedPort = tempServer.address.port
        tempServer.stop(0)

        val livePrefs = InMemoryVetoPreferences(
            onboardingCompleted = true,
            backendBaseUrl = "http://127.0.0.1:$closedPort",
            demoMode = false,
        )
        val liveVm = createViewModel(preferences = livePrefs)

        val createErr = liveVm.submitCreateAgentAsync("Research-03", "Deep Search", null)
        assertTrue("Offline live agent deployment must return Result.failure for retry", createErr.isFailure)

        val dupDomainErr = liveVm.submitAddDomainAsync("api.perplexity.ai")
        assertTrue("Already whitelisted domain must fail cleanly", dupDomainErr.isFailure)

        val offlineDomainErr = liveVm.submitAddDomainAsync("api.exa.ai")
        assertTrue("Offline live domain whitelist must return Result.failure for retry", offlineDomainErr.isFailure)

        // Demo mode succeeds cleanly via async APIs
        val demoVm = createViewModel(
            preferences = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true),
        )
        assertTrue(demoVm.submitCreateAgentAsync("Research-03", "Deep Search", null).isSuccess)
        assertTrue(demoVm.submitAddDomainAsync("api.exa.ai").isSuccess)
        assertTrue("api.exa.ai" in demoVm.uiState.value.rules.whitelist)
    }

    @Test
    fun erc20TransferAbi_andBrandPaletteTokens_areStrictAndAccurate() {
        val payTo = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val call = AgentGuardAbi.erc20Transfer(payTo, Usdc.fromDollars("0.85"))
        assertTrue("ERC-20 transfer selector must be 0xa9059cbb, got $call", call.startsWith("0xa9059cbb"))
        assertEquals(2 + 8 + 64 + 64, call.length)
        assertTrue(call.contains("e36aefb7520fffb84ab14db4284670850da3a179"))

        // Verify warm brand colors (Persimmon Orange / Warm Amber / Sage Green — zero blue or purple)
        assertEquals(VetoColors.OrangeAccent, VetoColors.RingOrange)
        assertEquals(VetoColors.WarmAmber, VetoColors.RingAmber)
        assertEquals(VetoColors.SuccessGreen, VetoColors.RingSage)
        assertEquals(VetoColors.OrangeAccent, VetoColors.MorphStart)
        assertEquals(VetoColors.SuccessGreen, VetoColors.MorphSuccess)
        assertEquals(VetoColors.InStockText, VetoColors.FrozenAccent)
        assertEquals(VetoColors.InStockBg, VetoColors.FrozenSoftBg)
    }

    @Test
    fun x402LiveApprovalFlow_streamsPendingNotificationSignsUsdcTransferAndResolvesBackend() {
        val resolvedDecisions = CopyOnWriteArrayList<String>()
        val executedBodies = CopyOnWriteArrayList<String>()
        val payTo = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val ownerAddr = "0x5e41130e512f5937806803fdb5076d2efe85d374"

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            ex.respondJson(
                200,
                """{"ok":true,"apiKey":true,"entitySecret":true,"appId":"app-x402","guard":"${ArcConfig.AGENT_GUARD_ADDRESS}","watcher":{"running":true,"head":"77841605","cursor":"77841606","behind":"0"}}""",
            )
        }
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-x402","userId":"arcguard-x402"}""")
        }
        server.createContext("/owner/session") { ex ->
            ex.respondJson(200, """{"userToken":"ut-x","encryptionKey":"ek-x","appId":"app-x402","walletId":"w-owner","walletAddress":"$ownerAddr"}""")
        }
        server.createContext("/guardian") { ex ->
            ex.respondJson(200, """{"walletId":"w-g","address":"$payTo","bound":false}""")
        }
        server.createContext("/agents") { ex ->
            ex.respondJson(200, """[{"walletId":"w-agent","address":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","name":"Codex-x402-Agent"}]""")
        }
        server.createContext("/feed/recent") { ex -> ex.respondJson(200, "[]") }
        server.createContext("/x402/approvals/pending") { ex ->
            val futureExp = System.currentTimeMillis() + 600_000L
            ex.respondJson(
                200,
                """[{"id":2001,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.perplexity.ai","resource":"/x402/resource/arc-market-intel","description":"Arc Market Intel","amountMicro":"850000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"PENDING","createdAt":1700000000000,"expiresAt":$futureExp},{"id":2002,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.firecrawl.dev","resource":"/x402/resource/firecrawl-deep-scrape","description":"Firecrawl Bundle","amountMicro":"650000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"PENDING","createdAt":1700000000000,"expiresAt":$futureExp}]""",
            )
        }
        server.createContext("/owner/execute") { ex ->
            executedBodies.add(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
            ex.respondJson(200, """{"challengeId":"ch-x402-2001","userToken":"ut-x","encryptionKey":"ek-x","appId":"app-x402"}""")
        }
        server.createContext("/x402/approvals/2001/resolve") { ex ->
            val req = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            resolvedDecisions.add("2001:$req")
            ex.respondJson(
                200,
                """{"id":2001,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.perplexity.ai","resource":"/x402/resource/arc-market-intel","description":"Arc Market Intel","amountMicro":"850000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"APPROVED","createdAt":1700000000000,"expiresAt":9999999999999,"txHash":"0xrealarc2001"}""",
            )
        }
        server.createContext("/x402/approvals/2002/resolve") { ex ->
            val req = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            resolvedDecisions.add("2002:$req")
            ex.respondJson(
                200,
                """{"id":2002,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.firecrawl.dev","resource":"/x402/resource/firecrawl-deep-scrape","description":"Firecrawl Bundle","amountMicro":"650000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"VETOED","createdAt":1700000000000,"expiresAt":9999999999999}""",
            )
        }
        server.createContext("/feed/stream") { ex ->
            val sse = "event: approval\ndata: {\"type\":\"approval_requested\",\"approval\":{\"id\":2003,\"source\":\"x402\",\"agentName\":\"Codex-x402-Agent\",\"agentAddress\":\"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b\",\"host\":\"api.exa.ai\",\"resource\":\"/x402/resource/compute-gpu-credits\",\"description\":\"Compute Pack\",\"amountMicro\":\"1250000\",\"payTo\":\"$payTo\",\"requiresBiometric\":true,\"reason\":\"x402 Purchase\",\"status\":\"PENDING\",\"createdAt\":1700000000000,\"expiresAt\":9999999999999}}\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            // 1. Verify SSE client parses event: approval cleanly
            val sseEvents = runBlocking { VetoBackendClient().streamLiveEvents(baseUrl, "tok-x402").take(1).toList() }
            assertEquals(1, sseEvents.size)
            assertTrue(sseEvents.first() is BackendLiveEvent.ApprovalRequested)
            assertEquals(2003L, (sseEvents.first() as BackendLiveEvent.ApprovalRequested).approval.id)

            // 2. Verify VetoViewModel pulls pending x402 approvals, notifies device bridge, signs USDC.transfer, and resolves backend
            val raisedIds = CopyOnWriteArrayList<Long>()
            val clearedIds = CopyOnWriteArrayList<Long>()
            val snapshots = CopyOnWriteArrayList<VetoWidgetSnapshot>()
            val bridge = object : VetoDeviceBridge {
                override fun onApprovalAlertRaised(alert: GuardrailAlert) { raisedIds.add(alert.requestId) }
                override fun onApprovalAlertCleared(requestId: Long) { clearedIds.add(requestId) }
                override fun onStateSnapshotUpdated(snapshot: VetoWidgetSnapshot) { snapshots.add(snapshot) }
            }
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Success)
            val prefs = InMemoryVetoPreferences(
                onboardingCompleted = true,
                backendBaseUrl = baseUrl,
                demoMode = false,
                ownerAddress = ownerAddr,
            )
            val vm = createViewModel(preferences = prefs)
            vm.attachBiometricAuthenticator(bio)
            vm.attachDeviceBridge(bridge)
            vm.toggleLiveStream() // avoid auto SSE loop competing during deterministic assertions
            vm.connectLiveBackend(silent = true)

            waitUntil { vm.uiState.value.pulse.alerts.any { it.requestId == 2001L } }
            assertTrue("Notification bridge must fire for incoming x402 approval", 2001L in raisedIds)
            assertTrue("Widget snapshot must reflect pending approval", snapshots.any { it.topAlertId == 2001L })

            // Approve 2001 -> BiometricPrompt + Circle USDC.transfer(payTo, 0.85) -> backend APPROVED
            vm.submitApproveAlert(2001L)
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-x402-2001" }
            val ch = vm.uiState.value.activeCircleChallenge!!
            assertEquals(1, bio.calls)
            assertTrue("x402 approval must target USDC contract", ch.targetContract.equals(ArcConfig.USDC_ADDRESS, true))
            assertTrue("x402 approval must encode ERC-20 transfer()", ch.callData!!.startsWith("0xa9059cbb"))

            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CONTRACT_EXECUTION", ""))
            waitUntil { resolvedDecisions.any { it.startsWith("2001:") } }
            assertTrue(resolvedDecisions.first { it.startsWith("2001:") }.contains("\"decision\":\"APPROVED\""))
            assertTrue(2001L in clearedIds)
            waitUntil { vm.uiState.value.approvalProgress?.txHash == "0xrealarc2001" }

            // Veto 2002 -> immediately calls backend VETOED without opening Circle signing challenge
            vm.submitVetoAlert(2002L)
            waitUntil { resolvedDecisions.any { it.startsWith("2002:") } }
            assertNull(vm.uiState.value.activeCircleChallenge)
            assertTrue(resolvedDecisions.first { it.startsWith("2002:") }.contains("\"decision\":\"VETOED\""))
            assertTrue(2002L in clearedIds)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun x402Approval_updatesRealTxHashDedupesFeedAndClearsFakeSeed1042InLiveMode() {
        val payTo = "0xe36aefb7520fffb84ab14db4284670850da3a179"
        val ownerAddr = "0x5e41130e512f5937806803fdb5076d2efe85d374"
        val realTx = "0x" + "ab".repeat(32)
        val pendingCalls = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            ex.respondJson(200, """{"ok":true,"apiKey":true,"entitySecret":true,"appId":"app-x","guard":"${ArcConfig.AGENT_GUARD_ADDRESS}","watcher":{"running":true,"head":"77843500","cursor":"77843501","behind":"0"}}""")
        }
        server.createContext("/auth/login") { ex ->
            ex.respondJson(200, """{"token":"tok-fresh","userId":"arcguard-u"}""")
        }
        server.createContext("/owner/session") { ex ->
            ex.respondJson(200, """{"userToken":"ut","encryptionKey":"ek","appId":"app-x","walletId":"w1","walletAddress":"$ownerAddr"}""")
        }
        server.createContext("/guardian") { ex ->
            ex.respondJson(200, """{"walletId":"wg","address":"$payTo","bound":false}""")
        }
        server.createContext("/agents") { ex ->
            ex.respondJson(200, """[{"walletId":"wa","address":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","name":"Codex-x402-Agent"}]""")
        }
        server.createContext("/feed/recent") { ex -> ex.respondJson(200, "[]") }
        server.createContext("/x402/approvals/pending") { ex ->
            val n = pendingCalls.incrementAndGet()
            if (n == 1) {
                ex.respondJson(200, "[]")
            } else {
                val exp = System.currentTimeMillis() + 600_000L
                ex.respondJson(200, """[{"id":2010,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.perplexity.ai","resource":"/x402/resource/arc-market-intel","description":"Arc Market Intel","amountMicro":"850000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"PENDING","createdAt":1700000000000,"expiresAt":$exp}]""")
            }
        }
        server.createContext("/owner/execute") { ex ->
            ex.respondJson(200, """{"challengeId":"ch-2010","userToken":"ut","encryptionKey":"ek","appId":"app-x"}""")
        }
        server.createContext("/x402/approvals/2010/resolve") { ex ->
            ex.respondJson(200, """{"id":2010,"source":"x402","agentName":"Codex-x402-Agent","agentAddress":"0xc930dca4e320ec7b5d51d4f56e68a04bf6bdb38b","host":"api.perplexity.ai","resource":"/x402/resource/arc-market-intel","description":"Arc Market Intel","amountMicro":"850000","payTo":"$payTo","requiresBiometric":true,"reason":"x402 Purchase","status":"APPROVED","createdAt":1700000000000,"expiresAt":9999999999999,"txHash":"$realTx"}""")
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val snapshots = CopyOnWriteArrayList<VetoWidgetSnapshot>()
            val bridge = object : VetoDeviceBridge {
                override fun onApprovalAlertRaised(alert: GuardrailAlert) = Unit
                override fun onApprovalAlertCleared(requestId: Long) = Unit
                override fun onStateSnapshotUpdated(snapshot: VetoWidgetSnapshot) { snapshots.add(snapshot) }
            }
            val bio = FakeBiometricAuthenticator(nextResult = BiometricAuthResult.Success)
            val prefs = InMemoryVetoPreferences(onboardingCompleted = true, backendBaseUrl = baseUrl, demoMode = false, ownerAddress = ownerAddr)
            val vm = createViewModel(preferences = prefs)
            vm.attachBiometricAuthenticator(bio)
            vm.attachDeviceBridge(bridge)
            vm.toggleLiveStream()

            // 1. Live connect with 0 pending approvals MUST clear fake seeded alert #1042, fake seed feed, and fake $1.42 spend
            vm.connectLiveBackend(silent = false)
            waitUntil { vm.uiState.value.backendState.connected }
            assertTrue("Seeded demo alert #1042 must be cleared in live mode", vm.uiState.value.pulse.alerts.isEmpty())
            assertTrue("Seeded demo feed must be cleared in live mode", vm.uiState.value.pulse.feed.isEmpty())
            assertEquals("Seeded fake $1.42 spend must reset to $0.00 in live mode", Usdc.ZERO, vm.uiState.value.pulse.spentToday)
            assertEquals(IslandState.CALM, vm.uiState.value.pulse.island)
            assertEquals(0, snapshots.last().alertCount)
            assertEquals("$0.00", snapshots.last().spentDisplay)
            assertEquals(100, snapshots.last().runwayRemainingPercent)

            // 2. showNotice must NOT append 'copied to clipboard'
            vm.showNotice("Test alert sent to notification shade")
            assertEquals("Test alert sent to notification shade", vm.uiState.value.statusNotice)

            // 3. Approve live x402 request #2010 -> feed uses unified x402-approved-2010 ID and updates real 66-char txHash
            val spentBefore = vm.uiState.value.pulse.spentToday
            vm.connectLiveBackend(silent = false)
            waitUntil { vm.uiState.value.pulse.alerts.any { it.requestId == 2010L } }
            vm.submitApproveAlert(2010L)
            waitUntil { vm.uiState.value.activeCircleChallenge?.challengeId == "ch-2010" }
            vm.onCircleChallengeOutcome(CircleChallengeOutcome.Completed("COMPLETE", "CONTRACT_EXECUTION", ""))

            waitUntil { vm.uiState.value.lastSignedTx?.txHash == realTx }
            val feedMatches = vm.uiState.value.pulse.feed.filter { it.id == "x402-approved-2010" }
            assertEquals("Expected single unified feed entry for x402 approval", 1, feedMatches.size)
            assertEquals(realTx, feedMatches.first().txHash)
            assertEquals(spentBefore + Usdc.fromDollars("0.85"), vm.uiState.value.pulse.spentToday)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun backendClient_withFreshSessionRecoversFromHttp401ExpiredToken() = runBlocking {
        val loginCalls = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/login") { ex ->
            loginCalls.incrementAndGet()
            ex.respondJson(200, """{"token":"tok-renewed","userId":"arcguard-dev"}""")
        }
        server.createContext("/x402/approvals/pending") { ex ->
            if (ex.requestHeaders.getFirst("Authorization") != "Bearer tok-renewed") {
                ex.respondJson(401, """{"error":"Invalid or expired session"}""")
            } else {
                ex.respondJson(200, "[]")
            }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            var storedToken: String? = "tok-expired-24h"
            val client = VetoBackendClient()
            val res = client.withFreshSession(
                baseUrl = baseUrl,
                deviceId = "veto-test-device-1",
                cachedToken = { storedToken },
                saveToken = { storedToken = it },
            ) { tok ->
                client.pendingApprovals(baseUrl, tok)
            }
            assertTrue("Expected 401 auto-refresh to succeed", res.isSuccess)
            assertEquals("tok-renewed", storedToken)
            assertEquals(1, loginCalls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun notificationTitleLeadsWithAmountAndBridgeNotifiesOnDemoModeAndUrlChanges() {
        // Amount must appear at the start of biometric notification title so Android heads-up never clips it
        val bioTitle = VetoNotificationHelper.formatApprovalNotificationTitle("$0.85 USDC", requiresBiometric = true)
        assertTrue("Biometric title must start with USDC amount, got: $bioTitle", bioTitle.startsWith("$0.85 USDC"))
        assertTrue("Biometric title should stay compact for heads-up banners", bioTitle.length <= 24)
        val stdTitle = VetoNotificationHelper.formatApprovalNotificationTitle("$0.85 USDC", requiresBiometric = false)
        assertEquals("Approve $0.85 USDC", stdTitle)

        // Toggling demoMode and updating backend URL must notify deviceBridge immediately so VetoMonitorService syncs
        val demoChanges = CopyOnWriteArrayList<Boolean>()
        val configChanges = AtomicInteger(0)
        val bridge = object : VetoDeviceBridge {
            override fun onApprovalAlertRaised(alert: GuardrailAlert) = Unit
            override fun onApprovalAlertCleared(requestId: Long) = Unit
            override fun onStateSnapshotUpdated(snapshot: VetoWidgetSnapshot) = Unit
            override fun onDemoModeChanged(demoMode: Boolean) { demoChanges.add(demoMode) }
            override fun onBackendConfigChanged() { configChanges.incrementAndGet() }
        }
        val prefs = InMemoryVetoPreferences(onboardingCompleted = true, demoMode = true, backendBaseUrl = "http://127.0.0.1:1")
        val vm = createViewModel(preferences = prefs)
        vm.attachDeviceBridge(bridge)

        vm.toggleDemoMode() // true -> false (Live)
        vm.toggleDemoMode() // false -> true (Demo)
        assertEquals(listOf(false, true), demoChanges.toList())

        vm.updateBackendBaseUrl("http://127.0.0.1:1")
        assertEquals(1, configChanges.get())
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            testDispatcher.scheduler.advanceTimeBy(100L)
            testDispatcher.scheduler.runCurrent()
            if (predicate()) return
            Thread.sleep(15L)
        }
        testDispatcher.scheduler.runCurrent()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    private fun com.sun.net.httpserver.HttpExchange.respondJson(status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
