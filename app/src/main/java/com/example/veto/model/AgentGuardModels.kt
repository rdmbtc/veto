package com.example.veto.model

import com.example.veto.web3.Usdc
import kotlin.math.roundToInt

/**
 * Primary 5 navigation tabs matching the user's specification:
 * 1. Pulse (Главный экран)
 * 2. Agents (Парк агентов)
 * 3. Rules (Guardrails — правила безопасности)
 * 4. Vault (Кошелек и песочница)
 * 5. Profile
 */
enum class VetoTab(val route: String, val label: String) {
    PULSE("pulse", "Pulse"),
    AGENTS("agents", "Agents"),
    RULES("rules", "Rules"),
    VAULT("vault", "Vault"),
    PROFILE("profile", "Profile"),
}

enum class AgentsSubTab(val label: String) {
    FLEET("Fleet"),
    ACTIVITY("Activity"),
}

enum class RulesSubTab(val label: String) {
    LIMITS("Limits"),
    WHITELIST("Whitelist"),
}

enum class VaultSubTab(val label: String) {
    VAULT("Vault"),
    SANDBOX("Sandbox"),
}

enum class AgentStatus(val label: String) {
    LIVE("Live"),
    PAUSED("Paused"),
    FROZEN("Frozen"),
    LIMIT_HIT("Limit Hit"),
}

data class AgentRules(
    val dailyBudget: Usdc,
    val perTxCap: Usdc,
    val autoApproveBelow: Usdc,
    val maxPaymentsPerMinute: Int,
) {
    /** Matches `AgentGuard._validateRules` invariants on-chain. */
    fun isValid(): Boolean =
        maxPaymentsPerMinute in 1..100 &&
            autoApproveBelow.micro >= 0L &&
            autoApproveBelow <= perTxCap &&
            perTxCap <= dailyBudget &&
            dailyBudget.micro > 0L
}

data class Agent(
    val address: String,
    val name: String,
    val walletId: String,
    val roleTag: String,
    val enabled: Boolean,
    val rules: AgentRules,
    val spentToday: Usdc,
    val callsToday: Int,
    val totalSpent: Usdc,
    val status: AgentStatus,
    val spendByHour: List<Usdc> = emptyList(),
    val apisPaid: Map<String, Usdc> = emptyMap(),
) {
    val budgetFraction: Float
        get() = if (rules.dailyBudget.micro <= 0L) {
            0f
        } else {
            (spentToday.micro.toFloat() / rules.dailyBudget.micro.toFloat()).coerceIn(0f, 1f)
        }
}

enum class PaymentKind(val badge: String) {
    X402("x402"),
    SETTLEMENT("Arc"),
}

data class FeedItem(
    val id: String,
    val agentName: String,
    val host: String,
    val label: String,
    val kind: PaymentKind,
    val amount: Usdc,
    val timestampMs: Long,
    val txHash: String? = null,
    val agentAddress: String = "",
)

data class GuardrailAlert(
    val requestId: Long,
    val agentName: String,
    val agentAddress: String,
    val host: String,
    val amount: Usdc,
    val limit: Usdc,
    val requiresBiometric: Boolean,
    val expiresAtMs: Long,
    val reason: String = "Exceeds auto-approve limit",
    val source: String = "local",
    val payTo: String? = null,
    val resource: String? = null,
    val description: String? = null,
)

data class GlobalRules(
    val autoApproveBelow: Usdc = Usdc.fromDollars("0.05"),
    val perTxCap: Usdc = Usdc.fromDollars("1.00"),
    val dailyBudget: Usdc = Usdc.fromDollars("5.00"),
    val velocityPerMinute: Int = 20,
    val whitelistEnforced: Boolean = true,
    val whitelist: Set<String> = linkedSetOf(
        "api.perplexity.ai",
        "api.coingecko.com",
        "api.firecrawl.dev",
    ),
) {
    fun toAgentRules(): AgentRules = AgentRules(
        dailyBudget = dailyBudget,
        perTxCap = perTxCap,
        autoApproveBelow = autoApproveBelow,
        maxPaymentsPerMinute = velocityPerMinute,
    )
}

/**
 * Four security posture tiers mapped onto our signature 270° radial gauge on Rules.
 */
