package com.example.veto.web3

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Arc Testnet & AgentGuard on-chain configuration ported from `web3/android-kotlin/core/ArcConfig.kt`.
 */
object ArcConfig {
    const val CHAIN_ID = 5042002L
    const val CHAIN_NAME = "Arc Testnet"
    const val RPC_URL = "https://rpc.testnet.arc.io"
    const val EXPLORER_BASE = "https://explorer.testnet.arc.io"

    /** USDC ERC-20 view (6 decimals). On Arc, native gas uses the same pool in 18 decimals — never mix. */
    const val USDC_ADDRESS = "0x3600000000000000000000000000000000000000"
    const val USDC_DECIMALS = 6

    /** Circle SCP / Wallets blockchain identifier. */
    const val CIRCLE_BLOCKCHAIN = "ARC-TESTNET"

    /**
     * Deployed AgentGuard contract on Arc Testnet (`contracts/AgentGuard.sol`),
     * owned by the user's personal Circle Owner Wallet (`0x5e41130e512f5937806803fdb5076d2efe85d374`).
     */
    const val AGENT_GUARD_ADDRESS = "0x9624170e8b34e8b02a4c65e37976c9d7234fb909"

    /** Public Circle Console App ID for user-controlled wallets (also resolved live via web3/server). */
    const val CIRCLE_APP_ID = "19dd70e8-2fcc-5eb8-87c4-09463be7ce13"

    /** Default local backend URL for `web3/server` (`bun run server` on port 3001). */
    const val BACKEND_BASE_URL = "http://10.0.2.2:3001"

    /** Loopback URL for physical devices connected via USB with `adb reverse tcp:3001 tcp:3001`. */
    const val USB_BACKEND_BASE_URL = "http://127.0.0.1:3001"

    /** 24/7 dedicated VPS `veto_backend` systemd service over HTTPS Cloudflare Tunnel. */
    const val VPS_BACKEND_BASE_URL = "https://veto.mercenta.xyz"

    /** Live Circle W3S + `web3/server` + hardware BiometricPrompt signing is active by default. */
    const val DEMO_MODE = false

    fun isAllowedExecutionTarget(address: String): Boolean =
        address.equals(AGENT_GUARD_ADDRESS, ignoreCase = true) ||
            address.equals(USDC_ADDRESS, ignoreCase = true)

    fun txUrl(hash: String): String = "$EXPLORER_BASE/tx/$hash"
    fun addressUrl(address: String): String = "$EXPLORER_BASE/address/$address"

    fun shortenAddress(address: String, prefixChars: Int = 6, suffixChars: Int = 4): String {
        val clean = address.trim()
        if (clean.length <= prefixChars + suffixChars + 1) return clean
        return "${clean.take(prefixChars)}…${clean.takeLast(suffixChars)}"
    }
}

/**
 * Exact 6-decimal USDC value type (micro-USDC as Long), locale-invariant across all device locales.
 * Mirrors `io.arc.agentguard.core.Usdc`.
 */
