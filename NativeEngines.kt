package com.titan.tunnel.core.engine

import com.titan.tunnel.core.log.LogBus
import kotlinx.coroutines.delay

interface NativeEngine : TunnelEngine {
    val isAvailable: Boolean
}

/**
 * Xray-core. À brancher sur l'AAR de votre choix (libv2ray, libXray…) déposé dans app/libs.
 * Remplacez [ENGINE_CLASS] par la classe d'entrée de l'AAR, puis implémentez start/stop/totals
 * (démarrer le moteur avec ctx.configJson et lui confier ctx.tunFd ; appeler ctx.protect sur
 * chaque socket sortante).
 */
class XrayEngine : NativeEngine {
    override val name = "Xray-core"
    override val isAvailable: Boolean =
        runCatching { Class.forName(ENGINE_CLASS) }.isSuccess

    override suspend fun start(ctx: EngineContext) {
        if (!isAvailable) throw EngineUnavailableException("Xray-core (AAR) absent de app/libs")
        // TODO(engine): démarrer Xray avec ctx.configJson et ctx.tunFd.
        throw EngineUnavailableException("XrayEngine.start() à implémenter pour l'AAR choisi")
    }

    override suspend fun stop() {
        // TODO(engine): arrêter Xray.
    }

    override fun totals(): Pair<Long, Long> = 0L to 0L // TODO(engine): statistiques du moteur

    companion object {
        const val ENGINE_CLASS = "libv2ray.Libv2ray"
    }
}

/**
 * Moteur SSH (Direct / WebSocket / SSL) : à implémenter avec une bibliothèque SSH
 * (ex. sshj) en redirection dynamique SOCKS, injection du payload (split/delay) avant
 * la poignée de main, et UDPGW (BadVPN, port 7300) pour l'UDP si le mode Turbo est actif.
 */
class SshEngine : NativeEngine {
    override val name = "SSH"
    override val isAvailable: Boolean = false

    override suspend fun start(ctx: EngineContext) {
        throw EngineUnavailableException("Moteur SSH non implémenté")
    }

    override suspend fun stop() = Unit
    override fun totals(): Pair<Long, Long> = 0L to 0L
}

/** Simulateur d'interface (debug uniquement) : génère un faux trafic, n'ouvre pas de TUN. */
class SimulatedEngine : TunnelEngine {
    override val name = "Simulation"
    override val simulated = true
    private var startedAt = 0L

    override suspend fun start(ctx: EngineContext) {
        delay(800)
        startedAt = System.currentTimeMillis()
        LogBus.w("Engine", "Simulation active : le trafic de l'appareil n'est PAS tunnelisé")
    }

    override suspend fun stop() = Unit

    override fun totals(): Pair<Long, Long> {
        val s = (System.currentTimeMillis() - startedAt) / 1000
        return (s * 180_000L) to (s * 24_000L)
    }
}
