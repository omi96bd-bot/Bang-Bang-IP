package com.mobileproxy.app

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/** Tiny HTTP server: GET /status, GET|POST /rotate. */
class ControlServer(private val port: Int) {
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
        pool.shutdownNow()
    }

    private fun handle(s: Socket) {
        try {
            s.soTimeout = 10000
            val rd = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
            val req = rd.readLine() ?: return
            val parts = req.split(" ")
            if (parts.size < 2) return
            val headers = HashMap<String, String>()
            while (true) {
                val l = rd.readLine() ?: break
                if (l.isEmpty()) break
                val i = l.indexOf(':')
                if (i > 0) headers[l.substring(0, i).lowercase()] = l.substring(i + 1).trim()
            }
            val method = parts[0]
            val path = parts[1].substringBefore("?")

            if (method == "OPTIONS") {
                respond(s, 204, "")
                return
            }
            if (!basicAuthOk(headers["authorization"])) {
                respond(s, 401, """{"ok":false,"error":"unauthorized"}""")
                return
            }
            when (path) {
                "/status" -> respond(s, 200, ProxyState.statusJson().toString())
                "/rotate" -> {
                    if (method != "GET" && method != "POST") {
                        respond(s, 405, """{"ok":false,"error":"method not allowed"}""")
                    } else {
                        val r = RotationManager.rotate()
                        respond(s, if (r.ok) 200 else 500, r.toJson().toString())
                    }
                }
                else -> respond(s, 404, """{"ok":false,"error":"not found"}""")
            }
        } catch (e: Exception) {
        } finally {
            closeQuiet(s)
        }
    }

    private fun respond(s: Socket, code: Int, body: String) {
        val b = body.toByteArray(Charsets.UTF_8)
        val status = when (code) {
            200 -> "OK"; 204 -> "No Content"; 401 -> "Unauthorized"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; else -> "Error"
        }
        val h = "HTTP/1.1 $code $status\r\n" +
            "Content-Type: application/json\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Headers: Authorization, Content-Type\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Content-Length: ${b.size}\r\nConnection: close\r\n\r\n"
        val o = s.getOutputStream()
        o.write(h.toByteArray())
        o.write(b)
        o.flush()
    }
}
