package com.mobileproxy.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.telephony.TelephonyManager
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL

data class SpeedResult(val pingMs: Long, val mbps: Double)

object NetUtil {
    @Volatile var cellular: Network? = null
    @Volatile private var started = false

    /** Keeps a handle to the cellular network so proxy traffic leaves through mobile data even when Wi-Fi is on. */
    fun init(ctx: Context) {
        if (started) return
        started = true
        try {
            val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.requestNetwork(req, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { cellular = network }
                override fun onLost(network: Network) { if (cellular == network) cellular = null }
            })
        } catch (e: Exception) {
            started = false
        }
    }

    fun connect(host: String, port: Int, timeoutMs: Int = 15000): Socket {
        val n = cellular
        val addrs = try {
            if (n != null) n.getAllByName(host) else InetAddress.getAllByName(host)
        } catch (e: Exception) {
            InetAddress.getAllByName(host)
        }
        var last: Exception? = null
        for (a in addrs) {
            val s = if (n != null) n.socketFactory.createSocket() else Socket()
            try {
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(a, port), timeoutMs)
                return s
            } catch (e: Exception) {
                last = e
                try { s.close() } catch (x: Exception) { }
            }
        }
        throw last ?: IOException("No address for $host")
    }

    private fun open(url: String): HttpURLConnection {
        val u = URL(url)
        val c = (cellular?.openConnection(u) ?: u.openConnection()) as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 20000
        return c
    }

    fun publicIp(): String? = try {
        val c = open("https://api.ipify.org?format=json")
        val t = c.inputStream.bufferedReader().use { it.readText() }
        JSONObject(t).getString("ip")
    } catch (e: Exception) {
        null
    }

    fun speedTest(): SpeedResult? = try {
        var best = Long.MAX_VALUE
        repeat(3) {
            val t = System.nanoTime()
            try {
                connect("1.1.1.1", 443, 3000).close()
                best = minOf(best, (System.nanoTime() - t) / 1_000_000)
            } catch (e: Exception) { }
        }
        val c = open("https://speed.cloudflare.com/__down?bytes=10000000")
        val t0 = System.nanoTime()
        var n = 0L
        c.inputStream.use { inp ->
            val buf = ByteArray(65536)
            while (true) {
                val r = inp.read(buf)
                if (r < 0) break
                n += r
            }
        }
        val secs = (System.nanoTime() - t0) / 1e9
        SpeedResult(if (best == Long.MAX_VALUE) -1 else best, n * 8 / 1e6 / secs)
    } catch (e: Exception) {
        null
    }

    /** Returns (tailscale ip, lan ip). */
    fun localIps(): Pair<String?, String?> {
        var ts: String? = null
        var lan: String? = null
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses.toList()) {
                    if (a !is Inet4Address) continue
                    val ip = a.hostAddress ?: continue
                    val p = ip.split(".").mapNotNull { it.toIntOrNull() }
                    if (p.size != 4) continue
                    if (p[0] == 100 && p[1] in 64..127) ts = ip
                    else if (a.isSiteLocalAddress && lan == null) lan = ip
                }
            }
        } catch (e: Exception) { }
        return ts to lan
    }

    fun networkLabel(ctx: Context): String {
        val op = try {
            (ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).networkOperatorName
        } catch (e: Exception) {
            ""
        }
        val cell = if (cellular != null) "Cellular up" else "Cellular unavailable"
        return if (op.isNullOrBlank()) cell else "$op · $cell"
    }
}
