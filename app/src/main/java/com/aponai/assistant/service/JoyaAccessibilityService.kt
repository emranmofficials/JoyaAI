package com.aponai.assistant.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CompletableDeferred

/**
 * Accessibility service enabling screen inspection, UI automation, and the
 * non-intrusive floating automation Stop pill (TYPE_ACCESSIBILITY_OVERLAY) for Apon AI.
 * Runs node tree walks on its own dedicated HandlerThread.
 */
class JoyaAccessibilityService : AccessibilityService() {

    private var inspectorThread: HandlerThread? = null
    private var inspectorHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: LinearLayout? = null
    private var overlayLabel: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val thread = HandlerThread("JoyaAccessibilityThread").apply { start() }
        inspectorThread = thread
        inspectorHandler = Handler(thread.looper)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // ScreenInspector pulls rootInActiveWindow / windows on demand when tools run.
    }

    override fun onInterrupt() {
        // No continuous speech feedback held by this service.
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        removeAutomationOverlay()
        inspectorThread?.quitSafely()
        inspectorThread = null
        inspectorHandler = null
        super.onDestroy()
    }

    fun isKeyboardOpen(): Boolean {
        return runCatching {
            windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        }.getOrDefault(false)
    }

    /**
     * Shows or hides a lightweight monochrome/cyan floating pill with an instant Stop action
     * while Apon AI controls an app, using TYPE_ACCESSIBILITY_OVERLAY (no extra overlay permission needed).
     */
    fun setAutomationOverlayVisible(active: Boolean, labelText: String = "Assistant controlling screen") {
        mainHandler.post {
            if (!active) {
                removeAutomationOverlayInternal()
            } else {
                showOrUpdateAutomationOverlayInternal(labelText)
            }
        }
    }

    private fun showOrUpdateAutomationOverlayInternal(labelText: String) {
        if (overlayView != null) {
            overlayLabel?.text = labelText
            return
        }
        val wm = runCatching { getSystemService(Context.WINDOW_SERVICE) as? WindowManager }.getOrNull() ?: return
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(7), dp(8), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F131D"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#805CE1E6"))
            }
        }

        val statusView = TextView(this).apply {
            text = labelText
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, 0, dp(10), 0)
        }
        overlayLabel = statusView

        val stopButton = TextView(this).apply {
            text = "Stop"
            setTextColor(Color.parseColor("#080A10"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#5CE1E6"))
                cornerRadius = dp(14).toFloat()
            }
            contentDescription = "Stop assistant automation"
            setOnClickListener {
                JoyaController.get(this@JoyaAccessibilityService).stopActiveTaskOrSession()
                removeAutomationOverlayInternal()
            }
        }

        container.addView(statusView)
        container.addView(stopButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(48)
        }

        val added = runCatching {
            wm.addView(container, params)
            overlayView = container
        }.isSuccess
        if (!added) {
            overlayView = null
            overlayLabel = null
        }
    }

    private fun removeAutomationOverlay() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeAutomationOverlayInternal()
        } else {
            mainHandler.post { removeAutomationOverlayInternal() }
        }
    }

    private fun removeAutomationOverlayInternal() {
        val view = overlayView ?: return
        overlayView = null
        overlayLabel = null
        val wm = runCatching { getSystemService(Context.WINDOW_SERVICE) as? WindowManager }.getOrNull() ?: return
        runCatching { wm.removeViewImmediate(view) }
    }

    suspend fun <T> runOnInspectorThread(block: (JoyaAccessibilityService) -> T): T? {
        val handler = inspectorHandler ?: return null
        val deferred = CompletableDeferred<T>()
        handler.post {
            try {
                deferred.complete(block(this))
            } catch (t: Throwable) {
                deferred.completeExceptionally(t)
            }
        }
        return runCatching { deferred.await() }.getOrNull()
    }

    companion object {
        @Volatile
        var instance: JoyaAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, JoyaAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
