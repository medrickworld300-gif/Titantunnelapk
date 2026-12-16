package com.titan.tunnel.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/** Sondes réseau : ping via le proxy local, IP publique, latence TCP. */
object NetProbe {

    private fun socks(port: Int) = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))

    /** Latence (ms) d'une requête HTTP 204 passant par le tunnel, ou null en cas d'échec. */
    fun ping(socksPort: Int): Long? = runCatching {
        val t0 = System.nanoTime()
        val c = URL("https://connectivitycheck.gstatic.com/generate_204")
            .openConnection(socks(socksPort)) as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000; c.instanceFollowRedirects = false
        val code = c.responseCode
        c.disconnect()
        if (code in 200..399) (System.nanoTime() - t0) / 1_000_000 else null
    }.getOrNull()

    /** IP publique, via le tunnel si [socksPort] est fourni, sinon en direct. */
    fun publicIp(socksPort: Int?): String? = runCatching {
        val proxy = socksPort?.let { socks(it) } ?: Proxy.NO_PROXY
        val c = URL("https://api.ipify.org").openConnection(proxy) as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000
        c.inputStream.bufferedReader().use { it.readText().trim() }.takeIf { it.length in 7..45 }
    }.getOrNull()

    /** Latence TCP brute vers le serveur (ms), ou null. */
    fun tcpLatency(host: String, port: Int, timeoutMs: Int = 3000): Long? = runCatching {
        val t0 = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
        (System.nanoTime() - t0) / 1_000_000
    }.getOrNull()

    @Suppress("DEPRECATION")
    fun localIp(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        for (n in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) continue
            val addr = cm.getLinkProperties(n)?.linkAddresses?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            if (addr?.hostAddress != null) return addr.hostAddress!!
        }
        return "—"
    }

    @Suppress("DEPRECATION")
    fun networkType(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        for (n in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) continue
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> cellularGeneration(ctx)
                else -> "—"
            }
        }
        return "—"
    }

    private fun cellularGeneration(ctx: Context): String {
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val type = try {
            tm.dataNetworkType
        } catch (e: SecurityException) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }
        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G"
            TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_CDMA -> "2G"
            else -> "Mobile"
        }
    }
}
