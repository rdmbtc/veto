package com.example.veto.web3

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class BackendHealth(
    val ok: Boolean,
    val apiKey: Boolean,
    val entitySecret: Boolean,
    val appId: String?,
    val guard: String?,
    val watcherRunning: Boolean,
    val watcherHead: Long,
)

data class BackendLoginResult(
    val token: String,
    val userId: String,
)

data class OwnerSessionResult(
    val userToken: String,
    val encryptionKey: String,
    val appId: String,
    val walletId: String?,
    val walletAddress: String?,
    val challengeId: String?,
)

data class OwnerChallengeResult(
    val challengeId: String,
    val userToken: String,
    val encryptionKey: String,
    val appId: String,
)

data class GuardianInfo(
    val walletId: String,
    val address: String,
    val onChainGuardian: String? = null,
    val bound: Boolean? = null,
)

data class GuardianFreezeResult(
    val txHash: String?,
    val state: String,
)

data class BackendAgentRecord(
    val walletId: String,
    val address: String,
    val name: String,
    val ownerUserId: String? = null,
)

data class FaucetResult(
    val state: String,
)

data class BackendFeedEvent(
    val id: String,
    val agent: String,
    val host: String,
    val label: String,
    val amountMicro: Long,
    val ts: Long,
    val kind: String,
    val txHash: String?,
)

data class BackendPendingApproval(
    val id: Long,
    val source: String,
    val agentName: String,
    val agentAddress: String,
    val host: String,
    val resource: String,
    val description: String,
    val amountMicro: Long,
    val payTo: String,
    val requiresBiometric: Boolean,
    val reason: String,
    val status: String,
    val createdAt: Long,
    val expiresAt: Long,
    val txHash: String? = null,
    val explorerUrl: String? = null,
    val receiptToken: String? = null,
)

sealed interface BackendLiveEvent {
    data class Feed(val event: BackendFeedEvent) : BackendLiveEvent
    data class ApprovalRequested(val approval: BackendPendingApproval) : BackendLiveEvent
    data class ApprovalResolved(val approval: BackendPendingApproval) : BackendLiveEvent
}

class BackendApiException(
    val statusCode: Int,
    override val message: String,
    val circleCode: Int? = null,
) : Exception(message)

/**
 * Pure-Kotlin HTTP + SSE client for `web3/server` (`bun run server` on port 3001).
 * Uses zero Android-stubbed `org.json` dependencies so it runs identically on Android and JVM tests.
 */
