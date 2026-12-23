package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.core.playback.PlayFiPlaybackService

class PlayFiApplication : Application() {

    private var startedActivityCount = 0

    private val lifecycleCallbacks = object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) {
            startedActivityCount++
            if (startedActivityCount == 1) {
                PlayFiPlaybackService.setAppInForeground(applicationContext, inForeground = true)
            }
        }

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) {
            if (startedActivityCount > 0) {
                startedActivityCount--
            }
            if (startedActivityCount == 0 && !activity.isChangingConfigurations) {
                PlayFiPlaybackService.setAppInForeground(applicationContext, inForeground = false)
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(lifecycleCallbacks)
    }

    override fun onTerminate() {
        unregisterActivityLifecycleCallbacks(lifecycleCallbacks)
        PlayFiAudioPlaybackHost.clearForApplication(this)
        super.onTerminate()
    }
}
