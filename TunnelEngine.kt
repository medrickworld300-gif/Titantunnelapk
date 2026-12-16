package com.titan.tunnel.core.engine

import com.titan.tunnel.BuildConfig
import com.titan.tunnel.core.log.LogBus
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.core.model.Protocol

class EngineUnavailableException(message: String) : Exception(message)

data class EngineContext(
    val tunFd: Int,
    val configJson: String,
    /** VpnService.protect : à appliquer à chaque socket sortante du moteur. */
    val protect: (Int) -> Boolean,
    val socksPort: Int,
    val mtu: Int
)

/** Contrat commun à tous les moteurs de tunneling. */
interface TunnelEngine {
    val name: String
    /** true = n'ouvre pas d'interface TUN (mode simulation, aucun trafic réel). */
    val simulated: Boolean get() = false
    suspend fun start(ctx: EngineContext)
    suspend fun stop()
    /** Octets cumulés (téléchargés, envoyés). */
    fun totals(): Pair<Long, Long>
}

object EngineFactory {
    /**
     * Xray-core pour VLESS/VMess/Trojan/Shadowsocks, moteur SSH dédié pour SSH.
     * Hysteria2 nécessite sing-box (non branché dans cette base).
     * En debug, si aucun AAR n'est présent, retombe sur le simulateur pour tester l'interface.
     */
    fun create(profile: Profile): TunnelEngine {
        val engine: TunnelEngine = when (profile.protocol) {
            Protocol.SSH -> SshEngine()
            Protocol.HYSTERIA2 -> throw EngineUnavailableException("Hysteria2 nécessite sing-box (non branché)")
            else -> XrayEngine()
        }
        val available = (engine as? NativeEngine)?.isAvailable ?: true
        if (!available && BuildConfig.DEBUG) {
            LogBus.w("Engine", "Moteur natif absent : MODE SIMULATION (aucun trafic n'est tunnelisé)")
            return SimulatedEngine()
        }
        return engine
    }
}
