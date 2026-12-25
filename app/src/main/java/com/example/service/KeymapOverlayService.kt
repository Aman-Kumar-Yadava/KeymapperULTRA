package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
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
import com.example.data.model.ButtonCategory
import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.NodeColorTag
import com.example.data.model.TouchBehaviorType
import com.example.engine.KeyLabelMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private var crosshairView: View? = null
    private var pointerCatcherView: View? = null
    private var editOverlayView: FrameLayout? = null

    private var currentProfileId: Long = 0L
    private var currentGameName: String = "Game"
    private var currentGamePkg: String = ""
    private var overlayOpacity: Float = 0.72f
    private var showLabels: Boolean = true
    private var hidePointerInViewMode: Boolean = true
    private var toggleModeKeyCode: Int = KeyLabelMapper.CODE_MOUSE_MIDDLE
    private var toggleModeKeyLabel: String = "Mouse-M"
    private var currentMouseMode: MouseControlMode = MouseControlMode.VIEW_HIDDEN
    private var isEditMode: Boolean = false
    private var isTargetAppVisible: Boolean = false
    private var launchGraceUntilMs: Long = 0L
    private var foregroundWatcherJob: Job? = null
    private var workingNodes: MutableList<KeyNode> = mutableListOf()
    private val pkgRegex = Regex("""\b([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/[A-Za-z0-9_.$]+""")

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        app = application as KeyForgeApp
        createNotificationChannel()
        app.container.onMouseModeCallback = { mode ->
            serviceScope.launch {
                applyMouseMode(mode)
            }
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
                app.container.inputBridge.toggleMouseMode()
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
        isTargetAppVisible = true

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
            toggleModeKeyCode = prefs.mouseModeToggleHotkeyCode
            toggleModeKeyLabel = prefs.mouseModeToggleHotkeyLabel
            currentMouseMode = if (hidePointerInViewMode) {
                MouseControlMode.VIEW_HIDDEN
            } else {
                MouseControlMode.CURSOR_VISIBLE
            }

            val profile = if (currentProfileId > 0L) {
                app.container.repository.getProfileWithNodes(currentProfileId)
            } else null
            if (profile != null) {
                workingNodes = profile.nodes.toMutableList()
                overlayOpacity = profile.overlayOpacity
                showLabels = profile.showKeyLabels
            }

            syncInputBridge()
            app.container.inputBridge.setMouseMode(currentMouseMode)
            app.container.inputBridge.setGameInForeground(isTargetAppVisible)
            if (prefs.enableEvdevCapture) {
                app.container.inputBridge.startCapture()
            }

            if (isTargetAppVisible) {
                showHudOverlay()
                showFloatingBubble()
                applyMouseMode(currentMouseMode)
            }
            startForegroundWatcher()
        }
    }

    private fun startForegroundWatcher() {
        foregroundWatcherJob?.cancel()
        if (currentGamePkg.isBlank()) return
        foregroundWatcherJob = serviceScope.launch {
            while (isActive) {
                val fgPkg = withContext(Dispatchers.IO) { queryForegroundPackage() }
                if (!fgPkg.isNullOrBlank()) {
                    val matchesGame = fgPkg == currentGamePkg
                    if (matchesGame) {
                        launchGraceUntilMs = 0L
                        if (!isTargetAppVisible) {
                            setOverlaysVisibleForTargetGame(true)
                        }
                    } else if (System.currentTimeMillis() >= launchGraceUntilMs) {
                        if (isTargetAppVisible) {
                            setOverlaysVisibleForTargetGame(false)
                        }
                    }
                }
                delay(600L)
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

    private fun setOverlaysVisibleForTargetGame(visible: Boolean) {
        isTargetAppVisible = visible
        app.container.inputBridge.setGameInForeground(visible)
        if (!visible) {
            if (isEditMode) {
                exitEditMode(save = true)
            }
            hideAllGameOverlays()
            updateNotification("Paused • switch back to $currentGameName")
        } else {
            showHudOverlay()
            showFloatingBubble()
            applyMouseMode(currentMouseMode)
            updateNotification("Active • $currentGameName ($toggleModeKeyLabel toggles View/Cursor)")
        }
    }

    private fun hideAllGameOverlays() {
        removeViewSafe(bubbleView)
        bubbleView = null
        removeViewSafe(quickMenuView)
        quickMenuView = null
        removeViewSafe(hudOverlayView)
        hudOverlayView = null
        removeViewSafe(crosshairView)
        crosshairView = null
        removeViewSafe(pointerCatcherView)
        pointerCatcherView = null
        removeViewSafe(editOverlayView)
        editOverlayView = null
    }

    private fun syncInputBridge() {
        val dm = resources.displayMetrics
        app.container.inputBridge.updateMapping(
            newNodes = workingNodes.toList(),
            width = dm.widthPixels,
            height = dm.heightPixels,
            toggleKeyCode = toggleModeKeyCode
        )
    }

    private fun applyMouseMode(mode: MouseControlMode) {
        currentMouseMode = mode
        if (isTargetAppVisible && mode == MouseControlMode.VIEW_HIDDEN && hidePointerInViewMode && !isEditMode) {
            showPointerHiddenCatcher()
            showCenterCrosshair()
        } else {
            removeViewSafe(pointerCatcherView)
            pointerCatcherView = null
            removeViewSafe(crosshairView)
            crosshairView = null
        }
    }

    private fun showPointerHiddenCatcher() {
        if (pointerCatcherView != null) return
        val catcher = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = true
            isFocusableInTouchMode = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                pointerIcon = PointerIcon.getSystemIcon(this@KeymapOverlayService, PointerIcon.TYPE_NULL)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setOnCapturedPointerListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                            app.container.inputBridge.onCapturedMouseDelta(event.x, event.y)
                        }
                        MotionEvent.ACTION_BUTTON_PRESS -> {
                            KeyLabelMapper.codeFromMouseButton(event.actionButton)?.let {
                                app.container.inputBridge.onDirectKeyEvent(it, true)
                            }
                        }
                        MotionEvent.ACTION_BUTTON_RELEASE -> {
                            KeyLabelMapper.codeFromMouseButton(event.actionButton)?.let {
                                app.container.inputBridge.onDirectKeyEvent(it, false)
                            }
                        }
                        MotionEvent.ACTION_SCROLL -> {
                            val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                            if (v > 0f) app.container.inputBridge.onDirectKeyEvent(KeyLabelMapper.CODE_SCROLL_UP, true)
                            else if (v < 0f) app.container.inputBridge.onDirectKeyEvent(KeyLabelMapper.CODE_SCROLL_DOWN, true)
                        }
                    }
                    true
                }
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    app.container.inputBridge.onDirectKeyEvent(keyCode, true)
                } else if (event.action == KeyEvent.ACTION_UP) {
                    app.container.inputBridge.onDirectKeyEvent(keyCode, false)
                }
                true
            }
        }

        // Tiny 2x2px corner anchor that holds invisible pointer icon / pointer capture without blocking game touch
        val params = WindowManager.LayoutParams(
            dp(2f),
            dp(2f),
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        pointerCatcherView = catcher
        runCatching {
            windowManager.addView(catcher, params)
            catcher.post {
                catcher.requestFocus()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    catcher.requestPointerCapture()
                }
            }
        }
    }

    private fun showCenterCrosshair() {
        if (crosshairView != null) return
        val dot = View(this).apply {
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
        val root = FrameLayout(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        root.alpha = overlayOpacity

        root.post {
            val w = root.width.coerceAtLeast(resources.displayMetrics.widthPixels)
            val h = root.height.coerceAtLeast(resources.displayMetrics.heightPixels)
            root.removeAllViews()
            workingNodes.forEach { node ->
                val chip = createKeyNodeView(node, interactive = false)
                val sizePx = dp(node.radiusDp * 2f)
                val lp = FrameLayout.LayoutParams(sizePx, sizePx)
                lp.leftMargin = (node.xRatio * w - sizePx / 2f).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                lp.topMargin = (node.yRatio * h - sizePx / 2f).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))
                root.addView(chip, lp)
            }
        }

        hudOverlayView = root
        runCatching { windowManager.addView(root, params) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubble() {
        if (bubbleView != null || !isTargetAppVisible) return
        val sizePx = dp(48f)
        val bubble = FrameLayout(this).apply {
            contentDescription = getString(R.string.cd_floating_bubble)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61A224F"))
                setStroke(dp(2f), Color.parseColor("#FF38BDF8"))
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
            val statusColor = if (isTargetAppVisible && diag.isCapturing) "#FF10B981" else "#FFF59E0B"
            setTextColor(Color.parseColor(statusColor))
            textSize = 11f
            setPadding(0, dp(3f), 0, dp(6f))
            val fgState = if (isTargetAppVisible) "Active" else "Paused"
            text = "Game: $fgState • ${diag.backendName} • In:${diag.eventsCaptured} Out:${diag.injectionsSent}\n${diag.lastRawEvent}"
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
            val lp = LinearLayout.LayoutParams(dp(236f), LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6f)
            panel.addView(tv, lp)
        }

        val modeLabel = if (currentMouseMode == MouseControlMode.VIEW_HIDDEN) {
            "Mode: VIEW (Pointer Hidden) → Cursor"
        } else {
            "Mode: CURSOR (Visible) → View Aim"
        }
        addMenuBtn(modeLabel, "#FF0E7490") {
            app.container.inputBridge.toggleMouseMode()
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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }

        quickMenuView = panel
        runCatching { windowManager.addView(panel, params) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enterEditMode() {
        isEditMode = true
        applyMouseMode(MouseControlMode.CURSOR_VISIBLE)
        removeViewSafe(hudOverlayView)
        hudOverlayView = null
        removeViewSafe(editOverlayView)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#66060917"))
            isFocusable = true
            isFocusableInTouchMode = true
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

        val canvasLayer = FrameLayout(this)
        root.addView(canvasLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val modalLayer = FrameLayout(this)
        root.addView(modalLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        fun showCapturePrompt(nodeIndex: Int, onDone: () -> Unit) {
            if (nodeIndex !in workingNodes.indices) return
            modalLayer.removeAllViews()
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(Color.parseColor("#F5121836"))
                    setStroke(dp(2f), Color.parseColor("#FF38BDF8"))
                }
                isFocusable = true
                isFocusableInTouchMode = true
            }
            val title = TextView(this).apply {
                text = "Press Key or Mouse Button"
                setTextColor(Color.parseColor("#FF38BDF8"))
                textSize = 15f
            }
            val sub = TextView(this).apply {
                text = "Binding \"${workingNodes[nodeIndex].label}\"\nPress keyboard key, mouse click, or pick below:"
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(6f), 0, dp(10f))
            }
            card.addView(title)
            card.addView(sub)

            fun bindAndClose(code: Int, label: String) {
                if (nodeIndex in workingNodes.indices) {
                    workingNodes[nodeIndex] = workingNodes[nodeIndex].copy(hotkeyCode = code, hotkeyLabel = label)
                }
                modalLayer.removeAllViews()
                onDone()
            }

            // Capture physical keyboard input immediately
            card.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    bindAndClose(keyCode, KeyLabelMapper.labelForKeyCode(keyCode))
                    true
                } else false
            }

            // Quick mouse/key buttons row
            val quickRow = HorizontalScrollView(this)
            val qInner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val quicks = listOf(
                KeyLabelMapper.CODE_MOUSE_LEFT to "Mouse-L",
                KeyLabelMapper.CODE_MOUSE_RIGHT to "Mouse-R",
                KeyLabelMapper.CODE_MOUSE_MIDDLE to "Mouse-M",
                KeyLabelMapper.CODE_SCROLL_UP to "Scroll-U",
                KeyEvent.KEYCODE_SPACE to "Space",
                KeyEvent.KEYCODE_C to "C",
                KeyEvent.KEYCODE_R to "R",
                KeyEvent.KEYCODE_Q to "Q",
                KeyEvent.KEYCODE_E to "E",
                KeyEvent.KEYCODE_F to "F"
            )
            quicks.forEach { (code, lbl) ->
                val b = TextView(this).apply {
                    text = lbl
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    minimumHeight = dp(48f)
                    setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(6f).toFloat()
                        setColor(Color.parseColor("#FF253070"))
                        setStroke(dp(1f), Color.parseColor("#FF5B6BFF"))
                    }
                    setOnClickListener { bindAndClose(code, lbl) }
                }
                val blp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                blp.rightMargin = dp(6f)
                qInner.addView(b, blp)
            }
            quickRow.addView(qInner)
            card.addView(quickRow)

            val cancel = TextView(this).apply {
                text = "Skip / Done"
                setTextColor(Color.parseColor("#FFCBD5E1"))
                textSize = 12f
                gravity = Gravity.CENTER
                minimumHeight = dp(48f)
                setOnClickListener { modalLayer.removeAllViews(); onDone() }
            }
            card.addView(cancel)

            modalLayer.addView(
                card,
                FrameLayout.LayoutParams(dp(300f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
            card.post { card.requestFocus() }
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

            addRowBtn("Modify Hotkey (${node.hotkeyLabel})", "#FF0EA5E9") {
                showCapturePrompt(index) {
                    onChanged()
                    showNodeSettingsSheet(index, onChanged)
                }
            }
            addRowBtn("Type: ${node.touchType.label} (Tap to cycle)") {
                val all = TouchBehaviorType.entries
                val next = all[(all.indexOf(node.touchType) + 1) % all.size]
                workingNodes[index] = node.copy(touchType = next)
                onChanged()
                showNodeSettingsSheet(index, onChanged)
            }
            if (node.touchType == TouchBehaviorType.LOOP_TAP) {
                addRowBtn("Loop Interval: ${node.loopIntervalMs}ms (+20ms)") {
                    val v = if (node.loopIntervalMs >= 300) 40 else node.loopIntervalMs + 20
                    workingNodes[index] = node.copy(loopIntervalMs = v)
                    onChanged()
                    showNodeSettingsSheet(index, onChanged)
                }
                addRowBtn("Loop Duration: ${if (node.loopMaxDurationMs == 0) "While Held" else "${node.loopMaxDurationMs}ms"} (Cycle)") {
                    val v = when (node.loopMaxDurationMs) {
                        0 -> 500
                        500 -> 1000
                        1000 -> 2000
                        else -> 0
                    }
                    workingNodes[index] = node.copy(loopMaxDurationMs = v)
                    onChanged()
                    showNodeSettingsSheet(index, onChanged)
                }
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
            modalLayer.addView(
                scroll,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
        }

        fun rebuildNodes() {
            val w = canvasLayer.width.coerceAtLeast(resources.displayMetrics.widthPixels)
            val h = canvasLayer.height.coerceAtLeast(resources.displayMetrics.heightPixels)
            canvasLayer.removeAllViews()
            workingNodes.forEachIndexed { idx, node ->
                val nodeView = createKeyNodeView(node, interactive = true)
                val sizePx = dp(node.radiusDp * 2f)
                val lp = FrameLayout.LayoutParams(sizePx, sizePx)
                lp.leftMargin = (node.xRatio * w - sizePx / 2f).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                lp.topMargin = (node.yRatio * h - sizePx / 2f).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))

                var downX = 0f
                var downY = 0f
                var startLeft = 0
                var startTop = 0
                var dragged = false

                nodeView.setOnTouchListener { v, event ->
                    val currentLp = v.layoutParams as FrameLayout.LayoutParams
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
                            currentLp.leftMargin = (startLeft + dx).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                            currentLp.topMargin = (startTop + dy).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))
                            v.layoutParams = currentLp
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (dragged) {
                                val nx = ((currentLp.leftMargin + sizePx / 2f) / w).coerceIn(0.03f, 0.97f)
                                val ny = ((currentLp.topMargin + sizePx / 2f) / h).coerceIn(0.05f, 0.95f)
                                workingNodes[idx] = workingNodes[idx].copy(xRatio = nx, yRatio = ny)
                            } else {
                                showNodeSettingsSheet(idx) { rebuildNodes() }
                            }
                            true
                        }
                        else -> false
                    }
                }
                canvasLayer.addView(nodeView, lp)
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
                            workingNodes.add(
                                KeyNode(
                                    profileId = currentProfileId,
                                    componentType = tmpl.componentType,
                                    label = tmpl.label,
                                    hotkeyCode = tmpl.defaultHotkeyCode,
                                    hotkeyLabel = tmpl.defaultHotkeyLabel,
                                    xRatio = tmpl.defaultX,
                                    yRatio = tmpl.defaultY,
                                    radiusDp = tmpl.defaultRadiusDp,
                                    touchType = tmpl.defaultTouchType,
                                    colorTag = tmpl.defaultColor
                                )
                            )
                            val newIdx = workingNodes.lastIndex
                            modalLayer.removeAllViews()
                            rebuildNodes()
                            // Immediately capture next keyboard/mouse button!
                            showCapturePrompt(newIdx) { rebuildNodes() }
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

            modalLayer.addView(
                container,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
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

        root.addView(
            toolbarScroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(32f) }
        )

        root.post { rebuildNodes() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        editOverlayView = root
        runCatching { windowManager.addView(root, params) }
    }

    private fun exitEditMode(save: Boolean) {
        isEditMode = false
        removeViewSafe(editOverlayView)
        editOverlayView = null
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
        }
    }

    private fun createKeyNodeView(node: KeyNode, interactive: Boolean): View {
        val isViewNode = node.componentType == ComponentType.FPS_VIEW
        val strokeHex = when {
            isViewNode -> "#FF38BDF8"
            node.colorTag == NodeColorTag.CYAN -> "#FF38BDF8"
            node.colorTag == NodeColorTag.INDIGO -> "#FF7B88FF"
            node.colorTag == NodeColorTag.MAGENTA -> "#FFD946EF"
            node.colorTag == NodeColorTag.EMERALD -> "#FF10B981"
            else -> "#FFF59E0B"
        }
        val fillHex = when {
            isViewNode -> "#CC3743B5"
            node.colorTag == NodeColorTag.MAGENTA -> "#B3A21CAF"
            else -> "#A6161D42"
        }

        return TextView(this).apply {
            val suffix = if (interactive) "\n⚙" else ""
            val main = when (node.componentType) {
                ComponentType.JOYSTICK -> "WASD"
                ComponentType.FPS_VIEW -> if (node.xRatio < 0.52f) "VIEW\n→R" else "VIEW"
                else -> node.hotkeyLabel.ifBlank { node.label }
            }
            text = main + suffix
            setTextColor(Color.WHITE)
            typeface = if (isViewNode || node.componentType == ComponentType.JOYSTICK) {
                Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }
            textSize = when (node.componentType) {
                ComponentType.FPS_VIEW -> if (node.xRatio < 0.52f) 10f else 11.5f
                ComponentType.JOYSTICK -> 10.5f
                else -> 9.5f
            }
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(fillHex))
                setStroke(
                    dp(if (interactive || isViewNode) 2f else 1.5f),
                    Color.parseColor(if (isViewNode && interactive) "#FFFFFFFF" else strokeHex)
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
        foregroundWatcherJob?.cancel()
        foregroundWatcherJob = null
        isTargetAppVisible = false
        _isRunning.value = false
        _activeGameName.value = ""
        app.container.onMouseModeCallback = null
        app.container.inputBridge.stopCapture()
        hideAllGameOverlays()
        serviceScope.cancel()
    }
}
