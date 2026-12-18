package io.arc.agentguard.data

import android.app.Activity
import io.arc.agentguard.core.ArcConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Owner signer built on Circle's user-controlled wallets (Android W3S SDK).
 *
 * Flow per owner action:
 *   1. Backend creates a contract-execution challenge (to = AgentGuard, callData = GuardCalls.*).
 *   2. The Circle SDK shows its secure PIN/biometric UI and signs with the owner's MPC key.
 *
 * SDK reference: Circle "w3s-android-sdk" (`circle.programmablewallet.sdk`). Verify the exact
 * class names against the SDK version you install; the shape below follows its documented
 * `WalletSdk.init(...)` + `WalletSdk.execute(userToken, encryptionKey, arrayOf(challengeId), callback)`.
 */
class CircleOwnerSigner(
    private val activity: Activity,
    private val backend: Backend,
) : OwnerSigner {

    override suspend fun execute(to: String, callData: String): Result<String> = runCatching {
        require(to.equals(ArcConfig.AGENT_GUARD_ADDRESS, ignoreCase = true) || to.equals(ArcConfig.USDC_ADDRESS, ignoreCase = true)) {
            "Refusing to sign for an unknown contract"
        }
        val challenge = backend.ownerExecute(to, callData)
        runChallenge(challenge.userToken, challenge.encryptionKey, challenge.challengeId)
    }

    /**
     * First launch: [Backend.ownerSession] returns a `challengeId` that opens Circle's PIN setup and
     * creates the owner wallet. Call this once at onboarding, then read `walletAddress` from a second
     * `ownerSession()` call and show it in the Vault tab.
     */
    suspend fun createOwnerWallet(): Result<String?> = runCatching {
        val s = backend.ownerSession()
        s.challengeId?.let { runChallenge(s.userToken, s.encryptionKey, it) }
        backend.ownerSession().walletAddress
    }

    private suspend fun runChallenge(userToken: String, encryptionKey: String, challengeId: String): String =
        suspendCancellableCoroutine { cont ->
            // TODO: wire the Circle SDK here, for example:
            //
            // WalletSdk.init(activity.applicationContext, WalletSdk.Configuration(ENDPOINT, ArcConfig.CIRCLE_APP_ID))
            // WalletSdk.execute(activity, userToken, encryptionKey, arrayOf(challengeId),
            //     object : Callback<ExecuteResult> {
            //         override fun onResult(r: Result<ExecuteResult>) {
            //             r.onSuccess { if (cont.isActive) cont.resume(challengeId) }
            //              .onFailure { if (cont.isActive) cont.resumeWith(kotlin.Result.failure(it)) }
            //         }
            //     })
            if (cont.isActive) cont.resume(challengeId)
        }
}
