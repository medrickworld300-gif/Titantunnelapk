package com.titan.tunnel.core.config

import android.util.Base64
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.core.model.Protocol
import com.titan.tunnel.core.model.Security
import com.titan.tunnel.core.model.Transport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder

/** Import de liens vless:// vmess:// trojan:// ss:// (presse-papiers, QR, intents). */
object ShareLinkParser {

    fun parse(raw: String): Result<Profile> = runCatching {
        val link = raw.trim()
        when {
            link.startsWith("vless://", true) -> parseUriStyle(link, Protocol.VLESS)
            link.startsWith("trojan://", true) -> parseUriStyle(link, Protocol.TROJAN)
            link.startsWith("vmess://", true) -> parseVmess(link)
            link.startsWith("ss://", true) -> parseShadowsocks(link)
            else -> error("Format de lien non pris en charge")
        }.copy(imported = true)
    }

    fun parseMany(text: String): List<Profile> =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .mapNotNull { parse(it).getOrNull() }.toList()

    private fun query(uri: URI): Map<String, String> =
        uri.rawQuery.orEmpty().split("&").filter { it.contains("=") }.associate {
            val (k, v) = it.split("=", limit = 2)
            k to URLDecoder.decode(v, "UTF-8")
        }

    private fun transportOf(v: String?) = when (v?.lowercase()) {
        "ws" -> Transport.WS
        "grpc" -> Transport.GRPC
        "httpupgrade" -> Transport.HTTP_UPGRADE
        else -> Transport.TCP
    }

    private fun parseUriStyle(link: String, protocol: Protocol): Profile {
        val uri = URI(link)
        val q = query(uri)
        val security = when (q["security"]?.lowercase()) {
            "reality" -> Security.REALITY
            "tls" -> Security.TLS
            else -> if (protocol == Protocol.TROJAN) Security.TLS else Security.NONE
        }
        val host = uri.host ?: error("Hôte manquant")
        return Profile(
            name = uri.fragment?.takeIf { it.isNotBlank() } ?: host,
            protocol = protocol,
            server = host,
            port = if (uri.port > 0) uri.port else 443,
            secret = uri.userInfo.orEmpty(),
            transport = transportOf(q["type"]),
            path = q["path"] ?: "/",
            hostHeader = q["host"].orEmpty(),
            serviceName = q["serviceName"].orEmpty(),
            security = security,
            sni = q["sni"].orEmpty(),
            fingerprint = q["fp"] ?: "chrome",
            alpn = q["alpn"]?.split(",")?.filter { it.isNotBlank() }.orEmpty(),
            realityPublicKey = q["pbk"].orEmpty(),
            realityShortId = q["sid"].orEmpty(),
            flow = q["flow"].orEmpty()
        )
    }

    private fun parseVmess(link: String): Profile {
        val obj: JsonObject = Json.parseToJsonElement(b64(link.removePrefix("vmess://").removePrefix("VMESS://")))
            .jsonObject
        fun s(k: String) = obj[k]?.jsonPrimitive?.content.orEmpty()
        val tls = s("tls").equals("tls", true)
        return Profile(
            name = s("ps").ifBlank { s("add") },
            protocol = Protocol.VMESS,
            server = s("add"),
            port = s("port").toIntOrNull() ?: 443,
            secret = s("id"),
            method = s("scy").ifBlank { "auto" },
            transport = transportOf(s("net")),
            path = s("path").ifBlank { "/" },
            hostHeader = s("host"),
            serviceName = s("path"),
            security = if (tls) Security.TLS else Security.NONE,
            sni = s("sni"),
            fingerprint = s("fp").ifBlank { "chrome" },
            alpn = s("alpn").split(",").filter { it.isNotBlank() }
        )
    }

    private fun parseShadowsocks(link: String): Profile {
        var body = link.substring(5)
        val name = body.substringAfter('#', "").let { URLDecoder.decode(it, "UTF-8") }
        body = body.substringBefore('#').substringBefore('?')
        val method: String
        val password: String
        val hostPort: String
        if ('@' in body) {
            val userInfo = body.substringBeforeLast('@')
            hostPort = body.substringAfterLast('@')
            val decoded = if (':' in userInfo) URLDecoder.decode(userInfo, "UTF-8") else b64(userInfo)
            method = decoded.substringBefore(':')
            password = decoded.substringAfter(':')
        } else {
            val decoded = b64(body)
            hostPort = decoded.substringAfterLast('@')
            val cred = decoded.substringBeforeLast('@')
            method = cred.substringBefore(':')
            password = cred.substringAfter(':')
        }
        val host = hostPort.substringBeforeLast(':').trim('[', ']')
        val port = hostPort.substringAfterLast(':').toIntOrNull() ?: 8388
        return Profile(
            name = name.ifBlank { host },
            protocol = Protocol.SHADOWSOCKS,
            server = host,
            port = port,
            secret = password,
            method = method,
            security = Security.NONE
        )
    }

    private fun b64(s: String): String {
        val normalized = s.trim().replace('-', '+').replace('_', '/')
        return String(Base64.decode(normalized, Base64.DEFAULT), Charsets.UTF_8)
    }
}
