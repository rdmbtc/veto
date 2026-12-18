package io.arc.agentguard.data

import io.arc.agentguard.core.ArcConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Thin client for YOUR backend. The backend holds CIRCLE_API_KEY and the entity secret
 * (developer-controlled wallets for agents + the guardian key) and talks to Circle.
 * The phone only ever holds the owner's user-controlled wallet session (PIN / biometrics).
 */
@Serializable data class CreateAgentReq(val name: String)
@Serializable data class AgentWalletDto(val walletId: String, val address: String, val name: String)
@Serializable data class LoginReq(val deviceId: String)
@Serializable data class LoginDto(val token: String, val userId: String)

/**
 * [challengeId] is set on the first run: executing it opens Circle's PIN setup and creates the
 * owner wallet. After that [walletAddress] is the owner address (the AgentGuard `initialOwner`).
 */
@Serializable data class OwnerSessionDto(
    val userToken: String, val encryptionKey: String, val appId: String,
    val walletId: String? = null, val walletAddress: String? = null, val challengeId: String? = null,
)
@Serializable data class ExecuteReq(val to: String, val callData: String)
@Serializable data class ChallengeDto(
    val challengeId: String, val userToken: String, val encryptionKey: String,
)
@Serializable data class FaucetReq(val address: String, val usdc: Boolean = true)
@Serializable data class TxDto(val txHash: String? = null, val state: String)
@Serializable data class FreezeReq(val reason: String = "kill-switch")

class Backend(private val tokenProvider: () -> String) {
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    private suspend inline fun <reified T> get(path: String): T =
        http.get(ArcConfig.BACKEND_BASE_URL + path) { header("Authorization", "Bearer ${tokenProvider()}") }.body()

    private suspend inline fun <reified T> post(path: String, body: Any? = null): T =
        http.post(ArcConfig.BACKEND_BASE_URL + path) {
            header("Authorization", "Bearer ${tokenProvider()}")
            contentType(ContentType.Application.Json)
            if (body != null) setBody(body)
        }.body()

    /** Call once per install. Store the returned token and pass it from the `tokenProvider`. */
    suspend fun login(deviceId: String): LoginDto =
        http.post(ArcConfig.BACKEND_BASE_URL + "/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginReq(deviceId))
        }.body()

    /** Creates a Circle developer-controlled wallet on ARC-TESTNET for a new AI agent. */
    suspend fun createAgentWallet(name: String): AgentWalletDto = post("/agents", CreateAgentReq(name))

    /** Starts/refreshes the owner's Circle user-controlled wallet session (PIN, biometrics). */
    suspend fun ownerSession(): OwnerSessionDto = post("/owner/session")

    /**
     * Backend calls createUserTransactionContractExecutionChallenge(to, callData) and returns the
     * challengeId. The phone then runs it through the Circle W3S Android SDK (PIN / biometrics).
     */
    suspend fun ownerExecute(to: String, callData: String): ChallengeDto = post("/owner/execute", ExecuteReq(to, callData))

    /** KILL SWITCH. Backend signs freezeAll() from the guardian wallet. No PIN prompt, one call. */
    suspend fun freezeAll(): TxDto = post("/guardian/freeze", FreezeReq())

    /** Testnet faucet drip (USDC only; Arc has no separate native drip). */
    suspend fun faucet(address: String): TxDto = post("/faucet", FaucetReq(address))

    /** Registers the device's FCM token so the backend can push guardrail alerts. */
    suspend fun registerPush(fcmToken: String): TxDto = post("/push/register", mapOf("token" to fcmToken))

    /** Backend proxy to the agent's x402 events (see X402Feed for the SSE stream). */
    suspend fun recentFeed(): List<FeedEventDto> = get("/feed/recent")
}

@Serializable
data class FeedEventDto(
    val id: String,
    val agent: String,
    val host: String,
    val label: String,
    val amountMicro: Long,
    val ts: Long,
    val kind: String = "x402",
    val txHash: String? = null,
)
