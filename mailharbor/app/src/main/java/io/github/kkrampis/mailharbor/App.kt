package io.github.kkrampis.mailharbor

import android.app.Application
import io.github.kkrampis.mailharbor.work.Notifications

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
