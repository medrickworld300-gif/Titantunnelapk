package com.titan.tunnel.core.engine

import com.titan.tunnel.core.integration.IntegrationSpec
import com.titan.tunnel.core.integration.Outbound
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.core.model.Protocol
import com.titan.tunnel.core.model.Security
import com.titan.tunnel.core.model.Transport
import com.titan.tunnel.core.model.UpstreamProxy
import com.titan.tunnel.core.model.UpstreamType
import com.titan.tunnel.data.AppSettings
import com.titan.tunnel.data.DnsMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Génère la configuration au format Xray-core à partir du profil, des réglages et des intégrations.
 * Notes : le DoT n'est pas pris en charge par Xray (repli sur DoH/IP, journalisé par le service) ;
 * SSH et Hysteria2 passent par d'autres moteurs.
 */
object EngineConfigBuilder {

    private val PRIVATE_RANGES = listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8")

    fun build(
        profile: Profile,
        settings: AppSettings,
        integrations: List<IntegrationSpec>,
        keepAliveSec: Int
    ): String {
        val root = buildJsonObject {
            putJsonObject("log") { put("loglevel", "warning") }
            put("dns", dns(settings))
            putJsonArray("inbounds") {
                add(socksInbound("socks-in", "127.0.0.1", settings.socksPort, null, null))
                if (settings.hotspotShare && settings.hotspotPassword.isNotEmpty()) {
                    add(socksInbound("lan-in", "0.0.0.0", settings.hotspotPort,
                        settings.hotspotUser, settings.hotspotPassword))
                }
            }
            putJsonArray("outbounds") {
                add(proxyOutbound(profile, keepAliveSec, profile.upstream != null))
                profile.upstream?.let { add(upstreamOutbound(it)) }
                add(buildJsonObject { put("tag", "direct"); put("protocol", "freedom") })
                add(buildJsonObject { put("tag", "block"); put("protocol", "blackhole") })
            }
            put("routing", routing(integrations))
        }
        return root.toString()
    }

    private fun dns(s: AppSettings) = buildJsonObject {
        putJsonArray("servers") {
            if (s.dnsMode == DnsMode.DOH) {
                s.dohUrls().forEach { add(it.replaceFirst("https://", "https+local://")) }
            }
            s.dnsIps().forEach { add(it) }
        }
        put("queryStrategy", if (s.ipv6) "UseIP" else "UseIPv4")
    }

    private fun socksInbound(tag: String, listen: String, port: Int, user: String?, pass: String?) =
        buildJsonObject {
            put("tag", tag)
            put("listen", listen)
            put("port", port)
            put("protocol", "socks")
            putJsonObject("settings") {
                put("udp", true)
                put("ip", "127.0.0.1")
                if (user != null && pass != null) {
                    put("auth", "password")
                    putJsonArray("accounts") { add(buildJsonObject { put("user", user); put("pass", pass) }) }
                } else {
                    put("auth", "noauth")
                }
            }
            putJsonObject("sniffing") {
                put("enabled", true)
                putJsonArray("destOverride") { add("http"); add("tls"); add("quic") }
            }
        }

    private fun routing(specs: List<IntegrationSpec>) = buildJsonObject {
        put("domainStrategy", "IPIfNonMatch")
        putJsonArray("rules") {
            add(buildJsonObject {
                put("type", "field")
                putJsonArray("ip") { PRIVATE_RANGES.forEach { add(it) } }
                put("outboundTag", "direct")
            })
            specs.forEach { sp ->
                val tag = if (sp.outbound == Outbound.PROXY) "proxy" else "direct"
                if (sp.domains.isNotEmpty()) add(buildJsonObject {
                    put("type", "field")
                    putJsonArray("domain") { sp.domains.forEach { add("domain:$it") } }
                    put("outboundTag", tag)
                })
                if (sp.ips.isNotEmpty()) add(buildJsonObject {
                    put("type", "field")
                    putJsonArray("ip") { sp.ips.forEach { add(it) } }
                    put("outboundTag", tag)
                })
                if (sp.tcpPorts.isNotEmpty()) add(buildJsonObject {
                    put("type", "field")
                    put("port", sp.tcpPorts.joinToString(","))
                    put("network", "tcp")
                    put("outboundTag", tag)
                })
            }
        }
    }

