package com.mobileproxy.app

import android.content.pm.PackageManager
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean

/** Blocking IP rotation strategy. rotate() toggles airplane mode and throws on failure. */
interface IpRotator {
    val id: String
    fun isAvailable(): Boolean
    fun rotate()
}

private fun toggleAirplane(run: (String) -> Int) {
    if (run("cmd connectivity airplane-mode enable") == 0) {
        Thread.sleep(2500)
        run("cmd connectivity airplane-mode disable")
    } else {
        // Legacy fallback for older Android versions
        run("settings put global airplane_mode_on 1")
        run("am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true")
        Thread.sleep(2500)
        run("settings put global airplane_mode_on 0")
        run("am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false")
    }
}

object ShizukuRotator : IpRotator {
    override val id = "shizuku"

    override fun isAvailable(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    private fun sh(cmd: String): Int {
        // Shizuku.newProcess is private in API 13+, so it is called through reflection.
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        return p.waitFor()
    }

    override fun rotate() {
        check(isAvailable()) { "Shizuku is not running or permission was not granted" }
        toggleAirplane { sh(it) }
    }
}

object RootRotator : IpRotator {
    override val id = "root"

    private fun su(cmd: String): Int = try {
        Runtime.getRuntime().exec(arrayOf("su", "-c", cmd)).waitFor()
    } catch (e: Exception) {
        -1
    }

    override fun isAvailable(): Boolean = su("id") == 0

    override fun rotate() {
        check(isAvailable()) { "Root (su) is not available" }
        toggleAirplane { su(it) }
    }
}

object AccessibilityRotator : IpRotator {
    override val id = "accessibility"

    override fun isAvailable(): Boolean = AirplaneAccessibilityService.instance != null

    override fun rotate() {
        val s = AirplaneAccessibilityService.instance
            ?: throw IllegalStateException("Accessibility service is not enabled")
        s.toggleAirplane()
    }
}

data class RotateResult(
    val ok: Boolean,
    val oldIp: String?,
    val newIp: String?,
    val durationMs: Long,
    val method: String?,
    val error: String? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("ok", ok)
        .put("old_ip", oldIp ?: JSONObject.NULL)
        .put("new_ip", newIp ?: JSONObject.NULL)
        .put("duration_ms", durationMs)
        .put("method", method ?: JSONObject.NULL)
        .put("error", error ?: JSONObject.NULL)
}

object RotationManager {
    private val busy = AtomicBoolean(false)

    fun isBusy(): Boolean = busy.get()

    private fun pick(): IpRotator? {
        val all = listOf<IpRotator>(ShizukuRotator, AccessibilityRotator, RootRotator)
        val pref = all.firstOrNull { it.id == Prefs.method }
        val order = listOfNotNull(pref) + all.filter { it != pref }
        return order.firstOrNull { it.isAvailable() }
    }

    fun rotate(): RotateResult {
        if (!busy.compareAndSet(false, true)) {
            return RotateResult(false, null, null, 0, null, "Rotation already in progress")
        }
        val t0 = System.currentTimeMillis()
        val old = NetUtil.publicIp() ?: ProxyState.publicIp.value.takeIf { it != "—" }
        try {
            val r = pick() ?: return RotateResult(
                false, old, null, 0, null,
                "No rotation method available. Enable Shizuku, Accessibility service or root."
            )
            r.rotate()
            Thread.sleep(2000)
            var ip: String? = null
            var tries = 0
            val deadline = System.currentTimeMillis() + 45000
            while (System.currentTimeMillis() < deadline) {
                ip = NetUtil.publicIp()
                tries++
                if (ip != null && ip != old) break
                if (ip != null && tries >= 5) break // carrier may hand out the same IP
                Thread.sleep(2000)
            }
            if (ip != null) ProxyState.publicIp.value = ip
            return RotateResult(ip != null, old, ip, System.currentTimeMillis() - t0, r.id,
                if (ip == null) "Network did not come back in time" else null)
        } catch (e: Throwable) {
            return RotateResult(false, old, null, System.currentTimeMillis() - t0, null, e.message ?: e.toString())
        } finally {
            busy.set(false)
        }
    }
}
