package io.arc.agentguard.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.arc.agentguard.data.GuardRepository
import io.arc.agentguard.ui.agents.AgentsScreen
import io.arc.agentguard.ui.pulse.PulseScreen
import io.arc.agentguard.ui.rules.RulesScreen
import io.arc.agentguard.ui.vault.VaultScreen
import kotlinx.coroutines.launch

class MainViewModel(val repo: GuardRepository) : ViewModel() {
    init { repo.start() }
}

private enum class Tab(val label: String, val glyph: String) {
    PULSE("Pulse", "◉"), AGENTS("Agents", "☰"), RULES("Rules", "◧"), VAULT("Vault", "▣")
}

/**
 * [authenticate] must show androidx.biometric BiometricPrompt and return true on success.
 * It is called before every owner action that moves money (approve above the per-tx cap, unfreeze).
 */
@Composable
fun AppRoot(vm: MainViewModel, authenticate: suspend (reason: String) -> Boolean) {
    val repo = vm.repo
    val pulse by repo.pulse.collectAsStateWithLifecycle()
    val agents by repo.agents.collectAsStateWithLifecycle()
    val rules by repo.rules.collectAsStateWithLifecycle()
    val owner by repo.ownerAddress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.PULSE) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = { Text(t.glyph) }, label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Ink.Kill.copy(alpha = .2f)),
                    )
                }
            }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            Tab.PULSE -> PulseScreen(
                pulse,
                onKill = repo::killSwitch,
                onUnfreeze = { scope.launch { if (authenticate("Resume all agents")) repo.unfreeze() } },
                onApprove = { a ->
                    scope.launch {
                        if (!a.requiresBiometric || authenticate("Approve ${a.amount.format()} to ${a.host}")) repo.approve(a)
                    }
                },
                onVeto = repo::veto, modifier = m,
            )
            Tab.AGENTS -> AgentsScreen(
                agents, onToggle = repo::setAgentEnabled, onBurst = repo::simulateBurst,
                onCreate = { n -> scope.launch { repo.createAgent(n) } },
            )
            Tab.RULES -> RulesScreen(rules, repo::updateRules, repo::addDomain, repo::removeDomain)
            Tab.VAULT -> VaultScreen(owner, pulse.vaultBalance, onTopUp = repo::topUp)
        }
    }
}
