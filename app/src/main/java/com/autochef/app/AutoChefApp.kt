package com.autochef.app

import android.app.Application
import com.autochef.app.work.ExpiryReminderWorker

class AutoChefApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ExpiryReminderWorker.schedule(this)
    }
}
