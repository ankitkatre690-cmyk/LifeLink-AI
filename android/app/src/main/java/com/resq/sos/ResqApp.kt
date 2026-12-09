package com.resq.sos

import android.app.Application
import android.content.Context
import com.resq.sos.core.Notifications
import com.resq.sos.core.Prefs
import com.resq.sos.data.ResqRepository
import com.resq.sos.domain.PendingAlerts
import com.resq.sos.domain.SosDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ResqApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        // Anything raised while offline is retried as soon as the app starts.
        container.retryPendingAlerts()
    }
}

class AppContainer(app: Application) {
    val prefs = Prefs(app)
    val repository = ResqRepository(app)
    val dispatcher = SosDispatcher(app, prefs, repository)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun retryPendingAlerts() {
        scope.launch { PendingAlerts.flush(prefs, repository) }
    }
}

val Context.resqApp: ResqApp
    get() = applicationContext as ResqApp

val Context.container: AppContainer
    get() = resqApp.container
