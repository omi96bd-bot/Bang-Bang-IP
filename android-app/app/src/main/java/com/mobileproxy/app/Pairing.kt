package com.mobileproxy.app

import android.util.Base64
import org.json.JSONObject

/** Pairing code: "BB1." + base64url(JSON). Carries device ID, credentials and the phone's addresses. */
object Pairing {
    fun code(tailscaleIp: String?, lanIp: String?): String {
        val j = JSONObject()
            .put("v", 1)
            .put("id", Prefs.deviceId)
            .put("u", Prefs.effUser)
            .put("k", Prefs.effPass)
            .put("h", tailscaleIp ?: "")
            .put("l", lanIp ?: "")
            .put("p", Prefs.proxyPort)
            .put("c", Prefs.controlPort)
        val b = Base64.encodeToString(
            j.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "BB1.$b"
    }
}