class VetoBackendClient(
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 15_000,
) {
    suspend fun resolveReachableBaseUrl(
        preferredUrl: String,
        onFallbackSelected: ((String) -> Unit)? = null,
    ): String {
        val primary = normalizeBaseUrl(preferredUrl)
        if (health(primary).isSuccess) return primary
        for (candidate in fallbackUrlsFor(primary)) {
            if (health(candidate).isSuccess) {
                onFallbackSelected?.invoke(candidate)
                return candidate
            }
        }
        return primary
    }

    suspend fun <T> withFreshSession(
        baseUrl: String,
        deviceId: String,
        cachedToken: () -> String?,
        saveToken: (String?) -> Unit,
        call: suspend (String) -> Result<T>,
    ): Result<T> {
        val initial = cachedToken()?.takeIf { it.isNotBlank() }
            ?: login(baseUrl, deviceId).getOrElse { return Result.failure(it) }.token.also(saveToken)
        val first = call(initial)
        val err = first.exceptionOrNull()
        if (err is BackendApiException && err.statusCode == 401) {
            saveToken(null)
            val refreshed = login(baseUrl, deviceId).getOrElse { return Result.failure(it) }.token.also(saveToken)
            return call(refreshed)
        }
        return first
    }

    suspend fun health(baseUrl: String): Result<BackendHealth> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = parseObject(request(baseUrl, "GET", "/health"))
            val watcher = obj["watcher"] as? Map<*, *>
            BackendHealth(
                ok = obj.bool("ok") ?: false,
                apiKey = obj.bool("apiKey") ?: false,
                entitySecret = obj.bool("entitySecret") ?: false,
                appId = obj.str("appId"),
                guard = obj.str("guard"),
                watcherRunning = watcher?.bool("running") ?: false,
                watcherHead = watcher?.str("head")?.toLongOrNull() ?: watcher?.long("head") ?: 0L,
            )
        }
    }

    suspend fun login(baseUrl: String, deviceId: String): Result<BackendLoginResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """{"deviceId":"${escapeJson(deviceId)}"}"""
            val obj = parseObject(request(baseUrl, "POST", "/auth/login", body = body))
            BackendLoginResult(
                token = obj.str("token") ?: error("Missing session token"),
                userId = obj.str("userId") ?: error("Missing userId"),
            )
        }
    }

    suspend fun ownerSession(baseUrl: String, bearerToken: String): Result<OwnerSessionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = parseObject(request(baseUrl, "POST", "/owner/session", bearerToken = bearerToken))
            OwnerSessionResult(
                userToken = obj.str("userToken") ?: error("Missing Circle userToken"),
                encryptionKey = obj.str("encryptionKey") ?: error("Missing Circle encryptionKey"),
                appId = obj.str("appId").orEmpty().ifBlank { ArcConfig.CIRCLE_APP_ID },
                walletId = obj.str("walletId"),
                walletAddress = obj.str("walletAddress"),
                challengeId = obj.str("challengeId"),
            )
        }
    }

    suspend fun ownerExecute(
        baseUrl: String,
        bearerToken: String,
        to: String,
        callData: String,
    ): Result<OwnerChallengeResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(ArcConfig.isAllowedExecutionTarget(to)) {
                "Refusing to request signature for unknown contract: $to"
            }
            require(callData.startsWith("0x") && callData.length >= 10) {
                "Invalid ABI calldata"
            }
            val body = """{"to":"${escapeJson(to)}","callData":"${escapeJson(callData)}"}"""
            val obj = parseObject(request(baseUrl, "POST", "/owner/execute", bearerToken = bearerToken, body = body))
            OwnerChallengeResult(
                challengeId = obj.str("challengeId") ?: error("Circle did not return a challengeId"),
                userToken = obj.str("userToken") ?: error("Missing Circle userToken"),
                encryptionKey = obj.str("encryptionKey") ?: error("Missing Circle encryptionKey"),
                appId = obj.str("appId").orEmpty().ifBlank { ArcConfig.CIRCLE_APP_ID },
            )
        }
    }

    suspend fun guardian(baseUrl: String, bearerToken: String): Result<GuardianInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = parseObject(request(baseUrl, "GET", "/guardian", bearerToken = bearerToken))
            GuardianInfo(
                walletId = obj.str("walletId") ?: error("Missing guardian walletId"),
                address = obj.str("address") ?: error("Missing guardian address"),
                onChainGuardian = obj.str("onChainGuardian")?.takeIf { it.isNotBlank() },
                bound = obj.bool("bound"),
            )
        }
    }

    suspend fun freezeAll(
        baseUrl: String,
        bearerToken: String,
        reason: String = "kill-switch",
    ): Result<GuardianFreezeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """{"reason":"${escapeJson(reason)}"}"""
            val obj = parseObject(
                request(
                    baseUrl = baseUrl,
                    method = "POST",
                    path = "/guardian/freeze",
                    bearerToken = bearerToken,
                    body = body,
                    customReadTimeoutMs = 65_000,
                )
            )
            GuardianFreezeResult(
                txHash = obj.str("txHash"),
                state = obj.str("state") ?: "COMPLETE",
            )
        }
    }

    suspend fun listAgents(baseUrl: String, bearerToken: String): Result<List<BackendAgentRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            val list = parseArray(request(baseUrl, "GET", "/agents", bearerToken = bearerToken))
            list.mapNotNull { entry ->
                val obj = entry as? Map<*, *> ?: return@mapNotNull null
                val addr = obj.str("address") ?: return@mapNotNull null
                BackendAgentRecord(
                    walletId = obj.str("walletId").orEmpty(),
                    address = addr,
                    name = obj.str("name").orEmpty().ifBlank { ArcConfig.shortenAddress(addr) },
                    ownerUserId = obj.str("ownerUserId"),
                )
            }
        }
    }

    suspend fun createAgent(
        baseUrl: String,
        bearerToken: String,
        name: String,
    ): Result<BackendAgentRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """{"name":"${escapeJson(name.trim().take(40))}"}"""
            val obj = parseObject(request(baseUrl, "POST", "/agents", bearerToken = bearerToken, body = body))
            BackendAgentRecord(
                walletId = obj.str("walletId") ?: error("Missing agent walletId"),
                address = obj.str("address") ?: error("Missing agent address"),
                name = obj.str("name") ?: name,
            )
        }
    }

    suspend fun faucet(
        baseUrl: String,
        bearerToken: String,
        address: String,
    ): Result<FaucetResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """{"address":"${escapeJson(address)}","usdc":true}"""
            val obj = parseObject(request(baseUrl, "POST", "/faucet", bearerToken = bearerToken, body = body))
            FaucetResult(state = obj.str("state") ?: "REQUESTED")
        }
    }

    suspend fun recentFeed(baseUrl: String, bearerToken: String): Result<List<BackendFeedEvent>> = withContext(Dispatchers.IO) {
        runCatching {
            val list = parseArray(request(baseUrl, "GET", "/feed/recent", bearerToken = bearerToken))
            list.mapNotNull { (it as? Map<*, *>)?.toFeedEvent() }
        }
    }

    suspend fun pendingApprovals(baseUrl: String, bearerToken: String): Result<List<BackendPendingApproval>> = withContext(Dispatchers.IO) {
        runCatching {
            val list = parseArray(request(baseUrl, "GET", "/x402/approvals/pending", bearerToken = bearerToken))
            list.mapNotNull { (it as? Map<*, *>)?.toPendingApproval() }
        }
    }

    suspend fun resolveApproval(
        baseUrl: String,
        bearerToken: String,
        approvalId: Long,
        decision: String,
        txHash: String? = null,
        challengeId: String? = null,
        biometricVerified: Boolean = false,
    ): Result<BackendPendingApproval> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildString {
                append("""{"decision":"${escapeJson(decision)}","biometricVerified":$biometricVerified""")
                if (!txHash.isNullOrBlank()) append(""","txHash":"${escapeJson(txHash)}"""")
                if (!challengeId.isNullOrBlank()) append(""","challengeId":"${escapeJson(challengeId)}"""")
                append("}")
            }
            val obj = parseObject(
                request(
                    baseUrl = baseUrl,
                    method = "POST",
                    path = "/x402/approvals/$approvalId/resolve",
                    bearerToken = bearerToken,
                    body = body,
                    customReadTimeoutMs = 20_000,
                )
            )
            obj.toPendingApproval() ?: error("Invalid approval resolve response")
        }
    }

    fun streamFeed(baseUrl: String, bearerToken: String): Flow<BackendFeedEvent> = flow {
        streamLiveEvents(baseUrl, bearerToken).collect { ev ->
            if (ev is BackendLiveEvent.Feed) emit(ev.event)
        }
    }.flowOn(Dispatchers.IO)

    fun streamLiveEvents(baseUrl: String, bearerToken: String): Flow<BackendLiveEvent> = flow {
        val url = normalizeBaseUrl(baseUrl) + "/feed/stream"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = 35_000
            setRequestProperty("User-Agent", "VetoAndroid/1.0 (ArcTestnet)")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Cache-Control", "no-cache")
            if (bearerToken.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
        }
        try {
            val status = conn.responseCode
            if (status !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw buildApiException(status, errBody)
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var currentEventName: String? = null
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    when {
                        line.isEmpty() -> currentEventName = null
                        line.startsWith("event:") -> currentEventName = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            val jsonPayload = line.removePrefix("data:").trim()
                            if (jsonPayload.isNotEmpty()) {
                                val parsed = runCatching { parseObject(jsonPayload) }.getOrNull()
                                if (parsed != null) {
                                    if (currentEventName == "approval" || parsed["approval"] is Map<*, *>) {
                                        val type = parsed.str("type")
                                        val appr = (parsed["approval"] as? Map<*, *>)?.toPendingApproval()
                                        if (appr != null) {
                                            when (type) {
                                                "approval_requested" -> emit(BackendLiveEvent.ApprovalRequested(appr))
                                                "approval_resolved" -> emit(BackendLiveEvent.ApprovalResolved(appr))
                                            }
                                        }
                                    } else {
                                        parsed.toFeedEvent()?.let { emit(BackendLiveEvent.Feed(it)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun request(
        baseUrl: String,
        method: String,
        path: String,
        bearerToken: String? = null,
        body: String? = null,
        customReadTimeoutMs: Int = readTimeoutMs,
    ): String {
        val url = normalizeBaseUrl(baseUrl) + path
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = customReadTimeoutMs
            setRequestProperty("User-Agent", "VetoAndroid/1.0 (ArcTestnet)")
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            if (status !in 200..299) {
                throw buildApiException(status, responseText)
            }
            return responseText
        } finally {
            conn.disconnect()
        }
    }

    private fun buildApiException(status: Int, body: String): BackendApiException {
        val parsed = runCatching { parseObject(body) }.getOrNull()
        val msg = parsed?.str("error")?.takeIf { it.isNotBlank() } ?: "Backend HTTP $status"
        val code = parsed?.long("code")?.toInt()
        return BackendApiException(statusCode = status, message = msg, circleCode = code)
    }

    private fun Map<*, *>.toFeedEvent(): BackendFeedEvent? {
        val id = str("id") ?: return null
        val agent = str("agent") ?: return null
        val host = str("host") ?: return null
        val label = str("label") ?: host
        val amountMicro = long("amountMicro") ?: 0L
        val ts = long("ts") ?: System.currentTimeMillis()
        val kind = str("kind") ?: "x402"
        val txHash = str("txHash")
        return BackendFeedEvent(
            id = id,
            agent = agent,
            host = host,
            label = label,
            amountMicro = amountMicro,
            ts = ts,
            kind = kind,
            txHash = txHash,
        )
    }

    private fun Map<*, *>.toPendingApproval(): BackendPendingApproval? {
        val id = long("id") ?: return null
        val agentName = str("agentName") ?: return null
        val host = str("host") ?: "api.perplexity.ai"
        val amountMicro = long("amountMicro") ?: return null
        return BackendPendingApproval(
            id = id,
            source = str("source") ?: "x402",
            agentName = agentName,
            agentAddress = str("agentAddress").orEmpty(),
            host = host,
            resource = str("resource").orEmpty(),
            description = str("description").orEmpty(),
            amountMicro = amountMicro,
            payTo = str("payTo").orEmpty(),
            requiresBiometric = bool("requiresBiometric") ?: true,
            reason = str("reason").orEmpty().ifBlank { "x402 Biometric Approval" },
            status = str("status") ?: "PENDING",
            createdAt = long("createdAt") ?: System.currentTimeMillis(),
            expiresAt = long("expiresAt") ?: (System.currentTimeMillis() + 900_000L),
            txHash = str("txHash"),
            explorerUrl = str("explorerUrl"),
            receiptToken = str("receiptToken"),
        )
    }

    companion object {
        fun fallbackUrlsFor(current: String): List<String> = when (normalizeBaseUrl(current)) {
            ArcConfig.BACKEND_BASE_URL -> listOf(ArcConfig.USB_BACKEND_BASE_URL, ArcConfig.VPS_BACKEND_BASE_URL)
            ArcConfig.USB_BACKEND_BASE_URL -> listOf(ArcConfig.VPS_BACKEND_BASE_URL, ArcConfig.BACKEND_BASE_URL)
            else -> emptyList()
        }

        fun normalizeBaseUrl(raw: String): String {
            val cleaned = raw.trim()
                .filterNot { it.isISOControl() || it.isWhitespace() }
                .trimEnd('/')
            if (cleaned.isEmpty()) return ArcConfig.BACKEND_BASE_URL
            return when {
                cleaned.startsWith("http://", ignoreCase = true) ->
                    "http://" + cleaned.substring(7)
                cleaned.startsWith("https://", ignoreCase = true) ->
                    "https://" + cleaned.substring(8)
                else -> {
                    val host = cleaned.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
                    val scheme = if (isCleartextDevHost(host)) "http" else "https"
                    "$scheme://$cleaned"
                }
            }
        }

        internal fun isCleartextDevHost(host: String): Boolean {
            val normalized = host.trim().lowercase()
            return normalized == "localhost" || normalized == "127.0.0.1" || normalized == "10.0.2.2"
        }

        internal fun escapeJson(raw: String): String = buildString(raw.length) {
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

        @Suppress("UNCHECKED_CAST")
        internal fun parseObject(json: String): Map<String, Any?> {
            val parsed = MiniJsonParser(json).parseValue()
            return parsed as? Map<String, Any?> ?: error("Expected JSON object")
        }

        @Suppress("UNCHECKED_CAST")
        internal fun parseArray(json: String): List<Any?> {
            val parsed = MiniJsonParser(json).parseValue()
            return parsed as? List<Any?> ?: error("Expected JSON array")
        }

        private fun Map<*, *>.str(key: String): String? = this[key] as? String

        private fun Map<*, *>.bool(key: String): Boolean? = this[key] as? Boolean

        private fun Map<*, *>.long(key: String): Long? = when (val v = this[key]) {
            is Long -> v
            is Int -> v.toLong()
            is Double -> v.toLong()
            is String -> v.toLongOrNull()
            else -> null
        }
    }
}

private class MiniJsonParser(private val input: String) {
    private var idx = 0

    fun parseValue(): Any? {
        skipWs()
        if (idx >= input.length) error("Unexpected end of JSON")
        return when (val ch = input[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> expectLiteral("true", true)
            'f' -> expectLiteral("false", false)
            'n' -> expectLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected JSON token '$ch' at $idx")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        idx++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (idx < input.length && input[idx] == '}') {
            idx++
            return map
        }
        while (idx < input.length) {
            skipWs()
            val key = parseString()
            skipWs()
            if (idx >= input.length || input[idx] != ':') error("Expected ':' at $idx")
            idx++
            map[key] = parseValue()
            skipWs()
            if (idx >= input.length) error("Unterminated JSON object")
            when (input[idx]) {
                ',' -> idx++
                '}' -> {
                    idx++
                    return map
                }
                else -> error("Expected ',' or '}' at $idx")
            }
        }
        error("Unterminated JSON object")
    }

    private fun parseArray(): List<Any?> {
        idx++ // '['
        val list = ArrayList<Any?>()
        skipWs()
        if (idx < input.length && input[idx] == ']') {
            idx++
            return list
        }
        while (idx < input.length) {
            list.add(parseValue())
            skipWs()
            if (idx >= input.length) error("Unterminated JSON array")
            when (input[idx]) {
                ',' -> idx++
                ']' -> {
                    idx++
                    return list
                }
                else -> error("Expected ',' or ']' at $idx")
            }
        }
        error("Unterminated JSON array")
    }

    private fun parseString(): String {
        if (idx >= input.length || input[idx] != '"') error("Expected '\"' at $idx")
        idx++
        val sb = StringBuilder()
        while (idx < input.length) {
            val c = input[idx++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (idx >= input.length) error("Unterminated escape")
                    when (val esc = input[idx++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (idx + 4 > input.length) error("Incomplete unicode escape")
                            val code = input.substring(idx, idx + 4).toInt(16)
                            idx += 4
                            sb.append(code.toChar())
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(c)
            }
        }
        error("Unterminated JSON string")
    }

    private fun parseNumber(): Number {
        val start = idx
        if (input[idx] == '-') idx++
        while (idx < input.length && input[idx] in '0'..'9') idx++
        var isDecimal = false
        if (idx < input.length && input[idx] == '.') {
            isDecimal = true
            idx++
            while (idx < input.length && input[idx] in '0'..'9') idx++
        }
        if (idx < input.length && (input[idx] == 'e' || input[idx] == 'E')) {
            isDecimal = true
            idx++
            if (idx < input.length && (input[idx] == '+' || input[idx] == '-')) idx++
            while (idx < input.length && input[idx] in '0'..'9') idx++
        }
        val token = input.substring(start, idx)
        return if (isDecimal) token.toDouble() else token.toLongOrNull() ?: token.toDouble()
    }

    private fun <T> expectLiteral(literal: String, value: T): T {
        if (!input.startsWith(literal, idx)) error("Expected $literal at $idx")
        idx += literal.length
        return value
    }

    private fun skipWs() {
        while (idx < input.length && input[idx].isWhitespace()) idx++
    }
}
