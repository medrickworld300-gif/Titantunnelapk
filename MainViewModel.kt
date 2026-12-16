package com.titan.tunnel.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.titan.tunnel.R
import com.titan.tunnel.TitanApp
import com.titan.tunnel.core.config.ShareLinkParser
import com.titan.tunnel.core.config.TitanConfigCodec
import com.titan.tunnel.core.log.LogBus
import com.titan.tunnel.core.log.LogEntry
import com.titan.tunnel.core.model.ConfigLocks
import com.titan.tunnel.core.model.NetInfo
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.core.model.TrafficStats
import com.titan.tunnel.core.model.TunnelPhase
import com.titan.tunnel.core.model.TunnelStatus
import com.titan.tunnel.core.vpn.VpnController
import com.titan.tunnel.data.AppSettings
import com.titan.tunnel.util.NetProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

data class UiState(
    val settings: AppSettings = AppSettings(),
    val profiles: List<Profile> = emptyList(),
    val status: TunnelStatus = TunnelStatus(),
    val traffic: TrafficStats = TrafficStats(),
    val logs: List<LogEntry> = emptyList(),
    val net: NetInfo = NetInfo(),
    val pings: Map<String, Long?> = emptyMap(),
    val pendingImportUri: Uri? = null
) {
    val activeProfile: Profile?
        get() = profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()
}

data class UiMessage(@StringRes val res: Int, val args: List<Any> = emptyList())

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val titan = app as TitanApp
    private val settingsRepo = titan.settingsRepo
    private val profileRepo = titan.profileRepo

    private val net = MutableStateFlow(NetInfo())
    private val pings = MutableStateFlow<Map<String, Long?>>(emptyMap())
    private val pendingUri = MutableStateFlow<Uri?>(null)

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private val base = combine(
        settingsRepo.settings, profileRepo.profiles, VpnController.status, VpnController.traffic
    ) { s, p, st, tr -> UiState(settings = s, profiles = p, status = st, traffic = tr) }

    val ui: StateFlow<UiState> = combine(base, LogBus.entries, net, pings, pendingUri) { b, logs, n, p, u ->
        b.copy(logs = logs, net = n, pings = p, pendingImportUri = u)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        // IP locale et type de réseau
        viewModelScope.launch {
            while (true) {
                val ctx = getApplication<Application>()
                val (ip, type) = withContext(Dispatchers.IO) { NetProbe.localIp(ctx) to NetProbe.networkType(ctx) }
                net.update { it.copy(localIp = ip, type = type) }
                delay(3_000)
            }
        }
        // IP publique : à chaque changement d'état stable
        viewModelScope.launch {
            VpnController.status.map { it.phase }.distinctUntilChanged().collectLatest { phase ->
                if (phase != TunnelPhase.CONNECTED && phase != TunnelPhase.DISCONNECTED) return@collectLatest
                net.update { it.copy(publicIp = "…") }
                delay(1_500)
                val socks = if (phase == TunnelPhase.CONNECTED) settingsRepo.settings.first().socksPort else null
                val ip = withContext(Dispatchers.IO) { NetProbe.publicIp(socks) }
                net.update { it.copy(publicIp = ip ?: "—") }
            }
        }
    }

    // ───────── Réglages ─────────

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun setHotspot(enabled: Boolean) = updateSettings { s ->
        val pass = s.hotspotPassword.ifEmpty { randomPassword() }
        s.copy(hotspotShare = enabled, hotspotPassword = pass)
    }

    private fun randomPassword(): String {
        val chars = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = SecureRandom()
        return (1..12).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    // ───────── Profils ─────────

    fun selectProfile(id: String) = updateSettings { it.copy(activeProfileId = id) }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            profileRepo.delete(id)
            settingsRepo.update { if (it.activeProfileId == id) it.copy(activeProfileId = null) else it }
        }
    }

    fun importFromText(text: String) {
        viewModelScope.launch {
            val found = ShareLinkParser.parseMany(text)
            found.forEach { profileRepo.upsert(it) }
            if (found.isNotEmpty() && settingsRepo.settings.first().activeProfileId == null) {
                selectProfile(found.first().id)
            }
            LogBus.i("Import", "${found.size} profil(s) importé(s) depuis un lien")
            _messages.emit(
                if (found.isEmpty()) UiMessage(R.string.msg_import_none)
                else UiMessage(R.string.msg_import_done, listOf(found.size))
            )
        }
    }

    fun ping(profile: Profile) {
        viewModelScope.launch {
            val ms = withContext(Dispatchers.IO) { NetProbe.tcpLatency(profile.server, profile.port) }
            pings.update { it + (profile.id to ms) }
            if (ms != null) LogBus.i("Ping", "${profile.name} : $ms ms")
            else LogBus.w("Ping", "${profile.name} : injoignable")
        }
    }

    // ───────── Fichiers .titan ─────────

    fun askImportTitan(uri: Uri) { pendingUri.value = uri }
    fun cancelImportTitan() { pendingUri.value = null }

    fun importTitan(passphrase: String) {
        val uri = pendingUri.value ?: return
        pendingUri.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = getApplication<Application>().contentResolver.openInputStream(uri)!!
                        .use { it.readBytes() }
                    TitanConfigCodec.import(bytes, passphrase).getOrThrow()
                }
            }
            result.onSuccess {
                profileRepo.upsert(it)
                LogBus.ok("Import", "Configuration .titan importée : ${it.name}")
                _messages.emit(UiMessage(R.string.msg_import_done, listOf(1)))
            }.onFailure {
                LogBus.e("Import", "Import .titan impossible : ${it.message}")
                _messages.emit(UiMessage(R.string.msg_import_failed))
            }
        }
    }

    fun exportTitan(profile: Profile, passphrase: String, days: Int?, locks: ConfigLocks, target: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = TitanConfigCodec.export(profile, passphrase, days, locks)
                    getApplication<Application>().contentResolver.openOutputStream(target)!!
                        .use { it.write(bytes) }
                }.isSuccess
            }
            if (ok) LogBus.ok("Export", "Configuration exportée : ${profile.name}")
            _messages.emit(UiMessage(if (ok) R.string.msg_export_done else R.string.msg_export_failed))
        }
    }
}
