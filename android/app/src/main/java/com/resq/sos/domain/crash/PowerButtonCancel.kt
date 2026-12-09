package com.resq.sos.domain.crash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Counts power-button presses without any special permission.
 *
 * Android never delivers `KEYCODE_POWER` to apps, but every press toggles the display and
 * therefore arrives as ACTION_SCREEN_OFF / ACTION_SCREEN_ON. Counting those toggles is what
 * makes the cancel gesture work when the screen is cracked, black or its touch layer is dead —
 * precisely the case where the on-screen "I'M OK" button cannot be pressed.
 *
 * Three presses inside [windowMs] fire [onTriggered]; anything slower is ignored, so switching
 * the screen off once, or twice, never cancels a real alert.
 */
class PowerButtonCancel(
    private val context: Context,
    private val presses: Int = DEFAULT_PRESSES,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val onTriggered: () -> Unit,
) : BroadcastReceiver() {

    private val toggles = ArrayDeque<Long>()
    private var registered = false

    fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        runCatching {
            // Not exported: only the system broadcasts these, and the receiver is unregistered
            // again in onDestroy.
            ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
    }

    fun unregister() {
        if (!registered) return
        runCatching { context.unregisterReceiver(this) }
        registered = false
        synchronized(toggles) { toggles.clear() }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        val now = SystemClock.elapsedRealtime()
        synchronized(toggles) {
            toggles.addLast(now)
            while (toggles.isNotEmpty() && now - toggles.first() > windowMs) toggles.removeFirst()
            while (toggles.size > presses) toggles.removeFirst()
            if (toggles.size >= presses) {
                toggles.clear()
                onTriggered()
            }
        }
    }

    companion object {
        const val DEFAULT_PRESSES = 3
        const val DEFAULT_WINDOW_MS = 4_000L
    }
}
