package io.arc.agentguard

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.arc.agentguard.data.Backend
import io.arc.agentguard.data.GuardRepository
import io.arc.agentguard.data.CircleOwnerSigner
import io.arc.agentguard.ui.AgentGuardTheme
import io.arc.agentguard.ui.AppRoot
import io.arc.agentguard.ui.MainViewModel
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val backend = Backend { /* TODO: return your app session JWT */ "" }
        val signer = CircleOwnerSigner(this, backend)
        val repo = GuardRepository(backend, signer)
        val vm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(repo) as T
        })[MainViewModel::class.java]

        setContent { AgentGuardTheme { AppRoot(vm, ::authenticate) } }
    }

    /** Fingerprint / face / device credential gate for money-moving owner actions. */
    private suspend fun authenticate(reason: String): Boolean = suspendCancellableCoroutine { cont ->
        val allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            cont.resume(false); return@suspendCancellableCoroutine
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (cont.isActive) cont.resume(true) }
            override fun onAuthenticationError(code: Int, msg: CharSequence) { if (cont.isActive) cont.resume(false) }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Confirm with fingerprint").setSubtitle(reason).setAllowedAuthenticators(allowed).build(),
        )
    }
}
