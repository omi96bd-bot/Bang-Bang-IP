package com.mobileproxy.app

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.applicationContext.getSharedPreferences("proxy", Context.MODE_PRIVATE)
    }

    var proxyPort: Int
        get() = sp.getInt("pp", 8080)
        set(v) = sp.edit().putInt("pp", v).apply()
    var controlPort: Int
        get() = sp.getInt("cp", 8081)
        set(v) = sp.edit().putInt("cp", v).apply()
    var username: String
        get() = sp.getString("user", "") ?: ""
        set(v) = sp.edit().putString("user", v).apply()
    var password: String
        get() = sp.getString("pass", "") ?: ""
        set(v) = sp.edit().putString("pass", v).apply()
    var method: String
        get() = sp.getString("method", "shizuku") ?: "shizuku"
        set(v) = sp.edit().putString("method", v).apply()
    var blocked: Set<String>
        get() = sp.getStringSet("blocked", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("blocked", v).apply()

    // Auth is always on. With no custom username the device ID + secret key are the credentials.
    val authEnabled: Boolean get() = true

    private const val ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private fun rnd(n: Int): String {
        val r = SecureRandom()
        return (1..n).map { ALPHA[r.nextInt(ALPHA.length)] }.joinToString("")
    }

    val deviceId: String
        get() {
            var v = sp.getString("did", null)
            if (v == null) {
                v = "BB-" + rnd(4) + "-" + rnd(4)
                sp.edit().putString("did", v).apply()
            }
            return v
        }

    val secret: String
        get() {
            var v = sp.getString("secret", null)
            if (v == null) {
                v = rnd(20)
                sp.edit().putString("secret", v).apply()
            }
            return v
        }

    fun regenerateSecret() {
        sp.edit().putString("secret", rnd(20)).apply()
    }

    val effUser: String get() = username.ifEmpty { deviceId }
    val effPass: String get() = if (username.isEmpty()) secret else password

    fun alias(ip: String): String? = sp.getString("alias_$ip", null)
    fun setAlias(ip: String, a: String) {
        if (a.isBlank()) sp.edit().remove("alias_$ip").apply() else sp.edit().putString("alias_$ip", a.trim()).apply()
    }
}
