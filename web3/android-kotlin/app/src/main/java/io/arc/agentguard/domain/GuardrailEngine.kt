package io.arc.agentguard.domain

import io.arc.agentguard.core.Usdc

sealed interface Verdict {
    /** Pay instantly (below auto-approve threshold). */
    data object Allow : Verdict
    /** Needs the owner. [biometric] when above the per-transaction cap. */
    data class NeedsApproval(val reason: String, val biometric: Boolean) : Verdict
    data class Deny(val reason: String) : Verdict
    /** Agent exceeded N payments/min: auto-pause it. */
    data object Brake : Verdict
}

/**
 * Offchain mirror of AgentGuard's rules. Sub-cent x402 Nanopayments are metered here
 * (they settle in batches through Circle Gateway); the contract enforces the same rules
 * for anything that settles onchain. Keep the two in sync.
 */
class GuardrailEngine {
    private val recent = HashMap<String, ArrayDeque<Long>>()

    fun evaluate(
        agent: Agent,
        host: String,
        amount: Usdc,
        rules: GlobalRules,
        frozen: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Verdict {
        if (frozen) return Verdict.Deny("Vault is FROZEN")
        if (!agent.enabled) return Verdict.Deny("${agent.name} is paused")
        if (rules.whitelistEnforced && host.lowercase() !in rules.whitelist)
            return Verdict.Deny("$host is not whitelisted")

        // Velocity brake: exact rolling 60 s window.
        val q = recent.getOrPut(agent.address) { ArrayDeque() }
        while (q.isNotEmpty() && nowMs - q.first() >= 60_000) q.removeFirst()
        if (q.size >= agent.rules.maxPaymentsPerMinute) return Verdict.Brake
        q.addLast(nowMs)

        if (agent.spentToday + amount > agent.rules.dailyBudget)
            return Verdict.Deny("Daily budget ${agent.rules.dailyBudget.format()} reached")

        return when {
            amount <= agent.rules.autoApproveBelow -> Verdict.Allow
            amount > agent.rules.perTxCap ->
                Verdict.NeedsApproval("exceeds ${agent.rules.perTxCap.format()} limit", biometric = true)
            else ->
                Verdict.NeedsApproval("exceeds ${agent.rules.autoApproveBelow.format()} auto-approve", biometric = false)
        }
    }
}
