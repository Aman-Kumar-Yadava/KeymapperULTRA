package com.example.ui.screens.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.BattlegroundButtonTemplate
import com.example.data.model.ComponentType
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.KeyNode
import com.example.data.model.MacroStepCodec
import com.example.data.model.NodeColorTag
import com.example.data.model.TouchBehaviorType
import com.example.data.model.resolveControlConfig
import com.example.data.model.SwipeConfig
import com.example.data.model.MacroConfig
import com.example.engine.KeyLabelMapper
import com.example.ui.EditorUiState
import com.example.ui.components.colorForNodeTag
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfConfigBlue
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfIndigoBright
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMagentaDeep
import com.example.ui.theme.KfMagentaMacro
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun KeymapEditorScreen(
    state: EditorUiState,
    onSelectNode: (Int?) -> Unit,
    onOpenNodeSettings: (Int) -> Unit,
    onCloseNodeSettings: () -> Unit,
    onMoveNode: (Int, Float, Float) -> Unit,
    onMoveSwipeEnd: (Int, Float, Float) -> Unit = { _, _, _ -> },
    onMoveMacroStepPoint: (Int, Int, Boolean, Float, Float) -> Unit = { _, _, _, _, _ -> },
    onResizeNode: (Int, Float) -> Unit,
    onUpdateNode: (Int, (KeyNode) -> KeyNode) -> Unit,
    onDeleteNode: (Int) -> Unit,
    onOpenAddDialog: () -> Unit,
    onCloseAddDialog: () -> Unit,
    onAddTemplate: (BattlegroundButtonTemplate) -> Unit,
    onLongPressEmptyCanvas: (Float, Float) -> Unit = { _, _ -> },
    onBindCapturedHotkey: (Int, Int, String) -> Unit,
    onDismissAutoCapture: () -> Unit,
    onToggleTestMode: () -> Unit,
    onKeyTestTriggered: (String) -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onImportJson: (String) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    diagnostics: InputBridgeDiagnostics? = null
) {
    BackHandler {
        when {
            state.pendingCaptureNodeIndex != null -> onDismissAutoCapture()
            state.isAddComponentDialogOpen -> onCloseAddDialog()
            state.isConfigPanelOpen -> onCloseNodeSettings()
            state.selectedNodeIndex != null -> onSelectNode(null)
            else -> onExit()
        }
    }

    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var activeRippleNodeIndex by remember { mutableStateOf<Int?>(null) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(state.isTestMode) {
        if (state.isTestMode) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(KfMidnight)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (state.isTestMode && ev.type == KeyEventType.KeyDown) {
                    val code = ev.nativeKeyEvent.keyCode
                    val label = KeyLabelMapper.labelForKeyCode(code)
                    val matchedIdx = state.nodes.indexOfFirst {
                        it.hotkeyCode == code || it.hotkeyLabel.equals(label, ignoreCase = true)
                    }
                    if (matchedIdx >= 0) {
                        activeRippleNodeIndex = matchedIdx
                        onKeyTestTriggered("Triggered: ${state.nodes[matchedIdx].label} ($label) • ${state.nodes[matchedIdx].touchType.label}")
                    } else {
                        onKeyTestTriggered("Pressed: $label (unmapped)")
                    }
                    true
                } else false
            }
    ) {
        val isWide = maxWidth >= 600.dp
        val density = LocalDensity.current
        val selectedNode = state.selectedNodeIndex?.let { state.nodes.getOrNull(it) }

        val previewPainter = if (LocalInspectionMode.current) {
            painterResource(R.drawable.img_editor_arena_bg)
        } else null
        AsyncImage(
            model = R.drawable.img_editor_arena_bg,
            contentDescription = stringResource(R.string.cd_arena_preview),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.76f)
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val midX = size.width / 2f
            val midY = size.height / 2f
            drawLine(
                color = KfCyanAccent.copy(alpha = 0.36f),
                start = Offset(midX, 0f),
                end = Offset(midX, size.height),
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            )
            drawLine(KfCyanAccent.copy(alpha = 0.14f), Offset(0f, midY), Offset(size.width, midY), 1f)

            state.nodes.forEach { n ->
                if (n.componentType == ComponentType.SWIPE) {
                    val cfg = n.resolveControlConfig() as? SwipeConfig
                    val sx = (cfg?.startXRatio ?: n.xRatio) * size.width
                    val sy = (cfg?.startYRatio ?: n.yRatio) * size.height
                    val ex = (cfg?.endXRatio ?: n.endXRatio) * size.width
                    val ey = (cfg?.endYRatio ?: n.endYRatio) * size.height
                    val start = Offset(sx, sy)
                    val end = Offset(ex, ey)
                    val stripeColor = colorForNodeTag(n.colorTag)
                    // Outer tape ribbon
                    drawLine(
                        color = stripeColor.copy(alpha = 0.24f),
                        start = start,
                        end = end,
                        strokeWidth = 28f,
                        cap = StrokeCap.Round
                    )
                    // Tape stripe diagonal/dashed spine
                    drawLine(
                        color = stripeColor.copy(alpha = 0.92f),
                        start = start,
                        end = end,
                        strokeWidth = 10f,
                        cap = StrokeCap.Butt,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                    )
                    // Directional arrowhead near end
                    val dx = ex - sx
                    val dy = ey - sy
                    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    if (dist > 28f) {
                        val angle = atan2(dy.toDouble(), dx.toDouble())
                        val headLen = 18f
                        val wing = Math.toRadians(28.0)
                        val p1 = Offset(
                            ex - headLen * cos(angle - wing).toFloat(),
                            ey - headLen * sin(angle - wing).toFloat()
                        )
                        val p2 = Offset(
                            ex - headLen * cos(angle + wing).toFloat(),
                            ey - headLen * sin(angle + wing).toFloat()
                        )
                        drawPath(
                            path = Path().apply {
                                moveTo(p1.x, p1.y)
                                lineTo(ex, ey)
                                lineTo(p2.x, p2.y)
                            },
                            color = Color.White,
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }
                }
                if (n.componentType == ComponentType.MACRO) {
                    val mCfg = n.resolveControlConfig() as? MacroConfig
                    val steps = MacroStepCodec.parse(mCfg?.stepsJson ?: n.macroStepsJson)
                    var prevPoint = Offset(n.xRatio * size.width, n.yRatio * size.height)
                    steps.forEach { step ->
                        when (step.type.uppercase()) {
                            "TAP" -> {
                                val pt = Offset(step.xRatio * size.width, step.yRatio * size.height)
                                drawLine(
                                    color = KfMagentaMacro.copy(alpha = 0.48f),
                                    start = prevPoint,
                                    end = pt,
                                    strokeWidth = 2.5f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                                )
                                prevPoint = pt
                            }
                            "SWIPE" -> {
                                val sPt = Offset(step.xRatio * size.width, step.yRatio * size.height)
                                val ePt = Offset(step.endXRatio * size.width, step.endYRatio * size.height)
                                drawLine(
                                    color = KfMagentaMacro.copy(alpha = 0.48f),
                                    start = prevPoint,
                                    end = sPt,
                                    strokeWidth = 2.5f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                                )
                                drawLine(
                                    color = KfAmberWarning.copy(alpha = 0.28f),
                                    start = sPt,
                                    end = ePt,
                                    strokeWidth = 18f,
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    color = KfAmberWarning.copy(alpha = 0.92f),
                                    start = sPt,
                                    end = ePt,
                                    strokeWidth = 6f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                                )
                                prevPoint = ePt
                            }
                        }
                    }
                }
                if (n.componentType == ComponentType.FPS_VIEW && n.customViewFrame) {
                    val left = n.viewFrameLeft * size.width
                    val top = n.viewFrameTop * size.height
                    val right = n.viewFrameRight * size.width
                    val bottom = n.viewFrameBottom * size.height
                    drawRect(
                        color = KfCyanAccent.copy(alpha = 0.10f),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(10f), (bottom - top).coerceAtLeast(10f))
                    )
                    drawRect(
                        color = KfCyanAccent.copy(alpha = 0.72f),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(10f), (bottom - top).coerceAtLeast(10f)),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
                if (n.componentType == ComponentType.FIRE_VIEW && n.customViewFrame) {
                    val left = n.viewFrameLeft * size.width
                    val top = n.viewFrameTop * size.height
                    val right = n.viewFrameRight * size.width
                    val bottom = n.viewFrameBottom * size.height
                    val fireColor = colorForNodeTag(NodeColorTag.AMBER)
                    drawRect(
                        color = fireColor.copy(alpha = 0.10f),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(10f), (bottom - top).coerceAtLeast(10f))
                    )
                    drawRect(
                        color = fireColor.copy(alpha = 0.80f),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size((right - left).coerceAtLeast(10f), (bottom - top).coerceAtLeast(10f)),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
            }
        }

        // Subtle zone labels clarifying Left Half = WASD, Right Half = View Aim
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = 68.dp, start = 16.dp, end = 16.dp)
        ) {
            Text(
                text = "LEFT • WASD ZONE",
                style = MaterialTheme.typography.labelSmall,
                color = KfCyanAccent.copy(alpha = 0.58f),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "RIGHT • VIEW AIM ZONE",
                style = MaterialTheme.typography.labelSmall,
                color = KfCyanAccent.copy(alpha = 0.58f),
                fontWeight = FontWeight.Bold
            )
        }

        // Interactive draggable node canvas
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.isTestMode) {
                    detectTapGestures(
                        onTap = { onSelectNode(null) },
                        onLongPress = { offset ->
                            if (!state.isTestMode) {
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                onLongPressEmptyCanvas(offset.x / w, offset.y / h)
                            }
                        }
                    )
                }
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val canvasHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

            state.nodes.forEachIndexed { index, node ->
                val isSelected = index == state.selectedNodeIndex
                val isRippling = index == activeRippleNodeIndex
                val diameterDp = (node.radiusDp * 2f).dp
                val diameterPx = with(density) { diameterDp.toPx() }
                val posX = (node.xRatio * canvasWidthPx - diameterPx / 2f).roundToInt()
                val posY = (node.yRatio * canvasHeightPx - diameterPx / 2f).roundToInt()

                OverlayNodeBadge(
                    node = node,
                    isSelected = isSelected,
                    isRippling = isRippling,
                    opacity = when {
                        !node.enabled -> 0.34f
                        isSelected || isRippling -> 1f
                        else -> (state.overlayOpacity * node.nodeOpacity).coerceIn(0.15f, 1.0f)
                    },
                    modifier = Modifier
                        .offset { IntOffset(posX, posY) }
                        .size(diameterDp)
                        .pointerInput(index, canvasWidthPx, canvasHeightPx, state.isTestMode) {
                            if (!state.isTestMode) {
                                detectDragGestures(
                                    onDragStart = { onSelectNode(index) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val curX = node.xRatio * canvasWidthPx + dragAmount.x
                                        val curY = node.yRatio * canvasHeightPx + dragAmount.y
                                        onMoveNode(
                                            index,
                                            (curX / canvasWidthPx).coerceIn(0.04f, 0.96f),
                                            (curY / canvasHeightPx).coerceIn(0.06f, 0.94f)
                                        )
                                    }
                                )
                            }
                        }
                        .clickable {
                            if (state.isTestMode) {
                                activeRippleNodeIndex = index
                                onKeyTestTriggered("Tapped: ${node.label} [${node.hotkeyLabel}] • ${node.touchType.label}")
                            } else {
                                onSelectNode(index)
                            }
                        }
                        .testTag("editor_node_$index")
                )

                // Attached Resize Arrow Handle on EVERY button node (drag to resize)
                if (!state.isTestMode) {
                    val handleVisualPx = with(density) { 26.dp.toPx() }
                    val handleTouchPx = with(density) { 48.dp.toPx() }
                    val resizeOffsetX = (posX + diameterPx - handleVisualPx * 0.55f - (handleTouchPx - handleVisualPx) / 2f).roundToInt()
                    val resizeOffsetY = (posY + diameterPx - handleVisualPx * 0.55f - (handleTouchPx - handleVisualPx) / 2f).roundToInt()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset { IntOffset(resizeOffsetX, resizeOffsetY) }
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .pointerInput(index, node.radiusDp) {
                                detectDragGestures(
                                    onDragStart = { onSelectNode(index) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val deltaDp = with(density) {
                                            ((dragAmount.x + dragAmount.y) * 0.5f).toDp().value
                                        }
                                        onResizeNode(index, (node.radiusDp + deltaDp).coerceIn(18f, 76f))
                                    }
                                )
                            }
                            .testTag("editor_node_resize_$index")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = KfCyanAccent,
                            border = BorderStroke(1.5.dp, KfMidnight),
                            shadowElevation = 4.dp,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "Resize ${node.label}",
                                    tint = KfMidnight,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Dedicated Settings Gear Icon (48dp target) right next to the selected node!
                if (isSelected && !state.isTestMode && !state.isConfigPanelOpen) {
                    val gearOffsetX = (posX + diameterPx - with(density) { 10.dp.toPx() }).roundToInt()
                    val gearOffsetY = (posY - with(density) { 18.dp.toPx() }).roundToInt().coerceAtLeast(0)
                    Surface(
                        onClick = { onOpenNodeSettings(index) },
                        shape = CircleShape,
                        color = KfConfigBlue,
                        border = BorderStroke(1.5.dp, KfCyanAccent),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset { IntOffset(gearOffsetX, gearOffsetY) }
                            .size(48.dp)
                            .testTag("editor_node_settings_gear_$index")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Customize ${node.label} settings",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Draggable Swipe END Handle connected by the tape stripe
                if (node.componentType == ComponentType.SWIPE && !state.isTestMode) {
                    val sCfg = node.resolveControlConfig() as? SwipeConfig
                    val endX = sCfg?.endXRatio ?: node.endXRatio
                    val endY = sCfg?.endYRatio ?: node.endYRatio
                    val endHandleTouchPx = with(density) { 48.dp.toPx() }
                    val endPosX = (endX * canvasWidthPx - endHandleTouchPx / 2f).roundToInt()
                    val endPosY = (endY * canvasHeightPx - endHandleTouchPx / 2f).roundToInt()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset { IntOffset(endPosX, endPosY) }
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .pointerInput(index, canvasWidthPx, canvasHeightPx, endX, endY) {
                                detectDragGestures(
                                    onDragStart = { onSelectNode(index) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val curX = endX * canvasWidthPx + dragAmount.x
                                        val curY = endY * canvasHeightPx + dragAmount.y
                                        onMoveSwipeEnd(
                                            index,
                                            (curX / canvasWidthPx).coerceIn(0.03f, 0.97f),
                                            (curY / canvasHeightPx).coerceIn(0.05f, 0.95f)
                                        )
                                    }
                                )
                            }
                            .clickable { onSelectNode(index) }
                            .testTag("editor_swipe_end_$index")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorForNodeTag(node.colorTag),
                            border = BorderStroke(2.dp, Color.White),
                            shadowElevation = 6.dp,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "END",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KfMidnight,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                // Draggable Macro Step Pins (Clicks & Swipes) on canvas
                if (node.componentType == ComponentType.MACRO && !state.isTestMode) {
                    val mCfg = node.resolveControlConfig() as? MacroConfig
                    val steps = MacroStepCodec.parse(mCfg?.stepsJson ?: node.macroStepsJson)
                    val pinTouchPx = with(density) { 48.dp.toPx() }
                    steps.forEachIndexed { stepIdx, step ->
                        val stepKind = step.type.uppercase()
                        if (stepKind == "TAP" || stepKind == "SWIPE") {
                            val pinX = (step.xRatio * canvasWidthPx - pinTouchPx / 2f).roundToInt()
                            val pinY = (step.yRatio * canvasHeightPx - pinTouchPx / 2f).roundToInt()
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .offset { IntOffset(pinX, pinY) }
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .pointerInput(index, stepIdx, canvasWidthPx, canvasHeightPx, step.xRatio, step.yRatio) {
                                        detectDragGestures(
                                            onDragStart = { onSelectNode(index) },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val nx = ((step.xRatio * canvasWidthPx + dragAmount.x) / canvasWidthPx).coerceIn(0.03f, 0.97f)
                                                val ny = ((step.yRatio * canvasHeightPx + dragAmount.y) / canvasHeightPx).coerceIn(0.05f, 0.95f)
                                                onMoveMacroStepPoint(index, stepIdx, false, nx, ny)
                                            }
                                        )
                                    }
                                    .clickable { onSelectNode(index) }
                                    .testTag("editor_macro_pin_${index}_$stepIdx")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (stepKind == "SWIPE") KfAmberWarning else KfMagentaMacro,
                                    border = BorderStroke(1.5.dp, Color.White),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (stepKind == "SWIPE") "${stepIdx + 1}S" else "#${stepIdx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        if (stepKind == "SWIPE") {
                            val endPinX = (step.endXRatio * canvasWidthPx - pinTouchPx / 2f).roundToInt()
                            val endPinY = (step.endYRatio * canvasHeightPx - pinTouchPx / 2f).roundToInt()
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .offset { IntOffset(endPinX, endPinY) }
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .pointerInput(index, stepIdx, canvasWidthPx, canvasHeightPx, step.endXRatio, step.endYRatio) {
                                        detectDragGestures(
                                            onDragStart = { onSelectNode(index) },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val nx = ((step.endXRatio * canvasWidthPx + dragAmount.x) / canvasWidthPx).coerceIn(0.03f, 0.97f)
                                                val ny = ((step.endYRatio * canvasHeightPx + dragAmount.y) / canvasHeightPx).coerceIn(0.05f, 0.95f)
                                                onMoveMacroStepPoint(index, stepIdx, true, nx, ny)
                                            }
                                        )
                                    }
                                    .clickable { onSelectNode(index) }
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = KfMidnight,
                                    border = BorderStroke(2.dp, KfAmberWarning),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${stepIdx + 1}E",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KfAmberWarning,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top Floating Cyber Toolbar
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 12.dp, end = 12.dp)
        ) {
            Surface(
                color = KfConfigBlue.copy(alpha = 0.92f),
                shape = CutCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp, topStart = 4.dp, topEnd = 4.dp),
                border = BorderStroke(1.5.dp, KfCyanAccent.copy(alpha = 0.75f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    ToolbarAction("Exit", onClick = onExit, testTag = "editor_exit_button")
                    ToolbarDivider()
                    ToolbarAction("Add\nControl", onClick = onOpenAddDialog, accent = true, testTag = "editor_add_button")
                    ToolbarDivider()
                    ToolbarAction(
                        if (state.hasUnsavedChanges) "Save*" else "Save",
                        onClick = onSave,
                        accent = state.hasUnsavedChanges,
                        testTag = "editor_save_button"
                    )
                    ToolbarDivider()
                    ToolbarAction("Share", onClick = onShare, testTag = "editor_share_button")
                    ToolbarDivider()
                    ToolbarAction("Import", onClick = { showImportDialog = true }, testTag = "editor_import_button")
                    ToolbarDivider()
                    ToolbarAction(
                        if (state.isTestMode) "Testing" else "Test",
                        onClick = onToggleTestMode,
                        accent = state.isTestMode,
                        testTag = "editor_test_button"
                    )
                }
            }
        }

        Surface(
            color = if (state.isTestMode) KfEmeraldConnected.copy(alpha = 0.25f) else KfMidnight.copy(alpha = 0.76f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, if (state.isTestMode) KfEmeraldConnected else KfIndigoBright.copy(alpha = 0.5f)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircleOutline,
                    contentDescription = null,
                    tint = if (state.isTestMode) KfEmeraldConnected else KfCyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (state.isTestMode) {
                        state.lastTriggeredLabel ?: "Test Mode: press keyboard keys or tap nodes"
                    } else {
                        "${state.gameName} • ${state.nodes.size} controls • hold empty space to add"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = KfTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Right side panel (wide/landscape) or bottom panel (compact portrait)
        if (isWide) {
            AnimatedVisibility(
                visible = selectedNode != null && state.isConfigPanelOpen && !state.isTestMode,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                if (selectedNode != null && state.selectedNodeIndex != null) {
                    val hasSeparateView = state.nodes.any { it.enabled && it.componentType == ComponentType.FPS_VIEW }
                    NodeConfigPanel(
                        node = selectedNode,
                        onUpdate = { fn -> onUpdateNode(state.selectedNodeIndex, fn) },
                        onDelete = { onDeleteNode(state.selectedNodeIndex) },
                        onClose = onCloseNodeSettings,
                        diagnostics = diagnostics,
                        hasSeparateViewNode = hasSeparateView,
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            AnimatedVisibility(
                visible = selectedNode != null && state.isConfigPanelOpen && !state.isTestMode,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                if (selectedNode != null && state.selectedNodeIndex != null) {
                    val hasSeparateView = state.nodes.any { it.enabled && it.componentType == ComponentType.FPS_VIEW }
                    NodeConfigPanel(
                        node = selectedNode,
                        onUpdate = { fn -> onUpdateNode(state.selectedNodeIndex, fn) },
                        onDelete = { onDeleteNode(state.selectedNodeIndex) },
                        onClose = onCloseNodeSettings,
                        diagnostics = diagnostics,
                        hasSeparateViewNode = hasSeparateView,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.60f)
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    )
                }
            }
        }
    }

    if (state.isAddComponentDialogOpen) {
        AddComponentModal(
            onSelectTemplate = onAddTemplate,
            onDismiss = onCloseAddDialog
        )
    }

    // Immediately capture next keyboard or mouse button whenever a new button is added!
    val captureIdx = state.pendingCaptureNodeIndex
    if (captureIdx != null && captureIdx in state.nodes.indices) {
        val addedNode = state.nodes[captureIdx]
        HotkeyCaptureDialog(
            title = "Bind Key/Mouse for \"${addedNode.label}\"",
            allowMouseMove = addedNode.componentType == ComponentType.FPS_VIEW,
            onPicked = { code, label -> onBindCapturedHotkey(captureIdx, code, label) },
            onDismiss = onDismissAutoCapture
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = KfPanelSurface,
            title = { Text("Import Keymap JSON", color = KfTextPrimary) },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("Paste exported KeyForge JSON here…") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportJson(importText)
                        showImportDialog = false
                        importText = ""
                    }
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToolbarAction(
    label: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    testTag: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) KfCyanAccent.copy(alpha = 0.24f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (accent) KfCyanAccent else KfTextPrimary,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            maxLines = 2
        )
    }
}

@Composable
private fun ToolbarDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(Color.White.copy(alpha = 0.28f))
    )
}

@Composable
private fun OverlayNodeBadge(
    node: KeyNode,
    isSelected: Boolean,
    isRippling: Boolean,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    val accent = colorForNodeTag(node.colorTag)
    val fill = when {
        isRippling -> KfEmeraldConnected.copy(alpha = 0.65f)
        node.colorTag == NodeColorTag.MAGENTA -> KfMagentaDeep.copy(alpha = 0.72f)
        node.componentType == ComponentType.FPS_VIEW -> KfIndigoPrimary.copy(alpha = 0.68f)
        node.componentType == ComponentType.FIRE_VIEW -> colorForNodeTag(NodeColorTag.AMBER).copy(alpha = 0.38f)
        else -> KfMidnight.copy(alpha = 0.68f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .alpha(opacity)
            .clip(CircleShape)
            .background(fill)
            .border(
                width = if (isSelected || isRippling) 2.5.dp else 1.5.dp,
                color = if (isSelected) Color.White else if (isRippling) KfEmeraldConnected else accent,
                shape = CircleShape
            )
    ) {
        when (node.componentType) {
            ComponentType.JOYSTICK -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.ControlCamera, contentDescription = "Joystick", tint = accent, modifier = Modifier.size(28.dp))
                    Text("WASD", style = MaterialTheme.typography.labelSmall, color = KfTextPrimary, fontWeight = FontWeight.Bold)
                }
            }
            ComponentType.FPS_VIEW -> {
                val routedToRight = node.xRatio < 0.52f
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = "VIEW",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Text(
                        text = if (routedToRight) "→ R Aim" else node.hotkeyLabel.ifBlank { node.switchMouseHotkey.ifBlank { "Mouse-Move" } },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (routedToRight) KfCyanAccent else KfTextPrimary.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            ComponentType.FIRE_VIEW -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 3.dp)
                ) {
                    Text(
                        text = "FIRE\nVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2
                    )
                    Text(
                        text = node.hotkeyLabel.ifBlank { "Mouse-L" },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            ComponentType.FREE_LOOK -> Icon(Icons.Rounded.Visibility, contentDescription = "Free look", tint = accent, modifier = Modifier.size(20.dp))
            ComponentType.MOUSE_SCROLL -> Icon(Icons.Rounded.Mouse, contentDescription = "Mouse scroll", tint = accent, modifier = Modifier.size(20.dp))
            ComponentType.SWIPE -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Icon(Icons.Rounded.Swipe, contentDescription = "Swipe", tint = accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = node.hotkeyLabel.ifBlank { "SWIPE" },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "START",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1
                    )
                }
            }
            ComponentType.MACRO -> {
                val stepCount = MacroStepCodec.parse((node.resolveControlConfig() as? MacroConfig)?.stepsJson ?: node.macroStepsJson).size
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AutoMode, contentDescription = "Macro", tint = KfTextPrimary, modifier = Modifier.size(16.dp))
                    Text(node.hotkeyLabel.ifBlank { "Unset" }, style = MaterialTheme.typography.labelSmall, color = KfTextPrimary, maxLines = 1)
                    Text("${stepCount}x", style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1)
                }
            }
            else -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = node.hotkeyLabel.ifBlank { node.label },
                        style = MaterialTheme.typography.labelSmall,
                        color = KfTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val modeShort = when (node.touchType) {
                        TouchBehaviorType.LOOP_TAP -> "LOOP"
                        TouchBehaviorType.HOLD -> "HOLD"
                        TouchBehaviorType.COOLDOWN_06 -> "0.6s"
                        else -> node.label.take(6)
                    }
                    Text(
                        text = modeShort,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent.copy(alpha = 0.92f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
