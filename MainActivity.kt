package com.titan.tunnel

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.titan.tunnel.core.log.LogBus
import com.titan.tunnel.core.model.TunnelPhase
import com.titan.tunnel.core.vpn.VpnController
import com.titan.tunnel.ui.MainViewModel
import com.titan.tunnel.ui.screens.DashboardScreen
import com.titan.tunnel.ui.screens.LogsScreen
import com.titan.tunnel.ui.screens.ProfilesScreen
import com.titan.tunnel.ui.screens.SettingsScreen
import com.titan.tunnel.ui.theme.LocalTitanColors
import com.titan.tunnel.ui.theme.TitanTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) LogBus.w("Permissions", "Notifications refusées : la notification de vitesse sera masquée")
            prepareVpn()
        }

    private val vpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) launchTunnel()
            else LogBus.w("Permissions", "Autorisation VPN refusée par l'utilisateur")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        lifecycleScope.launch {
            vm.messages.collect { Toast.makeText(this@MainActivity, getString(it.res, *it.args.toTypedArray()), Toast.LENGTH_LONG).show() }
        }

        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            TitanTheme(ui.settings.themeId, ui.settings.themeMode) {
                val c = LocalTitanColors.current
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val tabs = listOf(
                    Triple(R.string.tab_home, Icons.Rounded.Dashboard, 0),
                    Triple(R.string.tab_profiles, Icons.Rounded.Dns, 1),
                    Triple(R.string.tab_logs, Icons.Rounded.Terminal, 2),
                    Triple(R.string.tab_settings, Icons.Rounded.Settings, 3)
                )
                Scaffold(
                    containerColor = c.bg,
                    bottomBar = {
                        NavigationBar(containerColor = c.surface) {
                            tabs.forEach { (label, icon, index) ->
                                NavigationBarItem(
                                    selected = tab == index, onClick = { tab = index },
                                    icon = { Icon(icon as ImageVector, null) },
                                    label = { Text(stringResource(label as Int)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = c.bg, selectedTextColor = c.accent,
                                        indicatorColor = c.accent, unselectedIconColor = c.textMuted,
                                        unselectedTextColor = c.textMuted
                                    )
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(Modifier.fillMaxSize().background(c.bg).padding(padding).statusBarsPadding()) {
                        when (tab) {
                            0 -> DashboardScreen(ui, onToggle = ::toggleConnection, onOpenProfiles = { tab = 1 })
                            1 -> ProfilesScreen(ui, vm)
                            2 -> LogsScreen(ui)
                            else -> SettingsScreen(ui, vm, onRequestBatteryExemption = ::requestBatteryExemption)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Liens vless:// vmess:// trojan:// ss:// et fichiers .titan ouverts depuis une autre application. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val data: Uri = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        when (data.scheme?.lowercase()) {
            "vless", "vmess", "trojan", "ss" -> vm.importFromText(data.toString())
            "content", "file" -> vm.askImportTitan(data)
        }
        intent.data = null
    }

    // ───────── Connexion : permissions puis démarrage du service ─────────

    private fun toggleConnection() {
        when (VpnController.status.value.phase) {
            TunnelPhase.DISCONNECTED, TunnelPhase.ERROR -> beginConnection()
            else -> VpnController.stop(this)
        }
    }

    private fun beginConnection() {
        if (vm.ui.value.profiles.isEmpty()) {
            Toast.makeText(this, R.string.msg_no_profile, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        prepareVpn()
    }

    private fun prepareVpn() {
        val intent = VpnService.prepare(this)
        if (intent != null) vpnPermission.launch(intent) else launchTunnel()
    }

    private fun launchTunnel() {
        val ui = vm.ui.value
        val id = ui.activeProfile?.id ?: return
        VpnController.start(this, id)
    }

    private fun requestBatteryExemption() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, R.string.battery_ok, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        )
    }
}
