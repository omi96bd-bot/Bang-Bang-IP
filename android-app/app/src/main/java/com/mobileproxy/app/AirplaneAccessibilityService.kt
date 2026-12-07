package com.mobileproxy.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Fallback rotator: opens Quick Settings and taps the Airplane mode tile twice. */
class AirplaneAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: AirplaneAccessibilityService? = null
        private val KEYS = listOf(
            "airplane", "aeroplane", "flight mode", "flight", "বিমান",
            "modo avión", "modo avião", "avion", "flugmodus", "самолет", "飞行", "機内"
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Blocking. Call from a worker thread. The phone must be unlocked. */
    fun toggleAirplane() {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        var tile = waitTile(4000) ?: run {
            performGlobalAction(GLOBAL_ACTION_BACK)
            throw IllegalStateException("Airplane mode tile not found. Unlock the phone and add the tile to the first Quick Settings page.")
        }
        click(tile)
        Thread.sleep(2500)
        tile = waitTile(3000) ?: run {
            performGlobalAction(GLOBAL_ACTION_BACK)
            throw IllegalStateException("Airplane mode tile disappeared after first tap")
        }
        click(tile)
        Thread.sleep(800)
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun waitTile(timeoutMs: Long): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val n = find(rootInActiveWindow)
            if (n != null) return n
            Thread.sleep(300)
        }
        return null
    }

    private fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        val t = ((n.text?.toString() ?: "") + " " + (n.contentDescription?.toString() ?: "")).lowercase()
        if (KEYS.any { t.contains(it) }) return n
        for (i in 0 until n.childCount) {
            val r = find(n.getChild(i))
            if (r != null) return r
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo) {
        var x: AccessibilityNodeInfo? = node
        while (x != null && !x.isClickable) x = x.parent
        x?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
