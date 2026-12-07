package com.mobileproxy.app

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ClientInfo(val ip: String) {
    val active = AtomicInteger(0)
    val rx = AtomicLong(0) // bytes downloaded by the client
    val tx = AtomicLong(0) // bytes uploaded by the client
    @Volatile var lastActive = 0L
    @Volatile var blocked = false
    @Volatile var alias: String? = null
    val sockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
}

data class ClientView(
    val ip: String,
    val alias: String?,
    val active: Int,
    val rx: Long,
    val tx: Long,
    val lastActive: Long,
    val blocked: Boolean
)

data class Snapshot(
    val running: Boolean = false,
    val activeConns: Int = 0,
    val downBps: Long = 0,
    val upBps: Long = 0,
    val rx: Long = 0,
    val tx: Long = 0,
    val clients: List<ClientView> = emptyList()
)

object ProxyState {
    val totalRx = AtomicLong(0)
    val totalTx = AtomicLong(0)
    val activeConns = AtomicInteger(0)
    val clients = ConcurrentHashMap<String, ClientInfo>()

    val snapshot = MutableStateFlow(Snapshot())
    val publicIp = MutableStateFlow("—")
    val error = MutableStateFlow<String?>(null)

    @Volatile var startedAt = 0L
    private var lastRx = 0L
    private var lastTx = 0L

    fun client(ip: String): ClientInfo = clients.getOrPut(ip) {
        ClientInfo(ip).also {
            it.blocked = ip in Prefs.blocked
            it.alias = Prefs.alias(ip)
        }
    }

    private fun views(): List<ClientView> = clients.values.map {
        ClientView(it.ip, it.alias, it.active.get(), it.rx.get(), it.tx.get(), it.lastActive, it.blocked)
    }.sortedByDescending { it.lastActive }

    fun tick(running: Boolean) {
        val r = totalRx.get()
        val t = totalTx.get()
        val down = (r - lastRx).coerceAtLeast(0)
        val up = (t - lastTx).coerceAtLeast(0)
        lastRx = r
        lastTx = t
        snapshot.value = Snapshot(running, activeConns.get(), down, up, r, t, views())
    }

    fun refresh() {
        snapshot.value = snapshot.value.copy(clients = views())
    }

    fun setStopped() {
        snapshot.value = snapshot.value.copy(running = false, activeConns = 0, downBps = 0, upBps = 0, clients = views())
    }

    fun reset() {
        totalRx.set(0)
        totalTx.set(0)
        lastRx = 0
        lastTx = 0
        clients.values.forEach { it.rx.set(0); it.tx.set(0) }
        refresh()
        snapshot.value = snapshot.value.copy(rx = 0, tx = 0)
    }

    fun setBlocked(ip: String, b: Boolean) {
        val c = client(ip)
        c.blocked = b
        Prefs.blocked = if (b) Prefs.blocked + ip else Prefs.blocked - ip
        if (b) c.sockets.toList().forEach { try { it.close() } catch (e: Exception) { } }
        refresh()
    }

    fun setAlias(ip: String, a: String) {
        client(ip).alias = a.trim().ifEmpty { null }
        Prefs.setAlias(ip, a)
        refresh()
    }

    fun statusJson(): JSONObject {
        val s = snapshot.value
        val arr = JSONArray()
        s.clients.forEach { c ->
            arr.put(
                JSONObject()
                    .put("ip", c.ip)
                    .put("alias", c.alias ?: "")
                    .put("active_connections", c.active)
                    .put("rx_bytes", c.rx)
                    .put("tx_bytes", c.tx)
                    .put("last_active", c.lastActive)
                    .put("blocked", c.blocked)
            )
        }
        return JSONObject()
            .put("device_id", Prefs.deviceId)
            .put("public_ip", publicIp.value)
            .put("running", s.running)
            .put("rotating", RotationManager.isBusy())
            .put("active_connections", s.activeConns)
            .put("speed", JSONObject().put("down_bps", s.downBps).put("up_bps", s.upBps))
            .put("total", JSONObject().put("rx_bytes", s.rx).put("tx_bytes", s.tx))
            .put("clients", arr)
    }
}