@JvmInline
value class Usdc(val micro: Long) : Comparable<Usdc> {
    operator fun plus(other: Usdc): Usdc {
        val sum = if (other.micro > 0 && micro > Long.MAX_VALUE - other.micro) {
            Long.MAX_VALUE
        } else if (other.micro < 0 && micro < Long.MIN_VALUE - other.micro) {
            Long.MIN_VALUE
        } else {
            micro + other.micro
        }
        return Usdc(sum)
    }

    operator fun minus(other: Usdc): Usdc {
        val diff = if (other.micro < 0 && micro > Long.MAX_VALUE + other.micro) {
            Long.MAX_VALUE
        } else if (other.micro > 0 && micro < Long.MIN_VALUE + other.micro) {
            Long.MIN_VALUE
        } else {
            micro - other.micro
        }
        return Usdc(diff)
    }

    override fun compareTo(other: Usdc): Int = micro.compareTo(other.micro)

    fun coerceAtLeastZero(): Usdc = if (micro < 0L) ZERO else this

    fun toBigInteger(): BigInteger = BigInteger.valueOf(micro.coerceAtLeast(0L))

    /**
     * Locale-invariant USDC display:
     * - "$42.80" for standard amounts
     * - "$0.0040" for sub-cent x402 nanopayments (or when [forceFine] is true)
     * - "$1,240.00" with thousand-grouping commas
     */
    fun format(forceFine: Boolean = false, showCents: Boolean = true): String {
        val safeMicro = micro.coerceAtLeast(0L)
        if (!showCents) {
            val roundedDollars = if (safeMicro <= Long.MAX_VALUE - 500_000L) {
                (safeMicro + 500_000L) / 1_000_000L
            } else {
                safeMicro / 1_000_000L
            }
            return "$${formatGroupedLong(roundedDollars)}"
        }
        val fine = forceFine || (safeMicro in 1L until 10_000L)
        val scale = if (fine) 4 else 2
        val decimal = BigDecimal(safeMicro)
            .movePointLeft(ArcConfig.USDC_DECIMALS)
            .setScale(scale, RoundingMode.HALF_UP)
        val plain = decimal.toPlainString()
        val dotIdx = plain.indexOf('.')
        val whole = if (dotIdx >= 0) plain.substring(0, dotIdx) else plain
        val frac = if (dotIdx >= 0) plain.substring(dotIdx) else ""
        return "$${formatGroupedString(whole)}$frac"
    }

    fun formatCompactDelta(): String {
        val safeMicro = micro.coerceAtLeast(0L)
        return "+${Usdc(safeMicro).format()}"
    }

    companion object {
        val ZERO = Usdc(0L)

        fun fromDollars(dollars: String): Usdc {
            val cleaned = dollars.trim().removePrefix("$").replace(",", "")
            val bd = runCatching { BigDecimal(cleaned) }.getOrNull() ?: return ZERO
            val scaled = bd.movePointRight(ArcConfig.USDC_DECIMALS)
                .setScale(0, RoundingMode.DOWN)
            return Usdc(scaled.toLong().coerceAtLeast(0L))
        }

        fun of(dollars: Double): Usdc {
            if (!dollars.isFinite() || dollars <= 0.0) return ZERO
            return Usdc(Math.round(dollars * 1_000_000.0))
        }

        fun from(value: BigInteger): Usdc {
            if (value <= BigInteger.ZERO) return ZERO
            val max = BigInteger.valueOf(Long.MAX_VALUE)
            return Usdc(if (value > max) Long.MAX_VALUE else value.toLong())
        }

        private fun formatGroupedLong(value: Long): String = formatGroupedString(value.toString())

        private fun formatGroupedString(raw: String): String {
            if (raw.length <= 3) return raw
            val sb = StringBuilder(raw.length + (raw.length - 1) / 3)
            val firstGroup = raw.length % 3
            if (firstGroup > 0) sb.append(raw, 0, firstGroup)
            var idx = firstGroup
            while (idx < raw.length) {
                if (sb.isNotEmpty()) sb.append(',')
                sb.append(raw, idx, idx + 3)
                idx += 3
            }
            return sb.toString()
        }
    }
}

/**
 * Pure-Kotlin Ethereum Keccak-256 (original Keccak padding 0x01) for Solidity ABI function
 * selectors and `AgentGuard.sol` domain whitelist hashes (`keccak256(bytes(hostname))`).
 */
object Keccak256 {
    private const val RATE_BYTES = 136
    private const val HASH_BYTES = 32

    private val ROUND_CONSTANTS = longArrayOf(
        0x0000000000000001L, 0x0000000000008082L, -0x7fffffffffff7f76L, -0x7fffffff7fff8000L,
        0x000000000000808bL, 0x0000000080000001L, -0x7fffffff7fff7f7fL, -0x7fffffffffff7ff7L,
        0x000000000000008aL, 0x0000000000000088L, 0x0000000080008009L, 0x000000008000000aL,
        0x000000008000808bL, -0x7fffffffffffff75L, -0x7fffffffffff7f77L, -0x7fffffffffff7ffdL,
        -0x7fffffffffff7ffeL, -0x7fffffffffffff80L, 0x000000000000800aL, -0x7fffffff7ffffff6L,
        -0x7fffffff7fff7f7fL, -0x7fffffffffff7f80L, 0x0000000080000001L, -0x7fffffff7fff7ff8L,
    )

    private val ROTATION_OFFSETS = intArrayOf(
        0, 1, 62, 28, 27,
        36, 44, 6, 55, 20,
        3, 10, 43, 25, 39,
        41, 45, 15, 21, 8,
        18, 2, 61, 56, 14,
    )