    private fun proxyOutbound(p: Profile, keepAlive: Int, viaUpstream: Boolean): JsonObject = buildJsonObject {
        put("tag", "proxy")
        when (p.protocol) {
            Protocol.VLESS -> {
                put("protocol", "vless")
                putJsonObject("settings") {
                    putJsonArray("vnext") {
                        add(buildJsonObject {
                            put("address", p.server)
                            put("port", p.port)
                            putJsonArray("users") {
                                add(buildJsonObject {
                                    put("id", p.secret)
                                    put("encryption", "none")
                                    if (p.flow.isNotBlank()) put("flow", p.flow)
                                })
                            }
                        })
                    }
                }
            }
            Protocol.VMESS -> {
                put("protocol", "vmess")
                putJsonObject("settings") {
                    putJsonArray("vnext") {
                        add(buildJsonObject {
                            put("address", p.server)
                            put("port", p.port)
                            putJsonArray("users") {
                                add(buildJsonObject {
                                    put("id", p.secret)
                                    put("alterId", 0)
                                    put("security", p.method.ifBlank { "auto" })
                                })
                            }
                        })
                    }
                }
            }
            Protocol.TROJAN -> {
                put("protocol", "trojan")
                putJsonObject("settings") {
                    putJsonArray("servers") {
                        add(buildJsonObject {
                            put("address", p.server)
                            put("port", p.port)
                            put("password", p.secret)
                        })
                    }
                }
            }
            Protocol.SHADOWSOCKS -> {
                put("protocol", "shadowsocks")
                putJsonObject("settings") {
                    putJsonArray("servers") {
                        add(buildJsonObject {
                            put("address", p.server)
                            put("port", p.port)
                            put("method", p.method.ifBlank { "chacha20-ietf-poly1305" })
                            put("password", p.secret)
                        })
                    }
                }
            }
            Protocol.SSH, Protocol.HYSTERIA2 -> error("${p.protocol.label} n'utilise pas la configuration Xray")
        }
        put("streamSettings", stream(p, keepAlive, viaUpstream))
    }

    private fun stream(p: Profile, keepAlive: Int, viaUpstream: Boolean) = buildJsonObject {
        val host = p.hostHeader.ifBlank { p.payload.host.ifBlank { p.sni.ifBlank { p.server } } }
        put("network", when (p.transport) {
            Transport.TCP -> "tcp"
            Transport.WS -> "ws"
            Transport.GRPC -> "grpc"
            Transport.HTTP_UPGRADE -> "httpupgrade"
        })
        put("security", when (p.security) {
            Security.NONE -> "none"
            Security.TLS -> "tls"
            Security.REALITY -> "reality"
        })
        when (p.security) {
            Security.TLS -> putJsonObject("tlsSettings") {
                put("serverName", p.sni.ifBlank { p.server })
                put("fingerprint", p.fingerprint)
                put("allowInsecure", false)
                if (p.alpn.isNotEmpty()) putJsonArray("alpn") { p.alpn.forEach { add(it) } }
            }
            Security.REALITY -> putJsonObject("realitySettings") {
                put("serverName", p.sni.ifBlank { p.server })
                put("fingerprint", p.fingerprint)
                put("publicKey", p.realityPublicKey)
                put("shortId", p.realityShortId)
                put("spiderX", "/")
            }
            Security.NONE -> Unit
        }
        when (p.transport) {
            Transport.WS -> putJsonObject("wsSettings") {
                put("path", p.path)
                putJsonObject("headers") {
                    put("Host", host)
                    if (p.payload.enabled && p.payload.userAgent.isNotBlank()) put("User-Agent", p.payload.userAgent)
                }
            }
            Transport.GRPC -> putJsonObject("grpcSettings") { put("serviceName", p.serviceName) }
            Transport.HTTP_UPGRADE -> putJsonObject("httpupgradeSettings") {
                put("path", p.path)
                put("host", host)
            }
            Transport.TCP -> if (p.payload.enabled) putJsonObject("tcpSettings") {
                putJsonObject("header") {
                    put("type", "http")
                    putJsonObject("request") {
                        put("method", p.payload.method)
                        putJsonArray("path") { add(p.path) }
                        putJsonObject("headers") {
                            strings("Host", host)
                            if (p.payload.userAgent.isNotBlank()) strings("User-Agent", p.payload.userAgent)
                            strings("Connection", if (p.payload.keepAlive) "keep-alive" else "close")
                        }
                    }
                }
            }
        }
        putJsonObject("sockopt") {
            put("tcpKeepAliveIdle", keepAlive)
            put("tcpKeepAliveInterval", keepAlive)
            if (viaUpstream) put("dialerProxy", "upstream")
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.strings(key: String, value: String) =
        putJsonArray(key) { add(value) }

    private fun upstreamOutbound(u: UpstreamProxy) = buildJsonObject {
        put("tag", "upstream")
        put("protocol", if (u.type == UpstreamType.SOCKS4 || u.type == UpstreamType.SOCKS5) "socks" else "http")
        putJsonObject("settings") {
            if (u.type == UpstreamType.SOCKS4) put("version", "4")
            putJsonArray("servers") {
                add(buildJsonObject {
                    put("address", u.host)
                    put("port", u.port)
                    if (u.username.isNotBlank()) putJsonArray("users") {
                        add(buildJsonObject { put("user", u.username); put("pass", u.password) })
                    }
                })
            }
        }
        if (u.type == UpstreamType.HTTPS) putJsonObject("streamSettings") { put("security", "tls") }
    }
}
