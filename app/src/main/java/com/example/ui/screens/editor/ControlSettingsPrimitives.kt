package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.KeyForgeApp
import com.example.engine.KeyLabelMapper
import com.example.ui.theme.KfConfigBlue
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import kotlin.math.abs

@Composable
internal fun ConfigDashedDivider() {
    HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.22f))
}

@Composable
internal fun ConfigSectionLabel(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = KfCyanAccent,
        fontWeight = FontWeight.Bold
    )
}

@Composable
internal fun ConfigSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onHelp: (() -> Unit)? = null,
    testTag: String? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = KfTextPrimary,
                checkedTrackColor = KfCyanAccent,
                uncheckedThumbColor = KfTextPrimary,
                uncheckedTrackColor = KfMidnight.copy(alpha = 0.55f)
            ),
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
        if (onHelp != null) {
            IconButton(onClick = onHelp) {
                Icon(
                    Icons.Rounded.HelpOutline,
                    contentDescription = "$label help",
                    tint = KfTextPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun StepperSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    displayText: String,
    step: Float,
    onChange: (Float) -> Unit,
    testTag: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(displayText, style = MaterialTheme.typography.labelLarge, color = KfCyanAccent, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { onChange((value - step).coerceIn(range.start, range.endInclusive)) }) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label", tint = KfTextPrimary, modifier = Modifier.size(16.dp))
                }
            }
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = KfTextPrimary,
                    activeTrackColor = KfCyanAccent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .let { if (testTag != null) it.testTag(testTag) else it }
            )
            IconButton(onClick = { onChange((value + step).coerceIn(range.start, range.endInclusive)) }) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase $label", tint = KfTextPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
internal fun WhiteActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "white_action_btn"
) {
    Surface(
        onClick = onClick,
        color = KfTextPrimary,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = KfConfigBlue, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun HotkeyBindRow(
    label: String,
    valueLabel: String,
    onModify: () -> Unit,
    onClear: (() -> Unit)? = null,
    testTag: String = "config_modify_hotkey_button"
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(
                text = valueLabel.ifBlank { "Unset" },
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent,
                fontWeight = FontWeight.Bold
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WhiteActionButton("Modify", onClick = onModify, testTag = testTag)
            if (onClear != null) {
                WhiteActionButton("Clear", onClick = onClear, testTag = "${testTag}_clear")
            }
        }
    }
}

@Composable
internal fun <T> ConfigSegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    scrollable: Boolean = false
) {
    val rowModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(Color.White.copy(alpha = 0.14f))
        .let { if (scrollable) it.horizontalScroll(rememberScrollState()) else it }
        .padding(3.dp)

    Row(modifier = rowModifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, label) ->
            val isSelected = selected == value
            Surface(
                onClick = { onSelect(value) },
                color = if (isSelected) KfTextPrimary else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .let { if (!scrollable) it.weight(1f) else it }
                    .height(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) KfConfigBlue else KfTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConfigInfoCard(title: String, body: String, accent: Color = KfCyanAccent) {
    Surface(
        color = KfMidnight.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = KfTextPrimary.copy(alpha = 0.88f))
        }
    }
}

@Composable
fun HotkeyCaptureDialog(
    title: String,
    allowMouseMove: Boolean = true,
    onPicked: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as? KeyForgeApp
    val focusRequester = remember { FocusRequester() }
    val latestOnPicked by rememberUpdatedState(onPicked)
    var hasCaptured by remember { mutableStateOf(false) }

    fun deliverCapture(code: Int, label: String) {
        if (hasCaptured) return
        hasCaptured = true
        app?.container?.inputBridge?.setNextInputCaptureListener(null)
        latestOnPicked(code, label)
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    DisposableEffect(app, allowMouseMove) {
        val bridge = app?.container?.inputBridge
        bridge?.setNextInputCaptureListener(
            listener = { code, label ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    deliverCapture(code, label)
                }
            },
            allowMouseMove = allowMouseMove
        )
        onDispose {
            bridge?.setNextInputCaptureListener(null)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KfPanelSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = KfCyanAccent)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(Icons.Rounded.Mouse, contentDescription = null, tint = KfCyanAccent)
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = KfTextPrimary)
            }
        },
        text = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown) {
                            val code = ev.nativeKeyEvent.keyCode
                            deliverCapture(code, KeyLabelMapper.labelForKeyCode(code))
                            true
                        } else false
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(KfPanelElevated)
                    .border(2.dp, KfCyanAccent, RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var moveAccum = 0f
                            var lastPosX: Float? = null
                            var lastPosY: Float? = null
                            while (!hasCaptured) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Scroll -> {
                                        val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                        if (scrollY < 0f) {
                                            deliverCapture(KeyLabelMapper.CODE_SCROLL_UP, "Scroll-U")
                                            break
                                        } else if (scrollY > 0f) {
                                            deliverCapture(KeyLabelMapper.CODE_SCROLL_DOWN, "Scroll-D")
                                            break
                                        }
                                    }
                                    PointerEventType.Press -> {
                                        val btns = event.buttons
                                        val picked = when {
                                            btns.isSecondaryPressed -> KeyLabelMapper.CODE_MOUSE_RIGHT to "Mouse-R"
                                            btns.isTertiaryPressed -> KeyLabelMapper.CODE_MOUSE_MIDDLE to "Mouse-M"
                                            btns.isBackPressed -> KeyLabelMapper.CODE_MOUSE_SIDE_1 to "Mouse-4"
                                            btns.isForwardPressed -> KeyLabelMapper.CODE_MOUSE_SIDE_2 to "Mouse-5"
                                            btns.isPrimaryPressed -> KeyLabelMapper.CODE_MOUSE_LEFT to "Mouse-L"
                                            else -> null
                                        }
                                        if (picked != null) {
                                            deliverCapture(picked.first, picked.second)
                                            break
                                        }
                                    }
                                    PointerEventType.Move -> if (allowMouseMove) {
                                        val mouseChange = event.changes.firstOrNull { it.type == PointerType.Mouse }
                                        val pos = mouseChange?.position
                                        if (pos != null) {
                                            val lx = lastPosX
                                            val ly = lastPosY
                                            if (lx != null && ly != null) {
                                                moveAccum += abs(pos.x - lx) + abs(pos.y - ly)
                                                if (moveAccum >= 18f) {
                                                    deliverCapture(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
                                                    break
                                                }
                                            }
                                            lastPosX = pos.x
                                            lastPosY = pos.y
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                    .padding(16.dp)
                    .testTag("hotkey_capture_live_pad")
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Listening for next input…",
                        style = MaterialTheme.typography.titleMedium,
                        color = KfCyanAccent,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (allowMouseMove) {
                            "Press ANY keyboard key, click or scroll mouse,\nor move mouse — it binds automatically."
                        } else {
                            "Press ANY keyboard key, click mouse button,\nor scroll wheel — saves immediately."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = KfTextPrimary.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary)
            ) {
                Text("Cancel")
            }
        }
    )
}