    fun hash(input: ByteArray): ByteArray {
        val state = LongArray(25)
        val paddedLength = ((input.size / RATE_BYTES) + 1) * RATE_BYTES
        val padded = ByteArray(paddedLength)
        System.arraycopy(input, 0, padded, 0, input.size)
        padded[input.size] = (padded[input.size].toInt() xor 0x01).toByte()
        padded[paddedLength - 1] = (padded[paddedLength - 1].toInt() xor 0x80).toByte()

        var offset = 0
        while (offset < paddedLength) {
            for (i in 0 until RATE_BYTES / 8) {
                state[i] = state[i] xor readLittleEndianLong(padded, offset + i * 8)
            }
            keccakF1600(state)
            offset += RATE_BYTES
        }

        val out = ByteArray(HASH_BYTES)
        for (i in 0 until HASH_BYTES / 8) {
            writeLittleEndianLong(state[i], out, i * 8)
        }
        return out
    }

    fun hashHex(text: String): String = "0x" + hash(text.toByteArray(Charsets.UTF_8)).toHex()

    fun selector(signature: String): String =
        "0x" + hash(signature.toByteArray(Charsets.UTF_8)).copyOfRange(0, 4).toHex()

    fun ByteArray.toHex(): String = buildString(size * 2) {
        val hex = "0123456789abcdef"
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(hex[v ushr 4])
            append(hex[v and 0x0F])
        }
    }

    private fun keccakF1600(a: LongArray) {
        val c = LongArray(5)
        val d = LongArray(5)
        val b = LongArray(25)

        for (round in 0 until 24) {
            // Theta
            for (x in 0 until 5) {
                c[x] = a[x] xor a[x + 5] xor a[x + 10] xor a[x + 15] xor a[x + 20]
            }
            for (x in 0 until 5) {
                d[x] = c[(x + 4) % 5] xor rotateLeft(c[(x + 1) % 5], 1)
            }
            for (y in 0 until 5) {
                val row = y * 5
                for (x in 0 until 5) {
                    a[row + x] = a[row + x] xor d[x]
                }
            }

            // Rho and Pi
            for (y in 0 until 5) {
                for (x in 0 until 5) {
                    val idx = x + 5 * y
                    val nx = y
                    val ny = (2 * x + 3 * y) % 5
                    b[nx + 5 * ny] = rotateLeft(a[idx], ROTATION_OFFSETS[idx])
                }
            }

            // Chi
            for (y in 0 until 5) {
                val row = y * 5
                for (x in 0 until 5) {
                    a[row + x] = b[row + x] xor (b[row + (x + 1) % 5].inv() and b[row + (x + 2) % 5])
                }
            }

            // Iota
            a[0] = a[0] xor ROUND_CONSTANTS[round]
        }
    }

    private fun rotateLeft(value: Long, shift: Int): Long =
        if (shift == 0) value else (value shl shift) or (value ushr (64 - shift))

    private fun readLittleEndianLong(bytes: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = result or ((bytes[offset + i].toLong() and 0xFFL) shl (i * 8))
        }
        return result
    }

    private fun writeLittleEndianLong(value: Long, out: ByteArray, offset: Int) {
        for (i in 0 until 8) {
            out[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
    }
}

/** `keccak256(bytes(hostname))` matching `AgentGuard.sol` domain whitelist keys. */
object Domains {
    private val LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val TLD_REGEX = Regex("^[a-z]{2,63}$")

    fun normalize(hostname: String): String = hostname.trim().lowercase()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringBefore(':')

    fun isValidHostname(raw: String): Boolean {
        val normalized = normalize(raw)
        if (normalized.isEmpty() || normalized.length > 253) return false
        if (normalized.any { it.isWhitespace() }) return false
        val labels = normalized.split('.')
        if (labels.size < 2) return false
        if (labels.any { !LABEL_REGEX.matches(it) }) return false
        return TLD_REGEX.matches(labels.last())
    }

    fun hashBytes(hostname: String): ByteArray =
        Keccak256.hash(normalize(hostname).toByteArray(Charsets.UTF_8))

    fun hashHex(hostname: String): String =
        Keccak256.hashHex(normalize(hostname))

    fun shortHash(hostname: String): String {
        val full = hashHex(hostname)
        return "${full.take(10)}…${full.takeLast(4)}"
    }
}
