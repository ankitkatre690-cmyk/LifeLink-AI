package com.resq.sos.domain

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.resq.sos.data.Guardian

/**
 * SMS fallback. This is the path that still works with no internet, which is
 * exactly the situation after a crash in a dead zone.
 */
object SmsNotifier {

    fun canSend(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Returns the number of guardians the message was handed to. */
    fun sendToGuardians(context: Context, guardians: List<Guardian>, message: String): Int {
        if (!canSend(context) || guardians.isEmpty()) return 0
        val manager = context.getSystemService(SmsManager::class.java) ?: return 0
        var sent = 0
        for (guardian in guardians) {
            runCatching {
                val parts = manager.divideMessage(message)
                manager.sendMultipartTextMessage(guardian.phone, null, parts, null, null)
                sent++
            }
        }
        return sent
    }
}
