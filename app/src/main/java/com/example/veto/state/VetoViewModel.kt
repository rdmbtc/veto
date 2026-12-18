package com.example.veto.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.veto.model.Agent
import com.example.veto.model.AgentRules
import com.example.veto.model.AgentStatus
import com.example.veto.model.ApprovalProgressState
import com.example.veto.model.ApprovalStep
import com.example.veto.model.BackendConnectionState
import com.example.veto.model.CircleChallengeOutcome
import com.example.veto.model.DailyRunwayMetrics
import com.example.veto.model.DailySpendDay
import com.example.veto.model.FeedEventPair
import com.example.veto.model.FeedItem
import com.example.veto.model.GlobalRules
import com.example.veto.model.GuardrailAlert
import com.example.veto.model.GuardrailEngine
import com.example.veto.model.GuardrailTier
import com.example.veto.model.GuardrailVerdict
import com.example.veto.model.IslandState
import com.example.veto.model.Network
import com.example.veto.model.PaymentKind
import com.example.veto.model.PendingCircleChallenge
import com.example.veto.model.PulseState
import com.example.veto.model.RpcSyncInfo
import com.example.veto.model.SandboxResult
import com.example.veto.model.SandboxVerdictKind
import com.example.veto.model.SignedTransactionRecord
import com.example.veto.model.X402FeedSimulator
import com.example.veto.security.BiometricAuthResult
import com.example.veto.security.BiometricAuthenticator
import com.example.veto.security.BiometricCapability
import com.example.veto.web3.AgentGuardAbi
import com.example.veto.web3.ArcConfig
import com.example.veto.web3.ArcRpcClient
import com.example.veto.web3.BackendApiException
import com.example.veto.web3.BackendFeedEvent
import com.example.veto.web3.BackendLiveEvent
import com.example.veto.web3.BackendPendingApproval
import com.example.veto.web3.Domains
import com.example.veto.web3.Keccak256
import com.example.veto.web3.Usdc
import com.example.veto.web3.VetoBackendClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class VetoUiState(
    val pulse: PulseState = defaultPulseState(),
    val agents: List<Agent> = defaultAgents(),
    val rules: GlobalRules = GlobalRules(),
    val selectedGuardrailTier: GuardrailTier = GuardrailTier.BALANCED,
    val selectedPulseFilter: String = PULSE_FILTER_ALL,
    val selectedNetwork: Network = Network.ARC_TESTNET,
    val displayName: String = InMemoryVetoPreferences.DEFAULT_DISPLAY_NAME,
    val ownerAddress: String = DEFAULT_OWNER_ADDRESS,
    val guardianAddress: String = DEFAULT_GUARDIAN_ADDRESS,
    val demoMode: Boolean = ArcConfig.DEMO_MODE,
    val onboardingCompleted: Boolean = true,
    val biometricGateEnabled: Boolean = true,
    val biometricCapability: BiometricCapability = BiometricCapability.UNAVAILABLE,
    val liveStreamEnabled: Boolean = true,
    val pushAlertsEnabled: Boolean = true,
    val notificationsPermissionGranted: Boolean = true,
    val lastSandboxResult: SandboxResult? = null,
    val rpcSyncInfo: RpcSyncInfo = RpcSyncInfo(),
    val backendState: BackendConnectionState = BackendConnectionState(),
    val signingStatus: String? = null,
    val activeCircleChallenge: PendingCircleChallenge? = null,
    val lastSignedTx: SignedTransactionRecord? = null,
    val approvalProgress: ApprovalProgressState? = null,
    val focusedApprovalRequestId: Long? = null,
    val spendHistory: List<DailySpendDay> = defaultSpendHistory(),
    val statusNotice: String? = null,
) {
    val totalCallsToday: Int
        get() = agents.sumOf { it.callsToday }

    val effectiveVaultBalance: Usdc
        get() = if (!demoMode && rpcSyncInfo.onChainVaultBalance != null) {
            rpcSyncInfo.onChainVaultBalance
        } else {
            pulse.vaultBalance
        }

    val effectiveDisplayBalance: Usdc
        get() = when {
            !demoMode && rpcSyncInfo.onChainVaultBalance != null && rpcSyncInfo.onChainVaultBalance.micro > 0L ->
                rpcSyncInfo.onChainVaultBalance
            !demoMode && rpcSyncInfo.onChainOwnerUsdc != null && rpcSyncInfo.onChainOwnerUsdc.micro > 0L ->
                rpcSyncInfo.onChainOwnerUsdc
            else -> pulse.vaultBalance
        }

    val dailyRunwayMetrics: DailyRunwayMetrics
        get() {
            val budgetRem = if (pulse.frozen) 0f else (1f - pulse.budgetUtilization).coerceIn(0f, 1f)
            val targetReserveMicro = (pulse.dailyBudget.micro * 5L).coerceAtLeast(1_000_000L)
            val liquidity = (effectiveDisplayBalance.micro.toFloat() / targetReserveMicro.toFloat()).coerceIn(0f, 1f)
            val safety = if (pulse.frozen) {
                1f
            } else {
                val whitelistScore = if (rules.whitelistEnforced) 0.35f else 0.12f
                val bioScore = if (biometricGateEnabled) 0.35f else 0.12f
                val agentScore = if (agents.none { it.status == AgentStatus.LIMIT_HIT }) 0.15f else 0.05f
                val alertScore = when {
                    pulse.alerts.isEmpty() -> 0.15f
                    pulse.alerts.size == 1 -> 0.08f
                    else -> 0.03f
                }
                (whitelistScore + bioScore + agentScore + alertScore).coerceIn(0.10f, 1f)
            }
            return DailyRunwayMetrics(
                budgetRemainingFraction = budgetRem,
                vaultLiquidityFraction = liquidity,
                safetyScoreFraction = safety,
            )
        }

    val selectedFilterAgent: Agent?
        get() = when (selectedPulseFilter) {
            PULSE_FILTER_ALL, PULSE_FILTER_ALERTS -> null
            else -> agents.firstOrNull { it.address.equals(selectedPulseFilter, ignoreCase = true) }
                ?: agents.firstOrNull { it.name == selectedPulseFilter }
        }

    val filteredFeed: List<FeedItem>
        get() = when (selectedPulseFilter) {
            PULSE_FILTER_ALL -> pulse.feed
            PULSE_FILTER_ALERTS -> pulse.feed.filter {
                it.kind == PaymentKind.SETTLEMENT || pulse.alerts.any { alert -> alert.host == it.host }
            }
            else -> {
                val target = selectedFilterAgent
                if (target != null) {
                    pulse.feed.filter { item ->
                        if (item.agentAddress.isNotEmpty()) {
                            item.agentAddress.equals(target.address, ignoreCase = true)
                        } else {
                            item.agentName == target.name
                        }
                    }
                } else {
                    emptyList()
                }
            }
        }

    val filteredAlerts: List<GuardrailAlert>
        get() = when (selectedPulseFilter) {
            PULSE_FILTER_ALL, PULSE_FILTER_ALERTS -> pulse.alerts
            else -> {
                val target = selectedFilterAgent
                if (target != null) {
                    pulse.alerts.filter { it.agentAddress.equals(target.address, ignoreCase = true) }
                } else {
                    emptyList()
                }
            }
        }

    val selectedFilterCallsToday: Int
        get() = selectedFilterAgent?.callsToday ?: totalCallsToday

    val selectedFilterSpendByHour: List<Usdc>
        get() = selectedFilterAgent?.spendByHour ?: pulse.spendByHour

    val selectedFilterSpent: Usdc
        get() = selectedFilterAgent?.spentToday ?: pulse.spentToday

    val selectedFilterBudget: Usdc
        get() = selectedFilterAgent?.rules?.dailyBudget ?: pulse.dailyBudget

    val selectedFilterBudgetProgress: Float
        get() {
            val budget = selectedFilterBudget.micro
            if (budget <= 0L) return 0f
            return (selectedFilterSpent.micro.toFloat() / budget.toFloat()).coerceIn(0f, 1f)
        }

    companion object {
        const val PULSE_FILTER_ALL = "ALL"
        const val PULSE_FILTER_ALERTS = "ALERTS"
        const val DEFAULT_OWNER_ADDRESS = "0x7a3F2c9d41b8E6A05c9F1d3B7e2C4A8f6D105bE9"
        const val DEFAULT_GUARDIAN_ADDRESS = "0x91dE4a0B2c84F3A71E09a4B62fC3188dE40A7c12"

        private val SEED_HOURLY_SCRAPER = listOf(
            22_000L, 38_000L, 45_000L, 30_000L, 62_000L, 74_000L,
            51_000L, 28_000L, 34_000L, 82_000L, 90_000L, 64_000L,
            40_000L, 49_000L, 72_000L, 88_000L, 61_000L, 44_000L,
            35_000L, 58_000L, 79_000L, 66_000L, 53_000L, 70_000L,
        ).map { Usdc(it) }

        private val SEED_HOURLY_TRADER = listOf(
            8_000L, 12_000L, 18_000L, 10_000L, 25_000L, 16_000L,
            9_000L, 14_000L, 21_000L, 30_000L, 22_000L, 15_000L,
            11_000L, 19_000L, 27_000L, 18_000L, 13_000L, 24_000L,
            16_000L, 20_000L, 29_000L, 17_000L, 14_000L, 22_000L,
        ).map { Usdc(it) }

        private val SEED_HOURLY_PULSE = SEED_HOURLY_SCRAPER.zip(SEED_HOURLY_TRADER) { a, b -> a + b }

        fun defaultAgents(): List<Agent> {
            val baseRules = GlobalRules().toAgentRules()
            return listOf(
                Agent(
                    address = "0xA11ce00000000000000000000000000000000001",
                    name = "Scraper-01",
                    walletId = "w-arc-scraper-01",
                    roleTag = "Web Intelligence",
                    enabled = true,
                    rules = baseRules.copy(autoApproveBelow = Usdc.fromDollars("0.50")),
                    spentToday = Usdc.fromDollars("1.12"),
                    callsToday = 148,
                    totalSpent = Usdc.fromDollars("9.40"),
                    status = AgentStatus.LIVE,
                    spendByHour = SEED_HOURLY_SCRAPER,
                    apisPaid = linkedMapOf(
                        "api.firecrawl.dev" to Usdc.fromDollars("0.62"),
                        "api.perplexity.ai" to Usdc.fromDollars("0.50"),
                    ),
                ),
                Agent(
                    address = "0xB0b0000000000000000000000000000000000002",
                    name = "Trader-02",
                    walletId = "w-arc-trader-02",
                    roleTag = "Market Signals",
                    enabled = true,
                    rules = baseRules,
                    spentToday = Usdc.fromDollars("0.30"),
                    callsToday = 61,
                    totalSpent = Usdc.fromDollars("3.10"),
                    status = AgentStatus.LIVE,
                    spendByHour = SEED_HOURLY_TRADER,
                    apisPaid = linkedMapOf(
                        "api.coingecko.com" to Usdc.fromDollars("0.30"),
                    ),
                ),
            )
        }

        fun defaultPulseState(): PulseState {
            val now = System.currentTimeMillis()
            val seedAlert = GuardrailAlert(
                requestId = 1042L,
                agentName = "Scraper-01",
                agentAddress = "0xA11ce00000000000000000000000000000000001",
                host = "api.firecrawl.dev",
                amount = Usdc.fromDollars("0.85"),
                limit = Usdc.fromDollars("0.50"),
                requiresBiometric = false,
                expiresAtMs = now + 3_600_000L,
                reason = "Exceeds $0.50 auto-approve",
            )
            val seedFeed = listOf(
                FeedItem(
                    id = "seed-1",
                    agentName = "Scraper-01",
                    host = "api.perplexity.ai",
                    label = "Perplexity API",
                    kind = PaymentKind.X402,
                    amount = Usdc(4_000L),
                    timestampMs = now - 12_000L,
                    agentAddress = "0xA11ce00000000000000000000000000000000001",
                ),
                FeedItem(
                    id = "seed-2",
                    agentName = "Scraper-01",
                    host = "arc.testnet",
                    label = "Arc Settlement",
                    kind = PaymentKind.SETTLEMENT,
                    amount = Usdc(100L),
                    timestampMs = now - 12_000L,
                    txHash = "0x8c1e9f0a4b217d63",
                    agentAddress = "0xA11ce00000000000000000000000000000000001",
                ),
                FeedItem(
                    id = "seed-3",
                    agentName = "Trader-02",
                    host = "api.coingecko.com",
                    label = "CoinGecko Data",
                    kind = PaymentKind.X402,
                    amount = Usdc(1_500L),
                    timestampMs = now - 38_000L,
                    agentAddress = "0xB0b0000000000000000000000000000000000002",
                ),
                FeedItem(
                    id = "seed-4",
                    agentName = "Scraper-01",
                    host = "api.firecrawl.dev",
                    label = "Firecrawl Scrape",
                    kind = PaymentKind.X402,
                    amount = Usdc(2_500L),
                    timestampMs = now - 64_000L,
                    agentAddress = "0xA11ce00000000000000000000000000000000001",
                ),
            )
            return PulseState(
                vaultBalance = Usdc.fromDollars("42.80"),
                spentToday = Usdc.fromDollars("1.42"),
                dailyBudget = GlobalRules().dailyBudget,
                frozen = false,
                liveAgents = 2,
                finalityMs = 420L,
                blockNumber = 849_214L,
                island = IslandState.LIMIT_HIT,
                alerts = listOf(seedAlert),
                feed = seedFeed,
                spendByHour = SEED_HOURLY_PULSE,
            )
        }

        private val SEED_HISTORY_MICRO = longArrayOf(
            0L, 420_000L, 1_180_000L, 640_000L, 2_350_000L, 890_000L, 0L,
            310_000L, 1_650_000L, 2_820_000L, 940_000L, 1_240_000L, 520_000L, 180_000L,
            760_000L, 2_140_000L, 3_620_000L, 1_480_000L, 880_000L, 410_000L, 0L,
            950_000L, 1_890_000L, 2_640_000L, 1_120_000L, 3_150_000L, 1_760_000L, 1_420_000L,
        )

        private val SEED_HISTORY_CALLS = intArrayOf(
            0, 62, 168, 94, 312, 128, 0,
            45, 224, 385, 134, 176, 78, 28,
            110, 294, 462, 205, 122, 58, 0,
            138, 256, 344, 158, 418, 232, 209,
        )

        private val SEED_HISTORY_HOSTS = arrayOf(
            "api.perplexity.ai",
            "api.firecrawl.dev",
            "api.coingecko.com",
        )

        fun defaultSpendHistory(
            nowMs: Long = System.currentTimeMillis(),
            todaySpent: Usdc = Usdc.fromDollars("1.42"),
            todayCalls: Int = 209,
        ): List<DailySpendDay> {
            val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val monthFmt = SimpleDateFormat("MMM", Locale.US)
            val weekdayFmt = SimpleDateFormat("EEE", Locale.US)
            val totalDays = 28
            return List(totalDays) { index ->
                val daysAgo = (totalDays - 1) - index
                val cal = Calendar.getInstance(Locale.US).apply {
                    timeInMillis = nowMs
                    add(Calendar.DAY_OF_YEAR, -daysAgo)
                }
                val isToday = daysAgo == 0
                val micro = if (isToday) todaySpent.micro else SEED_HISTORY_MICRO[index]
                val calls = if (isToday) todayCalls else SEED_HISTORY_CALLS[index]
                DailySpendDay(
                    dayKey = dayKeyFmt.format(cal.time),
                    dayOfMonth = cal.get(Calendar.DAY_OF_MONTH),
                    monthShort = monthFmt.format(cal.time),
                    weekdayShort = weekdayFmt.format(cal.time),
                    spent = Usdc(micro.coerceAtLeast(0L)),
                    calls = calls.coerceAtLeast(0),
                    topHost = if (calls == 0) "No activity" else SEED_HISTORY_HOSTS[index % SEED_HISTORY_HOSTS.size],
                    isToday = isToday,
                )
            }
        }
    }
}

