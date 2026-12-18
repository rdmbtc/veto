package io.arc.agentguard.core

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/** Arc Testnet facts. Values come from Arc Studio's registry; do not retype them from memory. */
object ArcConfig {
    const val CHAIN_ID = 5042002L
    const val CHAIN_NAME = "Arc Testnet"
    const val RPC_URL = "https://rpc.testnet.arc.io"
    const val EXPLORER_BASE = "https://explorer.testnet.arc.io"

    /** USDC ERC-20 view (6 decimals). On Arc, native gas is the SAME USDC pool with 18 decimals. */
    const val USDC_ADDRESS = "0x3600000000000000000000000000000000000000"
    const val USDC_DECIMALS = 6

    /** Circle SCP / Wallets blockchain enum. */
    const val CIRCLE_BLOCKCHAIN = "ARC-TESTNET"

    /**
     * AgentGuard on Arc Testnet (constructor: owner, usdc),
     * owned by the user's personal Circle Owner Wallet (`0x5e41130e512f5937806803fdb5076d2efe85d374`).
     */
    const val AGENT_GUARD_ADDRESS = "0x9624170e8b34e8b02a4c65e37976c9d7234fb909"

    /** true = simulated agents and feed (safe for recording). Flip to false once your backend and owner wallet exist. */
    const val DEMO_MODE = true

    /** Circle Console App ID for user-controlled wallets. A public identifier, safe to ship in the APK. */
    const val CIRCLE_APP_ID = "19dd70e8-2fcc-5eb8-87c4-09463be7ce13"

    /** Your thin backend that holds CIRCLE_API_KEY + entity secret. Never ship those in the APK. */
    const val BACKEND_BASE_URL = "https://your-backend.example.com"

    fun txUrl(hash: String) = "$EXPLORER_BASE/tx/$hash"
    fun addressUrl(address: String) = "$EXPLORER_BASE/address/$address"
}

/**
 * USDC amounts are always held as micro-USDC (Long, 6 decimals), exactly like the ERC-20 view.
 * Never mix with the 18-decimal native gas view.
 */
@JvmInline
value class Usdc(val micro: Long) : Comparable<Usdc> {
    operator fun plus(o: Usdc) = Usdc(micro + o.micro)
    operator fun minus(o: Usdc) = Usdc(micro - o.micro)
    override fun compareTo(other: Usdc) = micro.compareTo(other.micro)

    fun toBigInteger(): BigInteger = BigInteger.valueOf(micro)

    /** "$42.80" for big amounts, "$0.0040" for sub-cent nanopayments. */
    fun format(forceFine: Boolean = false): String {
        val v = BigDecimal(micro).movePointLeft(ArcConfig.USDC_DECIMALS)
        val scale = if (forceFine || (micro != 0L && micro < 10_000L)) 4 else 2
        return "$" + v.setScale(scale, RoundingMode.HALF_UP).toPlainString()
    }

    companion object {
        val ZERO = Usdc(0)
        fun fromDollars(s: String): Usdc =
            Usdc(BigDecimal(s).movePointRight(ArcConfig.USDC_DECIMALS).setScale(0, RoundingMode.DOWN).toLong())
        fun of(dollars: Double): Usdc = Usdc(Math.round(dollars * 1_000_000.0))
        fun from(v: BigInteger) = Usdc(v.toLong())
    }
}

/** keccak256(hostname), the on-chain domain key used by AgentGuard's whitelist. */
object Domains {
    fun hash(hostname: String): ByteArray =
        org.web3j.crypto.Hash.sha3(hostname.trim().lowercase().toByteArray(Charsets.UTF_8))
}
