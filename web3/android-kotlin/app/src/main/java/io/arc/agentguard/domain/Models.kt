package io.arc.agentguard.domain

import io.arc.agentguard.core.Usdc

enum class AgentStatus { LIVE, PAUSED, FROZEN, LIMIT_HIT }

data class AgentRules(
    val dailyBudget: Usdc,
    val perTxCap: Usdc,
    val autoApproveBelow: Usdc,
    val maxPaymentsPerMinute: Int,
)

data class Agent(
    val address: String,
    val name: String,
    val walletId: String,          // Circle developer-controlled wallet id
    val enabled: Boolean,
    val rules: AgentRules,
    val spentToday: Usdc,
    val callsToday: Int,
    val totalSpent: Usdc,
    val status: AgentStatus,
    /** Last 24 hourly buckets for the profile chart, oldest first. */
    val spendByHour: List<Usdc> = emptyList(),
    /** hostname -> total paid */
    val apisPaid: Map<String, Usdc> = emptyMap(),
) {
    val budgetFraction: Float
        get() = if (rules.dailyBudget.micro == 0L) 0f
        else (spentToday.micro.toFloat() / rules.dailyBudget.micro).coerceIn(0f, 1f)
}

enum class PaymentKind { X402, SETTLEMENT }

/** One row of the live Nanopayments feed. */
data class FeedItem(
    val id: String,
    val agentName: String,
    val label: String,             // "Perplexity API"
    val kind: PaymentKind,         // shown as "x402" or omitted for settlement
    val amount: Usdc,
    val timestampMs: Long,
    val txHash: String? = null,
)

/** Payment above auto-approve threshold, waiting for the owner. Mirrors AgentGuard.PendingRequest. */
data class GuardrailAlert(
    val requestId: Long,
    val agentName: String,
    val agentAddress: String,
    val host: String,              // firecrawl.dev
    val amount: Usdc,
    val limit: Usdc,
    val requiresBiometric: Boolean,
    val expiresAtMs: Long,
)

data class GlobalRules(
    val autoApproveBelow: Usdc = Usdc.fromDollars("0.05"),
    val perTxCap: Usdc = Usdc.fromDollars("1.00"),
    val dailyBudget: Usdc = Usdc.fromDollars("5.00"),
    val velocityPerMinute: Int = 20,
    val whitelistEnforced: Boolean = true,
    val whitelist: Set<String> = setOf(
        "api.perplexity.ai", "api.coingecko.com", "api.firecrawl.dev",
    ),
)

enum class Network(val title: String, val live: Boolean) {
    ARC_TESTNET("Arc Testnet", true),
    BASE("Base", false),
    STARKNET("Starknet", false),
}

enum class IslandState { CALM, LIMIT_HIT, FROZEN }

data class PulseState(
    val vaultBalance: Usdc = Usdc.ZERO,
    val spentToday: Usdc = Usdc.ZERO,
    val dailyBudget: Usdc = Usdc.ZERO,
    val frozen: Boolean = false,
    val liveAgents: Int = 0,
    val finalityMs: Long = 0,
    val blockNumber: Long = 0,
    val island: IslandState = IslandState.CALM,
    val alerts: List<GuardrailAlert> = emptyList(),
    val feed: List<FeedItem> = emptyList(),
    /** 24 hourly buckets for the dot-matrix chart, oldest first. */
    val spendByHour: List<Usdc> = emptyList(),
)