interface VetoDeviceBridge {
    fun onApprovalAlertRaised(alert: GuardrailAlert)
    fun onApprovalAlertCleared(requestId: Long)
    fun onStateSnapshotUpdated(snapshot: VetoWidgetSnapshot)
    fun onDemoModeChanged(demoMode: Boolean) {}
    fun onBackendConfigChanged() {}
}

class VetoViewModel(
    initialState: VetoUiState = VetoUiState(),
    private val enableAutoFeed: Boolean = true,
    private val engine: GuardrailEngine = GuardrailEngine(),
    private val simulator: X402FeedSimulator = X402FeedSimulator(),
    private val rpcClient: ArcRpcClient = ArcRpcClient(),
    private val backendClient: VetoBackendClient = VetoBackendClient(),
    private val preferences: VetoPreferences = InMemoryVetoPreferences(
        onboardingCompleted = initialState.onboardingCompleted,
        demoMode = initialState.demoMode,
    ),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        initialState.copy(
            onboardingCompleted = preferences.onboardingCompleted,
            demoMode = preferences.demoMode,
            displayName = preferences.displayName,
            ownerAddress = preferences.ownerAddress ?: initialState.ownerAddress,
            backendState = initialState.backendState.copy(
                baseUrl = preferences.backendBaseUrl,
                statusLabel = if (preferences.demoMode) "Offline Simulation Mode" else "Connecting to wallet service…",
            ),
        )
    )
    val uiState: StateFlow<VetoUiState> = _uiState.asStateFlow()

    private var feedJob: Job? = null
    private var sseJob: Job? = null
    private var connectJob: Job? = null
    private var heartbeatJob: Job? = null
    private var burstJob: Job? = null
    private var approvalProgressJob: Job? = null
    private var nextRequestSeq = 1043L
    private var biometricAuthenticator: BiometricAuthenticator? = null
    private var deviceBridge: VetoDeviceBridge? = null
    private var pendingCommitAction: ((CircleChallengeOutcome.Completed) -> Unit)? = null
    private var pendingBoundGuardian: Pair<String, Long>? = null
    private val notifiedAlertIds = mutableSetOf<Long>()

    init {
        if (enableAutoFeed) {
            startBackgroundLoops()
            if (!preferences.demoMode) {
                connectLiveBackend(silent = true)
                syncArcTestnetRpc(silent = true)
            }
        }
    }

    fun attachBiometricAuthenticator(authenticator: BiometricAuthenticator?) {
        biometricAuthenticator = authenticator
        refreshBiometricCapability()
    }

    fun attachDeviceBridge(bridge: VetoDeviceBridge?) {
        deviceBridge = bridge
        if (bridge != null) {
            publishWidgetSnapshot(_uiState.value)
        }
    }

    fun openPendingApprovalFromNotification(requestId: Long) {
        if (requestId <= 0L) return
        _uiState.update { it.copy(focusedApprovalRequestId = requestId) }
        if (!_uiState.value.demoMode && _uiState.value.pulse.alerts.none { it.requestId == requestId }) {
            connectLiveBackend(silent = true)
        }
    }

    fun clearFocusedApprovalRequest() {
        _uiState.update { it.copy(focusedApprovalRequestId = null) }
    }

    private fun publishWidgetSnapshot(state: VetoUiState) {
        val bridge = deviceBridge ?: return
        val realAlerts = if (state.demoMode) {
            state.pulse.alerts
        } else {
            state.pulse.alerts.filterNot { it.requestId == 1042L && it.source == "local" }
        }
        val topAlert = realAlerts.firstOrNull()
        val displayBal = state.effectiveDisplayBalance.format()
        bridge.onStateSnapshotUpdated(
            VetoWidgetSnapshot(
                balanceDisplay = displayBal,
                spentDisplay = state.pulse.spentToday.format(),
                budgetDisplay = state.pulse.dailyBudget.format(showCents = false),
                runwayRemainingPercent = state.dailyRunwayMetrics.budgetRemainingPercent,
                liveAgents = state.pulse.liveAgents,
                frozen = state.pulse.frozen,
                alertCount = realAlerts.size,
                topAlertId = topAlert?.requestId,
                topAlertAgent = topAlert?.agentName,
                topAlertHost = topAlert?.host,
                topAlertAmount = topAlert?.amount?.format(),
                topAlertReason = topAlert?.description?.takeIf { it.isNotBlank() } ?: topAlert?.reason,
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    fun refreshBiometricCapability() {
        val cap = biometricAuthenticator?.checkCapability() ?: BiometricCapability.UNAVAILABLE
        _uiState.update { it.copy(biometricCapability = cap) }
    }

    fun updateNotificationPermission(granted: Boolean) {
        _uiState.update { it.copy(notificationsPermissionGranted = granted) }
    }

    fun completeOnboarding() {
        preferences.onboardingCompleted = true
        _uiState.update { it.copy(onboardingCompleted = true) }
    }

    fun replayOnboarding() {
        preferences.onboardingCompleted = false
        _uiState.update { it.copy(onboardingCompleted = false) }
    }

    /**
     * Updates the user's personalized display name and persists it across restarts.
     * Truncates by Unicode code points so emoji/surrogate pairs are never split in half.
     */
    fun updateDisplayName(rawName: String): Result<String> {
        val cleaned = rawName.trim()
            .replace(Regex("\\s+"), " ")
            .takeCodePoints(AndroidVetoPreferences.MAX_DISPLAY_NAME_LENGTH)
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a display name"))
        }
        preferences.displayName = cleaned
        _uiState.update {
            it.copy(
                displayName = cleaned,
                statusNotice = "Profile name updated to $cleaned",
            )
        }
        return Result.success(cleaned)
    }

    private fun String.takeCodePoints(maxCodePoints: Int): String {
        if (maxCodePoints <= 0 || isEmpty()) return ""
        var offset = 0
        var count = 0
        while (offset < length && count < maxCodePoints) {
            offset += Character.charCount(codePointAt(offset))
            count++
        }
        return substring(0, offset)
    }

    fun dismissApprovalProgress() {
        approvalProgressJob?.cancel()
        _uiState.update { it.copy(approvalProgress = null) }
    }

    private fun startDemoApprovalProgress(alert: GuardrailAlert, txHash: String?) {
        approvalProgressJob?.cancel()
        val finality = _uiState.value.pulse.finalityMs
        _uiState.update {
            it.copy(
                approvalProgress = ApprovalProgressState(
                    requestId = alert.requestId,
                    agentName = alert.agentName,
                    host = Domains.normalize(alert.host),
                    amount = alert.amount,
                    currentStepIndex = 0,
                    txHash = txHash,
                    finalityMs = finality,
                ),
            )
        }
        approvalProgressJob = viewModelScope.launch {
            val stepDelays = longArrayOf(340L, 380L, 420L, 360L)
            for (stepIdx in 1..ApprovalStep.entries.size) {
                delay(stepDelays[stepIdx - 1])
                _uiState.update { cur ->
                    val progress = cur.approvalProgress ?: return@update cur
                    if (progress.requestId != alert.requestId) return@update cur
                    cur.copy(approvalProgress = progress.copy(currentStepIndex = stepIdx))
                }
            }
            delay(5_000L)
            _uiState.update { cur ->
                if (cur.approvalProgress?.requestId == alert.requestId) {
                    cur.copy(approvalProgress = null)
                } else {
                    cur
                }
            }
        }
    }

    private fun finishLiveApprovalProgress(requestId: Long, txHash: String?) {
        approvalProgressJob?.cancel()
        _uiState.update { cur ->
            val progress = cur.approvalProgress ?: return@update cur
            if (progress.requestId != requestId) return@update cur
            cur.copy(
                approvalProgress = progress.copy(
                    currentStepIndex = ApprovalStep.entries.size,
                    txHash = txHash ?: progress.txHash,
                    failedMessage = null,
                ),
            )
        }
        approvalProgressJob = viewModelScope.launch {
            delay(12_000L)
            _uiState.update { cur ->
                if (cur.approvalProgress?.requestId == requestId) {
                    cur.copy(approvalProgress = null)
                } else {
                    cur
                }
            }
        }
    }

    private fun startBackgroundLoops() {
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            simulator.streamPairs {
                val state = _uiState.value
                // Only produce simulated background micropayments when in Offline Simulation Mode
                if (!state.demoMode || !state.liveStreamEnabled || state.pulse.frozen) {
                    null
                } else {
                    state.agents.filter { it.enabled && it.status == AgentStatus.LIVE }
                        .randomOrNull()?.let { it.name to it.address }
                }
            }.collect { pair ->
                val state = _uiState.value
                if (state.demoMode && state.liveStreamEnabled) {
                    ingestFeedPair(pair)
                }
            }
        }

        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (true) {
                delay(4_500L)
                _uiState.update { s ->
                    if (!s.demoMode && s.rpcSyncInfo.syncedBlock != null) {
                        s
                    } else {
                        val nextLatency = 385L + (System.nanoTime() % 75L)
                        s.copy(
                            pulse = s.pulse.copy(
                                finalityMs = nextLatency,
                                blockNumber = s.pulse.blockNumber + 1L,
                            ),
                        )
                    }
                }
            }
        }
    }

    // ---- Live Backend, Circle W3S Signing & System BiometricPrompt -------------------------

    fun updateBackendBaseUrl(rawUrl: String) {
        val normalized = VetoBackendClient.normalizeBaseUrl(rawUrl)
        preferences.backendBaseUrl = normalized
        preferences.sessionToken = null
        _uiState.update {
            it.copy(
                backendState = it.backendState.copy(
                    baseUrl = normalized,
                    connected = false,
                    sseConnected = false,
                    statusLabel = "Connecting to $normalized…",
                ),
                statusNotice = "Backend URL updated · Reconnecting…",
            )
        }
        connectLiveBackend(silent = false)
        deviceBridge?.onBackendConfigChanged()
    }

    fun connectLiveBackend(silent: Boolean = false) {
        if (silent && connectJob?.isActive == true) return
        connectJob?.cancel()
        val initialBaseUrl = preferences.backendBaseUrl
        _uiState.update {
            it.copy(
                backendState = it.backendState.copy(
                    baseUrl = initialBaseUrl,
                    connecting = true,
                    firewallBlocked = false,
                    statusLabel = "Connecting to $initialBaseUrl…",
                ),
            )
        }
        connectJob = viewModelScope.launch {
            var baseUrl = initialBaseUrl
            var healthRes = backendClient.health(baseUrl)
            if (healthRes.isFailure) {
                val firstErr = healthRes.exceptionOrNull()
                val fallbacks = fallbackBackendUrls(baseUrl)
                if (fallbacks.isNotEmpty() && !isAppFirewallBlocked(firstErr)) {
                    for (candidate in fallbacks) {
                        val altRes = backendClient.health(candidate)
                        if (altRes.isSuccess) {
                            baseUrl = candidate
                            preferences.backendBaseUrl = candidate
                            preferences.sessionToken = null
                            healthRes = altRes
                            break
                        }
                    }
                }
            }
            val health = healthRes.getOrElse { err ->
                sseJob?.cancel()
                val firewallBlocked = isAppFirewallBlocked(err)
                val friendlyErr = formatNetworkError(err)
                _uiState.update { cur ->
                    cur.copy(
                        backendState = cur.backendState.copy(
                            baseUrl = baseUrl,
                            connecting = false,
                            connected = false,
                            sseConnected = false,
                            firewallBlocked = firewallBlocked,
                            statusLabel = friendlyErr,
                        ),
                        statusNotice = if (silent) cur.statusNotice else friendlyErr,
                    )
                }
                return@launch
            }

            val token = ensureSessionToken(baseUrl).getOrElse { err ->
                val friendlyErr = formatNetworkError(err)
                _uiState.update { cur ->
                    cur.copy(
                        backendState = cur.backendState.copy(
                            baseUrl = baseUrl,
                            connecting = false,
                            connected = true,
                            apiKeyReady = health.apiKey,
                            entitySecretReady = health.entitySecret,
                            watcherRunning = health.watcherRunning,
                            watcherHead = health.watcherHead,
                            firewallBlocked = false,
                            statusLabel = "Auth failed · $friendlyErr",
                        ),
                        statusNotice = if (silent) cur.statusNotice else "Backend login failed",
                    )
                }
                return@launch
            }

            var ownerWalletId: String? = null
            var ownerWalletAddr: String? = null
            var setupPending = false
            if (health.apiKey) {
                withAutoAuth(baseUrl, token) { authToken ->
                    backendClient.ownerSession(baseUrl, authToken)
                }.onSuccess { session ->
                    ownerWalletId = session.walletId
                    ownerWalletAddr = session.walletAddress
                    setupPending = session.walletAddress == null && session.challengeId != null
                    if (!session.walletAddress.isNullOrBlank()) {
                        preferences.ownerAddress = session.walletAddress
                    }
                }
            }

            val guardianInfo = if (health.apiKey && health.entitySecret) {
                withAutoAuth(baseUrl, token) { authToken ->
                    backendClient.guardian(baseUrl, authToken)
                }.getOrNull()
            } else {
                null
            }
            val guardianAddr = guardianInfo?.address

            val liveAgents = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.listAgents(baseUrl, authToken)
            }.getOrNull()

            val recentEvents = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.recentFeed(baseUrl, authToken)
            }.getOrNull()

            val liveApprovals = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.pendingApprovals(baseUrl, authToken)
            }.getOrNull()

            if (_uiState.value.demoMode) return@launch

            _uiState.update { cur ->
                val mergedAgents = if (!liveAgents.isNullOrEmpty()) {
                    val existingByAddr = cur.agents.associateBy { it.address.lowercase() }
                    val backendAgents = liveAgents.map { rec ->
                        existingByAddr[rec.address.lowercase()] ?: Agent(
                            address = rec.address,
                            name = rec.name,
                            walletId = rec.walletId,
                            roleTag = "Protected AI Agent",
                            enabled = true,
                            rules = cur.rules.toAgentRules(),
                            spentToday = Usdc.ZERO,
                            callsToday = 0,
                            totalSpent = Usdc.ZERO,
                            status = if (cur.pulse.frozen) AgentStatus.FROZEN else AgentStatus.LIVE,
                            spendByHour = List(24) { Usdc.ZERO },
                            apisPaid = emptyMap(),
                        )
                    }
                    backendAgents
                } else {
                    cur.agents
                }

                val hadSeededDemo = cur.pulse.feed.any { it.id.startsWith("seed-") }
                val existingRealFeed = cur.pulse.feed.filterNot { it.id.startsWith("seed-") }
                val mergedFeed = if (!recentEvents.isNullOrEmpty()) {
                    (recentEvents.map { it.toFeedItem() } + existingRealFeed)
                        .distinctBy { it.id }
                        .take(60)
                } else {
                    existingRealFeed
                }

                val dayStartMs = Calendar.getInstance(Locale.US).apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val todayLiveEvents = mergedFeed.filter { it.timestampMs >= dayStartMs }
                val liveSpentToday = todayLiveEvents.fold(Usdc.ZERO) { acc, item -> acc + item.amount }
                val nextSpentToday = if (hadSeededDemo) liveSpentToday else maxOf(cur.pulse.spentToday, liveSpentToday)
                val nextSpendByHour = if (hadSeededDemo) {
                    val emptyHours = List(24) { Usdc.ZERO }
                    if (liveSpentToday.micro > 0L) bumpLatestHour(emptyHours, liveSpentToday) else emptyHours
                } else {
                    cur.pulse.spendByHour
                }
                val nextSpendHistory = if (hadSeededDemo) {
                    syncTodayHistory(
                        history = cur.spendHistory,
                        todaySpent = nextSpentToday,
                        todayCalls = todayLiveEvents.size,
                        topHost = todayLiveEvents.firstOrNull()?.host ?: "No activity",
                    )
                } else {
                    cur.spendHistory
                }

                val mergedAlerts = if (liveApprovals != null) {
                    val liveItems = liveApprovals.map { it.toGuardrailAlert() }
                    val localNonX402 = cur.pulse.alerts.filterNot {
                        it.source == "x402" || (it.requestId == 1042L && it.source == "local")
                    }
                    (liveItems + localNonX402).distinctBy { it.requestId }
                } else {
                    cur.pulse.alerts
                }

                val nextIsland = when {
                    cur.pulse.frozen -> IslandState.FROZEN
                    mergedAlerts.isNotEmpty() -> IslandState.LIMIT_HIT
                    else -> IslandState.CALM
                }

                val statusSummary = when {
                    !health.apiKey -> "Connected · Missing CIRCLE_API_KEY"
                    setupPending -> "Connected · Circle Owner PIN setup required"
                    !ownerWalletAddr.isNullOrBlank() && health.entitySecret -> "Connected · Owner & Guardian MPC ready"
                    !ownerWalletAddr.isNullOrBlank() -> "Connected · Circle Owner W3S ready"
                    else -> "Connected · Arc backend active"
                }

                val hydratedOnChainGuardian = when {
                    guardianInfo?.onChainGuardian != null -> guardianInfo.onChainGuardian
                    cur.rpcSyncInfo.syncedBlock == null && guardianInfo?.bound == false -> null
                    else -> cur.rpcSyncInfo.onChainGuardian
                }

                cur.copy(
                    ownerAddress = ownerWalletAddr ?: cur.ownerAddress,
                    guardianAddress = guardianAddr ?: cur.guardianAddress,
                    agents = mergedAgents,
                    rpcSyncInfo = cur.rpcSyncInfo.copy(onChainGuardian = hydratedOnChainGuardian),
                    pulse = cur.pulse.copy(
                        liveAgents = if (cur.pulse.frozen) 0 else mergedAgents.count { it.enabled },
                        alerts = mergedAlerts,
                        island = nextIsland,
                        feed = mergedFeed,
                        spentToday = nextSpentToday,
                        spendByHour = nextSpendByHour,
                        blockNumber = if (health.watcherHead > 0L) health.watcherHead else cur.pulse.blockNumber,
                    ),
                    spendHistory = nextSpendHistory,
                    backendState = BackendConnectionState(
                        baseUrl = baseUrl,
                        connecting = false,
                        connected = true,
                        apiKeyReady = health.apiKey,
                        entitySecretReady = health.entitySecret,
                        watcherRunning = health.watcherRunning,
                        watcherHead = health.watcherHead,
                        userId = "arcguard-${preferences.deviceId}",
                        ownerWalletId = ownerWalletId,
                        ownerWalletReady = !ownerWalletAddr.isNullOrBlank(),
                        ownerSetupPending = setupPending,
                        sseConnected = false,
                        firewallBlocked = false,
                        statusLabel = statusSummary,
                    ),
                    statusNotice = if (silent) cur.statusNotice else "Connected · Smart wallet ready",
                )
            }
            liveApprovals?.forEach { appr ->
                val alert = appr.toGuardrailAlert()
                if (_uiState.value.pushAlertsEnabled && notifiedAlertIds.add(alert.requestId)) {
                    deviceBridge?.onApprovalAlertRaised(alert)
                }
            }
            publishWidgetSnapshot(_uiState.value)

            if (_uiState.value.liveStreamEnabled && !_uiState.value.demoMode) {
                startLiveSseFeed(baseUrl)
            }
        }
    }

    private fun startLiveSseFeed(baseUrl: String) {
        sseJob?.cancel()
        sseJob = viewModelScope.launch {
            var retryDelayMs = 2_000L
            while (_uiState.value.liveStreamEnabled && !_uiState.value.demoMode) {
                val token = ensureSessionToken(baseUrl).getOrNull()
                if (token == null) {
                    _uiState.update { it.copy(backendState = it.backendState.copy(sseConnected = false)) }
                    delay(retryDelayMs)
                    retryDelayMs = (retryDelayMs * 2L).coerceAtMost(15_000L)
                    continue
                }

                var streamError: Throwable? = null
                _uiState.update { it.copy(backendState = it.backendState.copy(sseConnected = true)) }
                backendClient.streamLiveEvents(baseUrl, token)
                    .catch { err -> streamError = err }
                    .collect { liveEvent ->
                        retryDelayMs = 2_000L
                        if (!_uiState.value.liveStreamEnabled || _uiState.value.demoMode) return@collect
                        when (liveEvent) {
                            is BackendLiveEvent.Feed -> {
                                val item = liveEvent.event.toFeedItem()
                                _uiState.update { cur ->
                                    val existingIdx = cur.pulse.feed.indexOfFirst { it.id == item.id }
                                    if (existingIdx >= 0) {
                                        val existing = cur.pulse.feed[existingIdx]
                                        if (existing.txHash.isNullOrBlank() && !item.txHash.isNullOrBlank()) {
                                            val updatedFeed = cur.pulse.feed.toMutableList().apply {
                                                set(existingIdx, existing.copy(txHash = item.txHash))
                                            }
                                            return@update cur.copy(pulse = cur.pulse.copy(feed = updatedFeed))
                                        }
                                        return@update cur
                                    }
                                    val nextSpent = cur.pulse.spentToday + item.amount
                                    cur.copy(
                                        pulse = cur.pulse.copy(
                                            feed = (listOf(item) + cur.pulse.feed).take(60),
                                            spentToday = nextSpent,
                                            spendByHour = bumpLatestHour(cur.pulse.spendByHour, item.amount),
                                        ),
                                        spendHistory = syncTodayHistory(
                                            history = cur.spendHistory,
                                            todaySpent = nextSpent,
                                            todayCalls = maxOf(cur.totalCallsToday, cur.spendHistory.lastOrNull()?.calls ?: 0) + 1,
                                            topHost = item.host,
                                        ),
                                    )
                                }
                                publishWidgetSnapshot(_uiState.value)
                            }
                            is BackendLiveEvent.ApprovalRequested -> {
                                val alert = liveEvent.approval.toGuardrailAlert()
                                _uiState.update { cur ->
                                    val filtered = cur.pulse.alerts.filterNot {
                                        it.requestId == alert.requestId || it.requestId == 1042L
                                    }
                                    cur.copy(
                                        pulse = cur.pulse.copy(
                                            alerts = listOf(alert) + filtered,
                                            island = if (cur.pulse.frozen) IslandState.FROZEN else IslandState.LIMIT_HIT,
                                        ),
                                        statusNotice = "x402 Biometric Approval · ${alert.agentName} (${alert.amount.format()} USDC)",
                                    )
                                }
                                if (_uiState.value.pushAlertsEnabled && notifiedAlertIds.add(alert.requestId)) {
                                    deviceBridge?.onApprovalAlertRaised(alert)
                                }
                                publishWidgetSnapshot(_uiState.value)
                            }
                            is BackendLiveEvent.ApprovalResolved -> {
                                val id = liveEvent.approval.id
                                _uiState.update { cur ->
                                    val remaining = cur.pulse.alerts.filterNot { it.requestId == id }
                                    val nextIsland = when {
                                        cur.pulse.frozen -> IslandState.FROZEN
                                        remaining.isNotEmpty() -> IslandState.LIMIT_HIT
                                        else -> IslandState.CALM
                                    }
                                    cur.copy(
                                        pulse = cur.pulse.copy(alerts = remaining, island = nextIsland),
                                        focusedApprovalRequestId = if (cur.focusedApprovalRequestId == id) null else cur.focusedApprovalRequestId,
                                    )
                                }
                                deviceBridge?.onApprovalAlertCleared(id)
                                publishWidgetSnapshot(_uiState.value)
                            }
                        }
                    }

                _uiState.update { it.copy(backendState = it.backendState.copy(sseConnected = false)) }
                if (streamError is BackendApiException && (streamError as BackendApiException).statusCode == 401) {
                    preferences.sessionToken = null
                }
                if (!_uiState.value.liveStreamEnabled || _uiState.value.demoMode) break
                delay(retryDelayMs)
                retryDelayMs = (retryDelayMs * 2L).coerceAtMost(15_000L)
            }
        }
    }

    /**
     * Initiates Circle User-Controlled Wallet PIN setup (first run) or refreshes the existing
     * owner wallet address from `POST /owner/session`.
     */
    fun setupCircleOwnerWallet() {
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) return
        val baseUrl = preferences.backendBaseUrl
        _uiState.update { it.copy(signingStatus = "Preparing security PIN…") }

        viewModelScope.launch {
            val token = ensureSessionToken(baseUrl).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = formatBackendActionError(err, "Service offline · ${formatNetworkError(err)}"),
                    )
                }
                return@launch
            }
            val session = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.ownerSession(baseUrl, authToken)
            }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = "Wallet session error: ${err.message?.take(60)}",
                    )
                }
                return@launch
            }

            if (!session.walletAddress.isNullOrBlank()) {
                preferences.ownerAddress = session.walletAddress
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        ownerAddress = session.walletAddress,
                        backendState = it.backendState.copy(
                            connected = true,
                            ownerWalletId = session.walletId,
                            ownerWalletReady = true,
                            ownerSetupPending = false,
                            statusLabel = if (it.backendState.entitySecretReady) {
                                "Connected · Smart wallet & instant freeze ready"
                            } else {
                                "Connected · Smart wallet ready"
                            },
                        ),
                        statusNotice = "Personal wallet ready · ${ArcConfig.shortenAddress(session.walletAddress)}",
                    )
                }
                syncArcTestnetRpc()
                return@launch
            }

            val challengeId = session.challengeId
            if (challengeId.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = "Could not start security PIN setup",
                    )
                }
                return@launch
            }

            pendingCommitAction = { _ ->
                viewModelScope.launch {
                    val refreshedToken = preferences.sessionToken ?: return@launch
                    val retryDelays = longArrayOf(0L, 900L, 1_500L, 2_200L)
                    var resolvedAddr: String? = null
                    var resolvedWalletId: String? = null
                    for (waitMs in retryDelays) {
                        if (waitMs > 0L) delay(waitMs)
                        val updated = withAutoAuth(baseUrl, refreshedToken) { authToken ->
                            backendClient.ownerSession(baseUrl, authToken)
                        }.getOrNull()
                        if (!updated?.walletAddress.isNullOrBlank()) {
                            resolvedAddr = updated.walletAddress
                            resolvedWalletId = updated.walletId
                            break
                        }
                    }
                    if (!resolvedAddr.isNullOrBlank()) {
                        preferences.ownerAddress = resolvedAddr
                        _uiState.update { cur ->
                            cur.copy(
                                ownerAddress = resolvedAddr,
                                backendState = cur.backendState.copy(
                                    connected = true,
                                    ownerWalletId = resolvedWalletId,
                                    ownerWalletReady = true,
                                    ownerSetupPending = false,
                                    statusLabel = if (cur.backendState.entitySecretReady) {
                                        "Connected · Smart wallet & instant freeze ready"
                                    } else {
                                        "Connected · Smart wallet ready"
                                    },
                                ),
                                statusNotice = "Personal wallet ready · ${ArcConfig.shortenAddress(resolvedAddr)}",
                            )
                        }
                        syncArcTestnetRpc()
                    } else {
                        _uiState.update { cur ->
                            cur.copy(statusNotice = "Security PIN saved · Refreshing wallet…")
                        }
                        connectLiveBackend(silent = true)
                    }
                }
            }

            _uiState.update {
                it.copy(
                    signingStatus = null,
                    activeCircleChallenge = PendingCircleChallenge(
                        id = UUID.randomUUID().toString(),
                        title = "Set Up Security PIN",
                        subtitle = "Create your personal PIN to approve payments and manage spending rules.",
                        targetContract = ArcConfig.AGENT_GUARD_ADDRESS,
                        callData = null,
                        appId = session.appId,
                        userToken = session.userToken,
                        encryptionKey = session.encryptionKey,
                        challengeId = challengeId,
                        backendBaseUrl = baseUrl,
                        isWalletSetup = true,
                    ),
                )
            }
        }
    }

    fun onCircleChallengeOutcome(outcome: CircleChallengeOutcome) {
        val active = _uiState.value.activeCircleChallenge
        val commit = pendingCommitAction
        pendingCommitAction = null
        _uiState.update { it.copy(activeCircleChallenge = null, signingStatus = null) }

        when (outcome) {
            is CircleChallengeOutcome.Completed -> {
                if (active != null && !active.isWalletSetup) {
                    _uiState.update {
                        it.copy(
                            lastSignedTx = SignedTransactionRecord(
                                action = active.title,
                                targetContract = active.targetContract,
                                challengeId = active.challengeId,
                                txHash = outcome.txHash?.takeIf { h -> h.isNotBlank() },
                                viaBiometric = active.biometricVerified,
                            ),
                        )
                    }
                }
                commit?.invoke(outcome)
                if (active != null && !active.isWalletSetup) {
                    syncArcTestnetRpc()
                }
            }

            CircleChallengeOutcome.Cancelled -> {
                _uiState.update { cur ->
                    val matchesApproval = active?.approvalRequestId != null &&
                        cur.approvalProgress?.requestId == active.approvalRequestId
                    cur.copy(
                        approvalProgress = if (matchesApproval) null else cur.approvalProgress,
                        statusNotice = "Confirmation cancelled",
                    )
                }
            }

            is CircleChallengeOutcome.Failed -> {
                _uiState.update { cur ->
                    val curProg = cur.approvalProgress
                    val nextProg = if (active?.approvalRequestId != null && curProg != null && curProg.requestId == active.approvalRequestId) {
                        curProg.copy(failedMessage = outcome.message.take(70))
                    } else {
                        curProg
                    }
                    cur.copy(
                        approvalProgress = nextProg,
                        statusNotice = "Confirmation failed: ${outcome.message.take(70)}",
                    )
                }
            }
        }
    }

    /** Launches the hardware Android `BiometricPrompt` directly for user verification testing. */
    fun testBiometricPrompt() {
        val auth = biometricAuthenticator
        if (auth == null) {
            _uiState.update { it.copy(statusNotice = "Biometric prompt requires an active screen") }
            return
        }
        viewModelScope.launch {
            when (val res = auth.authenticate(
                title = "Veto Biometric Check",
                subtitle = "Verify biometrics for payment approvals",
                description = "Hardware verification protects your payment approvals, spending rules, and vault unfreeze.",
            )) {
                BiometricAuthResult.Success -> _uiState.update {
                    it.copy(
                        biometricCapability = BiometricCapability.AVAILABLE,
                        statusNotice = "Biometric verification succeeded",
                    )
                }
                BiometricAuthResult.Cancelled -> _uiState.update {
                    it.copy(statusNotice = "Biometric verification cancelled")
                }
                is BiometricAuthResult.Unavailable -> _uiState.update {
                    it.copy(
                        biometricCapability = auth.checkCapability(),
                        statusNotice = res.reason,
                    )
                }
                is BiometricAuthResult.Error -> _uiState.update {
                    it.copy(statusNotice = "Biometric error: ${res.message}")
                }
            }
        }
    }

    /**
     * Core live signing pipeline:
     * 1. Hardware Android `BiometricPrompt` (when [requireBiometric] and `biometricGateEnabled`).
     * 2. Backend `POST /owner/execute` -> Security PIN challenge.
     * 3. PIN challenge completion -> invokes [onCommitted] ONLY on `COMPLETE`.
     */
    private fun executeOwnerContractAction(
        title: String,
        subtitle: String,
        targetContract: String = ArcConfig.AGENT_GUARD_ADDRESS,
        callData: String,
        requireBiometric: Boolean = true,
        approvalRequestId: Long? = null,
        onCommitted: (CircleChallengeOutcome.Completed) -> Unit,
    ) {
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) return
        if (!ArcConfig.isAllowedExecutionTarget(targetContract)) {
            _uiState.update { it.copy(statusNotice = "Refused signing for unknown destination") }
            return
        }

        viewModelScope.launch {
            var biometricVerified = false
            // Step 1: Hardware system BiometricPrompt gate
            if (requireBiometric && _uiState.value.biometricGateEnabled) {
                val auth = biometricAuthenticator
                if (auth != null) {
                    _uiState.update { it.copy(signingStatus = "Awaiting biometric verification…") }
                    when (val bio = auth.authenticate(
                        title = title,
                        subtitle = subtitle,
                        description = "Confirm this action with your device biometrics · Arc Network",
                    )) {
                        BiometricAuthResult.Success -> biometricVerified = true
                        BiometricAuthResult.Cancelled -> {
                            _uiState.update { cur ->
                                val matchesApproval = approvalRequestId != null &&
                                    cur.approvalProgress?.requestId == approvalRequestId
                                cur.copy(
                                    signingStatus = null,
                                    approvalProgress = if (matchesApproval) null else cur.approvalProgress,
                                    statusNotice = "Biometric verification cancelled",
                                )
                            }
                            return@launch
                        }
                        is BiometricAuthResult.Unavailable -> {
                            _uiState.update {
                                it.copy(
                                    biometricCapability = auth.checkCapability(),
                                    statusNotice = "No device lock enrolled · Continuing to Security PIN",
                                )
                            }
                        }
                        is BiometricAuthResult.Error -> {
                            _uiState.update { cur ->
                                val curProg = cur.approvalProgress
                                val nextProg = if (approvalRequestId != null && curProg != null && curProg.requestId == approvalRequestId) {
                                    curProg.copy(failedMessage = bio.message.take(70))
                                } else {
                                    curProg
                                }
                                cur.copy(
                                    signingStatus = null,
                                    approvalProgress = nextProg,
                                    statusNotice = "Biometric error: ${bio.message}",
                                )
                            }
                            return@launch
                        }
                    }
                }
            }

            // Advance live approval tracker from Verified (0) -> Policy (1)
            if (approvalRequestId != null) {
                _uiState.update { cur ->
                    if (cur.approvalProgress?.requestId == approvalRequestId) {
                        cur.copy(approvalProgress = cur.approvalProgress.copy(currentStepIndex = 1))
                    } else {
                        cur
                    }
                }
            }

            // Step 2: Request Security PIN authorization challenge
            val baseUrl = preferences.backendBaseUrl
            _uiState.update { it.copy(signingStatus = "Preparing confirmation…") }
            val token = ensureSessionToken(baseUrl).getOrElse { err ->
                _uiState.update { cur ->
                    val curProg = cur.approvalProgress
                    val nextProg = if (approvalRequestId != null && curProg != null && curProg.requestId == approvalRequestId) {
                        curProg.copy(failedMessage = "Wallet service unavailable")
                    } else {
                        curProg
                    }
                    cur.copy(
                        signingStatus = null,
                        approvalProgress = nextProg,
                        backendState = cur.backendState.copy(connected = false),
                        statusNotice = formatBackendActionError(
                            err,
                            "Wallet service offline · Check connection in Profile → Advanced",
                        ),
                    )
                }
                return@launch
            }

            val challengeRes = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.ownerExecute(baseUrl, authToken, targetContract, callData)
            }

            challengeRes.onSuccess { challenge ->
                pendingCommitAction = onCommitted
                _uiState.update { cur ->
                    val curProg = cur.approvalProgress
                    val nextProg = if (approvalRequestId != null && curProg != null && curProg.requestId == approvalRequestId) {
                        curProg.copy(currentStepIndex = 2)
                    } else {
                        curProg
                    }
                    cur.copy(
                        signingStatus = null,
                        approvalProgress = nextProg,
                        activeCircleChallenge = PendingCircleChallenge(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            subtitle = subtitle,
                            targetContract = targetContract,
                            callData = callData,
                            appId = challenge.appId,
                            userToken = challenge.userToken,
                            encryptionKey = challenge.encryptionKey,
                            challengeId = challenge.challengeId,
                            backendBaseUrl = baseUrl,
                            isWalletSetup = false,
                            biometricVerified = biometricVerified,
                            approvalRequestId = approvalRequestId,
                        ),
                    )
                }
            }.onFailure { err ->
                _uiState.update { cur ->
                    val curProg = cur.approvalProgress
                    val nextProg = if (approvalRequestId != null && curProg != null && curProg.requestId == approvalRequestId) {
                        curProg.copy(failedMessage = err.message?.take(70) ?: "Confirmation failed")
                    } else {
                        curProg
                    }
                    cur.copy(
                        signingStatus = null,
                        approvalProgress = nextProg,
                    )
                }
                if (err is BackendApiException && err.statusCode == 409) {
                    _uiState.update {
                        it.copy(
                            backendState = it.backendState.copy(ownerSetupPending = true, ownerWalletReady = false),
                            statusNotice = "Set up your security PIN first",
                        )
                    }
                    setupCircleOwnerWallet()
                } else {
                    _uiState.update {
                        it.copy(statusNotice = "Action failed: ${err.message?.take(72) ?: "error"}")
                    }
                }
            }
        }
    }

    // ---- Live-Aware UI Action Entrypoints --------------------------------------------------

    fun submitTripKillSwitch() {
        if (_uiState.value.demoMode) {
            tripKillSwitch()
            return
        }
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) return
        val baseUrl = preferences.backendBaseUrl
        _uiState.update { it.copy(signingStatus = "Freezing vault immediately…") }
        viewModelScope.launch {
            val token = ensureSessionToken(baseUrl).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        backendState = it.backendState.copy(connected = false),
                        statusNotice = formatBackendActionError(
                            err,
                            "Wallet service offline · Check connection in Profile → Advanced",
                        ),
                    )
                }
                return@launch
            }
            val res = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.freezeAll(baseUrl, authToken)
            }
            res.onSuccess { freeze ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        lastSignedTx = SignedTransactionRecord(
                            action = "Emergency Vault Freeze",
                            targetContract = ArcConfig.AGENT_GUARD_ADDRESS,
                            challengeId = null,
                            txHash = freeze.txHash,
                            viaBiometric = false,
                        ),
                    )
                }
                tripKillSwitch()
                syncArcTestnetRpc()
            }.onFailure { err ->
                _uiState.update { it.copy(signingStatus = null) }
                if (err is BackendApiException && (err.statusCode == 503 || err.statusCode == 409)) {
                    // Fallback to owner PIN freeze when instant freeze key is not yet linked
                    executeOwnerContractAction(
                        title = "Freeze Vault",
                        subtitle = "Confirm with your security PIN to halt all agents",
                        callData = AgentGuardAbi.freezeAll(),
                        requireBiometric = false,
                    ) {
                        tripKillSwitch()
                    }
                } else {
                    _uiState.update {
                        it.copy(statusNotice = "Kill Switch failed: ${err.message?.take(64) ?: "error"}")
                    }
                }
            }
        }
    }

    fun submitUnfreezeVault() {
        if (!_uiState.value.pulse.frozen) return
        if (_uiState.value.demoMode) {
            unfreezeVault()
            return
        }
        executeOwnerContractAction(
            title = "Unfreeze Vault",
            subtitle = "Confirm to resume autonomous agent payments",
            callData = AgentGuardAbi.unfreezeAll(),
            requireBiometric = true,
        ) {
            unfreezeVault()
        }
    }

    fun submitBindGuardian() {
        val state = _uiState.value
        val guardianAddr = state.guardianAddress
        if (!state.demoMode && guardianAddr.equals(VetoUiState.DEFAULT_GUARDIAN_ADDRESS, ignoreCase = true)) {
            _uiState.update {
                it.copy(statusNotice = "Reconnect web3/server to load live Guardian address first")
            }
            return
        }
        if (state.demoMode) {
            _uiState.update {
                it.copy(
                    rpcSyncInfo = it.rpcSyncInfo.copy(onChainGuardian = guardianAddr),
                    statusNotice = "Guardian bound (demo)",
                )
            }
            return
        }
        executeOwnerContractAction(
            title = "Authorize Guardian Key",
            subtitle = "Owner signature · AgentGuard.setGuardian(${ArcConfig.shortenAddress(guardianAddr)})",
            callData = AgentGuardAbi.setGuardian(guardianAddr),
            requireBiometric = true,
        ) {
            pendingBoundGuardian = guardianAddr to (System.currentTimeMillis() + 30_000L)
            _uiState.update {
                it.copy(
                    rpcSyncInfo = it.rpcSyncInfo.copy(onChainGuardian = guardianAddr),
                    statusNotice = "Guardian authorized on-chain · Instant Kill Switch ready",
                )
            }
            viewModelScope.launch {
                delay(3_000L)
                syncArcTestnetRpc(silent = true)
            }
        }
    }

    fun submitApproveAlert(requestId: Long) {
        val state = _uiState.value
        val alert = state.pulse.alerts.firstOrNull { it.requestId == requestId } ?: return
        val blockReason = checkApprovalPrecondition(state, alert, System.currentTimeMillis())
        if (blockReason != null) {
            if (blockReason.startsWith("Request #")) {
                // Evict expired request cleanly
                approveAlert(requestId)
            } else {
                _uiState.update { it.copy(statusNotice = blockReason) }
            }
            return
        }
        if (state.demoMode) {
            if (approveAlert(requestId)) {
                val txHash = _uiState.value.pulse.feed.firstOrNull { it.id == "approved-${alert.requestId}" }?.txHash
                startDemoApprovalProgress(alert, txHash)
            }
            return
        }
        if (state.signingStatus != null || state.activeCircleChallenge != null) return
        approvalProgressJob?.cancel()
        _uiState.update {
            it.copy(
                focusedApprovalRequestId = if (it.focusedApprovalRequestId == requestId) null else it.focusedApprovalRequestId,
                approvalProgress = ApprovalProgressState(
                    requestId = alert.requestId,
                    agentName = alert.agentName,
                    host = Domains.normalize(alert.host),
                    amount = alert.amount,
                    currentStepIndex = 0,
                    finalityMs = it.pulse.finalityMs,
                ),
            )
        }
        val payTo = alert.payTo?.takeIf { it.isNotBlank() }
        val isX402 = alert.source == "x402" && payTo != null
        val targetContract = if (isX402) ArcConfig.USDC_ADDRESS else ArcConfig.AGENT_GUARD_ADDRESS
        val callData = if (isX402) {
            AgentGuardAbi.erc20Transfer(payTo, alert.amount)
        } else {
            AgentGuardAbi.approveRequest(requestId)
        }
        executeOwnerContractAction(
            title = if (isX402) "x402 Pay ${alert.amount.format()} USDC" else "Approve ${alert.amount.format()} USDC",
            subtitle = "${alert.agentName} → ${alert.host}",
            targetContract = targetContract,
            callData = callData,
            requireBiometric = alert.requiresBiometric || state.biometricGateEnabled,
            approvalRequestId = alert.requestId,
        ) { outcome ->
            val challengeId = _uiState.value.lastSignedTx?.challengeId
            val bioOk = _uiState.value.lastSignedTx?.viaBiometric ?: true
            approveAlert(requestId, txHashOverride = outcome.txHash)
            deviceBridge?.onApprovalAlertCleared(requestId)
            if (isX402) {
                viewModelScope.launch {
                    val baseUrl = preferences.backendBaseUrl
                    var resolved: BackendPendingApproval? = null
                    val retryDelays = longArrayOf(0L, 1_200L, 2_400L)
                    for (waitMs in retryDelays) {
                        if (waitMs > 0L) delay(waitMs)
                        val token = ensureSessionToken(baseUrl).getOrNull() ?: continue
                        val res = withAutoAuth(baseUrl, token) { authToken ->
                            backendClient.resolveApproval(
                                baseUrl = baseUrl,
                                bearerToken = authToken,
                                approvalId = requestId,
                                decision = "APPROVED",
                                txHash = outcome.txHash,
                                challengeId = challengeId,
                                biometricVerified = bioOk,
                            )
                        }
                        if (res.isSuccess) {
                            resolved = res.getOrNull()
                            break
                        }
                    }
                    val finalTx = resolved?.txHash?.takeIf { it.isNotBlank() } ?: outcome.txHash?.takeIf { it.isNotBlank() }
                    if (finalTx != null) {
                        _uiState.update { cur ->
                            val feedId = "x402-approved-$requestId"
                            val updatedFeed = cur.pulse.feed.map { item ->
                                if (item.id == feedId) item.copy(txHash = finalTx) else item
                            }
                            val updatedLastTx = cur.lastSignedTx?.let { tx ->
                                if (tx.challengeId == challengeId && tx.txHash.isNullOrBlank()) {
                                    tx.copy(txHash = finalTx)
                                } else {
                                    tx
                                }
                            }
                            cur.copy(
                                pulse = cur.pulse.copy(feed = updatedFeed),
                                lastSignedTx = updatedLastTx,
                            )
                        }
                    } else if (resolved == null) {
                        _uiState.update {
                            it.copy(statusNotice = "Payment signed on-chain · Backend sync delayed")
                        }
                    }
                    finishLiveApprovalProgress(requestId, finalTx)
                    publishWidgetSnapshot(_uiState.value)
                    syncArcTestnetRpc(silent = true)
                }
            } else {
                finishLiveApprovalProgress(requestId, outcome.txHash)
                publishWidgetSnapshot(_uiState.value)
            }
        }
    }

    private fun checkApprovalPrecondition(cur: VetoUiState, alert: GuardrailAlert, nowMs: Long): String? {
        if (cur.pulse.frozen) return "Unfreeze vault before approving payments"
        if (nowMs >= alert.expiresAtMs) return "Request #${alert.requestId} expired"
        if (alert.source == "x402") {
            val available = maxOf(cur.pulse.vaultBalance, cur.rpcSyncInfo.onChainOwnerUsdc ?: Usdc.ZERO)
            if (available.micro > 0L && alert.amount > available) {
                return "Insufficient USDC balance · Top up in Vault"
            }
            return null
        }
        val targetAgent = cur.agents.firstOrNull { it.address.equals(alert.agentAddress, ignoreCase = true) }
            ?: return "${alert.agentName} is no longer registered"
        if (!targetAgent.enabled) return "${targetAgent.name} is paused · Resume before approving"
        val normalizedHost = Domains.normalize(alert.host)
        if (cur.rules.whitelistEnforced && normalizedHost !in cur.rules.whitelist) {
            return "$normalizedHost is no longer whitelisted"
        }
        if (targetAgent.spentToday + alert.amount > targetAgent.rules.dailyBudget) {
            return "Daily budget ${targetAgent.rules.dailyBudget.format()} exceeded"
        }
        if (alert.amount > cur.pulse.vaultBalance) {
            return "Insufficient vault USDC · Top up in Vault"
        }
        return null
    }

    fun submitVetoAlert(requestId: Long) {
        val alert = _uiState.value.pulse.alerts.firstOrNull { it.requestId == requestId } ?: return
        if (_uiState.value.demoMode) {
            vetoAlert(requestId)
            return
        }
        if (alert.source == "x402") {
            vetoAlert(requestId)
            deviceBridge?.onApprovalAlertCleared(requestId)
            viewModelScope.launch {
                val baseUrl = preferences.backendBaseUrl
                val token = ensureSessionToken(baseUrl).getOrNull() ?: return@launch
                withAutoAuth(baseUrl, token) { authToken ->
                    backendClient.resolveApproval(
                        baseUrl = baseUrl,
                        bearerToken = authToken,
                        approvalId = requestId,
                        decision = "VETOED",
                        biometricVerified = false,
                    )
                }
            }
            return
        }
        executeOwnerContractAction(
            title = "Veto Request #$requestId",
            subtitle = "Reject ${alert.amount.format()} USDC from ${alert.agentName}",
            callData = AgentGuardAbi.vetoRequest(requestId),
            requireBiometric = false,
        ) {
            vetoAlert(requestId)
        }
    }

    fun submitSetAgentEnabled(agentAddress: String, enabled: Boolean) {
        if (_uiState.value.pulse.frozen) {
            _uiState.update { it.copy(statusNotice = "Vault is frozen · Unfreeze to manage agents") }
            return
        }
        val agent = _uiState.value.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) } ?: return
        if (_uiState.value.demoMode) {
            setAgentEnabled(agentAddress, enabled)
            return
        }
        executeOwnerContractAction(
            title = if (enabled) "Resume ${agent.name}" else "Pause ${agent.name}",
            subtitle = if (enabled) "Restore spending permissions for ${agent.name}" else "Pause spending for ${agent.name}",
            callData = AgentGuardAbi.setAgentEnabled(agentAddress, enabled),
            requireBiometric = false,
        ) {
            setAgentEnabled(agentAddress, enabled)
        }
    }

    /**
     * Async agent deployment entrypoint for [CreateAgentSheet]'s inline-loading submit button.
     * Awaits wallet provisioning in live mode so errors keep user input and restore Retry.
     */
    suspend fun submitCreateAgentAsync(
        name: String,
        roleTag: String = "Autonomous Agent",
        tier: GuardrailTier? = null,
    ): Result<String> {
        val cleanName = name.trim().takeCodePoints(32)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter an agent name"))
        }
        if (_uiState.value.demoMode) {
            createAgent(cleanName, roleTag, tier)
            return Result.success("Deployed $cleanName")
        }
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) {
            return Result.failure(IllegalStateException("Finish the current confirmation first"))
        }
        val baseUrl = preferences.backendBaseUrl
        val agentRules = tier?.let {
            AgentRules(it.dailyBudget, it.perTxCap, it.autoApproveBelow, it.velocityPerMinute)
        } ?: _uiState.value.rules.toAgentRules()

        _uiState.update { it.copy(signingStatus = "Creating protected wallet for $cleanName…") }
        val token = ensureSessionToken(baseUrl).getOrElse { err ->
            val msg = formatBackendActionError(err, "Wallet service unavailable. Check connection and retry.")
            _uiState.update { it.copy(signingStatus = null, statusNotice = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val walletRes = withAutoAuth(baseUrl, token) { authToken ->
            backendClient.createAgent(baseUrl, authToken, cleanName)
        }
        val created = walletRes.getOrElse { err ->
            val msg = err.message?.take(72)?.takeIf { it.isNotBlank() } ?: "Could not create agent wallet"
            _uiState.update { it.copy(signingStatus = null, statusNotice = "Agent setup failed: $msg") }
            return Result.failure(IllegalStateException(msg))
        }
        _uiState.update { it.copy(signingStatus = null) }
        executeOwnerContractAction(
            title = "Register $cleanName",
            subtitle = "Activate protected agent wallet ${ArcConfig.shortenAddress(created.address)}",
            callData = AgentGuardAbi.registerAgent(created.address, cleanName, agentRules),
            requireBiometric = true,
        ) {
            val newAgent = Agent(
                address = created.address,
                name = cleanName,
                walletId = created.walletId,
                roleTag = roleTag.trim().ifEmpty { "Protected AI Agent" },
                enabled = true,
                rules = agentRules,
                spentToday = Usdc.ZERO,
                callsToday = 0,
                totalSpent = Usdc.ZERO,
                status = if (_uiState.value.pulse.frozen) AgentStatus.FROZEN else AgentStatus.LIVE,
                spendByHour = List(24) { Usdc.ZERO },
                apisPaid = emptyMap(),
            )
            _uiState.update { cur ->
                val nextAgents = cur.agents + newAgent
                cur.copy(
                    agents = nextAgents,
                    pulse = cur.pulse.copy(
                        liveAgents = if (cur.pulse.frozen) 0 else nextAgents.count { it.enabled },
                    ),
                    statusNotice = "Registered $cleanName",
                )
            }
        }
        return Result.success("Wallet ready for $cleanName")
    }

    fun submitCreateAgent(name: String, roleTag: String = "Autonomous Agent", tier: GuardrailTier? = null) {
        viewModelScope.launch {
            submitCreateAgentAsync(name, roleTag, tier)
        }
    }

    fun submitRemoveAgent(agentAddress: String) {
        val existing = _uiState.value.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) } ?: return
        if (_uiState.value.demoMode) {
            removeAgent(agentAddress)
            return
        }
        executeOwnerContractAction(
            title = "Remove ${existing.name}",
            subtitle = "Revoke spending access for ${existing.name}",
            callData = AgentGuardAbi.removeAgent(agentAddress),
            requireBiometric = true,
        ) {
            removeAgent(agentAddress)
        }
    }

    fun submitSelectGuardrailTier(tier: GuardrailTier) {
        if (_uiState.value.demoMode) {
            selectGuardrailTier(tier)
            return
        }
        val firstAgent = _uiState.value.agents.firstOrNull()
        if (firstAgent == null) {
            selectGuardrailTier(tier)
            return
        }
        val agentRules = AgentRules(tier.dailyBudget, tier.perTxCap, tier.autoApproveBelow, tier.velocityPerMinute)
        executeOwnerContractAction(
            title = "Set ${tier.title} Guardrails",
            subtitle = "${tier.dailyBudget.format()}/day · ${tier.velocityPerMinute}/min limit",
            callData = AgentGuardAbi.setAgentRules(firstAgent.address, agentRules),
            requireBiometric = true,
        ) {
            selectGuardrailTier(tier)
        }
    }

    fun submitAdvanceGuardrailTier() {
        submitSelectGuardrailTier(_uiState.value.selectedGuardrailTier.next())
    }

    fun submitUpdateGlobalRules(candidate: GlobalRules) {
        if (_uiState.value.demoMode) {
            updateGlobalRules(candidate)
            return
        }
        val firstAgent = _uiState.value.agents.firstOrNull()
        if (firstAgent == null) {
            updateGlobalRules(candidate)
            return
        }
        val safeVelocity = candidate.velocityPerMinute.coerceIn(1, 100)
        val safeDaily = if (candidate.dailyBudget.micro < 100_000L) Usdc(100_000L) else candidate.dailyBudget
        val safePerTx = candidate.perTxCap.coerceAtLeastZero().let { if (it > safeDaily) safeDaily else it }
        val safeAuto = candidate.autoApproveBelow.coerceAtLeastZero().let { if (it > safePerTx) safePerTx else it }
        val sanitized = candidate.copy(
            autoApproveBelow = safeAuto,
            perTxCap = safePerTx,
            dailyBudget = safeDaily,
            velocityPerMinute = safeVelocity,
        )
        executeOwnerContractAction(
            title = "Update Guardrail Rules",
            subtitle = "Auto ≤ ${safeAuto.format()} · Cap ${safePerTx.format()} · Daily ${safeDaily.format()}",
            callData = AgentGuardAbi.setAgentRules(firstAgent.address, sanitized.toAgentRules()),
            requireBiometric = true,
        ) {
            updateGlobalRules(sanitized)
        }
    }

    fun submitToggleWhitelistEnforced() {
        if (_uiState.value.demoMode) {
            toggleWhitelistEnforced()
            return
        }
        val next = !_uiState.value.rules.whitelistEnforced
        executeOwnerContractAction(
            title = if (next) "Enforce Domain Whitelist" else "Relax Domain Whitelist",
            subtitle = if (next) "Only approved API services can be paid" else "Allow agents to pay any API service",
            callData = AgentGuardAbi.setWhitelistEnforced(next),
            requireBiometric = true,
        ) {
            toggleWhitelistEnforced()
        }
    }

    /**
     * Async domain whitelisting entrypoint for [AddDomainSheet]'s inline-loading submit button.
     */
    suspend fun submitAddDomainAsync(rawHost: String): Result<String> {
        if (!Domains.isValidHostname(rawHost)) {
            return Result.failure(IllegalArgumentException("Enter a valid domain such as api.exa.ai"))
        }
        val normalized = Domains.normalize(rawHost)
        if (normalized in _uiState.value.rules.whitelist) {
            _uiState.update { it.copy(statusNotice = "$normalized already whitelisted") }
            return Result.failure(IllegalArgumentException("$normalized is already approved"))
        }
        if (_uiState.value.demoMode) {
            addDomain(normalized)
            return Result.success("Whitelisted $normalized")
        }
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) {
            return Result.failure(IllegalStateException("Finish the current confirmation first"))
        }
        val baseUrl = preferences.backendBaseUrl
        ensureSessionToken(baseUrl).getOrElse { err ->
            val msg = formatBackendActionError(err, "Wallet service unavailable. Check connection and retry.")
            _uiState.update { it.copy(statusNotice = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        executeOwnerContractAction(
            title = "Approve $normalized",
            subtitle = "Allow agent payments to $normalized",
            callData = AgentGuardAbi.setDomainAllowed(Domains.hashBytes(normalized), true),
            requireBiometric = true,
        ) {
            addDomain(normalized)
        }
        return Result.success("Confirm $normalized")
    }

    fun submitAddDomain(rawHost: String) {
        viewModelScope.launch {
            submitAddDomainAsync(rawHost)
        }
    }

    fun submitRemoveDomain(host: String) {
        val normalized = Domains.normalize(host)
        if (normalized !in _uiState.value.rules.whitelist) return
        if (_uiState.value.demoMode) {
            removeDomain(normalized)
            return
        }
        executeOwnerContractAction(
            title = "Remove $normalized",
            subtitle = "Block future payments to $normalized",
            callData = AgentGuardAbi.setDomainAllowed(Domains.hashBytes(normalized), false),
            requireBiometric = false,
        ) {
            removeDomain(normalized)
        }
    }

    fun submitTopUpTestUsdc() {
        if (_uiState.value.demoMode) {
            topUpTestUsdc()
            return
        }
        if (_uiState.value.signingStatus != null) return
        val baseUrl = preferences.backendBaseUrl
        val targetAddress = _uiState.value.ownerAddress
        _uiState.update { it.copy(signingStatus = "Requesting Arc Testnet USDC faucet…") }
        viewModelScope.launch {
            val token = ensureSessionToken(baseUrl).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = formatBackendActionError(
                            err,
                            "Backend offline · Start web3/server for Circle Faucet",
                        ),
                    )
                }
                return@launch
            }
            val res = withAutoAuth(baseUrl, token) { authToken ->
                backendClient.faucet(baseUrl, authToken, targetAddress)
            }
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = "Circle Faucet drip requested for ${ArcConfig.shortenAddress(targetAddress)}",
                    )
                }
                syncArcTestnetRpc()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        signingStatus = null,
                        statusNotice = "Faucet request failed: ${err.message?.take(64) ?: "error"}",
                    )
                }
            }
        }
    }

    fun submitDepositToVault(amount: Usdc) {
        if (amount.micro <= 0L) return
        if (_uiState.value.demoMode) {
            depositToVault(amount)
            return
        }
        if (_uiState.value.signingStatus != null || _uiState.value.activeCircleChallenge != null) return
        val owner = _uiState.value.ownerAddress
        _uiState.update { it.copy(signingStatus = "Checking USDC allowance on Arc…") }
        viewModelScope.launch {
            val currentAllowance = rpcClient.fetchUsdcAllowance(owner, ArcConfig.AGENT_GUARD_ADDRESS).getOrNull()
            _uiState.update { it.copy(signingStatus = null) }
            if (currentAllowance != null && currentAllowance >= amount) {
                executeOwnerContractAction(
                    title = "Deposit ${amount.format()} USDC",
                    subtitle = "Add ${amount.format()} USDC to your protected vault",
                    callData = AgentGuardAbi.deposit(amount),
                    requireBiometric = true,
                ) {
                    depositToVault(amount)
                }
            } else {
                // Step 1/2: Grant ERC-20 USDC allowance, then automatically chain Step 2/2 deposit()
                executeOwnerContractAction(
                    title = "Approve ${amount.format()} USDC (1/2)",
                    subtitle = "Allow your protected vault to receive ${amount.format()} USDC",
                    targetContract = ArcConfig.USDC_ADDRESS,
                    callData = AgentGuardAbi.erc20Approve(ArcConfig.AGENT_GUARD_ADDRESS, amount),
                    requireBiometric = true,
                ) {
                    executeOwnerContractAction(
                        title = "Deposit ${amount.format()} USDC (2/2)",
                        subtitle = "Complete ${amount.format()} USDC vault deposit",
                        targetContract = ArcConfig.AGENT_GUARD_ADDRESS,
                        callData = AgentGuardAbi.deposit(amount),
                        requireBiometric = false,
                    ) {
                        depositToVault(amount)
                    }
                }
            }
        }
    }

    fun submitWithdrawFromVault(amount: Usdc) {
        if (amount.micro <= 0L || amount > _uiState.value.effectiveVaultBalance) return
        if (_uiState.value.demoMode) {
            withdrawFromVault(amount)
            return
        }
        val to = _uiState.value.ownerAddress
        executeOwnerContractAction(
            title = "Withdraw ${amount.format()} USDC",
            subtitle = "Send ${amount.format()} USDC back to your wallet",
            callData = AgentGuardAbi.withdraw(to, amount),
            requireBiometric = true,
        ) {
            withdrawFromVault(amount)
        }
    }

    fun toggleDemoMode() {
        val next = !_uiState.value.demoMode
        preferences.demoMode = next
        if (next) {
            connectJob?.cancel()
            sseJob?.cancel()
            burstJob?.cancel()
            engine.clearHistory()
        }
        _uiState.update { cur ->
            if (next) {
                cur.copy(
                    demoMode = true,
                    pulse = VetoUiState.defaultPulseState(),
                    agents = VetoUiState.defaultAgents(),
                    spendHistory = VetoUiState.defaultSpendHistory(),
                    selectedPulseFilter = VetoUiState.PULSE_FILTER_ALL,
                    backendState = cur.backendState.copy(
                        connecting = false,
                        sseConnected = false,
                        statusLabel = "Offline Simulation Mode",
                    ),
                    statusNotice = "Offline Simulation Mode enabled",
                )
            } else {
                cur.copy(
                    demoMode = false,
                    statusNotice = "Live wallet protection enabled",
                )
            }
        }
        publishWidgetSnapshot(_uiState.value)
        deviceBridge?.onDemoModeChanged(next)
        if (!next) {
            connectLiveBackend(silent = true)
            syncArcTestnetRpc()
        }
    }

    private suspend fun ensureSessionToken(baseUrl: String): Result<String> {
        val cached = preferences.sessionToken
        if (!cached.isNullOrBlank()) return Result.success(cached)
        return backendClient.login(baseUrl, preferences.deviceId).map { login ->
            preferences.sessionToken = login.token
            login.token
        }
    }

    private suspend fun <T> withAutoAuth(
        baseUrl: String,
        token: String,
        call: suspend (String) -> Result<T>,
    ): Result<T> {
        val first = call(token)
        val err = first.exceptionOrNull()
        if (err is BackendApiException && err.statusCode == 401) {
            preferences.sessionToken = null
            val refreshed = ensureSessionToken(baseUrl).getOrElse { return Result.failure(it) }
            return call(refreshed)
        }
        return first
    }

    private fun fallbackBackendUrls(current: String): List<String> =
        VetoBackendClient.fallbackUrlsFor(current)

    private fun isAppFirewallBlocked(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("socket failed: ECONNREFUSED", ignoreCase = true) ||
            msg.contains("socket failed: EPERM", ignoreCase = true) ||
            msg.contains("socket failed: EACCES", ignoreCase = true)
    }

    private fun formatBackendActionError(err: Throwable?, offlineFallback: String): String {
        val msg = err?.message.orEmpty()
        return if (isAppFirewallBlocked(err) || msg.contains("cleartext", ignoreCase = true)) {
            formatNetworkError(err)
        } else {
            offlineFallback
        }
    }

    internal fun formatNetworkError(err: Throwable?): String {
        val msg = err?.message.orEmpty()
        return when {
            isAppFirewallBlocked(err) -> "Network blocked by Android firewall · Enable in App Info"
            msg.contains("cleartext", ignoreCase = true) ->
                "HTTPS required for remote hosts · Use https:// or ADB 127.0.0.1"
            msg.contains("ECONNREFUSED", ignoreCase = true) -> "web3/server not reachable · Start server or check ADB reverse"
            msg.contains("timed out", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Connection timed out · Check USB ADB or HTTPS backend URL"
            msg.contains("Unable to resolve host", ignoreCase = true) || msg.contains("UnknownHost", ignoreCase = true) ->
                "Invalid host · Check web3/server URL"
            msg.isBlank() -> "Backend unreachable"
            else -> msg.take(64)
        }
    }

    private fun BackendFeedEvent.toFeedItem(): FeedItem = FeedItem(
        id = id,
        agentName = agent,
        host = host,
        label = label,
        kind = if (kind.equals("settlement", ignoreCase = true)) PaymentKind.SETTLEMENT else PaymentKind.X402,
        amount = Usdc(amountMicro.coerceAtLeast(0L)),
        timestampMs = ts,
        txHash = txHash,
    )

    private fun BackendPendingApproval.toGuardrailAlert(): GuardrailAlert = GuardrailAlert(
        requestId = id,
        agentName = agentName,
        agentAddress = agentAddress,
        host = host,
        amount = Usdc(amountMicro.coerceAtLeast(0L)),
        limit = Usdc.ZERO,
        requiresBiometric = requiresBiometric,
        expiresAtMs = expiresAt,
        reason = reason,
        source = source,
        payTo = payTo,
        resource = resource,
        description = description,
    )

    // ---- Pulse & Kill Switch ---------------------------------------------------------------

    fun selectPulseFilter(filter: String) {
        _uiState.update { it.copy(selectedPulseFilter = filter) }
    }

    /** Guardian one-swipe KILL SWITCH: freezes vault immediately and halts every agent. */
    fun tripKillSwitch() {
        burstJob?.cancel()
        _uiState.update { state ->
            state.copy(
                pulse = state.pulse.copy(
                    frozen = true,
                    liveAgents = 0,
                    island = IslandState.FROZEN,
                ),
                agents = state.agents.map { it.copy(status = AgentStatus.FROZEN) },
                statusNotice = "Kill Switch tripped · All agents frozen on-chain",
            )
        }
        publishWidgetSnapshot(_uiState.value)
    }

    /** Owner unfreeze: restores previously enabled agents and returns vault to operational state. */
    fun unfreezeVault() {
        _uiState.update { state ->
            val restoredAgents = state.agents.map {
                it.copy(status = if (it.enabled) AgentStatus.LIVE else AgentStatus.PAUSED)
            }
            val liveCount = restoredAgents.count { it.enabled }
            val nextIsland = if (state.pulse.alerts.isNotEmpty()) IslandState.LIMIT_HIT else IslandState.CALM
            state.copy(
                pulse = state.pulse.copy(
                    frozen = false,
                    liveAgents = liveCount,
                    island = nextIsland,
                ),
                agents = restoredAgents,
                statusNotice = "Vault unfrozen · $liveCount agent${if (liveCount == 1) "" else "s"} resumed",
            )
        }
        publishWidgetSnapshot(_uiState.value)
    }

    fun approveAlert(
        requestId: Long,
        nowMs: Long = System.currentTimeMillis(),
        txHashOverride: String? = null,
    ): Boolean {
        var approved = false
        _uiState.update { cur ->
            val alert = cur.pulse.alerts.firstOrNull { it.requestId == requestId } ?: return@update cur
            if (cur.pulse.frozen) {
                return@update cur.copy(statusNotice = "Unfreeze vault before approving payments")
            }
            if (nowMs >= alert.expiresAtMs) {
                val remainingAlerts = cur.pulse.alerts.filterNot { it.requestId == requestId }
                val nextIsland = if (remainingAlerts.isNotEmpty()) IslandState.LIMIT_HIT else IslandState.CALM
                return@update cur.copy(
                    pulse = cur.pulse.copy(alerts = remainingAlerts, island = nextIsland),
                    statusNotice = "Request #${alert.requestId} expired",
                )
            }
            val normalizedHost = Domains.normalize(alert.host)
            if (alert.source != "x402") {
                val targetAgent = cur.agents.firstOrNull { it.address.equals(alert.agentAddress, ignoreCase = true) }
                if (targetAgent == null) {
                    return@update cur.copy(statusNotice = "${alert.agentName} is no longer registered")
                }
                if (!targetAgent.enabled) {
                    return@update cur.copy(statusNotice = "${targetAgent.name} is paused · Resume before approving")
                }
                if (cur.rules.whitelistEnforced && normalizedHost !in cur.rules.whitelist) {
                    return@update cur.copy(statusNotice = "$normalizedHost is no longer whitelisted")
                }
                if (targetAgent.spentToday + alert.amount > targetAgent.rules.dailyBudget) {
                    return@update cur.copy(statusNotice = "Daily budget ${targetAgent.rules.dailyBudget.format()} exceeded")
                }
                if (alert.amount > cur.pulse.vaultBalance) {
                    return@update cur.copy(statusNotice = "Insufficient vault USDC · Top up in Vault")
                }
            }

            val feedId = if (alert.source == "x402") "x402-approved-${alert.requestId}" else "approved-${alert.requestId}"
            val resolvedTxHash = txHashOverride?.takeIf { it.isNotBlank() }
                ?: if (cur.demoMode) "0x" + UUID.randomUUID().toString().replace("-", "").take(16) else null
            val feedLabel = if (alert.source == "x402") {
                "${alert.description?.takeIf { it.isNotBlank() }?.take(36) ?: hostDisplayLabel(normalizedHost)} (x402)"
            } else {
                "${hostDisplayLabel(normalizedHost)} (Approved)"
            }
            val settlementFeed = FeedItem(
                id = feedId,
                agentName = alert.agentName,
                host = normalizedHost,
                label = feedLabel,
                kind = PaymentKind.SETTLEMENT,
                amount = alert.amount,
                timestampMs = nowMs,
                txHash = resolvedTxHash,
                agentAddress = alert.agentAddress,
            )
            val remainingAlerts = cur.pulse.alerts.filterNot { it.requestId == requestId }
            val nextIsland = if (remainingAlerts.isNotEmpty()) IslandState.LIMIT_HIT else IslandState.CALM
            val nextHourly = bumpLatestHour(cur.pulse.spendByHour, alert.amount)
            val updatedAgents = cur.agents.map { ag ->
                if (ag.address.equals(alert.agentAddress, ignoreCase = true)) {
                    val prevHostSpend = ag.apisPaid[normalizedHost] ?: Usdc.ZERO
                    ag.copy(
                        spentToday = ag.spentToday + alert.amount,
                        totalSpent = ag.totalSpent + alert.amount,
                        callsToday = ag.callsToday + 1,
                        spendByHour = bumpLatestHour(ag.spendByHour, alert.amount),
                        apisPaid = ag.apisPaid + (normalizedHost to (prevHostSpend + alert.amount)),
                    )
                } else {
                    ag
                }
            }
            val nextRpcSync = if (
                alert.source == "x402" &&
                !cur.demoMode &&
                (cur.rpcSyncInfo.onChainVaultBalance?.micro ?: 0L) == 0L &&
                cur.rpcSyncInfo.onChainOwnerUsdc != null
            ) {
                cur.rpcSyncInfo.copy(
                    onChainOwnerUsdc = (cur.rpcSyncInfo.onChainOwnerUsdc - alert.amount).coerceAtLeastZero(),
                )
            } else {
                cur.rpcSyncInfo
            }
            approved = true
            val nextSpentToday = cur.pulse.spentToday + alert.amount
            val nextCallsToday = updatedAgents.sumOf { it.callsToday }
            cur.copy(
                pulse = cur.pulse.copy(
                    vaultBalance = (cur.pulse.vaultBalance - alert.amount).coerceAtLeastZero(),
                    spentToday = nextSpentToday,
                    alerts = remainingAlerts,
                    island = nextIsland,
                    feed = (listOf(settlementFeed) + cur.pulse.feed.filterNot { it.id == feedId }).take(60),
                    spendByHour = nextHourly,
                ),
                rpcSyncInfo = nextRpcSync,
                agents = updatedAgents,
                focusedApprovalRequestId = if (cur.focusedApprovalRequestId == requestId) null else cur.focusedApprovalRequestId,
                spendHistory = syncTodayHistory(
                    history = cur.spendHistory,
                    todaySpent = nextSpentToday,
                    todayCalls = nextCallsToday,
                    topHost = normalizedHost,
                ),
                statusNotice = "Approved ${alert.amount.format()} USDC to $normalizedHost",
            )
        }
        if (approved) {
            deviceBridge?.onApprovalAlertCleared(requestId)
            publishWidgetSnapshot(_uiState.value)
        }
        return approved
    }

    fun vetoAlert(requestId: Long): Boolean {
        val alert = _uiState.value.pulse.alerts.firstOrNull { it.requestId == requestId } ?: return false
        _uiState.update { cur ->
            val remainingAlerts = cur.pulse.alerts.filterNot { it.requestId == requestId }
            val nextIsland = when {
                cur.pulse.frozen -> IslandState.FROZEN
                remainingAlerts.isNotEmpty() -> IslandState.LIMIT_HIT
                else -> IslandState.CALM
            }
            cur.copy(
                pulse = cur.pulse.copy(
                    alerts = remainingAlerts,
                    island = nextIsland,
                ),
                focusedApprovalRequestId = if (cur.focusedApprovalRequestId == requestId) null else cur.focusedApprovalRequestId,
                statusNotice = "Vetoed ${alert.agentName} request (${alert.amount.format()} USDC)",
            )
        }
        deviceBridge?.onApprovalAlertCleared(requestId)
        publishWidgetSnapshot(_uiState.value)
        return true
    }

    fun triggerDemoAlert(agentAddress: String? = null) {
        val state = _uiState.value
        val target = if (agentAddress != null) {
            state.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) }
        } else {
            state.agents.firstOrNull()
        }
        if (target == null) {
            _uiState.update { it.copy(statusNotice = "Deploy an agent first") }
            return
        }

        val amount = Usdc.fromDollars("0.85")
        val exceedsPerTxCap = amount > target.rules.perTxCap
        val limit = if (exceedsPerTxCap) target.rules.perTxCap else target.rules.autoApproveBelow
        val reason = when {
            exceedsPerTxCap -> "Exceeds ${target.rules.perTxCap.format()} per-tx cap"
            amount > target.rules.autoApproveBelow -> "Exceeds ${target.rules.autoApproveBelow.format()} auto-approve"
            else -> "Owner approval requested"
        }

        val alert = GuardrailAlert(
            requestId = nextRequestSeq++,
            agentName = target.name,
            agentAddress = target.address,
            host = "api.firecrawl.dev",
            amount = amount,
            limit = limit,
            requiresBiometric = exceedsPerTxCap,
            expiresAtMs = System.currentTimeMillis() + 3_600_000L,
            reason = reason,
        )
        _uiState.update { cur ->
            cur.copy(
                pulse = cur.pulse.copy(
                    alerts = listOf(alert) + cur.pulse.alerts,
                    island = if (cur.pulse.frozen) IslandState.FROZEN else IslandState.LIMIT_HIT,
                ),
                statusNotice = "Guardrail alert raised for ${target.name}",
            )
        }
    }

    fun triggerPulseDemoAlert() {
        triggerDemoAlert(_uiState.value.selectedFilterAgent?.address)
    }

    internal fun resolvePulseBurstTarget(state: VetoUiState = _uiState.value): Agent? =
        state.selectedFilterAgent
            ?: state.agents.firstOrNull { it.enabled }
            ?: state.agents.firstOrNull()

    fun simulatePulseBurst() {
        val target = resolvePulseBurstTarget()
        if (target == null) {
            _uiState.update { it.copy(statusNotice = "Deploy an agent first") }
            return
        }
        simulateBurst(target.address)
    }

    // ---- Agents Fleet ----------------------------------------------------------------------

    fun setAgentEnabled(agentAddress: String, enabled: Boolean) {
        _uiState.update { state ->
            if (state.pulse.frozen) {
                return@update state.copy(statusNotice = "Vault is frozen · Unfreeze to manage agents")
            }
            var targetName: String? = null
            val updated = state.agents.map { ag ->
                if (ag.address.equals(agentAddress, ignoreCase = true)) {
                    targetName = ag.name
                    val nextStatus = if (enabled) AgentStatus.LIVE else AgentStatus.PAUSED
                    ag.copy(enabled = enabled, status = nextStatus)
                } else {
                    ag
                }
            }
            if (targetName == null) return@update state
            if (enabled) engine.clearHistory(agentAddress)
            val liveCount = updated.count { it.enabled }
            state.copy(
                agents = updated,
                pulse = state.pulse.copy(liveAgents = liveCount),
                statusNotice = if (enabled) "$targetName resumed" else "$targetName paused",
            )
        }
    }

    fun createAgent(name: String, roleTag: String = "Autonomous Agent", tier: GuardrailTier? = null): Boolean {
        val cleanName = name.trim().take(32)
        if (cleanName.isEmpty()) return false
        val state = _uiState.value
        val addressHash = Keccak256.hashHex("veto-agent-$cleanName-${System.nanoTime()}")
        val evmAddress = "0x" + addressHash.removePrefix("0x").take(40)
        val agentRules = if (tier != null) {
            AgentRules(
                dailyBudget = tier.dailyBudget,
                perTxCap = tier.perTxCap,
                autoApproveBelow = tier.autoApproveBelow,
                maxPaymentsPerMinute = tier.velocityPerMinute,
            )
        } else {
            state.rules.toAgentRules()
        }

        val newAgent = Agent(
            address = evmAddress,
            name = cleanName,
            walletId = "w-arc-${cleanName.lowercase().replace(Regex("[^a-z0-9]"), "-")}",
            roleTag = roleTag.trim().ifEmpty { "Autonomous Agent" },
            enabled = true,
            rules = agentRules,
            spentToday = Usdc.ZERO,
            callsToday = 0,
            totalSpent = Usdc.ZERO,
            status = if (state.pulse.frozen) AgentStatus.FROZEN else AgentStatus.LIVE,
            spendByHour = List(24) { Usdc.ZERO },
            apisPaid = emptyMap(),
        )

        _uiState.update { cur ->
            val nextAgents = cur.agents + newAgent
            val liveCount = if (cur.pulse.frozen) 0 else nextAgents.count { it.enabled }
            cur.copy(
                agents = nextAgents,
                pulse = cur.pulse.copy(liveAgents = liveCount),
                statusNotice = "Deployed $cleanName on Arc Testnet",
            )
        }
        return true
    }

    fun removeAgent(agentAddress: String): Boolean {
        val existing = _uiState.value.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) }
            ?: return false
        engine.clearHistory(agentAddress)
        _uiState.update { cur ->
            val nextAgents = cur.agents.filterNot { it.address.equals(agentAddress, ignoreCase = true) }
            val nextAlerts = cur.pulse.alerts.filterNot { it.agentAddress.equals(agentAddress, ignoreCase = true) }
            val liveCount = if (cur.pulse.frozen) 0 else nextAgents.count { it.enabled }
            val nextFilter = when {
                cur.selectedPulseFilter.equals(existing.address, ignoreCase = true) -> VetoUiState.PULSE_FILTER_ALL
                cur.selectedPulseFilter == existing.name && nextAgents.none { it.name == existing.name } -> VetoUiState.PULSE_FILTER_ALL
                else -> cur.selectedPulseFilter
            }
            cur.copy(
                agents = nextAgents,
                selectedPulseFilter = nextFilter,
                pulse = cur.pulse.copy(
                    liveAgents = liveCount,
                    alerts = nextAlerts,
                    island = when {
                        cur.pulse.frozen -> IslandState.FROZEN
                        nextAlerts.isNotEmpty() -> IslandState.LIMIT_HIT
                        else -> IslandState.CALM
                    },
                ),
                statusNotice = "Removed ${existing.name} from vault",
            )
        }
        return true
    }

    fun simulateBurst(agentAddress: String) {
        val state = _uiState.value
        if (state.pulse.frozen) {
            _uiState.update { it.copy(statusNotice = "Vault is frozen · Unfreeze before running burst") }
            return
        }
        val agent = state.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) }
            ?: return
        if (!agent.enabled) {
            _uiState.update { it.copy(statusNotice = "${agent.name} is paused · Resume to run burst") }
            return
        }
        _uiState.update { it.copy(statusNotice = "Running 24× x402 burst for ${agent.name}…") }
        burstJob?.cancel()
        burstJob = viewModelScope.launch {
            simulator.burstPairs(agentName = agent.name, count = 24, agentAddress = agent.address).collect { pair ->
                ingestFeedPair(pair)
            }
        }
    }

    // ---- Guardrails & Whitelist ------------------------------------------------------------

    fun selectGuardrailTier(tier: GuardrailTier) {
        val updatedRules = _uiState.value.rules.copy(
            autoApproveBelow = tier.autoApproveBelow,
            perTxCap = tier.perTxCap,
            dailyBudget = tier.dailyBudget,
            velocityPerMinute = tier.velocityPerMinute,
        )
        applyRulesInternal(updatedRules, tier, "Policy set to ${tier.title} (${tier.stepNumber}/4)")
    }

    fun advanceGuardrailTier() {
        val next = _uiState.value.selectedGuardrailTier.next()
        selectGuardrailTier(next)
    }

    /**
     * Updates global guardrail rules while strictly enforcing `AgentGuard._validateRules` invariants:
     * `0 <= autoApproveBelow <= perTxCap <= dailyBudget` and `velocityPerMinute in 1..100`.
     */
    fun updateGlobalRules(candidate: GlobalRules): Boolean {
        val safeVelocity = candidate.velocityPerMinute.coerceIn(1, 100)
        val safeDaily = if (candidate.dailyBudget.micro < 100_000L) Usdc(100_000L) else candidate.dailyBudget
        val safePerTx = candidate.perTxCap.coerceAtLeastZero().let { if (it > safeDaily) safeDaily else it }
        val safeAuto = candidate.autoApproveBelow.coerceAtLeastZero().let { if (it > safePerTx) safePerTx else it }

        val sanitized = candidate.copy(
            autoApproveBelow = safeAuto,
            perTxCap = safePerTx,
            dailyBudget = safeDaily,
            velocityPerMinute = safeVelocity,
        )
        if (!sanitized.toAgentRules().isValid()) return false

        val matchedTier = GuardrailTier.matchingOrClosest(sanitized)
        applyRulesInternal(sanitized, matchedTier, "Guardrails synced to ${_uiState.value.agents.size} agents")
        return true
    }

    fun toggleWhitelistEnforced() {
        _uiState.update { state ->
            val next = !state.rules.whitelistEnforced
            state.copy(
                rules = state.rules.copy(whitelistEnforced = next),
                statusNotice = if (next) "Domain whitelist enforced" else "Domain whitelist relaxed",
            )
        }
    }

    fun addDomain(rawHost: String): Boolean {
        if (!Domains.isValidHostname(rawHost)) return false
        val normalized = Domains.normalize(rawHost)
        if (normalized in _uiState.value.rules.whitelist) {
            _uiState.update { it.copy(statusNotice = "$normalized already whitelisted") }
            return false
        }
        _uiState.update { state ->
            state.copy(
                rules = state.rules.copy(whitelist = state.rules.whitelist + normalized),
                statusNotice = "Whitelisted $normalized",
            )
        }
        return true
    }

    fun removeDomain(host: String): Boolean {
        val normalized = Domains.normalize(host)
        if (normalized !in _uiState.value.rules.whitelist) return false
        _uiState.update { state ->
            state.copy(
                rules = state.rules.copy(whitelist = state.rules.whitelist - normalized),
                statusNotice = "Removed $normalized from whitelist",
            )
        }
        return true
    }

    private fun applyRulesInternal(rules: GlobalRules, tier: GuardrailTier, notice: String) {
        val prevVelocity = _uiState.value.rules.velocityPerMinute
        if (prevVelocity != rules.velocityPerMinute) {
            // Mirrors AgentGuard.setAgentRules: reset rolling velocity window when limit changes
            engine.clearHistory()
        }
        val agentRules = rules.toAgentRules()
        _uiState.update { state ->
            state.copy(
                rules = rules,
                selectedGuardrailTier = tier,
                pulse = state.pulse.copy(dailyBudget = rules.dailyBudget),
                agents = state.agents.map { it.copy(rules = agentRules) },
                statusNotice = notice,
            )
        }
    }

    // ---- Vault & Sandbox -------------------------------------------------------------------

    fun topUpTestUsdc() {
        val drip = Usdc.fromDollars("10.00")
        _uiState.update { state ->
            state.copy(
                pulse = state.pulse.copy(vaultBalance = state.pulse.vaultBalance + drip),
                statusNotice = "+$10.00 Test USDC credited from Arc faucet",
            )
        }
    }

    fun depositToVault(amount: Usdc): Boolean {
        if (amount.micro <= 0L) return false
        _uiState.update { state ->
            state.copy(
                pulse = state.pulse.copy(vaultBalance = state.pulse.vaultBalance + amount),
                statusNotice = "Deposited ${amount.format()} USDC to your vault",
            )
        }
        return true
    }

    /** Withdrawals remain available even while frozen — matching `AgentGuard.withdraw()`. */
    fun withdrawFromVault(amount: Usdc): Boolean {
        val bal = _uiState.value.pulse.vaultBalance
        if (amount.micro <= 0L || amount > bal) return false
        _uiState.update { state ->
            state.copy(
                pulse = state.pulse.copy(vaultBalance = (state.pulse.vaultBalance - amount).coerceAtLeastZero()),
                statusNotice = "Withdrew ${amount.format()} USDC to owner wallet",
            )
        }
        return true
    }

    /**
     * Evaluates an x402 payment request in the Vault Sandbox through the real [GuardrailEngine],
     * updating live state (feed, alerts, velocity brake) and recording the verdict for display.
     */
    fun simulateX402Payment(
        agentAddress: String,
        rawHost: String,
        amount: Usdc,
        nowMs: Long = System.currentTimeMillis(),
    ): SandboxResult {
        val state = _uiState.value
        val host = Domains.normalize(rawHost).ifEmpty { "unknown.host" }
        val agent = state.agents.firstOrNull { it.address.equals(agentAddress, ignoreCase = true) }
            ?: state.agents.firstOrNull()
        if (agent == null) {
            val res = SandboxResult(
                agentName = "None",
                host = host,
                amount = amount,
                kind = SandboxVerdictKind.DENY,
                headline = "Denied · No registered agents",
                detail = "Deploy an agent in Agents before running x402 simulations.",
                timestampMs = nowMs,
            )
            _uiState.update { it.copy(lastSandboxResult = res) }
            return res
        }

        val verdict = engine.evaluate(
            agent = agent,
            host = host,
            amount = amount,
            rules = state.rules,
            frozen = state.pulse.frozen,
            nowMs = nowMs,
        )

        val result = when (verdict) {
            GuardrailVerdict.Allow -> {
                if (amount > state.pulse.vaultBalance) {
                    SandboxResult(
                        agentName = agent.name,
                        host = host,
                        amount = amount,
                        kind = SandboxVerdictKind.DENY,
                        headline = "Denied · Insufficient vault balance",
                        detail = "Available ${state.pulse.vaultBalance.format()} USDC < ${amount.format()} USDC.",
                        timestampMs = nowMs,
                    )
                } else {
                    val item = FeedItem(
                        id = "sim-${UUID.randomUUID()}",
                        agentName = agent.name,
                        host = host,
                        label = hostDisplayLabel(host),
                        kind = PaymentKind.X402,
                        amount = amount,
                        timestampMs = nowMs,
                        agentAddress = agent.address,
                    )
                    applyAllowedFeedItem(item, agent.address)
                    SandboxResult(
                        agentName = agent.name,
                        host = host,
                        amount = amount,
                        kind = SandboxVerdictKind.ALLOW,
                        headline = "Auto-Approved · Settled via x402",
                        detail = "${amount.format()} USDC <= ${agent.rules.autoApproveBelow.format()} auto-approve threshold.",
                        timestampMs = nowMs,
                    )
                }
            }

            is GuardrailVerdict.NeedsApproval -> {
                val alert = GuardrailAlert(
                    requestId = nextRequestSeq++,
                    agentName = agent.name,
                    agentAddress = agent.address,
                    host = host,
                    amount = amount,
                    limit = if (verdict.biometric) agent.rules.perTxCap else agent.rules.autoApproveBelow,
                    requiresBiometric = verdict.biometric,
                    expiresAtMs = nowMs + 3_600_000L,
                    reason = verdict.reason,
                )
                _uiState.update { cur ->
                    cur.copy(
                        pulse = cur.pulse.copy(
                            alerts = listOf(alert) + cur.pulse.alerts,
                            island = if (cur.pulse.frozen) IslandState.FROZEN else IslandState.LIMIT_HIT,
                        ),
                    )
                }
                SandboxResult(
                    agentName = agent.name,
                    host = host,
                    amount = amount,
                    kind = SandboxVerdictKind.NEEDS_APPROVAL,
                    headline = if (verdict.biometric) "Biometric Approval Queued" else "Owner Approval Queued",
                    detail = "${verdict.reason}. Alert #${alert.requestId} sent to Pulse.",
                    timestampMs = nowMs,
                )
            }

            is GuardrailVerdict.Deny -> SandboxResult(
                agentName = agent.name,
                host = host,
                amount = amount,
                kind = SandboxVerdictKind.DENY,
                headline = "Blocked by Guardrail",
                detail = verdict.reason,
                timestampMs = nowMs,
            )

            GuardrailVerdict.Brake -> {
                _uiState.update { cur ->
                    val updatedAgents = cur.agents.map { ag ->
                        if (ag.address.equals(agent.address, ignoreCase = true)) {
                            ag.copy(enabled = false, status = AgentStatus.LIMIT_HIT)
                        } else {
                            ag
                        }
                    }
                    cur.copy(
                        agents = updatedAgents,
                        pulse = cur.pulse.copy(
                            liveAgents = if (cur.pulse.frozen) 0 else updatedAgents.count { it.enabled },
                            island = if (cur.pulse.frozen) IslandState.FROZEN else IslandState.LIMIT_HIT,
                        ),
                    )
                }
                SandboxResult(
                    agentName = agent.name,
                    host = host,
                    amount = amount,
                    kind = SandboxVerdictKind.BRAKE,
                    headline = "Velocity Brake Tripped",
                    detail = "${agent.name} exceeded ${agent.rules.maxPaymentsPerMinute} tx/min and was auto-paused.",
                    timestampMs = nowMs,
                )
            }
        }

        _uiState.update {
            it.copy(
                lastSandboxResult = result,
                statusNotice = result.headline,
            )
        }
        return result
    }

    // ---- Profile, Network & Live RPC Sync --------------------------------------------------

    fun selectNetwork(network: Network) {
        if (!network.live) {
            _uiState.update { it.copy(statusNotice = "${network.title} deployment coming soon") }
            return
        }
        _uiState.update {
            it.copy(
                selectedNetwork = network,
                statusNotice = "Connected to ${network.title}",
            )
        }
    }

    fun syncArcTestnetRpc(silent: Boolean = false) {
        if (_uiState.value.rpcSyncInfo.syncing) return
        _uiState.update {
            it.copy(
                rpcSyncInfo = it.rpcSyncInfo.copy(
                    syncing = true,
                    statusText = "Querying rpc.testnet.arc.io…",
                ),
            )
        }
        viewModelScope.launch {
            val owner = _uiState.value.ownerAddress
            val res = rpcClient.fetchSnapshot(owner)
            res.onSuccess { snap ->
                val resolvedGuardian = when {
                    snap.onChainGuardian != null -> {
                        pendingBoundGuardian = null
                        snap.onChainGuardian
                    }
                    else -> {
                        val pending = pendingBoundGuardian
                        if (pending != null && System.currentTimeMillis() < pending.second) {
                            pending.first
                        } else {
                            pendingBoundGuardian = null
                            null
                        }
                    }
                }
                _uiState.update { cur ->
                    val chainStateLabel = if (snap.frozen) "Frozen" else "Active"
                    cur.copy(
                        pulse = cur.pulse.copy(
                            blockNumber = if (snap.blockNumber > 0L) snap.blockNumber else cur.pulse.blockNumber,
                            finalityMs = snap.latencyMs,
                        ),
                        rpcSyncInfo = RpcSyncInfo(
                            syncing = false,
                            syncedBlock = snap.blockNumber,
                            onChainVaultBalance = snap.vaultBalance,
                            onChainOwnerUsdc = snap.ownerUsdcBalance,
                            onChainFrozen = snap.frozen,
                            onChainWhitelistEnforced = snap.whitelistEnforced,
                            onChainOwner = snap.onChainOwner,
                            onChainGuardian = resolvedGuardian,
                            latencyMs = snap.latencyMs,
                            statusText = "Block #${snap.blockNumber} · $chainStateLabel · ${snap.vaultBalance.format()} (${snap.latencyMs} ms)",
                        ),
                        statusNotice = if (silent) cur.statusNotice else "Arc Testnet synced · Block #${snap.blockNumber}",
                    )
                }
                publishWidgetSnapshot(_uiState.value)
            }.onFailure { err ->
                val friendlyErr = formatNetworkError(err)
                _uiState.update { cur ->
                    cur.copy(
                        rpcSyncInfo = cur.rpcSyncInfo.copy(
                            syncing = false,
                            statusText = friendlyErr,
                        ),
                        statusNotice = if (silent) cur.statusNotice else "Arc RPC unreachable · Check network access",
                    )
                }
            }
        }
    }

    fun toggleBiometricGate() {
        _uiState.update { state ->
            val next = !state.biometricGateEnabled
            state.copy(
                biometricGateEnabled = next,
                statusNotice = if (next) "Biometric approval gate enabled" else "Biometric gate relaxed (demo)",
            )
        }
    }

    fun toggleLiveStream() {
        val next = !_uiState.value.liveStreamEnabled
        if (!next) {
            sseJob?.cancel()
        }
        _uiState.update { state ->
            state.copy(
                liveStreamEnabled = next,
                backendState = state.backendState.copy(
                    sseConnected = if (next && !state.demoMode && state.backendState.connected) true else false,
                ),
                statusNotice = if (next) "Live x402 stream active" else "Live x402 stream paused",
            )
        }
        if (next && !_uiState.value.demoMode && _uiState.value.backendState.connected) {
            startLiveSseFeed(preferences.backendBaseUrl)
        }
    }

    fun togglePushAlerts() {
        _uiState.update { state ->
            val next = !state.pushAlertsEnabled
            state.copy(
                pushAlertsEnabled = next,
                statusNotice = if (next) "Guardrail push alerts enabled" else "Push alerts muted",
            )
        }
    }

    fun showNotice(message: String) {
        if (message.isNotBlank()) {
            _uiState.update { it.copy(statusNotice = message) }
        }
    }

    fun notifyCopied(label: String) {
        _uiState.update { it.copy(statusNotice = "$label copied to clipboard") }
    }

    fun resetDemoWorkspace() {
        burstJob?.cancel()
        approvalProgressJob?.cancel()
        pendingCommitAction = null
        pendingBoundGuardian = null
        engine.clearHistory()
        val cur = _uiState.value
        _uiState.value = VetoUiState(
            demoMode = cur.demoMode,
            onboardingCompleted = cur.onboardingCompleted,
            biometricCapability = cur.biometricCapability,
            displayName = cur.displayName,
            ownerAddress = preferences.ownerAddress ?: VetoUiState.DEFAULT_OWNER_ADDRESS,
            guardianAddress = cur.guardianAddress,
            backendState = cur.backendState,
            statusNotice = "Workspace reset to default Arc Testnet state",
        )
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    // ---- Internal Feed Ingestion -----------------------------------------------------------

    /**
     * Evaluates an atomic `(x402, settlement)` pair against [GuardrailEngine].
     * Ensures rejected, paused, braked, or approval-gated calls NEVER leak orphaned settlement fees.
     */
    internal fun ingestFeedPair(pair: FeedEventPair) {
        val state = _uiState.value
        if (state.pulse.frozen) return
        val agent = if (pair.x402.agentAddress.isNotEmpty()) {
            state.agents.firstOrNull { it.address.equals(pair.x402.agentAddress, ignoreCase = true) }
        } else {
            state.agents.firstOrNull { it.name == pair.x402.agentName }
        } ?: return
        if (!agent.enabled) return

        when (val verdict = engine.evaluate(agent, pair.x402.host, pair.x402.amount, state.rules, state.pulse.frozen)) {
            is GuardrailVerdict.Deny -> return
            GuardrailVerdict.Brake -> {
                _uiState.update { cur ->
                    val updated = cur.agents.map {
                        if (it.address.equals(agent.address, ignoreCase = true)) {
                            it.copy(enabled = false, status = AgentStatus.LIMIT_HIT)
                        } else {
                            it
                        }
                    }
                    cur.copy(
                        agents = updated,
                        pulse = cur.pulse.copy(
                            liveAgents = updated.count { it.enabled },
                            island = IslandState.LIMIT_HIT,
                        ),
                        statusNotice = if (cur.pushAlertsEnabled) {
                            "Velocity brake auto-paused ${agent.name}"
                        } else {
                            cur.statusNotice
                        },
                    )
                }
                return
            }
            is GuardrailVerdict.NeedsApproval -> {
                val alert = GuardrailAlert(
                    requestId = nextRequestSeq++,
                    agentName = agent.name,
                    agentAddress = agent.address,
                    host = pair.x402.host,
                    amount = pair.x402.amount,
                    limit = if (verdict.biometric) agent.rules.perTxCap else agent.rules.autoApproveBelow,
                    requiresBiometric = verdict.biometric,
                    expiresAtMs = System.currentTimeMillis() + 3_600_000L,
                    reason = verdict.reason,
                )
                _uiState.update { cur ->
                    cur.copy(
                        pulse = cur.pulse.copy(
                            alerts = listOf(alert) + cur.pulse.alerts,
                            island = IslandState.LIMIT_HIT,
                        ),
                        statusNotice = if (cur.pushAlertsEnabled) {
                            "Guardrail alert raised for ${agent.name}"
                        } else {
                            cur.statusNotice
                        },
                    )
                }
                return
            }
            GuardrailVerdict.Allow -> Unit
        }

        val totalCost = pair.x402.amount + pair.settlement.amount
        if (totalCost > state.pulse.vaultBalance) return
        applyAllowedFeedItems(listOf(pair.x402, pair.settlement), agent.address)
    }

    private fun applyAllowedFeedItem(item: FeedItem, agentAddress: String?) {
        applyAllowedFeedItems(listOf(item), agentAddress)
    }

    private fun applyAllowedFeedItems(items: List<FeedItem>, agentAddress: String?) {
        if (items.isEmpty()) return
        val totalDelta = items.fold(Usdc.ZERO) { acc, item -> acc + item.amount }
        val x402Calls = items.count { it.kind == PaymentKind.X402 }
        _uiState.update { cur ->
            val nextHourly = bumpLatestHour(cur.pulse.spendByHour, totalDelta)
            val updatedAgents = if (agentAddress != null) {
                cur.agents.map { ag ->
                    if (ag.address.equals(agentAddress, ignoreCase = true)) {
                        val nextApis = items.fold(ag.apisPaid) { acc, item ->
                            if (item.kind == PaymentKind.X402) {
                                val prev = acc[item.host] ?: Usdc.ZERO
                                acc + (item.host to (prev + item.amount))
                            } else {
                                acc
                            }
                        }
                        ag.copy(
                            spentToday = ag.spentToday + totalDelta,
                            callsToday = ag.callsToday + x402Calls,
                            totalSpent = ag.totalSpent + totalDelta,
                            spendByHour = bumpLatestHour(ag.spendByHour, totalDelta),
                            apisPaid = nextApis,
                        )
                    } else {
                        ag
                    }
                }
            } else {
                cur.agents
            }
            val nextSpentToday = cur.pulse.spentToday + totalDelta
            val nextCallsToday = updatedAgents.sumOf { it.callsToday }
            val latestHost = items.firstOrNull { it.kind == PaymentKind.X402 }?.host ?: items.first().host
            cur.copy(
                pulse = cur.pulse.copy(
                    feed = (items.reversed() + cur.pulse.feed).take(60),
                    spentToday = nextSpentToday,
                    vaultBalance = (cur.pulse.vaultBalance - totalDelta).coerceAtLeastZero(),
                    spendByHour = nextHourly,
                ),
                agents = updatedAgents,
                spendHistory = syncTodayHistory(
                    history = cur.spendHistory,
                    todaySpent = nextSpentToday,
                    todayCalls = nextCallsToday,
                    topHost = latestHost,
                ),
            )
        }
    }

    private fun syncTodayHistory(
        history: List<DailySpendDay>,
        todaySpent: Usdc,
        todayCalls: Int,
        topHost: String,
    ): List<DailySpendDay> {
        if (history.isEmpty()) return history
        return history.mapIndexed { index, day ->
            if (index == history.lastIndex || day.isToday) {
                day.copy(
                    spent = todaySpent,
                    calls = todayCalls,
                    topHost = if (topHost.isNotBlank() && topHost != "arc.testnet") topHost else day.topHost,
                )
            } else {
                day
            }
        }
    }

    private fun bumpLatestHour(series: List<Usdc>, delta: Usdc): List<Usdc> {
        if (series.isEmpty()) return listOf(delta)
        return series.dropLast(1) + (series.last() + delta)
    }

    private fun hostDisplayLabel(host: String): String = when {
        host.contains("perplexity") -> "Perplexity API"
        host.contains("coingecko") -> "CoinGecko Data"
        host.contains("firecrawl") -> "Firecrawl Scrape"
        host.contains("exa") -> "Exa Search"
        else -> host
    }
}
