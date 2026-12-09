package com.resq.sos.domain

import com.resq.sos.core.Prefs
import com.resq.sos.data.LastAlert
import com.resq.sos.data.ResqRepository

/** Uploads alerts that were raised while the phone had no connectivity. */
object PendingAlerts {

    suspend fun flush(prefs: Prefs, repository: ResqRepository): Int {
        val pending = prefs.pendingAlerts()
        if (pending.isEmpty()) return 0

        val stillPending = mutableListOf<com.resq.sos.data.PendingAlert>()
        var uploaded = 0

        for (item in pending) {
            runCatching { repository.createAlert(item.request) }
                .onSuccess { alert ->
                    uploaded++
                    prefs.lastAlert = LastAlert(
                        id = alert.id,
                        kind = alert.kind,
                        status = alert.status,
                        trackToken = alert.trackToken,
                        trackUrl = alert.trackUrl,
                        createdAt = alert.createdAt,
                    )
                }
                .onFailure {
                    // keep at most 10 queued alerts; drop ones that keep failing after 5 tries
                    if (item.attempts < 5) stillPending.add(item.copy(attempts = item.attempts + 1))
                }
        }

        prefs.setPending(stillPending)
        if (uploaded > 0) prefs.lastDispatchError = null
        return uploaded
    }
}
