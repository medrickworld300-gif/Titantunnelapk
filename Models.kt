package com.titan.tunnel.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class Protocol(val label: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("Shadowsocks"),
    SSH("SSH"),
    HYSTERIA2("Hysteria2")
}

enum class Transport { TCP, WS, GRPC, HTTP_UPGRADE }
enum class Security { NONE, TLS, REALITY }
enum class UpstreamType { HTTP, HTTPS, SOCKS4, SOCKS5 }

@Serializable
data class UpstreamProxy(
    val type: UpstreamType = UpstreamType.HTTP,
    val host: String = "",
    val port: Int = 8080,
    val username: String = "",
    val password: String = ""
)

/**
 * Payload HTTP. [split] et [delayMs] ne concernent que le moteur SSH
 * (injection avant la poignée de main) ; Xray utilise method/host/userAgent/keepAlive.
 */
@Serializable
data class PayloadConfig(
    val enabled: Boolean = false,
    val method: String = "GET",
    val host: String = "",
    val userAgent: String = "",
    val keepAlive: Boolean = true,
    val split: Boolean = false,
    val delayMs: Int = 0,
    val raw: String = ""
)

/** Verrous appliqués à l'exportation (.titan). */
@Serializable
data class ConfigLocks(
    val payload: Boolean = false,
    val sni: Boolean = false,
    val server: Boolean = false,
    val mobileDataOnly: Boolean = false,
    val blockRooted: Boolean = false
)

@Serializable
data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: Protocol,
    val server: String,
    val port: Int = 443,
    /** UUID (VLESS/VMess) ou mot de passe (Trojan/Shadowsocks/SSH). */
    val secret: String = "",
    /** Utilisateur SSH. */
    val username: String = "",
    /** Chiffrement Shadowsocks ou sécurité VMess. */
    val method: String = "",
    val transport: Transport = Transport.TCP,
    val path: String = "/",
    val hostHeader: String = "",
    val serviceName: String = "",
    val security: Security = Security.TLS,
    val sni: String = "",
    val fingerprint: String = "chrome",
    val alpn: List<String> = emptyList(),
    val realityPublicKey: String = "",
    val realityShortId: String = "",
    val flow: String = "",
    val payload: PayloadConfig = PayloadConfig(),
    val upstream: UpstreamProxy? = null,
    val integrations: Set<String> = emptySet(),
    val expiresAt: Long? = null,
    val locks: ConfigLocks = ConfigLocks(),
    val imported: Boolean = false
)

enum class TunnelPhase { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, DISCONNECTING, ERROR }

data class TunnelStatus(
    val phase: TunnelPhase = TunnelPhase.DISCONNECTED,
    val profileName: String? = null,
    val connectedSince: Long = 0L,
    val error: String? = null
)

data class TrafficStats(
    val downBps: Long = 0,
    val upBps: Long = 0,
    val totalDown: Long = 0,
    val totalUp: Long = 0
)

data class NetInfo(
    val localIp: String = "—",
    val publicIp: String = "—",
    val type: String = "—"
)
