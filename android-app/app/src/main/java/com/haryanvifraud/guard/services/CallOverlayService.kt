package com.haryanvifraud.guard.services

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.haryanvifraud.guard.FraudGuardApp
import com.haryanvifraud.guard.models.OverlayStage
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.ui.overlay.HorizontalCallOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

class CallOverlayService : Service() {

    companion object {
        private const val ACTION_SHOW_OR_UPDATE = "com.haryanvifraud.guard.OVERLAY_SHOW"
        private const val ACTION_HIDE = "com.haryanvifraud.guard.OVERLAY_HIDE"

        fun showOrUpdate(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, CallOverlayService::class.java).apply {
                action = ACTION_SHOW_OR_UPDATE
            }
            context.startService(intent)
        }

        fun hide(context: Context) {
            val intent = Intent(context, CallOverlayService::class.java).apply {
                action = ACTION_HIDE
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val isExpandedFlow = MutableStateFlow(true)
    private var lastAutoExpandedCriticalEpoch: Long = 0L

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val app = application as FraudGuardApp
        serviceScope.launch {
            val prefs = app.preferencesRepository.getCurrentPreferences()
            isExpandedFlow.value = prefs.overlayDefaultExpanded
        }

        serviceScope.launch {
            app.liveMonitoringRepository.liveState.collect { state ->
                val prefs = app.preferencesRepository.getCurrentPreferences()
                if (state.overlayStage == OverlayStage.HIDDEN || !prefs.floatingOverlayEnabled) {
                    removeOverlayView()
                    return@collect
                }

                // Automatically expand collapsed banner when a new critical fraud event is detected
                if (prefs.autoExpandOnHighRisk &&
                    state.displayRiskLevel == RiskLevel.HIGH &&
                    state.criticalAlert &&
                    state.lastAnalysisEpochMs > lastAutoExpandedCriticalEpoch
                ) {
                    lastAutoExpandedCriticalEpoch = state.lastAnalysisEpochMs
                    isExpandedFlow.value = true
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlayView()
                stopSelf()
            }
            ACTION_SHOW_OR_UPDATE, null -> {
                if (!Settings.canDrawOverlays(this)) {
                    removeOverlayView()
                    stopSelf()
                } else {
                    attachOverlayIfNeeded()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val (usableWidth, minY, maxY) = computeScreenGeometry()
        params.width = (usableWidth * 0.95f).toInt()
        params.y = params.y.coerceIn(minY, maxY)
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun attachOverlayIfNeeded() {
        // Prevent duplicate overlay instances
        if (overlayView != null) return

        val app = application as FraudGuardApp
        val (usableWidth, minY, maxY) = computeScreenGeometry()
        val initialY = (minY + ((maxY - minY) * 0.22f).toInt()).coerceIn(minY, maxY)

        val params = WindowManager.LayoutParams(
            (usableWidth * 0.95f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = initialY
        }

        val owner = OverlayLifecycleOwner().apply { onCreate() }
        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val liveState by app.liveMonitoringRepository.liveState.collectAsState()
                val prefs by app.preferencesRepository.preferencesFlow.collectAsState(
                    initial = com.haryanvifraud.guard.repository.UserPreferences()
                )
                val expanded by isExpandedFlow.collectAsState()

                if (liveState.overlayStage != OverlayStage.HIDDEN) {
                    HorizontalCallOverlay(
                        state = liveState,
                        isExpanded = expanded,
                        voiceWarningsEnabled = prefs.voiceWarningsEnabled,
                        onToggleExpand = { isExpandedFlow.value = !isExpandedFlow.value },
                        onVerticalDrag = { deltaY -> updateVerticalOffset(deltaY) },
                        onDragEnd = { persistCurrentVerticalPosition() },
                        onStartProtection = { app.callSessionManager.onUserStartProtectionFromOverlay() },
                        onNotNow = { app.callSessionManager.onUserNotNowFromOverlay() },
                        onStopProtection = { app.callSessionManager.onUserStopProtection(withdrawConsent = false) },
                        onWithdrawConsent = { app.callSessionManager.onUserStopProtection(withdrawConsent = true) },
                        onRetry = { app.callSessionManager.retryMonitoring() },
                        onSpeakText = { text -> app.voiceAlertManager.speakManual(text) },
                        onSelectCandidate = { cand -> app.liveMonitoringRepository.selectDisambiguatedCandidate(cand) }
                    )
                }
            }
        }

        try {
            windowManager.addView(composeView, params)
            overlayView = composeView
            lifecycleOwner = owner
            layoutParams = params

            // Restore persisted vertical position cleanly
            serviceScope.launch {
                val prefs = app.preferencesRepository.getCurrentPreferences()
                val (_, curMinY, curMaxY) = computeScreenGeometry()
                val targetY = (curMinY + ((curMaxY - curMinY) * prefs.overlayNormalizedY).toInt())
                    .coerceIn(curMinY, curMaxY)
                params.y = targetY
                try {
                    windowManager.updateViewLayout(composeView, params)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            owner.onDestroy()
        }
    }

    private fun updateVerticalOffset(deltaY: Float) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val (_, minY, maxY) = computeScreenGeometry()
        params.y = (params.y + deltaY.toInt()).coerceIn(minY, maxY)
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun persistCurrentVerticalPosition() {
        val params = layoutParams ?: return
        val (_, minY, maxY) = computeScreenGeometry()
        val span = (maxY - minY).coerceAtLeast(1)
        val norm = ((params.y - minY).toFloat() / span.toFloat()).coerceIn(0.05f, 0.78f)
        val app = application as FraudGuardApp
        serviceScope.launch {
            app.preferencesRepository.saveOverlayNormalizedY(norm)
        }
    }

    private fun computeScreenGeometry(): Triple<Int, Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val usableWidth = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(320)
            val topSafe = insets.top + dpToPx(8)
            val bottomSafe = (metrics.bounds.height() - insets.bottom - dpToPx(84)).coerceAtLeast(topSafe + 100)
            Triple(usableWidth, topSafe, bottomSafe)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(dm)
            val statusBarRes = resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusBarPx = if (statusBarRes > 0) resources.getDimensionPixelSize(statusBarRes) else dpToPx(24)
            val topSafe = statusBarPx + dpToPx(8)
            val bottomSafe = (dm.heightPixels - dpToPx(96)).coerceAtLeast(topSafe + 100)
            Triple(dm.widthPixels, topSafe, bottomSafe)
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun removeOverlayView() {
        val view = overlayView
        overlayView = null
        layoutParams = null
        if (view != null) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
    }

    override fun onDestroy() {
        removeOverlayView()
        serviceScope.cancel()
        super.onDestroy()
    }
}
