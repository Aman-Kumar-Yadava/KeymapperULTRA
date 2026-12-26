package com.example.service

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.PowerManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.KeyForgeApp
import com.example.MainActivity
import com.example.R
import com.example.data.BattlegroundButtonCatalog
import com.example.data.model.AimScopeConfig
import com.example.data.model.ButtonCategory
import com.example.data.model.ComponentType
import com.example.data.model.ControlConfigCodec
import com.example.data.model.CustomCursorStyle
import com.example.data.model.FireViewConfig
import com.example.data.model.FpsViewConfig
import com.example.data.model.HoldConfig
import com.example.data.model.KeyNode
import com.example.data.model.MacroConfig
import com.example.data.model.MacroStep
import com.example.data.model.MacroStepCodec
import com.example.data.model.MouseControlMode
import com.example.data.model.MousePickConfig
import com.example.data.model.MovementConfig
import com.example.data.model.NodeColorTag
import com.example.data.model.PointerGrabStatus
import com.example.data.model.RepeatedTapConfig
import com.example.data.model.SwipeConfig
import com.example.data.model.TapConfig
import com.example.data.model.TouchBehaviorType
import com.example.data.model.TouchRippleEvent
import com.example.data.model.resolveControlConfig
import com.example.data.model.withControlConfig
import com.example.data.model.withSyncedAnchor
import com.example.engine.CursorSnapshot
import com.example.engine.KeyLabelMapper
import com.example.ui.custom.CustomCursorOverlayView
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class KeymapOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "keyforge_overlay_channel"
        const val NOTIFICATION_ID = 7401

        const val ACTION_START = "com.example.action.START_OVERLAY"
        const val ACTION_STOP = "com.example.action.STOP_OVERLAY"
        const val ACTION_TOGGLE_EDIT = "com.example.action.TOGGLE_EDIT"
        const val ACTION_TOGGLE_MOUSE_MODE = "com.example.action.TOGGLE_MOUSE_MODE"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_GAME_NAME = "extra_game_name"
        const val EXTRA_GAME_PKG = "extra_game_pkg"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _activeGameName = MutableStateFlow("")
        val activeGameName: StateFlow<String> = _activeGameName.asStateFlow()

        fun startOverlay(
            context: Context,
            profileId: Long,
            gamePackage: String,
            gameName: String
        ) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, KeymapOverlayService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_ID, profileId)
                putExtra(EXTRA_GAME_PKG, gamePackage)
                putExtra(EXTRA_GAME_NAME, gameName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopOverlay(context: Context) {
            val intent = Intent(context, KeymapOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var app: KeyForgeApp

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var quickMenuView: View? = null
    private var hudOverlayView: FrameLayout? = null
    private var rippleOverlayView: FrameLayout? = null
    private var customCursorLayer: FrameLayout? = null
    private var customCursorParams: WindowManager.LayoutParams? = null
    private var customCursorView: CustomCursorOverlayView? = null
    private var cursorIsAddedToWm: Boolean = false
    private var cursorIsTopmost: Boolean = false
    private var crosshairView: View? = null
    private var editOverlayView: FrameLayout? = null

    private var currentProfileId: Long = 0L
    private var currentGameName: String = "Game"
    private var currentGamePkg: String = ""
    private var overlayOpacity: Float = 0.72f
    private var bubbleSizeDp: Float = 48f
    private var showLabels: Boolean = true
    private var hidePointerInViewMode: Boolean = true
    private var highPollingMode: Boolean = true
    private var hapticsEnabled: Boolean = true
    private var showTouchRipples: Boolean = true
    private var customCursorEnabled: Boolean = true
    private var customCursorStyle: CustomCursorStyle = CustomCursorStyle.ARROW
    private var customCursorSizeDp: Float = 28f
    private var customCursorColorHex: String = "#38BDF8"
    private var preventDuplicateCursors: Boolean = false
    private var customCursorSpeed: Float = 1.0f
    private var customCursorStartXRatio: Float = 0.5f
    private var customCursorStartYRatio: Float = 0.5f
    private var toggleModeKeyCode: Int = KeyLabelMapper.CODE_MOUSE_MIDDLE
    private var toggleModeKeyLabel: String = "Mouse-M"
    // Launch in Cursor Mode by default per user preference
    private var currentMouseMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE
    private var isEditMode: Boolean = false
    private var isTargetAppVisible: Boolean = false
    private var launchGraceUntilMs: Long = 0L
    private var foregroundWatcherJob: Job? = null
    private var cursorPrefsJob: Job? = null
    private var consecutiveNullFgChecks: Int = 0
    private var screenReceiverRegistered: Boolean = false
    private var workingNodes: MutableList<KeyNode> = mutableListOf()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingCursorSnapshot = AtomicReference<CursorSnapshot?>(null)
    private val cursorUiScheduled = AtomicBoolean(false)
    // Display VSYNC-aligned callback (60/90/120/144Hz) for tear-free, lowest-latency cursor motion.
    private val cursorFrameCallback = Choreographer.FrameCallback {
        cursorUiScheduled.set(false)
        val snap = pendingCursorSnapshot.getAndSet(null) ?: return@FrameCallback
        updateCustomCursorView(snap)
        // If another delta arrived during this frame, schedule the next VSYNC immediately.
        if (pendingCursorSnapshot.get() != null) {
            scheduleCursorFrameOnMain()
        }
    }
    private val scheduleCursorFrameRunnable = Runnable {
        scheduleCursorFrameOnMain()
    }
    private val pkgRegex = Regex("""\b([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/[A-Za-z0-9_.$]+""")

    private fun scheduleCursorFrameOnMain() {
        if (cursorUiScheduled.compareAndSet(false, true)) {
            Choreographer.getInstance().postFrameCallback(cursorFrameCallback)
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // Instant zero-delay shutdown of all loops, pointers, and overlays before lock screen appears.
                    setOverlaysVisibleForTargetGame(false, statusReason = "Paused • screen off")
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (!isDeviceInteractiveAndUnlocked()) {
                        setOverlaysVisibleForTargetGame(false, statusReason = "Paused • device locked")
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Unlocked: re-verify the selected game is actually on top before resuming anything.
                    serviceScope.launch {
                        val unlocked = isDeviceInteractiveAndUnlocked()
                        if (!unlocked) {
                            setOverlaysVisibleForTargetGame(false, statusReason = "Paused • device locked")
                            return@launch
                        }
                        val fgPkg = withContext(Dispatchers.IO) { queryForegroundPackage() }
                        val matchesGame = currentGamePkg.isNotBlank() && fgPkg == currentGamePkg
                        setOverlaysVisibleForTargetGame(
                            matchesGame,
                            statusReason = if (matchesGame) null else "Paused • switch back to $currentGameName"
                        )
                    }
                }
            }
        }
    }

    private fun isDeviceInteractiveAndUnlocked(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return interactive && !locked
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        app = application as KeyForgeApp
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenStateReceiver, filter)
        }
        screenReceiverRegistered = true
        app.container.onMouseModeCallback = { mode ->
            serviceScope.launch {
                applyMouseMode(mode)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncInputBridge()
        if (isTargetAppVisible && !isEditMode) {
            showHudOverlay()
            updateCustomCursorView(app.container.inputBridge.customCursorEngine.snapshot())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_EDIT -> {
                if (isEditMode) {
                    exitEditMode(save = true)
                } else if (isTargetAppVisible) {
                    enterEditMode()
                }
                return START_STICKY
            }
            ACTION_TOGGLE_MOUSE_MODE -> {
                if (isTargetAppVisible && isDeviceInteractiveAndUnlocked()) {
                    app.container.inputBridge.toggleMouseMode()
                }
                return START_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        currentProfileId = intent?.getLongExtra(EXTRA_PROFILE_ID, 0L) ?: currentProfileId
        currentGameName = intent?.getStringExtra(EXTRA_GAME_NAME) ?: currentGameName
        currentGamePkg = intent?.getStringExtra(EXTRA_GAME_PKG) ?: currentGamePkg
        launchGraceUntilMs = System.currentTimeMillis() + 3500L
        consecutiveNullFgChecks = 0
        isTargetAppVisible = isDeviceInteractiveAndUnlocked()

        startForegroundNotification()
        _isRunning.value = true
        _activeGameName.value = currentGameName

        loadProfileAndStartBridge()
        return START_STICKY
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, KeymapOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val editIntent = PendingIntent.getService(
            this, 2,
            Intent(this, KeymapOverlayService::class.java).setAction(ACTION_TOGGLE_EDIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val modeIntent = PendingIntent.getService(
            this, 3,
            Intent(this, KeymapOverlayService::class.java).setAction(ACTION_TOGGLE_MOUSE_MODE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_keyforge_logo)
            .setContentTitle(getString(R.string.overlay_notif_title) + " • " + currentGameName)
            .setContentText(statusText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Mode", modeIntent)
            .addAction(0, getString(R.string.overlay_action_edit), editIntent)
            .addAction(0, getString(R.string.overlay_action_stop), stopIntent)
            .build()
    }

    private fun startForegroundNotification() {
        val notification = buildNotification("Starting $currentGameName… • $toggleModeKeyLabel toggles View/Cursor")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(statusText: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun loadProfileAndStartBridge() {
        serviceScope.launch {
            val prefs = app.container.settingsStore.preferencesFlow.first()
            hidePointerInViewMode = prefs.hideMousePointerInViewMode
            highPollingMode = prefs.highPollingMode
            hapticsEnabled = prefs.hapticsEnabled
            showTouchRipples = prefs.showTouchRipples
            customCursorEnabled = prefs.customCursorEnabled
            customCursorStyle = prefs.customCursorStyle
            customCursorSizeDp = prefs.customCursorSizeDp
            customCursorColorHex = prefs.customCursorColorHex
            preventDuplicateCursors = prefs.preventDuplicateCursors
            customCursorSpeed = prefs.customCursorSpeed
            customCursorStartXRatio = prefs.customCursorStartXRatio
            customCursorStartYRatio = prefs.customCursorStartYRatio
            bubbleSizeDp = prefs.bubbleSizeDp.coerceIn(48f, 68f)
            toggleModeKeyCode = prefs.mouseModeToggleHotkeyCode
            toggleModeKeyLabel = prefs.mouseModeToggleHotkeyLabel
            // Always start a newly launched game in Cursor Mode; user toggles via hotkey or bubble.
            currentMouseMode = MouseControlMode.CURSOR_VISIBLE

            val profile = if (currentProfileId > 0L) {
                app.container.repository.getProfileWithNodes(currentProfileId)
            } else null
            if (profile != null) {
                workingNodes = profile.nodes.toMutableList()
                overlayOpacity = profile.overlayOpacity
                showLabels = profile.showKeyLabels
            }

            // Ensure evdev paths are probed before starting exclusive mouse grab (EVIOCGRAB)
            if (app.container.deviceRegistry.devices.value.none { it.isMouse && it.evdevPath != null }) {
                val rawProbed = withContext(Dispatchers.IO) {
                    app.container.privilegeManager.probeEvdevDevices()
                }
                if (!rawProbed.isNullOrBlank()) {
                    val rootReady = app.container.privilegeManager.status.value.activeEngine ==
                        com.example.data.model.ActiveEngineState.ROOT_READY
                    app.container.deviceRegistry.updatePrivilegedEvdevMap(rawProbed, rootReady)
                }
            }

            // Apply preferred peripheral filters (auto-selecting best mouse so EVIOCGRAB has a path)
            val kbPath = prefs.preferredKeyboardDescriptor
                .takeIf { it.isNotBlank() }
                ?.let { app.container.deviceRegistry.findBestKeyboard(it)?.evdevPath }
            val mousePath = app.container.deviceRegistry.findBestMouse(prefs.preferredMouseDescriptor)?.evdevPath
            app.container.inputBridge.updateDeviceFilters(kbPath, mousePath)
            app.container.inputBridge.updateCursorPreferences(
                customCursorEnabled = customCursorEnabled,
                preventDuplicateCursors = preventDuplicateCursors,
                cursorSpeed = customCursorSpeed,
                startXRatio = customCursorStartXRatio,
                startYRatio = customCursorStartYRatio
            )
            app.container.inputBridge.setCustomCursorListener { snap ->
                pendingCursorSnapshot.set(snap)
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    scheduleCursorFrameOnMain()
                } else {
                    mainHandler.post(scheduleCursorFrameRunnable)
                }
            }
            app.container.inputDispatcher.setRippleListener { ripple ->
                if (showTouchRipples && isTargetAppVisible && !isEditMode && ripple.isDown) {
                    serviceScope.launch { spawnRipple(ripple) }
                }
            }

            syncInputBridge()
            app.container.inputBridge.setMouseMode(currentMouseMode)
            val safeVisible = isTargetAppVisible && isDeviceInteractiveAndUnlocked()
            isTargetAppVisible = safeVisible
            app.container.inputBridge.setGameInForeground(safeVisible)
            if (prefs.enableEvdevCapture) {
                app.container.inputBridge.startCapture()
            }

            if (safeVisible) {
                showHudOverlay()
                ensureRippleOverlay()
                showFloatingBubble()
                ensureCustomCursorOverlay()
                bringCustomCursorToFront()
                applyMouseMode(currentMouseMode)
            }
            observeCursorPreferencesLive()
            startForegroundWatcher()
        }
    }

    private fun observeCursorPreferencesLive() {
        cursorPrefsJob?.cancel()
        cursorPrefsJob = serviceScope.launch {
            app.container.settingsStore.preferencesFlow
                .drop(1)
                .collect { prefs ->
                    val changed = customCursorEnabled != prefs.customCursorEnabled ||
                        customCursorStyle != prefs.customCursorStyle ||
                        customCursorSizeDp != prefs.customCursorSizeDp ||
                        customCursorColorHex != prefs.customCursorColorHex ||
                        preventDuplicateCursors != prefs.preventDuplicateCursors ||
                        customCursorSpeed != prefs.customCursorSpeed ||
                        customCursorStartXRatio != prefs.customCursorStartXRatio ||
                        customCursorStartYRatio != prefs.customCursorStartYRatio
                    if (!changed) return@collect

                    customCursorEnabled = prefs.customCursorEnabled
                    customCursorStyle = prefs.customCursorStyle
                    customCursorSizeDp = prefs.customCursorSizeDp
                    customCursorColorHex = prefs.customCursorColorHex
                    preventDuplicateCursors = prefs.preventDuplicateCursors
                    customCursorSpeed = prefs.customCursorSpeed
                    customCursorStartXRatio = prefs.customCursorStartXRatio
                    customCursorStartYRatio = prefs.customCursorStartYRatio

                    customCursorView?.configure(customCursorStyle, customCursorSizeDp, customCursorColorHex)
                    app.container.inputBridge.updateCursorPreferences(
                        customCursorEnabled = customCursorEnabled,
                        preventDuplicateCursors = preventDuplicateCursors,
                        cursorSpeed = customCursorSpeed,
                        startXRatio = customCursorStartXRatio,
                        startYRatio = customCursorStartYRatio
                    )
                    updateCustomCursorView(app.container.inputBridge.customCursorEngine.snapshot())
                }
        }
    }

    private fun startForegroundWatcher() {
        foregroundWatcherJob?.cancel()
        foregroundWatcherJob = serviceScope.launch {
            while (isActive) {
                // Hard safety check: if screen is off or lock screen is active, pause immediately!
                if (!isDeviceInteractiveAndUnlocked()) {
                    consecutiveNullFgChecks = 0
                    if (isTargetAppVisible || app.container.inputDispatcher.isInjectionCurrentlyAllowed()) {
                        setOverlaysVisibleForTargetGame(false, statusReason = "Paused • device locked")
                    }
                    delay(250L)
                    continue
                }

                if (currentGamePkg.isBlank()) {
                    delay(350L)
                    continue
                }

                val fgPkg = withContext(Dispatchers.IO) { queryForegroundPackage() }
                if (!fgPkg.isNullOrBlank()) {
                    consecutiveNullFgChecks = 0
                    val isSystemUiOrLock = fgPkg == "com.android.systemui"
                    val matchesGame = !isSystemUiOrLock && fgPkg == currentGamePkg
                    if (matchesGame) {
                        launchGraceUntilMs = 0L
                        if (!isTargetAppVisible) {
                            setOverlaysVisibleForTargetGame(true)
                        }
                    } else if (isSystemUiOrLock || System.currentTimeMillis() >= launchGraceUntilMs) {
                        if (isTargetAppVisible) {
                            setOverlaysVisibleForTargetGame(
                                false,
                                statusReason = if (isSystemUiOrLock) "Paused • system overlay/lock" else "Paused • switch back to $currentGameName"
                            )
                        }
                    }
                } else if (System.currentTimeMillis() >= launchGraceUntilMs) {
                    // Fail closed after 2 consecutive unreadable foreground checks so loops can never stick on.
                    consecutiveNullFgChecks++
                    if (consecutiveNullFgChecks >= 2 && isTargetAppVisible) {
                        setOverlaysVisibleForTargetGame(false, statusReason = "Paused • game not detected")
                    }
                }
                delay(350L)
            }
        }
    }

    private fun queryForegroundPackage(): String? {
        // Query topResumedActivity / mResumedActivity / mFocusedApp (NOT mCurrentFocus, which can
        // transiently match our own pointer-capture overlay window).
        val actOut = app.container.privilegeManager.readPrivilegedCommandOutput(
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'"
        )
        extractPackage(actOut)?.let { return it }

        val winOut = app.container.privilegeManager.readPrivilegedCommandOutput(
            "dumpsys window windows | grep -E 'mFocusedApp'"
        )
        return extractPackage(winOut)
    }

    private fun extractPackage(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val candidates = pkgRegex.findAll(raw).map { it.groupValues[1] }.toList()
        if (candidates.isEmpty()) return null
        // Prefer the target game if listed alongside another task line, otherwise take first resumed package.
        return candidates.firstOrNull { it == currentGamePkg } ?: candidates.first()
    }

    private fun setOverlaysVisibleForTargetGame(visible: Boolean, statusReason: String? = null) {
        val unlocked = isDeviceInteractiveAndUnlocked()
        val safeVisible = visible && unlocked
        isTargetAppVisible = safeVisible
        app.container.inputBridge.setGameInForeground(safeVisible)
        if (!safeVisible) {
            if (isEditMode) {
                exitEditMode(save = true)
            }
            hideAllGameOverlays()
            updateNotification(statusReason ?: if (!unlocked) "Paused • device locked" else "Paused • switch back to $currentGameName")
        } else {
            showHudOverlay()
            ensureRippleOverlay()
            showFloatingBubble()
            ensureCustomCursorOverlay()
            bringCustomCursorToFront()
            applyMouseMode(currentMouseMode)
            updateNotification("Active • $currentGameName ($toggleModeKeyLabel toggles View/Cursor)")
        }
    }

    private fun hideAllGameOverlays() {
        mainHandler.removeCallbacks(scheduleCursorFrameRunnable)
        Choreographer.getInstance().removeFrameCallback(cursorFrameCallback)
        pendingCursorSnapshot.set(null)
        cursorUiScheduled.set(false)
        removeViewSafe(bubbleView)
        bubbleView = null
        removeViewSafe(quickMenuView)
        quickMenuView = null
        removeViewSafe(hudOverlayView)
        hudOverlayView = null
        removeViewSafe(rippleOverlayView)
        rippleOverlayView = null
        removeCursorWindowSafe()
        cursorIsTopmost = false
        removeViewSafe(crosshairView)
        crosshairView = null
        removeViewSafe(editOverlayView)
        editOverlayView = null
    }

    private fun realScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width().coerceAtLeast(100) to bounds.height().coerceAtLeast(100)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay?.getRealMetrics(dm)
            val w = if (dm.widthPixels > 0) dm.widthPixels else resources.displayMetrics.widthPixels
            val h = if (dm.heightPixels > 0) dm.heightPixels else resources.displayMetrics.heightPixels
            w.coerceAtLeast(100) to h.coerceAtLeast(100)
        }
    }

    private fun syncInputBridge() {
        val (w, h) = realScreenSize()
        app.container.inputBridge.updateMapping(
            newNodes = workingNodes.toList(),
            width = w,
            height = h,
            toggleKeyCode = toggleModeKeyCode,
            hidePointerInViewMode = hidePointerInViewMode,
            highPollingMode = highPollingMode,
            density = resources.displayMetrics.density
        )
    }

    /**
     * Never attach a focusable overlay window over fullscreen games — doing so steals window
     * focus and causes black screens on Vulkan/SurfaceView games. Input arrives directly from
     * the privileged `getevent -l` stream while the game retains 100% normal focus and rendering.
     */
    private fun applyMouseMode(mode: MouseControlMode) {
        currentMouseMode = mode
        triggerHapticTick()
        updateBubbleAppearance()
        // Never draw a blue dot in the center of the screen when hiding the cursor / entering FPS View.
        removeViewSafe(crosshairView)
        crosshairView = null
        updateCustomCursorView(app.container.inputBridge.customCursorEngine.snapshot())
        val diag = app.container.inputBridge.diagnostics.value
        val warnSuffix = if (diag.grabStatus.isWarning && mode == MouseControlMode.VIEW_LOCKED) " • ⚠ Grab blocked" else ""
        updateNotification("${mode.label}$warnSuffix • $toggleModeKeyLabel toggles mode")
    }

    private fun triggerHapticTick() {
        if (!hapticsEnabled) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(18L)
                }
            }
        }
    }

    private fun applyNullPointerIcon(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                view.pointerIcon = PointerIcon.getSystemIcon(this, PointerIcon.TYPE_NULL)
            }
        }
    }

    private fun applyNullPointerIconRecursive(view: View) {
        applyNullPointerIcon(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyNullPointerIconRecursive(view.getChildAt(i))
            }
        }
    }

    private fun maxSupportedRefreshRate(): Float {
        return runCatching {
            val dm = getSystemService(DisplayManager::class.java)
            val disp = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching 120f
            disp.supportedModes.maxOfOrNull { it.refreshRate } ?: disp.refreshRate
        }.getOrDefault(120f).coerceAtLeast(60f)
    }

    private fun ensureRippleOverlay() {
        if (!showTouchRipples || rippleOverlayView != null) return
        val container = FrameLayout(this).also { applyNullPointerIcon(it) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        rippleOverlayView = container
        runCatching { windowManager.addView(container, params) }
        cursorIsTopmost = false
        bringCustomCursorToFront()
    }

    private fun removeCursorWindowSafe() {
        val layer = customCursorLayer
        if (layer != null && cursorIsAddedToWm) {
            runCatching {
                if (layer.isAttachedToWindow) {
                    windowManager.removeViewImmediate(layer)
                } else {
                    windowManager.removeView(layer)
                }
            }.onFailure { err ->
                Log.w("KeymapOverlayService", "Failed removing custom cursor overlay: ${err.message}")
            }
        }
        customCursorLayer = null
        customCursorParams = null
        customCursorView = null
        cursorIsAddedToWm = false
        cursorIsTopmost = false
    }

    private fun shouldCursorSnapshotBeVisible(snap: CursorSnapshot): Boolean =
        isTargetAppVisible &&
            (isEditMode || currentMouseMode != MouseControlMode.VIEW_LOCKED) &&
            snap.shouldShowCustomCursor

    private fun ensureCustomCursorOverlay() {
        if (customCursorLayer != null && cursorIsAddedToWm) {
            if (!cursorIsTopmost) {
                bringCustomCursorToFront()
            }
            return
        }
        removeCursorWindowSafe()

        val snap = app.container.inputBridge.customCursorEngine.snapshot()
        val visibleNow = shouldCursorSnapshotBeVisible(snap)

        val container = FrameLayout(this).also {
            applyNullPointerIcon(it)
            it.clipChildren = false
            it.clipToPadding = false
            it.visibility = if (visibleNow) View.VISIBLE else View.GONE
        }
        val cursor = CustomCursorOverlayView(this).apply {
            configure(customCursorStyle, customCursorSizeDp, customCursorColorHex)
            applyNullPointerIcon(this)
            moveTo(snap.xPx, snap.yPx, visibleNow)
        }
        val dim = cursor.desiredDimensionPx()
        container.addView(
            cursor,
            FrameLayout.LayoutParams(dim, dim).apply {
                gravity = Gravity.TOP or Gravity.START
            }
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "KeyForgeCursor"
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = 1f
            // Request the display's maximum refresh rate (e.g. 120Hz / 144Hz) while the custom cursor window is active.
            preferredRefreshRate = maxSupportedRefreshRate()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val added = runCatching {
            windowManager.addView(container, params)
            true
        }.onFailure { err ->
            Log.w("KeymapOverlayService", "Failed to add custom cursor overlay: ${err.message}")
        }.getOrDefault(false)
        if (added) {
            customCursorLayer = container
            customCursorParams = params
            customCursorView = cursor
            cursorIsAddedToWm = true
            cursorIsTopmost = true
            Log.i(
                "KeymapOverlayService",
                "Custom cursor overlay added (visible=$visibleNow, pos=${snap.xPx.toInt()}x${snap.yPx.toInt()}, dupSuppressed=${snap.duplicateSuppressed})"
            )
        }
    }

    /**
     * Android WindowManager stacks sibling TYPE_APPLICATION_OVERLAY windows strictly in addView()
     * order. Whenever any other KeyForge window (HUD buttons, ripples, floating bubble, control
     * center / quick menu, or edit overlay) is added, remove the old cursor window and attach a
     * fresh one LAST so it always floats on top without stale ViewRootImpl/RenderNode state or
     * double-add IllegalStateException before onAttachedToWindow() completes.
     */
    private fun bringCustomCursorToFront() {
        if (!isTargetAppVisible) return
        if (cursorIsAddedToWm && cursorIsTopmost && customCursorLayer != null) return
        removeCursorWindowSafe()
        ensureCustomCursorOverlay()
    }

    private fun updateCustomCursorView(snap: CursorSnapshot) {
        val visible = shouldCursorSnapshotBeVisible(snap)
        if (visible && (!cursorIsAddedToWm || customCursorView == null)) {
            ensureCustomCursorOverlay()
            return
        }
        val view = customCursorView ?: return
        val layer = customCursorLayer ?: return
        if (visible && !cursorIsTopmost) {
            bringCustomCursorToFront()
            return
        }
        val desiredLayerVis = if (visible) View.VISIBLE else View.GONE
        if (layer.visibility != desiredLayerVis) {
            layer.visibility = desiredLayerVis
        }
        view.moveTo(snap.xPx, snap.yPx, visible)
    }

    private fun spawnRipple(event: TouchRippleEvent) {
        val layer = rippleOverlayView ?: return
        val ringSize = dp(34f)
        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3338BDF8"))
                setStroke(dp(2f), Color.parseColor("#CC38BDF8"))
            }
        }
        val lp = FrameLayout.LayoutParams(ringSize, ringSize).apply {
            leftMargin = (event.xPx - ringSize / 2f).toInt()
            topMargin = (event.yPx - ringSize / 2f).toInt()
        }
        layer.addView(ring, lp)
        ring.animate()
            .scaleX(1.6f)
            .scaleY(1.6f)
            .alpha(0f)
            .setDuration(220L)
            .withEndAction { layer.removeView(ring) }
            .start()
    }

    private fun showCenterCrosshair() {
        if (crosshairView != null) return
        val dot = View(this).apply {
            applyNullPointerIcon(this)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC38BDF8"))
                setStroke(dp(1f), Color.WHITE)
            }
        }
        val params = WindowManager.LayoutParams(
            dp(8f),
            dp(8f),
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        crosshairView = dot
        runCatching { windowManager.addView(dot, params) }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics
    ).toInt()

    private fun showHudOverlay() {
        removeViewSafe(hudOverlayView)
        if (!showLabels || !isTargetAppVisible) {
            hudOverlayView = null
            return
        }
        val root = FrameLayout(this).also { applyNullPointerIcon(it) }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        root.alpha = overlayOpacity

        root.post {
            val (rw, rh) = realScreenSize()
            val w = root.width.coerceAtLeast(rw)
            val h = root.height.coerceAtLeast(rh)
            root.removeAllViews()
            workingNodes.forEach { node ->
                if (!node.enabled) return@forEach
                val chip = createKeyNodeView(node, interactive = false)
                chip.alpha = node.nodeOpacity.coerceIn(0.15f, 1.0f)
                val sizePx = dp(node.radiusDp * 2f)
                val lp = FrameLayout.LayoutParams(sizePx, sizePx)
                lp.leftMargin = (node.xRatio * w - sizePx / 2f).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                lp.topMargin = (node.yRatio * h - sizePx / 2f).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))
                root.addView(chip, lp)
            }
        }

        hudOverlayView = root
        runCatching { windowManager.addView(root, params) }
        cursorIsTopmost = false
        bringCustomCursorToFront()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubble() {
        if (bubbleView != null || !isTargetAppVisible) return
        val sizePx = dp(bubbleSizeDp.coerceIn(48f, 68f))
        val bubble = FrameLayout(this).apply {
            applyNullPointerIcon(this)
            contentDescription = getString(R.string.cd_floating_bubble)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61A224F"))
                setStroke(dp(2.5f), modeStrokeColor())
            }
            elevation = dp(6f).toFloat()
            val icon = ImageView(this@KeymapOverlayService).apply {
                setImageResource(R.drawable.ic_keyforge_logo)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            }
            addView(
                icon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16f)
            y = resources.displayMetrics.heightPixels / 3
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        bubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = (initialX + dx).toInt()
                    params.y = (initialY + dy).toInt()
                    runCatching { windowManager.updateViewLayout(bubble, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleQuickMenu()
                    true
                }
                else -> false
            }
        }

        bubbleView = bubble
        bubbleParams = params
        runCatching { windowManager.addView(bubble, params) }
        cursorIsTopmost = false
        bringCustomCursorToFront()
    }

    private fun modeStrokeColor(): Int {
        val diag = app.container.inputBridge.diagnostics.value
        return when {
            currentMouseMode == MouseControlMode.VIEW_LOCKED && diag.grabStatus.isWarning -> Color.parseColor("#FFF59E0B")
            currentMouseMode == MouseControlMode.VIEW_LOCKED -> Color.parseColor("#FF38BDF8")
            currentMouseMode == MouseControlMode.MOUSE_PICK -> Color.parseColor("#FF10B981")
            else -> Color.parseColor("#FF7B88FF")
        }
    }

    private fun updateBubbleAppearance() {
        val bubble = bubbleView as? FrameLayout ?: return
        bubble.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E61A224F"))
            setStroke(dp(2.5f), modeStrokeColor())
        }
    }

    private fun toggleQuickMenu() {
        if (quickMenuView != null) {
            removeViewSafe(quickMenuView)
            quickMenuView = null
            return
        }
        val diag = app.container.inputBridge.diagnostics.value
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(Color.parseColor("#F5121836"))
                setStroke(dp(1.5f), Color.parseColor("#FF5B6BFF"))
            }
            elevation = dp(10f).toFloat()
        }

        val title = TextView(this).apply {
            text = "KeyForge • $currentGameName"
            setTextColor(Color.parseColor("#FF38BDF8"))
            textSize = 14f
        }
        panel.addView(title)

        val statusTv = TextView(this).apply {
            val statusColor = when {
                diag.grabStatus.isWarning && currentMouseMode == MouseControlMode.VIEW_LOCKED -> "#FFF59E0B"
                isTargetAppVisible && diag.isMultiTouchReady -> "#FF10B981"
                else -> "#FFF59E0B"
            }
            setTextColor(Color.parseColor(statusColor))
            textSize = 11f
            setPadding(0, dp(3f), 0, dp(6f))
            val fgState = if (isTargetAppVisible) "Active" else "Paused"
            val kbTag = if (diag.keyboardConnected) "KB✓" else "KB–"
            val msTag = if (diag.mouseConnected) "MS✓" else "MS–"
            val warnLine = diag.grabWarning?.let { "\n⚠ $it" }.orEmpty()
            val errLine = diag.lastError?.takeIf { it.isNotBlank() }?.let { "\n! $it" }.orEmpty()
            val cursorSnap = app.container.inputBridge.customCursorEngine.snapshot()
            val customLabel = when {
                diag.customCursorVisible -> "ON"
                cursorSnap.duplicateSuppressed -> "Hidden (dup guard)"
                else -> "OFF"
            }
            val cursorLine = "\nOS Cursor: ${if (diag.systemCursorState.isHiddenConfirmed) "Hidden" else "Visible/Blocked"} • Custom: $customLabel"
            text = "$fgState • ${diag.backendName} • $kbTag $msTag\nSlots:${diag.activeSlots} In:${diag.eventsCaptured} Out:${diag.injectionsSent} Drop:${diag.synDroppedCount}$cursorLine$warnLine$errLine"
        }
        panel.addView(statusTv)

        fun addMenuBtn(label: String, bgHex: String = "#FF253070", onClick: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                gravity = Gravity.CENTER
                minimumHeight = dp(48f)
                setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8f).toFloat()
                    setColor(Color.parseColor(bgHex))
                }
                setOnClickListener {
                    removeViewSafe(quickMenuView)
                    quickMenuView = null
                    onClick()
                }
            }
            val lp = LinearLayout.LayoutParams(dp(248f), LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6f)
            panel.addView(tv, lp)
        }

        val modeLabel = when (currentMouseMode) {
            MouseControlMode.VIEW_LOCKED -> "Mode: FPS VIEW → Switch to Cursor"
            MouseControlMode.MOUSE_PICK -> "Mode: MOUSE PICK → Switch to View"
            MouseControlMode.CURSOR_VISIBLE -> "Mode: CURSOR → Enter FPS View"
        }
        addMenuBtn(modeLabel, "#FF0E7490") {
            app.container.inputBridge.toggleMouseMode(bypassDebounce = true)
        }
        val snapNow = app.container.inputBridge.customCursorEngine.snapshot()
        val cursorToggleLabel = when {
            !customCursorEnabled -> "Show Custom Cursor: OFF → ON"
            snapNow.duplicateSuppressed -> "Force Show Custom Cursor"
            else -> "Custom Cursor: ON → Hide"
        }
        addMenuBtn(cursorToggleLabel) {
            val nextEnabled = !customCursorEnabled || snapNow.duplicateSuppressed
            val nextPreventDup = if (snapNow.duplicateSuppressed) false else preventDuplicateCursors
            customCursorEnabled = nextEnabled
            preventDuplicateCursors = nextPreventDup
            serviceScope.launch {
                app.container.settingsStore.setCustomCursorEnabled(nextEnabled)
                app.container.settingsStore.setPreventDuplicateCursors(nextPreventDup)
            }
            app.container.inputBridge.updateCursorPreferences(
                customCursorEnabled = nextEnabled,
                preventDuplicateCursors = nextPreventDup,
                cursorSpeed = customCursorSpeed,
                startXRatio = customCursorStartXRatio,
                startYRatio = customCursorStartYRatio
            )
            updateCustomCursorView(app.container.inputBridge.customCursorEngine.snapshot())
        }
        addMenuBtn("Reset Aim Anchor / Release Pointers") {
            app.container.inputBridge.safeReleaseAllPointers()
        }
        addMenuBtn("Edit Mapping Overlay", "#FF4F5BFF") { enterEditMode() }
        addMenuBtn(if (diag.isCapturing) "Restart Input Bridge" else "Start Input Bridge") {
            syncInputBridge()
            app.container.inputBridge.startCapture()
        }
        addMenuBtn(if (showLabels) "Hide Key Badges" else "Show Key Badges") {
            showLabels = !showLabels
            showHudOverlay()
        }
        addMenuBtn("Opacity: ${((overlayOpacity * 100).toInt())}%  (Cycle)") {
            overlayOpacity = when {
                overlayOpacity >= 0.85f -> 0.45f
                overlayOpacity >= 0.65f -> 0.90f
                else -> 0.72f
            }
            showHudOverlay()
        }
        addMenuBtn("Open KeyForge App") {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
        addMenuBtn("Stop Overlay", "#FF7F1D1D") { stopSelf() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        applyNullPointerIconRecursive(panel)
        quickMenuView = panel
        runCatching { windowManager.addView(panel, params) }
        cursorIsTopmost = false
        bringCustomCursorToFront()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enterEditMode() {
        isEditMode = true
        removeViewSafe(hudOverlayView)
        hudOverlayView = null
        removeViewSafe(quickMenuView)
        quickMenuView = null
        removeViewSafe(editOverlayView)

        app.container.inputBridge.setEditOverlayActive(true)
        applyMouseMode(MouseControlMode.CURSOR_VISIBLE)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#66060917"))
            applyNullPointerIcon(this)
        }

        // Half-screen guide divider (LEFT: WASD / RIGHT: VIEW AIM)
        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#5538BDF8"))
        }
        root.addView(
            divider,
            FrameLayout.LayoutParams(dp(1.5f), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL)
        )
        val leftHint = TextView(this).apply {
            text = "LEFT HALF: WASD"
            setTextColor(Color.parseColor("#AA7DD3FC"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14f), dp(8f), dp(10f), dp(12f))
        }
        root.addView(
            leftHint,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
        )
        val rightHint = TextView(this).apply {
            text = "RIGHT HALF: VIEW AIM"
            setTextColor(Color.parseColor("#AA7DD3FC"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10f), dp(8f), dp(14f), dp(12f))
        }
        root.addView(
            rightHint,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        )

        val trackOverlayView = object : View(this) {
            private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
            private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
                pathEffect = DashPathEffect(floatArrayOf(dp(10f).toFloat(), dp(7f).toFloat()), 0f)
            }
            private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = dp(2.2f).toFloat()
                color = Color.WHITE
            }
            private val macroLinkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dp(1.5f).toFloat()
                color = Color.parseColor("#88D946EF")
                pathEffect = DashPathEffect(floatArrayOf(dp(5f).toFloat(), dp(5f).toFloat()), 0f)
            }
            private val arrowPath = Path()

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat().coerceAtLeast(1f)
                val h = height.toFloat().coerceAtLeast(1f)

                workingNodes.forEach { n ->
                    if (n.componentType == ComponentType.SWIPE) {
                        val sCfg = n.resolveControlConfig() as? SwipeConfig
                        val sx = (sCfg?.startXRatio ?: n.xRatio) * w
                        val sy = (sCfg?.startYRatio ?: n.yRatio) * h
                        val ex = (sCfg?.endXRatio ?: n.endXRatio) * w
                        val ey = (sCfg?.endYRatio ?: n.endYRatio) * h
                        ribbonPaint.strokeWidth = dp(14f).toFloat()
                        ribbonPaint.color = Color.parseColor("#40F59E0B")
                        canvas.drawLine(sx, sy, ex, ey, ribbonPaint)

                        stripePaint.strokeWidth = dp(5f).toFloat()
                        stripePaint.color = Color.parseColor("#FFF59E0B")
                        canvas.drawLine(sx, sy, ex, ey, stripePaint)

                        val dx = ex - sx
                        val dy = ey - sy
                        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (dist > dp(16f)) {
                            val angle = atan2(dy.toDouble(), dx.toDouble())
                            val head = dp(10f).toFloat()
                            val wing = Math.toRadians(28.0)
                            arrowPath.reset()
                            arrowPath.moveTo(
                                ex - head * cos(angle - wing).toFloat(),
                                ey - head * sin(angle - wing).toFloat()
                            )
                            arrowPath.lineTo(ex, ey)
                            arrowPath.lineTo(
                                ex - head * cos(angle + wing).toFloat(),
                                ey - head * sin(angle + wing).toFloat()
                            )
                            canvas.drawPath(arrowPath, arrowPaint)
                        }
                    } else if (n.componentType == ComponentType.MACRO) {
                        val mCfg = n.resolveControlConfig() as? MacroConfig
                        val steps = MacroStepCodec.parse(mCfg?.stepsJson ?: n.macroStepsJson)
                        var prevX = n.xRatio * w
                        var prevY = n.yRatio * h
                        steps.forEach { step ->
                            when (step.type.uppercase()) {
                                "TAP" -> {
                                    val px = step.xRatio * w
                                    val py = step.yRatio * h
                                    canvas.drawLine(prevX, prevY, px, py, macroLinkPaint)
                                    prevX = px
                                    prevY = py
                                }
                                "SWIPE" -> {
                                    val sx = step.xRatio * w
                                    val sy = step.yRatio * h
                                    val ex = step.endXRatio * w
                                    val ey = step.endYRatio * h
                                    canvas.drawLine(prevX, prevY, sx, sy, macroLinkPaint)
                                    ribbonPaint.strokeWidth = dp(9f).toFloat()
                                    ribbonPaint.color = Color.parseColor("#44F59E0B")
                                    canvas.drawLine(sx, sy, ex, ey, ribbonPaint)
                                    stripePaint.strokeWidth = dp(3.2f).toFloat()
                                    stripePaint.color = Color.parseColor("#FFF59E0B")
                                    canvas.drawLine(sx, sy, ex, ey, stripePaint)
                                    prevX = ex
                                    prevY = ey
                                }
                            }
                        }
                    }
                }
            }
        }
        root.addView(trackOverlayView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val canvasLayer = FrameLayout(this)
        root.addView(canvasLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val editParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "KeyForgeEditOverlay"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        fun setEditWindowFocusable(focusable: Boolean) {
            val needFocusFallback = focusable && !app.container.inputBridge.diagnostics.value.isCapturing
            val targetFlags = if (needFocusFallback) {
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            }
            if (editParams.flags != targetFlags) {
                editParams.flags = targetFlags
                if (editOverlayView === root && root.isAttachedToWindow) {
                    runCatching { windowManager.updateViewLayout(root, editParams) }
                }
            }
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }

        val editTip = TextView(this).apply {
            text = "Tip: Press & hold empty space to drop a button and save its next input"
            setTextColor(Color.parseColor("#CC7DD3FC"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12f), dp(4f), dp(12f), dp(14f))
        }
        root.addView(
            editTip,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        )

        val modalLayer = FrameLayout(this)
        root.addView(modalLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        fun showCapturePrompt(
            nodeIndex: Int,
            captureRole: String = "primary",
            allowMouseMove: Boolean? = null,
            onDone: () -> Unit
        ) {
            if (nodeIndex !in workingNodes.indices) return
            modalLayer.removeAllViews()
            var captured = false
            val effectiveAllowMove = allowMouseMove
                ?: (captureRole == "fireViewLook" ||
                    workingNodes[nodeIndex].componentType == ComponentType.FPS_VIEW)
            setEditWindowFocusable(true)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20f), dp(18f), dp(20f), dp(16f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(Color.parseColor("#F5121836"))
                    setStroke(dp(2f), Color.parseColor("#FF38BDF8"))
                }
                isFocusable = true
                isFocusableInTouchMode = true
            }
            val title = TextView(this).apply {
                text = "Listening for next input…"
                setTextColor(Color.parseColor("#FF38BDF8"))
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            val sub = TextView(this).apply {
                val hintLine = if (effectiveAllowMove) {
                    "Press ANY keyboard key, click/scroll mouse,\nor move mouse — it binds automatically."
                } else {
                    "Press ANY keyboard key, click mouse button,\nor scroll wheel — saves immediately."
                }
                text = "Binding \"${workingNodes[nodeIndex].label}\"\n$hintLine"
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(8f), 0, dp(12f))
            }
            card.addView(title)
            card.addView(sub)

            fun bindAndClose(code: Int, label: String) {
                if (captured) return
                captured = true
                app.container.inputBridge.setNextInputCaptureListener(null)
                serviceScope.launch {
                    if (nodeIndex in workingNodes.indices) {
                        val target = workingNodes[nodeIndex]
                        workingNodes[nodeIndex] = when (val curCfg = target.resolveControlConfig()) {
                            is FpsViewConfig -> target.withControlConfig(
                                curCfg.copy(inputBindingCode = code, inputBindingLabel = label)
                            )
                            is FireViewConfig -> if (captureRole == "fireViewLook") {
                                target.withControlConfig(curCfg.copy(viewInputCode = code, viewInputLabel = label))
                            } else {
                                target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            }
                            is SwipeConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            is MacroConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            is TapConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            is HoldConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            is RepeatedTapConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            is MousePickConfig -> target.withControlConfig(curCfg.copy(mouseButtonCode = code, mouseButtonLabel = label))
                            is AimScopeConfig -> target.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                            else -> target.copy(hotkeyCode = code, hotkeyLabel = label, configJson = "")
                        }
                    }
                    modalLayer.removeAllViews()
                    setEditWindowFocusable(false)
                    onDone()
                }
            }

            // Live evdev capture (catches physical keyboard, mouse clicks, scroll, AND mouse movement when allowed)
            app.container.inputBridge.setNextInputCaptureListener(
                listener = { code, label -> bindAndClose(code, label) },
                allowMouseMove = effectiveAllowMove
            )

            // Direct View listeners fallback
            card.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    bindAndClose(keyCode, KeyLabelMapper.labelForKeyCode(keyCode))
                    true
                } else false
            }

            var moveAccum = 0f
            var lastX: Float? = null
            var lastY: Float? = null
            card.setOnGenericMotionListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_SCROLL -> {
                        val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                        if (v > 0f) {
                            bindAndClose(KeyLabelMapper.CODE_SCROLL_UP, "Scroll-U")
                            true
                        } else if (v < 0f) {
                            bindAndClose(KeyLabelMapper.CODE_SCROLL_DOWN, "Scroll-D")
                            true
                        } else false
                    }
                    MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_MOVE -> {
                        if (!effectiveAllowMove || !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                            return@setOnGenericMotionListener false
                        }
                        val lx = lastX
                        val ly = lastY
                        if (lx != null && ly != null) {
                            moveAccum += abs(event.x - lx) + abs(event.y - ly)
                            if (moveAccum >= 18f) {
                                bindAndClose(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
                                return@setOnGenericMotionListener true
                            }
                        }
                        lastX = event.x
                        lastY = event.y
                        true
                    }
                    MotionEvent.ACTION_BUTTON_PRESS -> {
                        KeyLabelMapper.codeFromMouseButton(event.actionButton)?.let {
                            bindAndClose(it, KeyLabelMapper.labelForKeyCode(it))
                            return@setOnGenericMotionListener true
                        }
                        false
                    }
                    else -> false
                }
            }

            val cancel = TextView(this).apply {
                text = "Cancel"
                setTextColor(Color.WHITE)
                textSize = 13f
                gravity = Gravity.CENTER
                minimumWidth = dp(120f)
                minimumHeight = dp(48f)
                setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8f).toFloat()
                    setColor(Color.parseColor("#FF253070"))
                }
                setOnClickListener {
                    captured = true
                    app.container.inputBridge.setNextInputCaptureListener(null)
                    modalLayer.removeAllViews()
                    setEditWindowFocusable(false)
                    onDone()
                }
            }
            card.addView(cancel)

            applyNullPointerIconRecursive(card)
            modalLayer.addView(
                card,
                FrameLayout.LayoutParams(dp(300f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }

        fun showNodeSettingsSheet(index: Int, onChanged: () -> Unit) {
            if (index !in workingNodes.indices) return
            val node = workingNodes[index]
            modalLayer.removeAllViews()
            val scroll = ScrollView(this)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(Color.parseColor("#F52F3BB8"))
                    setStroke(dp(1.5f), Color.parseColor("#FF7DD3FC"))
                }
            }
            val header = TextView(this).apply {
                text = "⚙ ${node.label}  [${node.hotkeyLabel}]"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, 0, 0, dp(8f))
            }
            card.addView(header)

            fun addRowBtn(label: String, bgHex: String = "#FF1A224F", onClick: () -> Unit) {
                val tv = TextView(this).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    gravity = Gravity.CENTER
                    minimumHeight = dp(48f)
                    setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8f).toFloat()
                        setColor(Color.parseColor(bgHex))
                    }
                    setOnClickListener { onClick() }
                }
                val lp = LinearLayout.LayoutParams(dp(240f), LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dp(5f)
                card.addView(tv, lp)
            }

            val cfg = node.resolveControlConfig()
            when (cfg) {
                is MovementConfig -> {
                    addRowBtn("WASD Dead Zone: ${(cfg.deadZone * 100).toInt()}% (Cycle)") {
                        val nextDead = when {
                            cfg.deadZone < 0.12f -> 0.16f
                            cfg.deadZone < 0.22f -> 0.28f
                            else -> 0.08f
                        }
                        workingNodes[index] = node.withControlConfig(cfg.copy(deadZone = nextDead))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Move Sensitivity: ${String.format("%.2f", cfg.movementSensitivity)}x (Cycle)") {
                        val nextSens = if (cfg.movementSensitivity >= 1.6f) 0.75f else cfg.movementSensitivity + 0.2f
                        workingNodes[index] = node.withControlConfig(cfg.copy(movementSensitivity = nextSens.coerceIn(0.25f, 2.0f)))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Normalize Diagonals: ${if (cfg.normalizeDiagonals) "ON" else "OFF"}") {
                        workingNodes[index] = node.withControlConfig(cfg.copy(normalizeDiagonals = !cfg.normalizeDiagonals))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
                is FpsViewConfig -> {
                    addRowBtn("View Input: ${cfg.inputBindingLabel} (Capture)", "#FF0EA5E9") {
                        showCapturePrompt(index) {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("Horizontal Sens (X): ${cfg.sensitivityX} (+5)") {
                        val nextX = if (cfg.sensitivityX >= 95) 15 else cfg.sensitivityX + 5
                        workingNodes[index] = node.withControlConfig(cfg.copy(sensitivityX = nextX))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Vertical Sens (Y): ${cfg.sensitivityY} (+5)") {
                        val nextY = if (cfg.sensitivityY >= 95) 15 else cfg.sensitivityY + 5
                        workingNodes[index] = node.withControlConfig(cfg.copy(sensitivityY = nextY))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Invert X: ${if (cfg.invertX) "ON" else "OFF"} | Invert Y: ${if (cfg.invertY) "ON" else "OFF"}") {
                        workingNodes[index] = node.withControlConfig(cfg.copy(invertY = !cfg.invertY))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
                is FireViewConfig -> {
                    addRowBtn("1. View Input: ${cfg.viewInputLabel} (Capture)", "#FF0EA5E9") {
                        showCapturePrompt(index, "fireViewLook") {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("2. Fire Trigger: ${cfg.hotkeyLabel} (Capture)", "#FFF59E0B") {
                        showCapturePrompt(index, "fireViewTrigger") {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("Keep Firing at Edge: ${if (cfg.keepFiringAtEdge) "ON" else "OFF"}") {
                        workingNodes[index] = node.withControlConfig(cfg.copy(keepFiringAtEdge = !cfg.keepFiringAtEdge))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Horizontal Sens (X): ${cfg.sensitivityX} (+5)") {
                        val nextX = if (cfg.sensitivityX >= 250) 40 else cfg.sensitivityX + 10
                        workingNodes[index] = node.withControlConfig(cfg.copy(sensitivityX = nextX, useViewSensitivity = false))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Vertical Sens (Y): ${cfg.sensitivityY} (+5)") {
                        val nextY = if (cfg.sensitivityY >= 250) 40 else cfg.sensitivityY + 10
                        workingNodes[index] = node.withControlConfig(cfg.copy(sensitivityY = nextY, useViewSensitivity = false))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
                is RepeatedTapConfig -> {
                    addRowBtn("Modify Hotkey (${node.hotkeyLabel})", "#FF0EA5E9") {
                        showCapturePrompt(index) {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("Type: ${node.touchType.label} (Tap to cycle)") {
                        val allowed = listOf(
                            TouchBehaviorType.TAP,
                            TouchBehaviorType.PRESS,
                            TouchBehaviorType.HOLD,
                            TouchBehaviorType.LOOP_TAP,
                            TouchBehaviorType.COOLDOWN_06
                        )
                        val next = allowed[(allowed.indexOf(node.touchType) + 1).coerceAtLeast(0) % allowed.size]
                        val updatedNode = node.copy(touchType = next, configJson = "")
                        workingNodes[index] = updatedNode.withControlConfig(
                            ControlConfigCodec.synthesizeFromNode(updatedNode)
                        )
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Repeat Interval: ${cfg.repeatIntervalMs}ms (+20ms)") {
                        val v = if (cfg.repeatIntervalMs >= 300) 40 else cfg.repeatIntervalMs + 20
                        workingNodes[index] = node.withControlConfig(cfg.copy(repeatIntervalMs = v))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Duration: ${if (cfg.maxDurationMs == 0) "While Held" else "${cfg.maxDurationMs}ms"} (Cycle)") {
                        val v = when (cfg.maxDurationMs) {
                            0 -> 500
                            500 -> 1000
                            1000 -> 2000
                            else -> 0
                        }
                        workingNodes[index] = node.withControlConfig(cfg.copy(maxDurationMs = v))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
                is SwipeConfig -> {
                    addRowBtn("Trigger Key/Mouse: ${cfg.hotkeyLabel} (Capture)", "#FF0EA5E9") {
                        showCapturePrompt(index, allowMouseMove = false) {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("Tip: Drag Start (S) & END pins for swipe stripe", "#FF1E293B") {}
                    addRowBtn("Swipe Speed: ${String.format("%.2f", cfg.speedMultiplier)}x (+0.25x)") {
                        val nextSpeed = if (cfg.speedMultiplier >= 3.0f) 0.5f else (cfg.speedMultiplier + 0.25f)
                        workingNodes[index] = node.withControlConfig(cfg.copy(speedMultiplier = nextSpeed.coerceIn(0.25f, 4.0f)))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Swipe Sensitivity: ${String.format("%.2f", cfg.sensitivity)}x (+0.25x)") {
                        val nextSens = if (cfg.sensitivity >= 2.5f) 0.5f else (cfg.sensitivity + 0.25f)
                        workingNodes[index] = node.withControlConfig(cfg.copy(sensitivity = nextSens.coerceIn(0.25f, 3.0f)))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Base Duration: ${cfg.durationMs}ms (+40ms)") {
                        val nextDur = if (cfg.durationMs >= 600) 40 else cfg.durationMs + 40
                        workingNodes[index] = node.withControlConfig(cfg.copy(durationMs = nextDur))
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Swap Start ↔ End") {
                        workingNodes[index] = node.withControlConfig(
                            cfg.copy(
                                startXRatio = cfg.endXRatio,
                                startYRatio = cfg.endYRatio,
                                endXRatio = cfg.startXRatio,
                                endYRatio = cfg.startYRatio
                            )
                        )
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
                is MacroConfig -> {
                    val steps = MacroStepCodec.parse(cfg.stepsJson).toMutableList()
                    val totalMs = MacroStepCodec.totalDurationMs(steps)
                    fun saveSteps(updatedSteps: List<MacroStep>) {
                        workingNodes[index] = node.withControlConfig(
                            cfg.copy(stepsJson = MacroStepCodec.encode(updatedSteps))
                        )
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                    addRowBtn("Trigger Key/Mouse: ${cfg.hotkeyLabel} (Capture)", "#FF0EA5E9") {
                        showCapturePrompt(index, allowMouseMove = false) {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("${steps.size} Steps • ${totalMs}ms (Drag pins on screen)", "#FF1E293B") {}
                    addRowBtn("+ Add Click (Tap)", "#FF9333EA") {
                        val off = (steps.size % 4) * 0.05f
                        steps.add(
                            MacroStep(
                                type = "TAP",
                                xRatio = (cfg.xRatio + off).coerceIn(0.08f, 0.92f),
                                yRatio = (cfg.yRatio + if (steps.size % 2 == 0) -0.05f else 0.06f).coerceIn(0.10f, 0.90f),
                                durationMs = 40,
                                delayAfterMs = 60
                            )
                        )
                        saveSteps(steps)
                    }
                    addRowBtn("+ Add Swipe", "#FFD97706") {
                        val sx = (cfg.xRatio - 0.06f).coerceIn(0.06f, 0.80f)
                        val ex = (sx + 0.16f).coerceIn(0.12f, 0.94f)
                        steps.add(
                            MacroStep(
                                type = "SWIPE",
                                xRatio = sx,
                                yRatio = cfg.yRatio,
                                endXRatio = ex,
                                endYRatio = cfg.yRatio,
                                durationMs = 140,
                                delayAfterMs = 60
                            )
                        )
                        saveSteps(steps)
                    }
                    addRowBtn("+ Add Wait Delay (100ms)", "#FF0284C7") {
                        steps.add(MacroStep(type = "DELAY", durationMs = 100))
                        saveSteps(steps)
                    }
                    steps.forEachIndexed { sIdx, step ->
                        val kind = step.type.uppercase()
                        val sTitle = when (kind) {
                            "SWIPE" -> "#${sIdx + 1} SWIPE (${step.durationMs}ms)"
                            "DELAY" -> "#${sIdx + 1} WAIT (${step.durationMs}ms)"
                            else -> "#${sIdx + 1} CLICK (${(step.xRatio * 100).roundToInt()}%, ${(step.yRatio * 100).roundToInt()}%)"
                        }
                        val rowHeader = TextView(this).apply {
                            text = sTitle
                            setTextColor(Color.parseColor("#FF7DD3FC"))
                            textSize = 11.5f
                            typeface = Typeface.DEFAULT_BOLD
                            setPadding(0, dp(6f), 0, dp(2f))
                        }
                        card.addView(rowHeader)
                        if (kind == "DELAY") {
                            addRowBtn("Wait: ${step.durationMs}ms (+50ms)") {
                                val nextWait = if (step.durationMs >= 1500) 50 else step.durationMs + 50
                                steps[sIdx] = step.copy(durationMs = nextWait)
                                saveSteps(steps)
                            }
                        } else {
                            val durLabel = if (kind == "SWIPE") "Swipe Speed/Dur" else "Tap Hold"
                            addRowBtn("$durLabel: ${step.durationMs}ms (+20ms)") {
                                val maxD = if (kind == "SWIPE") 800 else 200
                                val minD = if (kind == "SWIPE") 40 else 20
                                val nextD = if (step.durationMs >= maxD) minD else step.durationMs + 20
                                steps[sIdx] = step.copy(durationMs = nextD)
                                saveSteps(steps)
                            }
                            if (step.delayAfterMs > 0) {
                                addRowBtn("Delay After #${sIdx + 1}: ${step.delayAfterMs}ms (+40ms)") {
                                    val nextDelay = if (step.delayAfterMs >= 1200) 0 else step.delayAfterMs + 40
                                    steps[sIdx] = step.copy(delayAfterMs = nextDelay)
                                    saveSteps(steps)
                                }
                                addRowBtn("Delete Delay #${sIdx + 1}", "#FF92400E") {
                                    steps[sIdx] = step.copy(delayAfterMs = 0)
                                    saveSteps(steps)
                                }
                            } else {
                                addRowBtn("+ Add Delay #${sIdx + 1} (60ms)") {
                                    steps[sIdx] = step.copy(delayAfterMs = 60)
                                    saveSteps(steps)
                                }
                            }
                        }
                        addRowBtn("Remove Step #${sIdx + 1}", "#FF7F1D1D") {
                            steps.removeAt(sIdx)
                            saveSteps(steps)
                        }
                    }
                }
                else -> {
                    addRowBtn("Modify Hotkey (${node.hotkeyLabel})", "#FF0EA5E9") {
                        showCapturePrompt(index) {
                            onChanged()
                            showNodeSettingsSheet(index, onChanged)
                        }
                    }
                    addRowBtn("Type: ${node.touchType.label} (Tap to cycle)") {
                        val allowed = listOf(
                            TouchBehaviorType.TAP,
                            TouchBehaviorType.PRESS,
                            TouchBehaviorType.HOLD,
                            TouchBehaviorType.LOOP_TAP,
                            TouchBehaviorType.COOLDOWN_06
                        )
                        val next = allowed[(allowed.indexOf(node.touchType) + 1).coerceAtLeast(0) % allowed.size]
                        val updatedNode = node.copy(touchType = next, configJson = "")
                        workingNodes[index] = updatedNode.withControlConfig(
                            ControlConfigCodec.synthesizeFromNode(updatedNode)
                        )
                        onChanged()
                        showNodeSettingsSheet(index, onChanged)
                    }
                }
            }
            addRowBtn("Enabled: ${if (node.enabled) "ON" else "OFF"} (Tap to toggle)", if (node.enabled) "#FF065F46" else "#FF334155") {
                workingNodes[index] = node.copy(enabled = !node.enabled)
                onChanged()
                showNodeSettingsSheet(index, onChanged)
            }
            addRowBtn("Delete Button", "#FFDC2626") {
                if (index in workingNodes.indices) workingNodes.removeAt(index)
                modalLayer.removeAllViews()
                onChanged()
            }
            addRowBtn("Close", "#FF121836") {
                modalLayer.removeAllViews()
            }

            scroll.addView(card)
            applyNullPointerIconRecursive(scroll)
            modalLayer.addView(
                scroll,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }

        fun rebuildNodes() {
            val (rw, rh) = realScreenSize()
            val w = canvasLayer.width.coerceAtLeast(rw)
            val h = canvasLayer.height.coerceAtLeast(rh)
            canvasLayer.removeAllViews()
            workingNodes.forEachIndexed { idx, node ->
                val nodeView = createKeyNodeView(node, interactive = true)
                val sizePx = dp(node.radiusDp * 2f)
                val lp = FrameLayout.LayoutParams(sizePx, sizePx)
                lp.leftMargin = (node.xRatio * w - sizePx / 2f).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                lp.topMargin = (node.yRatio * h - sizePx / 2f).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))

                // Attached diagonal Resize Arrow Handle (⤢) on bottom-right corner of EVERY button
                val handleSizePx = dp(26f)
                val resizeHandle = TextView(this).apply {
                    text = "⤢"
                    setTextColor(Color.parseColor("#FF0B0F29"))
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    contentDescription = "Resize ${node.label}"
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#FF38BDF8"))
                        setStroke(dp(1.5f), Color.parseColor("#FF0B0F29"))
                    }
                }
                val hlp = FrameLayout.LayoutParams(handleSizePx, handleSizePx)
                hlp.leftMargin = (lp.leftMargin + sizePx - handleSizePx * 0.65f).toInt().coerceIn(0, (w - handleSizePx).coerceAtLeast(0))
                hlp.topMargin = (lp.topMargin + sizePx - handleSizePx * 0.65f).toInt().coerceIn(0, (h - handleSizePx).coerceAtLeast(0))

                var downX = 0f
                var downY = 0f
                var startLeft = 0
                var startTop = 0
                var dragged = false

                nodeView.setOnTouchListener { v, event ->
                    val currentLp = v.layoutParams as FrameLayout.LayoutParams
                    val curSize = currentLp.width
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.rawX
                            downY = event.rawY
                            startLeft = currentLp.leftMargin
                            startTop = currentLp.topMargin
                            dragged = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.rawX - downX
                            val dy = event.rawY - downY
                            if (abs(dx) > 6 || abs(dy) > 6) dragged = true
                            currentLp.leftMargin = (startLeft + dx).toInt().coerceIn(0, (w - curSize).coerceAtLeast(0))
                            currentLp.topMargin = (startTop + dy).toInt().coerceIn(0, (h - curSize).coerceAtLeast(0))
                            v.layoutParams = currentLp
                            val curHlp = resizeHandle.layoutParams as FrameLayout.LayoutParams
                            curHlp.leftMargin = (currentLp.leftMargin + curSize - handleSizePx * 0.65f).toInt().coerceIn(0, (w - handleSizePx).coerceAtLeast(0))
                            curHlp.topMargin = (currentLp.topMargin + curSize - handleSizePx * 0.65f).toInt().coerceIn(0, (h - handleSizePx).coerceAtLeast(0))
                            resizeHandle.layoutParams = curHlp
                            if (dragged && (workingNodes[idx].componentType == ComponentType.SWIPE || workingNodes[idx].componentType == ComponentType.MACRO)) {
                                val nx = ((currentLp.leftMargin + curSize / 2f) / w).coerceIn(0.03f, 0.97f)
                                val ny = ((currentLp.topMargin + curSize / 2f) / h).coerceIn(0.05f, 0.95f)
                                workingNodes[idx] = workingNodes[idx].withSyncedAnchor(nx, ny, shiftSwipeEnd = false)
                                trackOverlayView.invalidate()
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (dragged) {
                                val nx = ((currentLp.leftMargin + curSize / 2f) / w).coerceIn(0.03f, 0.97f)
                                val ny = ((currentLp.topMargin + curSize / 2f) / h).coerceIn(0.05f, 0.95f)
                                workingNodes[idx] = workingNodes[idx].withSyncedAnchor(nx, ny, shiftSwipeEnd = false)
                                trackOverlayView.invalidate()
                            } else {
                                showNodeSettingsSheet(idx) { rebuildNodes() }
                            }
                            true
                        }
                        else -> false
                    }
                }

                var rDownX = 0f
                var rDownY = 0f
                var startRadiusDp = node.radiusDp
                resizeHandle.setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            rDownX = event.rawX
                            rDownY = event.rawY
                            startRadiusDp = workingNodes[idx].radiusDp
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val deltaPx = ((event.rawX - rDownX) + (event.rawY - rDownY)) * 0.5f
                            val deltaDp = deltaPx / resources.displayMetrics.density
                            val newRadiusDp = (startRadiusDp + deltaDp).coerceIn(18f, 76f)
                            workingNodes[idx] = workingNodes[idx].copy(radiusDp = newRadiusDp)
                            val newSizePx = dp(newRadiusDp * 2f)
                            val nLp = nodeView.layoutParams as FrameLayout.LayoutParams
                            val cx = workingNodes[idx].xRatio * w
                            val cy = workingNodes[idx].yRatio * h
                            nLp.width = newSizePx
                            nLp.height = newSizePx
                            nLp.leftMargin = (cx - newSizePx / 2f).toInt().coerceIn(0, (w - newSizePx).coerceAtLeast(0))
                            nLp.topMargin = (cy - newSizePx / 2f).toInt().coerceIn(0, (h - newSizePx).coerceAtLeast(0))
                            nodeView.layoutParams = nLp
                            val curHlp = resizeHandle.layoutParams as FrameLayout.LayoutParams
                            curHlp.leftMargin = (nLp.leftMargin + newSizePx - handleSizePx * 0.65f).toInt().coerceIn(0, (w - handleSizePx).coerceAtLeast(0))
                            curHlp.topMargin = (nLp.topMargin + newSizePx - handleSizePx * 0.65f).toInt().coerceIn(0, (h - handleSizePx).coerceAtLeast(0))
                            resizeHandle.layoutParams = curHlp
                            true
                        }
                        else -> true
                    }
                }

                canvasLayer.addView(nodeView, lp)
                canvasLayer.addView(resizeHandle, hlp)

                // Draggable END pin for SWIPE node (stretches swipe tape stripe)
                if (node.componentType == ComponentType.SWIPE) {
                    val sCfg = node.resolveControlConfig() as? SwipeConfig
                    val endX = sCfg?.endXRatio ?: node.endXRatio
                    val endY = sCfg?.endYRatio ?: node.endYRatio
                    val endSizePx = dp(38f)
                    val endPin = TextView(this).apply {
                        text = "END"
                        setTextColor(Color.parseColor("#FF0B0F29"))
                        textSize = 10f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.parseColor("#FFF59E0B"))
                            setStroke(dp(2f), Color.WHITE)
                        }
                    }
                    val elp = FrameLayout.LayoutParams(endSizePx, endSizePx).apply {
                        leftMargin = (endX * w - endSizePx / 2f).toInt().coerceIn(0, (w - endSizePx).coerceAtLeast(0))
                        topMargin = (endY * h - endSizePx / 2f).toInt().coerceIn(0, (h - endSizePx).coerceAtLeast(0))
                    }
                    var eDownX = 0f
                    var eDownY = 0f
                    var eStartL = 0
                    var eStartT = 0
                    endPin.setOnTouchListener { v, ev ->
                        val p = v.layoutParams as FrameLayout.LayoutParams
                        when (ev.action) {
                            MotionEvent.ACTION_DOWN -> {
                                eDownX = ev.rawX
                                eDownY = ev.rawY
                                eStartL = p.leftMargin
                                eStartT = p.topMargin
                                true
                            }
                            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                                val dx = ev.rawX - eDownX
                                val dy = ev.rawY - eDownY
                                p.leftMargin = (eStartL + dx).toInt().coerceIn(0, (w - endSizePx).coerceAtLeast(0))
                                p.topMargin = (eStartT + dy).toInt().coerceIn(0, (h - endSizePx).coerceAtLeast(0))
                                v.layoutParams = p
                                val nx = ((p.leftMargin + endSizePx / 2f) / w).coerceIn(0.03f, 0.97f)
                                val ny = ((p.topMargin + endSizePx / 2f) / h).coerceIn(0.05f, 0.95f)
                                val curNode = workingNodes[idx]
                                val curCfg = curNode.resolveControlConfig() as? SwipeConfig
                                workingNodes[idx] = if (curCfg != null) {
                                    curNode.withControlConfig(curCfg.copy(endXRatio = nx, endYRatio = ny))
                                } else {
                                    curNode.copy(endXRatio = nx, endYRatio = ny)
                                }
                                trackOverlayView.invalidate()
                                true
                            }
                            else -> false
                        }
                    }
                    canvasLayer.addView(endPin, elp)
                }

                // Draggable step pins for MACRO node (Clicks & Swipes)
                if (node.componentType == ComponentType.MACRO) {
                    val mCfg = node.resolveControlConfig() as? MacroConfig
                    val steps = MacroStepCodec.parse(mCfg?.stepsJson ?: node.macroStepsJson)
                    val pinSizePx = dp(30f)

                    fun attachMacroPin(
                        stepIdx: Int,
                        isEnd: Boolean,
                        pxRatio: Float,
                        pyRatio: Float,
                        pinLabel: String,
                        bgHex: String
                    ) {
                        val pin = TextView(this).apply {
                            text = pinLabel
                            setTextColor(Color.WHITE)
                            textSize = 9.5f
                            typeface = Typeface.DEFAULT_BOLD
                            gravity = Gravity.CENTER
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(Color.parseColor(bgHex))
                                setStroke(dp(1.5f), Color.WHITE)
                            }
                        }
                        val plp = FrameLayout.LayoutParams(pinSizePx, pinSizePx).apply {
                            leftMargin = (pxRatio * w - pinSizePx / 2f).toInt().coerceIn(0, (w - pinSizePx).coerceAtLeast(0))
                            topMargin = (pyRatio * h - pinSizePx / 2f).toInt().coerceIn(0, (h - pinSizePx).coerceAtLeast(0))
                        }
                        var mDownX = 0f
                        var mDownY = 0f
                        var mStartL = 0
                        var mStartT = 0
                        pin.setOnTouchListener { v, ev ->
                            val p = v.layoutParams as FrameLayout.LayoutParams
                            when (ev.action) {
                                MotionEvent.ACTION_DOWN -> {
                                    mDownX = ev.rawX
                                    mDownY = ev.rawY
                                    mStartL = p.leftMargin
                                    mStartT = p.topMargin
                                    true
                                }
                                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                                    p.leftMargin = (mStartL + (ev.rawX - mDownX)).toInt().coerceIn(0, (w - pinSizePx).coerceAtLeast(0))
                                    p.topMargin = (mStartT + (ev.rawY - mDownY)).toInt().coerceIn(0, (h - pinSizePx).coerceAtLeast(0))
                                    v.layoutParams = p
                                    val nx = ((p.leftMargin + pinSizePx / 2f) / w).coerceIn(0.03f, 0.97f)
                                    val ny = ((p.topMargin + pinSizePx / 2f) / h).coerceIn(0.05f, 0.95f)
                                    val curNode = workingNodes[idx]
                                    val curCfg = curNode.resolveControlConfig() as? MacroConfig
                                    val curSteps = MacroStepCodec.parse(curCfg?.stepsJson ?: curNode.macroStepsJson).toMutableList()
                                    if (stepIdx in curSteps.indices && curCfg != null) {
                                        val s = curSteps[stepIdx]
                                        curSteps[stepIdx] = if (isEnd) s.copy(endXRatio = nx, endYRatio = ny) else s.copy(xRatio = nx, yRatio = ny)
                                        workingNodes[idx] = curNode.withControlConfig(curCfg.copy(stepsJson = MacroStepCodec.encode(curSteps)))
                                    }
                                    trackOverlayView.invalidate()
                                    true
                                }
                                else -> false
                            }
                        }
                        canvasLayer.addView(pin, plp)
                    }

                    steps.forEachIndexed { stepIdx, step ->
                        when (step.type.uppercase()) {
                            "TAP" -> attachMacroPin(stepIdx, false, step.xRatio, step.yRatio, "#${stepIdx + 1}", "#FFD946EF")
                            "SWIPE" -> {
                                attachMacroPin(stepIdx, false, step.xRatio, step.yRatio, "${stepIdx + 1}S", "#FFF59E0B")
                                attachMacroPin(stepIdx, true, step.endXRatio, step.endYRatio, "${stepIdx + 1}E", "#FF121836")
                            }
                        }
                    }
                }
            }
            applyNullPointerIconRecursive(canvasLayer)
            trackOverlayView.invalidate()
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }

        // Press & hold anywhere on empty canvas to drop an empty button and capture its next input
        var holdStartX = 0f
        var holdStartY = 0f
        var holdTriggered = false
        var longPressRunnable: Runnable? = null
        canvasLayer.setOnTouchListener { _, event ->
            if (modalLayer.childCount > 0) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holdStartX = event.x
                    holdStartY = event.y
                    holdTriggered = false
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    val r = Runnable {
                        if (!isEditMode || modalLayer.childCount > 0) return@Runnable
                        holdTriggered = true
                        triggerHapticTick()
                        val (rw, rh) = realScreenSize()
                        val w = canvasLayer.width.coerceAtLeast(rw)
                        val h = canvasLayer.height.coerceAtLeast(rh)
                        val xRatio = (holdStartX / w.toFloat()).coerceIn(0.03f, 0.97f)
                        val yRatio = (holdStartY / h.toFloat()).coerceIn(0.05f, 0.95f)
                        workingNodes.add(
                            KeyNode(
                                profileId = currentProfileId,
                                componentType = ComponentType.TOUCH,
                                label = "Key",
                                hotkeyCode = 0,
                                hotkeyLabel = "Unset",
                                xRatio = xRatio,
                                yRatio = yRatio,
                                radiusDp = 24f,
                                touchType = TouchBehaviorType.TAP,
                                colorTag = NodeColorTag.CYAN
                            )
                        )
                        val newIdx = workingNodes.lastIndex
                        rebuildNodes()
                        showCapturePrompt(newIdx, allowMouseMove = false) { rebuildNodes() }
                    }
                    longPressRunnable = r
                    mainHandler.postDelayed(r, 420L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val slop = dp(12f).toFloat()
                    if (!holdTriggered && (abs(event.x - holdStartX) > slop || abs(event.y - holdStartY) > slop)) {
                        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                        longPressRunnable = null
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    longPressRunnable = null
                    true
                }
                else -> false
            }
        }

        fun showCategoryAddPicker() {
            modalLayer.removeAllViews()
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12f), dp(10f), dp(12f), dp(12f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(Color.parseColor("#F5121836"))
                    setStroke(dp(1.5f), Color.parseColor("#FF38BDF8"))
                }
            }
            val header = TextView(this).apply {
                text = "Add Battleground Control"
                setTextColor(Color.parseColor("#FF38BDF8"))
                textSize = 14f
                setPadding(0, 0, 0, dp(6f))
            }
            container.addView(header)

            val scroll = ScrollView(this)
            val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            ButtonCategory.entries.forEach { cat ->
                val catTitle = TextView(this).apply {
                    text = cat.displayName.uppercase()
                    setTextColor(Color.parseColor("#FF7DD3FC"))
                    textSize = 11f
                    setPadding(0, dp(8f), 0, dp(4f))
                }
                listCol.addView(catTitle)
                BattlegroundButtonCatalog.byCategory(cat).forEach { tmpl ->
                    val btn = TextView(this).apply {
                        text = "${tmpl.label}  [${tmpl.defaultHotkeyLabel}]"
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(48f)
                        setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(8f).toFloat()
                            setColor(Color.parseColor("#FF1A224F"))
                        }
                        setOnClickListener {
                            val starterMacro = if (tmpl.componentType == ComponentType.MACRO) {
                                MacroStepCodec.defaultStarterMacro(tmpl.defaultX, tmpl.defaultY)
                            } else "[]"
                            workingNodes.add(
                                KeyNode(
                                    profileId = currentProfileId,
                                    componentType = tmpl.componentType,
                                    label = tmpl.label,
                                    hotkeyCode = tmpl.defaultHotkeyCode,
                                    hotkeyLabel = tmpl.defaultHotkeyLabel,
                                    xRatio = tmpl.defaultX,
                                    yRatio = tmpl.defaultY,
                                    endXRatio = (tmpl.defaultX + 0.18f).coerceAtMost(0.94f),
                                    endYRatio = tmpl.defaultY,
                                    radiusDp = tmpl.defaultRadiusDp,
                                    touchType = tmpl.defaultTouchType,
                                    colorTag = tmpl.defaultColor,
                                    swipeDurationMs = 180,
                                    swipeSpeed = 1.0f,
                                    swipeSensitivity = 1.0f,
                                    macroStepsJson = starterMacro,
                                    switchMouseDisplay = tmpl.componentType == ComponentType.FPS_VIEW ||
                                        tmpl.componentType == ComponentType.FIRE_VIEW ||
                                        tmpl.componentType == ComponentType.MOUSE_PICK ||
                                        tmpl.label == "Backpack" || tmpl.label == "Map"
                                )
                            )
                            val newIdx = workingNodes.lastIndex
                            modalLayer.removeAllViews()
                            rebuildNodes()
                            // Immediately capture next keyboard/mouse button!
                            showCapturePrompt(
                                nodeIndex = newIdx,
                                allowMouseMove = tmpl.componentType == ComponentType.FPS_VIEW
                            ) { rebuildNodes() }
                        }
                    }
                    val blp = LinearLayout.LayoutParams(dp(260f), LinearLayout.LayoutParams.WRAP_CONTENT)
                    blp.bottomMargin = dp(4f)
                    listCol.addView(btn, blp)
                }
            }
            scroll.addView(listCol)
            container.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(280f)))

            val close = TextView(this).apply {
                text = "Close"
                setTextColor(Color.parseColor("#FFCBD5E1"))
                gravity = Gravity.CENTER
                minimumHeight = dp(48f)
                setOnClickListener { modalLayer.removeAllViews() }
            }
            container.addView(close)

            applyNullPointerIconRecursive(container)
            modalLayer.addView(
                container,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }

        val toolbarScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Color.parseColor("#EE2F3BB8"))
                setStroke(dp(1.5f), Color.parseColor("#FF7DD3FC"))
            }
        }
        fun makeBarBtn(label: String, highlight: Boolean = false, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                gravity = Gravity.CENTER
                minimumWidth = dp(64f)
                minimumHeight = dp(48f)
                setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
                if (highlight) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8f).toFloat()
                        setColor(Color.parseColor("#FF0EA5E9"))
                    }
                }
                setOnClickListener { onClick() }
            }
        }

        toolbar.addView(makeBarBtn("Exit") { exitEditMode(save = false) })
        toolbar.addView(makeBarBtn("+ Add") { showCategoryAddPicker() })
        toolbar.addView(makeBarBtn("Save", highlight = true) { exitEditMode(save = true) })
        toolbarScroll.addView(toolbar)
        applyNullPointerIconRecursive(toolbarScroll)

        root.addView(
            toolbarScroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(32f) }
        )

        root.post { rebuildNodes() }

        editOverlayView = root
        runCatching { windowManager.addView(root, editParams) }
        cursorIsTopmost = false
        bringCustomCursorToFront()
        updateCustomCursorView(app.container.inputBridge.customCursorEngine.snapshot())
    }

    private fun exitEditMode(save: Boolean) {
        isEditMode = false
        removeViewSafe(editOverlayView)
        editOverlayView = null
        app.container.inputBridge.setEditOverlayActive(false)
        if (save && currentProfileId > 0L) {
            val snapshot = workingNodes.toList()
            serviceScope.launch {
                app.container.repository.saveProfileNodes(
                    profileId = currentProfileId,
                    nodes = snapshot,
                    overlayOpacity = overlayOpacity,
                    showKeyLabels = showLabels
                )
            }
        }
        syncInputBridge()
        if (isTargetAppVisible) {
            showHudOverlay()
            applyMouseMode(currentMouseMode)
            cursorIsTopmost = false
            bringCustomCursorToFront()
        }
    }

    private fun createKeyNodeView(node: KeyNode, interactive: Boolean): View {
        val isViewNode = node.componentType == ComponentType.FPS_VIEW
        val isFireViewNode = node.componentType == ComponentType.FIRE_VIEW
        val strokeHex = when {
            isViewNode -> "#FF38BDF8"
            isFireViewNode -> "#FFF59E0B"
            node.colorTag == NodeColorTag.CYAN -> "#FF38BDF8"
            node.colorTag == NodeColorTag.INDIGO -> "#FF7B88FF"
            node.colorTag == NodeColorTag.MAGENTA -> "#FFD946EF"
            node.colorTag == NodeColorTag.EMERALD -> "#FF10B981"
            else -> "#FFF59E0B"
        }
        val fillHex = when {
            isViewNode -> "#CC3743B5"
            isFireViewNode -> "#CCF59E0B"
            node.colorTag == NodeColorTag.MAGENTA -> "#B3A21CAF"
            else -> "#A6161D42"
        }

        return TextView(this).apply {
            val suffix = if (interactive) "\n⚙" else ""
            val main = when (node.componentType) {
                ComponentType.JOYSTICK -> "WASD"
                ComponentType.FPS_VIEW -> if (node.xRatio < 0.52f) "VIEW\n→R" else "VIEW"
                ComponentType.FIRE_VIEW -> "FIRE\nVIEW"
                ComponentType.SWIPE -> "SWIPE\n${node.hotkeyLabel.ifBlank { "Unset" }}"
                ComponentType.MACRO -> {
                    val cnt = MacroStepCodec.parse((node.resolveControlConfig() as? MacroConfig)?.stepsJson ?: node.macroStepsJson).size
                    "MACRO\n${node.hotkeyLabel.ifBlank { "Unset" }}\n${cnt}x"
                }
                else -> {
                    val base = node.hotkeyLabel.ifBlank { node.label }
                    if (node.touchType == TouchBehaviorType.COOLDOWN_06) "$base\n0.6s" else base
                }
            }
            text = main + suffix
            setTextColor(Color.WHITE)
            typeface = if (isViewNode || isFireViewNode || node.componentType == ComponentType.JOYSTICK) {
                Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }
            textSize = when (node.componentType) {
                ComponentType.FPS_VIEW -> if (node.xRatio < 0.52f) 10f else 11.5f
                ComponentType.FIRE_VIEW -> 9.5f
                ComponentType.JOYSTICK -> 10.5f
                else -> 9.5f
            }
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(fillHex))
                setStroke(
                    dp(if (interactive || isViewNode || isFireViewNode) 2f else 1.5f),
                    Color.parseColor(if ((isViewNode || isFireViewNode) && interactive) "#FFFFFFFF" else strokeHex)
                )
            }
        }
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
        foregroundWatcherJob?.cancel()
        foregroundWatcherJob = null
        cursorPrefsJob?.cancel()
        cursorPrefsJob = null
        isTargetAppVisible = false
        _isRunning.value = false
        _activeGameName.value = ""
        app.container.onMouseModeCallback = null
        app.container.inputBridge.setGameInForeground(false)
        app.container.inputBridge.setCustomCursorListener(null)
        app.container.inputDispatcher.setRippleListener(null)
        app.container.inputBridge.stopCapture()
        mainHandler.removeCallbacks(scheduleCursorFrameRunnable)
        Choreographer.getInstance().removeFrameCallback(cursorFrameCallback)
        pendingCursorSnapshot.set(null)
        cursorUiScheduled.set(false)
        hideAllGameOverlays()
        serviceScope.cancel()
    }
}
