package io.arc.agentguard.data

import io.arc.agentguard.core.ArcConfig
import io.arc.agentguard.core.Usdc
import io.arc.agentguard.domain.FeedItem
import io.arc.agentguard.domain.PaymentKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.UUID
import kotlin.random.Random

/** Any producer of live x402 payments. */
interface X402Feed {
    fun stream(): Flow<FeedItem>
}

/**
 * Real feed: your backend relays x402 payment events (Circle Gateway Nanopayments settlements,
 * x402 facilitator callbacks, AgentGuard.PaymentExecuted logs) as Server-Sent Events.
 */
class SseX402Feed(private val tokenProvider: () -> String) : X402Feed {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder().readTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()

    override fun stream(): Flow<FeedItem> = callbackFlow {
        val req = Request.Builder()
            .url(ArcConfig.BACKEND_BASE_URL + "/feed/stream")
            .header("Authorization", "Bearer ${tokenProvider()}")
            .build()
        val source = EventSources.createFactory(client).newEventSource(req, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                runCatching { json.decodeFromString<FeedEventDto>(data) }.getOrNull()?.let {
                    trySend(
                        FeedItem(
                            id = it.id, agentName = it.agent, label = it.label,
                            kind = if (it.kind == "settlement") PaymentKind.SETTLEMENT else PaymentKind.X402,
                            amount = Usdc(it.amountMicro), timestampMs = it.ts, txHash = it.txHash,
                        ),
                    )
                }
            }
            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) { close(t) }
        })
        awaitClose { source.cancel() }
    }
}

/** Demo feed. Drops a payment every few seconds, and fires a fast burst on demand. */
class SimulatedX402Feed : X402Feed {
    private data class Api(val host: String, val label: String, val micro: Long)

    private val apis = listOf(
        Api("api.perplexity.ai", "Perplexity API", 4_000),
        Api("api.coingecko.com", "CoinGecko Data", 1_500),
        Api("api.firecrawl.dev", "Firecrawl Scrape", 2_500),
        Api("api.exa.ai", "Exa Search", 1_000),
    )

    /** One x402 call plus its tiny Arc settlement line, like the target design. */
    fun nextPair(agent: String, now: Long = System.currentTimeMillis()): List<FeedItem> {
        val api = apis.random()
        return listOf(
            FeedItem(UUID.randomUUID().toString(), agent, api.label, PaymentKind.X402, Usdc(api.micro), now),
            FeedItem(UUID.randomUUID().toString(), agent, "Arc Settlement", PaymentKind.SETTLEMENT, Usdc(100), now),
        )
    }

    override fun stream(): Flow<FeedItem> = flow {
        while (true) {
            delay(Random.nextLong(2_000, 5_000))
            nextPair("Scraper-01").forEach { emit(it) }
        }
    }

    /** "Simulate x402 burst": a fast cascade for screen recordings. */
    fun burst(agent: String, count: Int = 24): Flow<FeedItem> = flow {
        repeat(count) {
            nextPair(agent).forEach { emit(it) }
            delay(Random.nextLong(60, 180))
        }
    }
}
