package com.example.veto

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.veto.model.GuardrailAlert
import com.example.veto.notifications.VetoMonitorService
import com.example.veto.notifications.VetoNotificationHelper
import com.example.veto.security.SystemBiometricAuthenticator
import com.example.veto.state.AndroidVetoPreferences
import com.example.veto.state.VetoDeviceBridge
import com.example.veto.state.VetoViewModel
import com.example.veto.state.VetoWidgetSnapshot
import com.example.veto.ui.VetoApp
import com.example.veto.widget.VetoWidgetProvider

class MainActivity : FragmentActivity() {

    private lateinit var viewModel: VetoViewModel
    private lateinit var biometricAuthenticator: SystemBiometricAuthenticator
    private lateinit var prefs: AndroidVetoPreferences

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (::viewModel.isInitialized) {
            viewModel.updateNotificationPermission(granted)
            viewModel.showNotice(
                if (granted) {
                    "Biometric push alerts enabled"
                } else {
                    "Notifications disabled — enable in Android Settings"
                }
            )
        }
        if (granted) {
            VetoMonitorService.startIfPermitted(applicationContext)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ),
        )

        VetoNotificationHelper.ensureChannels(applicationContext)
        prefs = AndroidVetoPreferences(applicationContext)
        viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    VetoViewModel(preferences = prefs) as T
            },
        )[VetoViewModel::class.java]

        biometricAuthenticator = SystemBiometricAuthenticator(this)
        viewModel.attachBiometricAuthenticator(biometricAuthenticator)
        viewModel.attachDeviceBridge(
            object : VetoDeviceBridge {
                override fun onApprovalAlertRaised(alert: GuardrailAlert) {
                    VetoNotificationHelper.showApprovalNotification(applicationContext, alert)
                }

                override fun onApprovalAlertCleared(requestId: Long) {
                    VetoNotificationHelper.cancelApprovalNotification(applicationContext, requestId)
                }

                override fun onStateSnapshotUpdated(snapshot: VetoWidgetSnapshot) {
                    prefs.saveWidgetSnapshot(snapshot)
                    VetoWidgetProvider.updateAllWidgets(applicationContext)
                }

                override fun onDemoModeChanged(demoMode: Boolean) {
                    if (demoMode) {
                        VetoMonitorService.stop(applicationContext)
                    } else {
                        VetoMonitorService.startIfPermitted(applicationContext)
                    }
                }

                override fun onBackendConfigChanged() {
                    if (!prefs.demoMode) {
                        VetoMonitorService.stop(applicationContext)
                        VetoMonitorService.startIfPermitted(applicationContext)
                    }
                }
            }
        )

        handleApprovalIntent(intent)
        syncNotificationPermissionState()

        setContent {
            VetoApp(
                viewModel = viewModel,
                onRequestNotificationPermission = ::requestNotificationPermission,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleApprovalIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            viewModel.refreshBiometricCapability()
        }
        syncNotificationPermissionState()
    }

    override fun onDestroy() {
        if (::viewModel.isInitialized) {
            viewModel.attachBiometricAuthenticator(null)
            viewModel.attachDeviceBridge(null)
        }
        super.onDestroy()
    }

    private fun handleApprovalIntent(intent: Intent?) {
        val requestId = intent?.getLongExtra(VetoNotificationHelper.EXTRA_APPROVAL_REQUEST_ID, -1L) ?: -1L
        if (requestId > 0L && ::viewModel.isInitialized) {
            viewModel.openPendingApprovalFromNotification(requestId)
            intent?.removeExtra(VetoNotificationHelper.EXTRA_APPROVAL_REQUEST_ID)
        }
    }

    private fun syncNotificationPermissionState() {
        val granted = VetoNotificationHelper.hasNotificationPermission(applicationContext)
        if (::viewModel.isInitialized) {
            viewModel.updateNotificationPermission(granted)
        }
        if (granted) {
            VetoMonitorService.startIfPermitted(applicationContext)
        }
    }

    private fun requestNotificationPermission() {
        if (VetoNotificationHelper.hasNotificationPermission(applicationContext)) {
            syncNotificationPermissionState()
            if (::viewModel.isInitialized) {
                viewModel.showNotice("Biometric push alerts already enabled")
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
