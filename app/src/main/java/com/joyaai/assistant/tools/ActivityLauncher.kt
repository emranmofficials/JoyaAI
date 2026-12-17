package com.joyaai.assistant.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.joyaai.assistant.data.AppLogger
import com.joyaai.assistant.service.JoyaAccessibilityService
import java.lang.ref.WeakReference

/**
 * Safely launches Android Activities from tools and background sessions.
 * Prefers a currently resumed foreground Activity, then an enabled AccessibilityService
 * (which is exempted from Android Background Activity Launch restrictions), then Context fallback.
 */
object ActivityLauncher {

    @Volatile
    private var foregroundActivityRef: WeakReference<Activity>? = null

    fun onActivityResumed(activity: Activity) {
        foregroundActivityRef = WeakReference(activity)
    }

    fun onActivityPaused(activity: Activity) {
        val current = foregroundActivityRef?.get()
        if (current === activity) {
            foregroundActivityRef = null
        }
    }

    fun hasResumedActivity(): Boolean {
        val act = foregroundActivityRef?.get() ?: return false
        return !act.isFinishing && !act.isDestroyed
    }

    fun launch(context: Context, intent: Intent): Result<Unit> {
        val preparedIntent = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val activeActivity = foregroundActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        if (activeActivity != null) {
            val res = runCatching { activeActivity.startActivity(preparedIntent) }
            if (res.isSuccess) return res
        }

        val accService = JoyaAccessibilityService.instance
        if (accService != null) {
            val res = runCatching { accService.startActivity(preparedIntent) }
            if (res.isSuccess) return res
            AppLogger.w("Launcher", "Accessibility startActivity failed: ${res.exceptionOrNull()?.javaClass?.simpleName}")
        }

        return runCatching {
            context.applicationContext.startActivity(preparedIntent)
        }.onFailure { err ->
            AppLogger.e("Launcher", "Context startActivity failed: ${err.javaClass.simpleName}")
        }
    }
}
