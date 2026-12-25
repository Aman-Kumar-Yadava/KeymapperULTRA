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
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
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
import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.NodeColorTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class KeymapOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "keyforge_overlay_channel"
        const val NOTIFICATION_ID = 7401

        const val ACTION_START = "com.example.action.START_OVERLAY"
        const val ACTION_STOP = "com.example.action.STOP_OVERLAY"
        const val ACTION_TOGGLE_EDIT = "com.example.action.TOGGLE_EDIT"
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
    private var editOverlayView: FrameLayout? = null

    private var currentProfileId: Long = 0L
    private var currentGameName: String = "Game"
    private var currentGamePkg: String = ""
    private var overlayOpacity: Float = 0.72f
    private var showLabels: Boolean = true
    private var isEditMode: Boolean = false
    private var workingNodes: MutableList<KeyNode> = mutableListOf()

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        app = application as KeyForgeApp
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_EDIT -> {
                if (isEditMode) exitEditMode(save = true) else enterEditMode()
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

        startForegroundNotification()
        _isRunning.value = true
        _activeGameName.value = currentGameName

        loadProfileAndShowOverlays()
        return START_STICKY
    }

    private fun startForegroundNotification() {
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

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_keyforge_logo)
            .setContentTitle(getString(R.string.overlay_notif_title) + " • " + currentGameName)
            .setContentText(getString(R.string.overlay_notif_text))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.overlay_action_edit), editIntent)
            .addAction(0, getString(R.string.overlay_action_stop), stopIntent)
            .build()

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

    private fun loadProfileAndShowOverlays() {
        serviceScope.launch {
            val profile = if (currentProfileId > 0L) {
                app.container.repository.getProfileWithNodes(currentProfileId)
            } else null
            if (profile != null) {
                workingNodes = profile.nodes.toMutableList()
                overlayOpacity = profile.overlayOpacity
                showLabels = profile.showKeyLabels
            }
            showHudOverlay()
            showFloatingBubble()
        }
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
        if (!showLabels) {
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
        if (bubbleView != null) return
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
                    if (!moved) {
                        toggleQuickMenu()
                    }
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
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(Color.parseColor("#F0121836"))
                setStroke(dp(1.5f), Color.parseColor("#FF5B6BFF"))
            }
            elevation = dp(10f).toFloat()
        }

        val title = TextView(this).apply {
            text = "KeyForge • $currentGameName"
            setTextColor(Color.parseColor("#FF38BDF8"))
            textSize = 13f
            setPadding(0, 0, 0, dp(8f))
        }
        panel.addView(title)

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
            val lp = LinearLayout.LayoutParams(dp(200f), LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6f)
            panel.addView(tv, lp)
        }

        addMenuBtn("Edit Mapping Overlay", "#FF4F5BFF") { enterEditMode() }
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
        ).apply {
            gravity = Gravity.CENTER
        }

        quickMenuView = panel
        runCatching { windowManager.addView(panel, params) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enterEditMode() {
        isEditMode = true
        removeViewSafe(hudOverlayView)
        hudOverlayView = null
        removeViewSafe(editOverlayView)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#55060917"))
        }

        val canvasLayer = FrameLayout(this)
        root.addView(
            canvasLayer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // Top cyber floating toolbar (mirrors screenshot 3: Exit / Add / Save)
        val toolbarScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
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
                            val newL = (startLeft + dx).toInt().coerceIn(0, (w - sizePx).coerceAtLeast(0))
                            val newT = (startTop + dy).toInt().coerceIn(0, (h - sizePx).coerceAtLeast(0))
                            currentLp.leftMargin = newL
                            currentLp.topMargin = newT
                            v.layoutParams = currentLp
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (dragged) {
                                val nx = ((currentLp.leftMargin + sizePx / 2f) / w).coerceIn(0.03f, 0.97f)
                                val ny = ((currentLp.topMargin + sizePx / 2f) / h).coerceIn(0.05f, 0.95f)
                                workingNodes[idx] = workingNodes[idx].copy(xRatio = nx, yRatio = ny)
                            } else {
                                showOverlayNodeQuickDelete(root, idx) { rebuildNodes() }
                            }
                            true
                        }
                        else -> false
                    }
                }
                canvasLayer.addView(nodeView, lp)
            }
        }

        toolbar.addView(makeBarBtn("Exit") { exitEditMode(save = false) })
        toolbar.addView(makeBarBtn("+ Add") {
            val nextIdx = workingNodes.size + 1
            workingNodes.add(
                KeyNode(
                    profileId = currentProfileId,
                    componentType = ComponentType.TOUCH,
                    label = "K$nextIdx",
                    hotkeyLabel = "K$nextIdx",
                    xRatio = 0.5f,
                    yRatio = 0.5f,
                    radiusDp = 24f,
                    colorTag = NodeColorTag.CYAN
                )
            )
            rebuildNodes()
        })
        toolbar.addView(makeBarBtn("Save", highlight = true) { exitEditMode(save = true) })
        toolbarScroll.addView(toolbar)

        val toolbarLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(36f) }
        root.addView(toolbarScroll, toolbarLp)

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

    private fun showOverlayNodeQuickDelete(parent: FrameLayout, index: Int, onChanged: () -> Unit) {
        if (index !in workingNodes.indices) return
        val node = workingNodes[index]
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Color.parseColor("#F5121836"))
                setStroke(dp(1.5f), Color.parseColor("#FF5B6BFF"))
            }
        }
        val info = TextView(this).apply {
            text = "${node.label} [${node.hotkeyLabel}]"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 0, dp(12f), 0)
        }
        val delBtn = TextView(this).apply {
            text = "Delete"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            minimumHeight = dp(48f)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(Color.parseColor("#FFDC2626"))
            }
            setOnClickListener {
                if (index in workingNodes.indices) workingNodes.removeAt(index)
                parent.removeView(card)
                onChanged()
            }
        }
        val closeBtn = TextView(this).apply {
            text = "Done"
            setTextColor(Color.parseColor("#FF7DD3FC"))
            textSize = 12f
            gravity = Gravity.CENTER
            minimumHeight = dp(48f)
            setPadding(dp(12f), dp(6f), dp(4f), dp(6f))
            setOnClickListener { parent.removeView(card) }
        }
        card.addView(info)
        card.addView(delBtn)
        card.addView(closeBtn)

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(48f) }
        parent.addView(card, lp)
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
        showHudOverlay()
    }

    private fun createKeyNodeView(node: KeyNode, interactive: Boolean): View {
        val strokeHex = when (node.colorTag) {
            NodeColorTag.CYAN -> "#FF38BDF8"
            NodeColorTag.INDIGO -> "#FF7B88FF"
            NodeColorTag.MAGENTA -> "#FFD946EF"
            NodeColorTag.EMERALD -> "#FF10B981"
            NodeColorTag.AMBER -> "#FFF59E0B"
        }
        val fillHex = if (node.colorTag == NodeColorTag.MAGENTA) "#B3A21CAF" else "#A6161D42"

        return TextView(this).apply {
            text = if (node.componentType == ComponentType.JOYSTICK) "WASD" else node.hotkeyLabel.ifBlank { node.label }
            setTextColor(Color.WHITE)
            textSize = if (node.componentType == ComponentType.JOYSTICK) 11f else 10f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(fillHex))
                setStroke(dp(if (interactive) 2f else 1.5f), Color.parseColor(strokeHex))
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
        _isRunning.value = false
        _activeGameName.value = ""
        removeViewSafe(bubbleView)
        removeViewSafe(quickMenuView)
        removeViewSafe(hudOverlayView)
        removeViewSafe(editOverlayView)
        app.container.inputDispatcher.stopAll()
        serviceScope.cancel()
    }
}
