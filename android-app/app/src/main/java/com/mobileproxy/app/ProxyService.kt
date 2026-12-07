package com.mobileproxy.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class ProxyService : Service() {

    companion object {
        const val CH = "proxy_status"
        const val NOTIF_ID = 1
        const val ACTION_STOP = "com.mobileproxy.app.STOP"

        fun start(c: Context) {
            ContextCompat.startForegroundService(c, Intent(c, ProxyService::class.java))
        }

        fun stop(c: Context) {
            c.stopService(Intent(c, ProxyService::class.java))
        }
    }

    private var proxy: ProxyServer? = null
    private var control: ControlServer? = null
    private var ticker: ScheduledExecutorService? = null
    private var wl: PowerManager.WakeLock? = null
    private val ipPool = Executors.newSingleThreadExecutor()
    private var ticks = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        Prefs.init(this)
        NetUtil.init(this)
        createChannel()
        val n = buildNotification(ProxyState.snapshot.value)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, n)
        }
        if (proxy == null) startServers()
        return START_STICKY
    }

    private fun startServers() {
        ProxyState.error.value = null
        try {
            proxy = ProxyServer(Prefs.proxyPort).also { it.start() }
            control = ControlServer(Prefs.controlPort).also { it.start() }
        } catch (e: Exception) {
            ProxyState.error.value = "Could not start: ${e.message}"
            stopSelf()
            return
        }
        ProxyState.startedAt = System.currentTimeMillis()
        wl = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mobileproxy:service")
            .also { it.acquire() }

        ticker = Executors.newSingleThreadScheduledExecutor().also { ex ->
            ex.scheduleAtFixedRate({
                try {
                    ProxyState.tick(true)
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIF_ID, buildNotification(ProxyState.snapshot.value))
                    if (ticks++ % 30 == 0 && !RotationManager.isBusy()) {
                        ipPool.execute { NetUtil.publicIp()?.let { ProxyState.publicIp.value = it } }
                    }
                } catch (e: Exception) { }
            }, 0, 1, TimeUnit.SECONDS)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Proxy status", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(s: Snapshot): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ProxyService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_proxy)
            .setContentTitle("Bang Bang IP · port ${Prefs.proxyPort}")
            .setContentText("↓ ${Fmt.speed(s.downBps)}  ↑ ${Fmt.speed(s.upBps)} · ${s.activeConns} conn · ${Fmt.bytes(s.rx + s.tx)} used")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    override fun onDestroy() {
        ticker?.shutdownNow()
        proxy?.stop()
        control?.stop()
        proxy = null
        control = null
        wl?.let { if (it.isHeld) it.release() }
        ProxyState.setStopped()
        super.onDestroy()
    }
}
