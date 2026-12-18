package com.example.veto.model

import com.example.veto.web3.Domains
import com.example.veto.web3.Usdc
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.UUID
import kotlin.random.Random

sealed interface GuardrailVerdict {
    /** Below auto-approve threshold — executes immediately. */
    data object Allow : GuardrailVerdict

    /** Exceeds auto-approve threshold; requires owner signature (and biometrics above hard cap). */
    data class NeedsApproval(val reason: String, val biometric: Boolean) : GuardrailVerdict

    /** Rejected by active guardrail policy. */
    data class Deny(val reason: String) : GuardrailVerdict

    /** Agent exceeded rolling 60-second payment velocity — auto-paused. */
    data object Brake : GuardrailVerdict
}

/**
 * Off-chain mirror of `contracts/AgentGuard.sol` rules for sub-cent x402 Nanopayments.
 * Ported faithfully from `web3/android-kotlin/domain/GuardrailEngine.kt`.
 */
class GuardrailEngine {
    private val recentByAgent = HashMap<String, ArrayDeque<Long>>()

    @Synchronized
    fun evaluate(
        agent: Agent,
        host: String,
        amount: Usdc,
        rules: GlobalRules,
        frozen: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): GuardrailVerdict {
        if (frozen) return GuardrailVerdict.Deny("Vault is FROZEN")
        if (!agent.enabled) return GuardrailVerdict.Deny("${agent.name} is paused")
        if (amount.micro <= 0L) return GuardrailVerdict.Deny("Amount must be positive")

        val normalizedHost = Domains.normalize(host)
        if (rules.whitelistEnforced && normalizedHost !in rules.whitelist) {
            return GuardrailVerdict.Deny("$normalizedHost is not whitelisted")
        }

        // Exact rolling 60-second velocity window matching AgentGuard.sol PaymentWindow
        val window = recentByAgent.getOrPut(agent.address.lowercase()) { ArrayDeque() }
        while (window.isNotEmpty() && nowMs - window.first() >= 60_000L) {
            window.removeFirst()
        }
        if (window.size >= agent.rules.maxPaymentsPerMinute) {
            return GuardrailVerdict.Brake
        }

        // Check daily budget BEFORE consuming a velocity slot (mirrors AgentGuard.sol revert-before-write)
        if (agent.spentToday + amount > agent.rules.dailyBudget) {
            return GuardrailVerdict.Deny("Daily budget ${agent.rules.dailyBudget.format()} reached")
        }

        window.addLast(nowMs)

        return when {
            amount <= agent.rules.autoApproveBelow -> GuardrailVerdict.Allow
            amount > agent.rules.perTxCap -> GuardrailVerdict.NeedsApproval(
                reason = "Exceeds ${agent.rules.perTxCap.format()} per-tx cap",
                biometric = true,
            )
            else -> GuardrailVerdict.NeedsApproval(
                reason = "Exceeds ${agent.rules.autoApproveBelow.format()} auto-approve",
                biometric = false,
            )
        }
    }

    @Synchronized
    fun clearHistory(agentAddress: String? = null) {
        if (agentAddress == null) {
            recentByAgent.clear()
        } else {
            recentByAgent.remove(agentAddress.lowercase())
        }
    }
}

data class FeedEventPair(
    val x402: FeedItem,
    val settlement: FeedItem,
)

/**
 * Simulated live x402 Nanopayment + Arc Settlement producer for Demo Mode and Sandbox bursts.
 * Ported from `web3/android-kotlin/data/X402Feed.kt`.
 */
class X402FeedSimulator {
    data class SimulatedApi(val host: String, val label: String, val micro: Long)

    private val apis = listOf(
        SimulatedApi("api.perplexity.ai", "Perplexity API", 4_000L),
        SimulatedApi("api.coingecko.com", "CoinGecko Data", 1_500L),
        SimulatedApi("api.firecrawl.dev", "Firecrawl Scrape", 2_500L),
        SimulatedApi("api.perplexity.ai", "Perplexity Sonar", 3_200L),
    )

    fun nextEventPair(
        agentName: String,
        nowMs: Long = System.currentTimeMillis(),
        agentAddress: String = "",
    ): FeedEventPair {
        val api = apis.random()
        return FeedEventPair(
            x402 = FeedItem(
                id = UUID.randomUUID().toString(),
                agentName = agentName,
                host = api.host,
                label = api.label,
                kind = PaymentKind.X402,
                amount = Usdc(api.micro),
                timestampMs = nowMs,
                agentAddress = agentAddress,
            ),
            settlement = FeedItem(
                id = UUID.randomUUID().toString(),
                agentName = agentName,
                host = "arc.testnet",
                label = "Arc Settlement",
                kind = PaymentKind.SETTLEMENT,
                amount = Usdc(100L),
                timestampMs = nowMs,
                txHash = "0x" + UUID.randomUUID().toString().replace("-", "").take(16),
                agentAddress = agentAddress,
            ),
        )
    }

    fun nextPair(
        agentName: String,
        nowMs: Long = System.currentTimeMillis(),
        agentAddress: String = "",
    ): List<FeedItem> {
        val pair = nextEventPair(agentName, nowMs, agentAddress)
        return listOf(pair.x402, pair.settlement)
    }

    fun streamPairs(agentProvider: () -> Pair<String, String>?): Flow<FeedEventPair> = flow {
        while (true) {
            delay(Random.nextLong(3_200L, 5_600L))
            val (agentName, agentAddress) = agentProvider() ?: continue
            emit(nextEventPair(agentName = agentName, agentAddress = agentAddress))
        }
    }

    fun burstPairs(agentName: String, count: Int = 24, agentAddress: String = ""): Flow<FeedEventPair> = flow {
        repeat(count) {
            emit(nextEventPair(agentName = agentName, agentAddress = agentAddress))
            delay(Random.nextLong(55L, 120L))
        }
    }
}
