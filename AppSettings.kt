package com.titan.tunnel.data

import kotlinx.serialization.Serializable

@Serializable enum class ThemeMode { SYSTEM, LIGHT, DARK }
@Serializable enum class SplitMode { OFF, ALLOW_LIST, DENY_LIST }
@Serializable enum class DnsMode { PLAIN, DOH, DOT }

@Serializable
enum class DnsProvider(
    val label: String,
    val ips: List<String>,
    val dohHost: String,
    val dotHost: String
) {
    QUAD9("Quad9", listOf("9.9.9.9", "149.112.112.112"), "dns.quad9.net", "dns.quad9.net"),
    CLOUDFLARE("Cloudflare", listOf("1.1.1.1", "1.0.0.1"), "cloudflare-dns.com", "one.one.one.one"),
    GOOGLE("Google", listOf("8.8.8.8", "8.8.4.4"), "dns.google", "dns.google"),
    CUSTOM("Personnalisé", emptyList(), "", "")
}

@Serializable
data class AppSettings(
    val themeId: String = "ocean",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val activeProfileId: String? = null,

    // DNS
    val dnsProvider: DnsProvider = DnsProvider.QUAD9,
    val dnsMode: DnsMode = DnsMode.DOH,
    /** Adresses séparées par des virgules (IP ou https://… pour DoH). */
    val customDns: String = "9.9.9.9",

    // Split tunneling
    val splitMode: SplitMode = SplitMode.OFF,
    val splitPackages: Set<String> = emptySet(),

    // Réseau
    val ipv6: Boolean = false,
    val mtu: Int = 1420,

    // Stabilité
    val autoReconnect: Boolean = true,
    val reconnectIntervalSec: Int = 5,
    val keepAliveSec: Int = 25,
    val wakeLock: Boolean = true,
    val turboUdp: Boolean = false,
    val udpgwPort: Int = 7300,

    // Proxy local + partage de connexion
    val socksPort: Int = 10808,
    val hotspotShare: Boolean = false,
    val hotspotPort: Int = 10809,
    val hotspotUser: String = "titan",
    val hotspotPassword: String = "",

    // Intégrations
    val enabledIntegrations: Set<String> = emptySet(),
    /** id d'intégration -> domaines / IP supplémentaires. */
    val integrationHosts: Map<String, List<String>> = emptyMap()
) {
    /** IP à déclarer côté TUN (le moteur applique DoH/DoT en amont). */
    fun dnsIps(): List<String> = when (dnsProvider) {
        DnsProvider.CUSTOM -> customDns.split(',').map { it.trim() }
            .filter { it.isNotEmpty() && "://" !in it }
        else -> dnsProvider.ips
    }.ifEmpty { listOf("9.9.9.9") }

    /** Hôtes DoH (https://hôte/dns-query). */
    fun dohUrls(): List<String> = when (dnsProvider) {
        DnsProvider.CUSTOM -> customDns.split(',').map { it.trim() }.filter { it.startsWith("https://") }
        else -> listOf("https://${dnsProvider.dohHost}/dns-query")
    }
}
