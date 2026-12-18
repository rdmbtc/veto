package com.example.veto.web3

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ArcChainSnapshot(
    val blockNumber: Long,
    val vaultBalance: Usdc,
    val frozen: Boolean,
    val whitelistEnforced: Boolean,
    val ownerUsdcBalance: Usdc,
    val latencyMs: Long,
    val onChainOwner: String? = null,
    val onChainGuardian: String? = null,
)

/**
 * Pure-Kotlin lightweight read-only JSON-RPC 2.0 client for Arc Testnet (`https://rpc.testnet.arc.io`).
 * Executes `eth_blockNumber` and `eth_call` queries against `AgentGuard.sol` and ERC-20 `USDC`
 * with zero Android-stubbed `org.json` dependencies so it runs identically on Android and JVM tests.
 */
class ArcRpcClient(
    private val rpcUrl: String = ArcConfig.RPC_URL,
    private val guardAddress: String = ArcConfig.AGENT_GUARD_ADDRESS,
    private val usdcAddress: String = ArcConfig.USDC_ADDRESS,
) {
    suspend fun fetchSnapshot(ownerAddress: String): Result<ArcChainSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val blockStartNs = System.nanoTime()
            val blockHex = rpcCall("eth_blockNumber", "[]")
            val singleCallLatencyMs = ((System.nanoTime() - blockStartNs) / 1_000_000L).coerceAtLeast(1L)
            val blockNumber = blockHex.removePrefix("0x").toLongOrNull(16) ?: 0L

            val vaultBalHex = ethCall(guardAddress, AgentGuardAbi.vaultBalanceCall())
            val frozenHex = ethCall(guardAddress, AgentGuardAbi.frozenCall())
            val whitelistHex = ethCall(guardAddress, AgentGuardAbi.whitelistEnforcedCall())
            val ownerBalHex = ethCall(usdcAddress, AgentGuardAbi.erc20BalanceOfCall(ownerAddress))
            val contractOwner = runCatching { ethCall(guardAddress, AgentGuardAbi.ownerCall()) }
                .getOrNull()
                ?.let(AgentGuardAbi::decodeAddress)
                ?.takeUnless { it.equals(ZERO_ADDRESS, ignoreCase = true) }
            val contractGuardian = runCatching { ethCall(guardAddress, AgentGuardAbi.guardianCall()) }
                .getOrNull()
                ?.let(AgentGuardAbi::decodeAddress)
                ?.takeUnless { it.equals(ZERO_ADDRESS, ignoreCase = true) }

            ArcChainSnapshot(
                blockNumber = blockNumber,
                vaultBalance = Usdc.from(AgentGuardAbi.decodeUint256(vaultBalHex)),
                frozen = AgentGuardAbi.decodeBool(frozenHex),
                whitelistEnforced = AgentGuardAbi.decodeBool(whitelistHex),
                ownerUsdcBalance = Usdc.from(AgentGuardAbi.decodeUint256(ownerBalHex)),
                latencyMs = singleCallLatencyMs,
                onChainOwner = contractOwner,
                onChainGuardian = contractGuardian,
            )
        }
    }

    suspend fun fetchUsdcAllowance(
        ownerAddress: String,
        spenderAddress: String = guardAddress,
    ): Result<Usdc> = withContext(Dispatchers.IO) {
        runCatching {
            val hex = ethCall(usdcAddress, AgentGuardAbi.erc20AllowanceCall(ownerAddress, spenderAddress))
            Usdc.from(AgentGuardAbi.decodeUint256(hex))
        }
    }

    private fun ethCall(to: String, data: String): String {
        val paramsJson = """[{"to":"${escapeJson(to)}","data":"${escapeJson(data)}"},"latest"]"""
        return rpcCall("eth_call", paramsJson)
    }

    private fun rpcCall(method: String, paramsJson: String): String {
        val payload = """{"jsonrpc":"2.0","id":1,"method":"${escapeJson(method)}","params":$paramsJson}"""

        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5_000
            readTimeout = 6_000
            doOutput = true
            setRequestProperty("User-Agent", "VetoAndroid/1.0 (ArcTestnet)")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            if (status !in 200..299) {
                error("Arc RPC HTTP $status")
            }
            if (body.isBlank()) {
                error("Empty Arc RPC response")
            }
            return parseJsonRpcResult(body)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
        private val ERROR_FIELD_REGEX = Regex(""""error"\s*:\s*\{""")
        private val MESSAGE_STRING_REGEX = Regex(""""message"\s*:\s*"((?:\\.|[^"\\])*)"""")
        private val RESULT_STRING_REGEX = Regex(""""result"\s*:\s*"((?:\\.|[^"\\])*)"""")

        internal fun parseJsonRpcResult(body: String): String {
            if (ERROR_FIELD_REGEX.containsMatchIn(body)) {
                val msg = MESSAGE_STRING_REGEX.find(body)?.groupValues?.get(1)?.let(::unescapeJson)
                    ?: "RPC error"
                error(msg)
            }
            val resultMatch = RESULT_STRING_REGEX.find(body)
                ?: error("Malformed Arc RPC response")
            return unescapeJson(resultMatch.groupValues[1])
        }

        private fun escapeJson(raw: String): String = buildString(raw.length) {
            for (c in raw) {
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(c)
                }
            }
        }

        private fun unescapeJson(raw: String): String =
            raw.replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
    }
}