enum class GuardrailTier(
    val stepNumber: Int,
    val title: String,
    val nextActionTitle: String,
    val progressFraction: Float,
    val autoApproveBelow: Usdc,
    val perTxCap: Usdc,
    val dailyBudget: Usdc,
    val velocityPerMinute: Int,
) {
    STRICT(
        stepNumber = 1,
        title = "Strict",
        nextActionTitle = "Switch to Balanced",
        progressFraction = 0.25f,
        autoApproveBelow = Usdc.fromDollars("0.02"),
        perTxCap = Usdc.fromDollars("0.50"),
        dailyBudget = Usdc.fromDollars("2.00"),
        velocityPerMinute = 10,
    ),
    BALANCED(
        stepNumber = 2,
        title = "Balanced",
        nextActionTitle = "Switch to Autonomous",
        progressFraction = 0.50f,
        autoApproveBelow = Usdc.fromDollars("0.05"),
        perTxCap = Usdc.fromDollars("1.00"),
        dailyBudget = Usdc.fromDollars("5.00"),
        velocityPerMinute = 20,
    ),
    AUTONOMOUS(
        stepNumber = 3,
        title = "Autonomous",
        nextActionTitle = "Switch to High Flow",
        progressFraction = 0.75f,
        autoApproveBelow = Usdc.fromDollars("0.25"),
        perTxCap = Usdc.fromDollars("2.50"),
        dailyBudget = Usdc.fromDollars("15.00"),
        velocityPerMinute = 40,
    ),
    HIGH_FLOW(
        stepNumber = 4,
        title = "High Flow",
        nextActionTitle = "Reset to Strict",
        progressFraction = 1.00f,
        autoApproveBelow = Usdc.fromDollars("0.50"),
        perTxCap = Usdc.fromDollars("5.00"),
        dailyBudget = Usdc.fromDollars("30.00"),
        velocityPerMinute = 60,
    );

    fun next(): GuardrailTier = when (this) {
        STRICT -> BALANCED
        BALANCED -> AUTONOMOUS
        AUTONOMOUS -> HIGH_FLOW
        HIGH_FLOW -> STRICT
    }

    companion object {
        fun matchingOrClosest(rules: GlobalRules): GuardrailTier =
            entries.firstOrNull {
                it.autoApproveBelow == rules.autoApproveBelow &&
                    it.perTxCap == rules.perTxCap &&
                    it.dailyBudget == rules.dailyBudget &&
                    it.velocityPerMinute == rules.velocityPerMinute
            } ?: when {
                rules.dailyBudget <= Usdc.fromDollars("3.00") -> STRICT
                rules.dailyBudget <= Usdc.fromDollars("10.00") -> BALANCED
                rules.dailyBudget <= Usdc.fromDollars("20.00") -> AUTONOMOUS
                else -> HIGH_FLOW
            }
    }
}

enum class Network(val title: String, val chainId: Long, val live: Boolean) {
    ARC_TESTNET("Arc Testnet", 5042002L, true),
    BASE("Base", 84532L, false),
    STARKNET("Starknet", 0L, false),
}

enum class IslandState(val label: String) {
    CALM("Protected"),
    LIMIT_HIT("Alert Pending"),
    FROZEN("Vault Frozen"),
}

data class PulseState(
    val vaultBalance: Usdc = Usdc.fromDollars("42.80"),
    val spentToday: Usdc = Usdc.fromDollars("1.42"),
    val dailyBudget: Usdc = Usdc.fromDollars("5.00"),
    val frozen: Boolean = false,
    val liveAgents: Int = 2,
    val finalityMs: Long = 420L,
    val blockNumber: Long = 849_214L,
    val island: IslandState = IslandState.LIMIT_HIT,
    val alerts: List<GuardrailAlert> = emptyList(),
    val feed: List<FeedItem> = emptyList(),
    val spendByHour: List<Usdc> = emptyList(),
) {
    val budgetUtilization: Float
        get() = if (dailyBudget.micro <= 0L) {
            0f
        } else {
            (spentToday.micro.toFloat() / dailyBudget.micro.toFloat()).coerceIn(0f, 1f)
        }
}

enum class SandboxVerdictKind { ALLOW, NEEDS_APPROVAL, DENY, BRAKE }

