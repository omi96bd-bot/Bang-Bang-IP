package com.mobileproxy.app

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

fun basicAuthOk(header: String?): Boolean {
    if (!Prefs.authEnabled) return true
    if (header == null || !header.startsWith("Basic ", ignoreCase = true)) return false
    return try {
        val decoded = String(Base64.decode(header.substring(6).trim(), Base64.DEFAULT), Charsets.UTF_8)
        decoded == "${Prefs.effUser}:${Prefs.effPass}"
    } catch (e: Exception) {
        false
    }
}

fun closeQuiet(s: Socket?) {
    try { s?.close() } catch (e: Exception) { }
}

class ProxyServer(private val port: Int) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false

    fun start() {
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("0.0.0.0", port))
        server = ss
        running = true
        pool.execute {
            while (running) {
                try {
                    val c = ss.accept()
                    pool.execute { handle(c) }
                } catch (e: Exception) {
                    if (!running) break
                }
            }
        }
    }

    fun stop() {
        running = false
        try { server?.close() } catch (e: Exception) { }
        ProxyState.clients.values.forEach { ci -> ci.sockets.toList().forEach { closeQuiet(it) } }
        pool.shutdownNow()
    }

    private fun readHead(i: InputStream): String? {
        val bo = ByteArrayOutputStream()
        var m = 0
        while (bo.size() < 65536) {
            val b = i.read()
            if (b < 0) return null
            bo.write(b)
            m = if ((b == 13 && (m == 0 || m == 2)) || (b == 10 && (m == 1 || m == 3))) m + 1 else if (b == 13) 1 else 0
            if (m == 4) return bo.toString("ISO-8859-1")
        }
        return null
    }

    private fun fail(out: OutputStream, line: String) {
        try {
            out.write("HTTP/1.1 $line\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
        } catch (e: Exception) { }
    }

    private fun addRx(i: ClientInfo, n: Int) {
        ProxyState.totalRx.addAndGet(n.toLong())
        i.rx.addAndGet(n.toLong())
        i.lastActive = System.currentTimeMillis()
    }

    private fun addTx(i: ClientInfo, n: Int) {
        ProxyState.totalTx.addAndGet(n.toLong())
        i.tx.addAndGet(n.toLong())
        i.lastActive = System.currentTimeMillis()
    }

    private fun pipe(a: InputStream, b: OutputStream, onBytes: (Int) -> Unit) {
        val buf = ByteArray(16384)
        try {
            while (true) {
                val n = a.read(buf)
                if (n < 0) break
                b.write(buf, 0, n)
                b.flush()
                onBytes(n)
            }
        } catch (e: Exception) { }
    }

    private fun handle(client: Socket) {
        val ip = (client.remoteSocketAddress as? InetSocketAddress)?.address?.hostAddress ?: "unknown"
        val info = ProxyState.client(ip)
        info.lastActive = System.currentTimeMillis()
        if (info.blocked) {
            closeQuiet(client)
            return
        }
        info.active.incrementAndGet()
        ProxyState.activeConns.incrementAndGet()
        info.sockets.add(client)
        var remote: Socket? = null
        try {
            client.soTimeout = 20000
            client.tcpNoDelay = true
            val inp = BufferedInputStream(client.getInputStream(), 16384)
            val out = client.getOutputStream()

            val head = readHead(inp) ?: return
            val lines = head.split("\r\n")
            val first = lines[0].split(" ")
            if (first.size < 3) return
            val method = first[0]
            val target = first[1]
            val version = first[2]
            val headers = lines.drop(1).filter { it.isNotEmpty() }

            val authHeader = headers.firstOrNull { it.startsWith("Proxy-Authorization:", true) }
                ?.substringAfter(":")?.trim()
            if (!basicAuthOk(authHeader)) {
                out.write(
                    ("HTTP/1.1 407 Proxy Authentication Required\r\n" +
                        "Proxy-Authenticate: Basic realm=\"Phone Proxy\"\r\n" +
                        "Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray()
                )
                out.flush()
                return
            }

            val r: Socket
            if (method.equals("CONNECT", true)) {
                val host = target.substringBeforeLast(":").trim('[', ']')
                val p = target.substringAfterLast(":", "443").toIntOrNull() ?: 443
                r = try {
                    NetUtil.connect(host, p)
                } catch (e: Exception) {
                    fail(out, "502 Bad Gateway")
                    return
                }
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                out.flush()
            } else {
                if (!target.startsWith("http://", true)) {
                    fail(out, "400 Bad Request")
                    return
                }
                val rest = target.substring(7)
                val slash = rest.indexOf('/')
                val hostPort = if (slash < 0) rest else rest.substring(0, slash)
                val path = if (slash < 0) "/" else rest.substring(slash)
                val host = if (hostPort.contains(":")) hostPort.substringBeforeLast(":") else hostPort
                val port = if (hostPort.contains(":")) hostPort.substringAfterLast(":").toIntOrNull() ?: 80 else 80
                r = try {
                    NetUtil.connect(host, port)
                } catch (e: Exception) {
                    fail(out, "502 Bad Gateway")
                    return
                }
                val sb = StringBuilder("$method $path $version\r\n")
                for (h in headers) {
                    val n = h.substringBefore(":").trim().lowercase()
                    if (n.startsWith("proxy-") || n == "connection" || n == "keep-alive") continue
                    sb.append(h).append("\r\n")
                }
                sb.append("Connection: close\r\n\r\n")
                val bytes = sb.toString().toByteArray(Charsets.ISO_8859_1)
                r.getOutputStream().write(bytes)
                r.getOutputStream().flush()
                addTx(info, bytes.size)
            }
            remote = r

            client.soTimeout = 600000
            r.soTimeout = 600000
            pool.execute {
                pipe(inp, r.getOutputStream()) { n -> addTx(info, n) }
                try { r.shutdownOutput() } catch (e: Exception) { }
            }
            pipe(r.getInputStream(), out) { n -> addRx(info, n) }
        } catch (e: Exception) {
        } finally {
            closeQuiet(client)
            closeQuiet(remote)
            info.sockets.remove(client)
            info.active.decrementAndGet()
            ProxyState.activeConns.decrementAndGet()
        }
    }
}
