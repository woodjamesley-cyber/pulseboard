package com.pulseboard.analytics

import android.app.Application
import com.pulseboard.analytics.notifications.SyncScheduler
import com.pulseboard.analytics.ui.notifications.Notifications

class PulseboardApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.ensureChannels(this)
        SyncScheduler.scheduleBackgroundSync(this)
    }
}