data class SandboxResult(
    val agentName: String,
    val host: String,
    val amount: Usdc,
    val kind: SandboxVerdictKind,
    val headline: String,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class RpcSyncInfo(
    val syncing: Boolean = false,
    val syncedBlock: Long? = null,
    val onChainVaultBalance: Usdc? = null,
    val onChainOwnerUsdc: Usdc? = null,
    val onChainFrozen: Boolean? = null,
    val onChainWhitelistEnforced: Boolean? = null,
    val onChainOwner: String? = null,
    val onChainGuardian: String? = null,
    val latencyMs: Long? = null,
    val statusText: String = "Arc Testnet · Ready to sync",
)

data class BackendConnectionState(
    val baseUrl: String = com.example.veto.web3.ArcConfig.BACKEND_BASE_URL,
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val apiKeyReady: Boolean = false,
    val entitySecretReady: Boolean = false,
    val watcherRunning: Boolean = false,
    val watcherHead: Long = 0L,
    val userId: String? = null,
    val ownerWalletId: String? = null,
    val ownerWalletReady: Boolean = false,
    val ownerSetupPending: Boolean = false,
    val sseConnected: Boolean = false,
    val firewallBlocked: Boolean = false,
    val statusLabel: String = "Connecting to web3/server…",
)

sealed interface CircleChallengeOutcome {
    data class Completed(
        val status: String,
        val type: String,
        val txHash: String? = null,
    ) : CircleChallengeOutcome

    data object Cancelled : CircleChallengeOutcome
    data class Failed(val message: String) : CircleChallengeOutcome
}

data class PendingCircleChallenge(
    val id: String,
    val title: String,
    val subtitle: String,
    val targetContract: String,
    val callData: String?,
    val appId: String,
    val userToken: String,
    val encryptionKey: String,
    val challengeId: String,
    val backendBaseUrl: String,
    val isWalletSetup: Boolean = false,
    val biometricVerified: Boolean = false,
    val approvalRequestId: Long? = null,
)

data class SignedTransactionRecord(
    val action: String,
    val targetContract: String,
    val challengeId: String?,
    val txHash: String?,
    val viaBiometric: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Single day cell in the 28-day Activity Calendar Dot Grid showing how much USDC was spent and when.
 */
data class DailySpendDay(
    val dayKey: String,
    val dayOfMonth: Int,
    val monthShort: String,
    val weekdayShort: String,
    val spent: Usdc,
    val calls: Int,
    val topHost: String,
    val isToday: Boolean = false,
)

/**
 * Ordered steps displayed in the animated Multi-Step Progress rail right after approving a payment alert.
 */
enum class ApprovalStep(val shortLabel: String, val detail: String) {
    VERIFIED("Verified", "Owner approval verified"),
    POLICY("Policy", "Guardrails & whitelist passed"),
    SIGNING("Signed", "Payment authorization sealed"),
    SETTLED("Settled", "Confirmed on Arc Network"),
}

data class ApprovalProgressState(
    val requestId: Long,
    val agentName: String,
    val host: String,
    val amount: Usdc,
    val currentStepIndex: Int, // 0..3 active step; 4 = fully settled
    val failedMessage: String? = null,
    val txHash: String? = null,
    val finalityMs: Long = 420L,
) {
    val isComplete: Boolean
        get() = currentStepIndex >= ApprovalStep.entries.size && failedMessage == null
}

/**
 * Three concentric-ring metrics for the Daily Runway radial gauge chart in Veto's warm palette:
 * - Outer (Persimmon Orange): Daily budget remaining
 * - Middle (Warm Amber): Vault liquidity reserve
 * - Inner (Sage Green): Active guardrail safety score
 */
data class DailyRunwayMetrics(
    val budgetRemainingFraction: Float,
    val vaultLiquidityFraction: Float,
    val safetyScoreFraction: Float,
) {
    val budgetRemainingPercent: Int
        get() = (budgetRemainingFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    val vaultLiquidityPercent: Int
        get() = (vaultLiquidityFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    val safetyScorePercent: Int
        get() = (safetyScoreFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    val averageScorePercent: Int
        get() = (((budgetRemainingFraction.coerceIn(0f, 1f) +
            vaultLiquidityFraction.coerceIn(0f, 1f) +
            safetyScoreFraction.coerceIn(0f, 1f)) / 3f) * 100f).roundToInt()
}
