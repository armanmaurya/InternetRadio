package com.armanmaurya.internetradio.core.system

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Knows whether any of the app's screens is on display. Registered once by the Application.
 *
 * Used to show the station banner only while another app (Waze, maps) is in front: when the app
 * itself is visible its own screen already shows the station.
 */
object AppForegroundTracker : Application.ActivityLifecycleCallbacks {

    @Volatile
    private var startedActivities = 0

    val isInForeground: Boolean get() = startedActivities > 0

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
