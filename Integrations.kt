package com.titan.tunnel.core.integration

/** Où envoyer le trafic concerné. */
enum class Outbound { PROXY, DIRECT }

/** Réglages réseau recommandés quand l'intégration est active. */
data class Tuning(
    val keepAliveSec: Int? = null,
    val mtu: Int? = null,
    val note: String = ""
)

data class IntegrationSpec(
    val id: String,
    val name: String,
    val description: String,
    /** Applications Android à inclure dans le tunnel (split tunneling). */
    val packages: Set<String> = emptySet(),
    val domains: List<String> = emptyList(),
    val ips: List<String> = emptyList(),
    val tcpPorts: List<Int> = emptyList(),
    val outbound: Outbound = Outbound.PROXY,
    val tuning: Tuning = Tuning()
)

interface IntegrationModule {
    val spec: IntegrationSpec
}

/**
 * Perforce (Helix Core) : sessions p4 longues et gros transferts.
 * Les serveurs sont en général auto-hébergés : l'utilisateur ajoute son hôte
 * (Réglages > Intégrations) ; seuls les domaines Perforce publics sont préremplis.
 */
object PerforceModule : IntegrationModule {
    const val DEFAULT_PORT = 1666

    override val spec = IntegrationSpec(
        id = "perforce",
        name = "Perforce (Helix Core)",
        description = "Routage dédié du port p4 (1666, SSL) avec keep-alive TCP renforcé pour les sync volumineux.",
        domains = listOf("perforce.com"),
        tcpPorts = listOf(DEFAULT_PORT),
        tuning = Tuning(
            keepAliveSec = 20,
            mtu = 1380,
            note = "Connexions longues : éviter les coupures d'inactivité pendant p4 sync / submit."
        )
    )

    /** Valeur à utiliser pour P4PORT à travers le tunnel. */
    fun p4Port(host: String, port: Int = DEFAULT_PORT, ssl: Boolean = true): String =
        (if (ssl) "ssl:" else "") + "$host:$port"
}

/**
 * Grab. Identifiants d'application et domaines à vérifier sur appareil
 * (ils changent selon les versions : passager, chauffeur, marchand).
 */
object GrabModule : IntegrationModule {
    override val spec = IntegrationSpec(
        id = "grab",
        name = "Grab",
        description = "Inclut les applications Grab dans le tunnel et épingle leurs domaines API sur le proxy.",
        packages = setOf("com.grabtaxi.passenger", "com.grabtaxi.driver2"),
        domains = listOf("grab.com", "grabtaxi.com"),
        tuning = Tuning(keepAliveSec = 25)
    )
}

/**
 * Maya (paiements). Valeurs par défaut à vérifier ; modifiables via les domaines
 * supplémentaires. Pour Autodesk Maya (licences / assets), ajouter ses domaines
 * dans « domaines supplémentaires ».
 */
object MayaModule : IntegrationModule {
    override val spec = IntegrationSpec(
        id = "maya",
        name = "Maya",
        description = "Inclut l'application Maya dans le tunnel avec une stabilité renforcée (keep-alive court).",
        packages = setOf("com.paymaya"),
        domains = listOf("maya.ph", "paymaya.com"),
        tuning = Tuning(keepAliveSec = 15, mtu = 1380)
    )
}

object IntegrationRegistry {
    val all: List<IntegrationModule> = listOf(PerforceModule, GrabModule, MayaModule)

    private val ipRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}(/\d{1,2})?$""")

    /** Fusionne les hôtes saisis par l'utilisateur (domaine ou IP) dans chaque spec activée. */
    fun resolve(ids: Set<String>, extraHosts: Map<String, List<String>> = emptyMap()): List<IntegrationSpec> =
        all.map { it.spec }.filter { it.id in ids }.map { spec ->
            val extras = extraHosts[spec.id].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            val (ips, domains) = extras.partition { ipRegex.matches(it) }
            spec.copy(domains = (spec.domains + domains).distinct(), ips = (spec.ips + ips).distinct())
        }
}
