package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.NodeColorTag
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.TouchBehaviorType
import com.example.engine.KeyLabelMapper
import com.example.ui.components.colorForNodeTag
import com.example.ui.theme.KfConfigBlue
import com.example.ui.theme.KfConfigHeader
import com.example.ui.theme.KfCoralError
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun NodeConfigPanel(
    node: KeyNode,
    onUpdate: ((KeyNode) -> KeyNode) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var captureTarget by remember { mutableStateOf<String?>(null) }
    var helpMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(
        modifier = modifier
            .background(KfConfigBlue.copy(alpha = 0.96f))
            .testTag("node_config_panel")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(KfConfigHeader)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Configuration • ${node.label}",
                style = MaterialTheme.typography.headlineSmall,
                color = KfTextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Introduction",
                style = MaterialTheme.typography.titleMedium,
                color = KfTextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = node.componentType.shortDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = KfTextPrimary.copy(alpha = 0.88f)
            )

            ConfigDashedDivider()

            ConfigSwitchRow(
                label = "Control Enabled",
                checked = node.enabled,
                onCheckedChange = { c -> onUpdate { it.copy(enabled = c) } },
                onHelp = {
                    helpMessage = "Control Enabled" to
                        "Temporarily disable this control without deleting its mapping or position."
                }
            )

            StepperSliderRow(
                label = "Button Opacity",
                value = node.nodeOpacity,
                range = 0.15f..1.0f,
                displayText = "${(node.nodeOpacity * 100).roundToInt()}%",
                step = 0.05f,
                onChange = { v -> onUpdate { it.copy(nodeOpacity = v.coerceIn(0.15f, 1.0f)) } }
            )

            ConfigDashedDivider()

            if (node.componentType == ComponentType.FPS_VIEW) {
                FpsViewConfigSection(
                    node = node,
                    onUpdate = onUpdate,
                    onRequestCapture = { captureTarget = it },
                    onShowHelp = { t, m -> helpMessage = t to m }
                )
            } else {
                // Primary Hotkey Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Hotkey:",
                            style = MaterialTheme.typography.titleMedium,
                            color = KfTextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = node.hotkeyLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = KfCyanAccent
                        )
                    }
                    WhiteActionButton(
                        text = "Modify",
                        onClick = { captureTarget = "primary" },
                        testTag = "config_modify_hotkey_button"
                    )
                }

                OutlinedTextField(
                    value = node.label,
                    onValueChange = { txt -> onUpdate { it.copy(label = txt.take(12)) } },
                    label = { Text("Button Label", color = KfTextPrimary.copy(alpha = 0.8f)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = KfCyanAccent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
                        focusedTextColor = KfTextPrimary,
                        unfocusedTextColor = KfTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (node.componentType == ComponentType.TOUCH ||
                    node.componentType == ComponentType.AIM_SCOPE ||
                    node.componentType == ComponentType.FREE_LOOK ||
                    node.componentType == ComponentType.MOUSE_PICK ||
                    node.componentType == ComponentType.MOUSE_SCROLL
                ) {
                    ConfigDashedDivider()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Input Type",
                            style = MaterialTheme.typography.titleMedium,
                            color = KfTextPrimary
                        )
                        IconButton(
                            onClick = {
                                helpMessage = "Input Type" to node.touchType.help
                            }
                        ) {
                            Icon(
                                Icons.Rounded.HelpOutline,
                                contentDescription = "Input type help",
                                tint = KfTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .horizontalScroll(rememberScrollState())
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TouchBehaviorType.entries.forEach { t ->
                            val selected = node.touchType == t
                            Surface(
                                onClick = { onUpdate { it.copy(touchType = t) } },
                                color = if (selected) KfTextPrimary else Color.Transparent,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("touch_type_${t.name}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = t.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) KfConfigBlue else KfTextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Detailed Loop Tap Customization Panel
                    if (node.touchType == TouchBehaviorType.LOOP_TAP) {
                        Surface(
                            color = KfMidnight.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Loop Tap Timing",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = KfCyanAccent
                                )
                                StepperSliderRow(
                                    label = "Interval Between Taps (ms)",
                                    value = node.loopIntervalMs.toFloat(),
                                    range = 20f..1000f,
                                    displayText = "${node.loopIntervalMs} ms",
                                    step = 10f,
                                    onChange = { v ->
                                        val interval = v.roundToInt()
                                        val cps = (1000 / interval.coerceAtLeast(33)).coerceIn(1, 30)
                                        onUpdate { it.copy(loopIntervalMs = interval, crazyTapCps = cps) }
                                    }
                                )
                                StepperSliderRow(
                                    label = "Each Tap Hold Length (ms)",
                                    value = node.loopTapDurationMs.toFloat(),
                                    range = 10f..250f,
                                    displayText = "${node.loopTapDurationMs} ms",
                                    step = 5f,
                                    onChange = { v -> onUpdate { it.copy(loopTapDurationMs = v.roundToInt()) } }
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Loop Duration",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = KfTextPrimary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val isInfinite = node.loopMaxDurationMs == 0
                                        Surface(
                                            onClick = { onUpdate { it.copy(loopMaxDurationMs = 0) } },
                                            color = if (isInfinite) KfTextPrimary else Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(
                                                    "While Held",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isInfinite) KfConfigBlue else KfTextPrimary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = {
                                                if (node.loopMaxDurationMs == 0) {
                                                    onUpdate { it.copy(loopMaxDurationMs = 1000) }
                                                }
                                            },
                                            color = if (!isInfinite) KfTextPrimary else Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                Text(
                                                    "Fixed ms",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (!isInfinite) KfConfigBlue else KfTextPrimary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                if (node.loopMaxDurationMs > 0) {
                                    StepperSliderRow(
                                        label = "Total Loop Duration (ms)",
                                        value = node.loopMaxDurationMs.toFloat(),
                                        range = 200f..5000f,
                                        displayText = "${node.loopMaxDurationMs} ms",
                                        step = 100f,
                                        onChange = { v -> onUpdate { it.copy(loopMaxDurationMs = v.roundToInt()) } }
                                    )
                                }
                            }
                        }
                    }

                    ConfigDashedDivider()

                    ConfigSwitchRow(
                        label = "Reset Controlling View Finger",
                        checked = node.resetViewFinger,
                        onCheckedChange = { c -> onUpdate { it.copy(resetViewFinger = c) } },
                        onHelp = {
                            helpMessage = "Reset View Finger" to
                                "Briefly resets the FPS camera finger when this key triggers to prevent touch deadlocks."
                        }
                    )
                    ConfigSwitchRow(
                        label = "Reset Joystick",
                        checked = node.resetJoystick,
                        onCheckedChange = { c -> onUpdate { it.copy(resetJoystick = c) } },
                        onHelp = {
                            helpMessage = "Reset Joystick" to
                                "Releases and re-engages the virtual joystick anchor after activating this button."
                        }
                    )
                    ConfigSwitchRow(
                        label = "Switch Mouse Display State",
                        checked = node.switchMouseDisplay,
                        onCheckedChange = { c -> onUpdate { it.copy(switchMouseDisplay = c) } },
                        onHelp = {
                            helpMessage = "Switch Mouse Display State" to
                                "Automatically hides/shows the mouse pointer when opening bags, maps, or loot crates."
                        }
                    )
                }

                if (node.componentType == ComponentType.SWIPE) {
                    ConfigDashedDivider()
                    StepperSliderRow(
                        label = "Swipe Duration (ms)",
                        value = node.swipeDurationMs.toFloat(),
                        range = 40f..1200f,
                        displayText = "${node.swipeDurationMs} ms",
                        step = 20f,
                        onChange = { v -> onUpdate { it.copy(swipeDurationMs = v.roundToInt()) } }
                    )
                }

                if (node.componentType == ComponentType.MACRO) {
                    ConfigDashedDivider()
                    Text(
                        text = "Macro Sequence JSON",
                        style = MaterialTheme.typography.titleMedium,
                        color = KfTextPrimary
                    )
                    OutlinedTextField(
                        value = node.macroStepsJson,
                        onValueChange = { txt -> onUpdate { it.copy(macroStepsJson = txt) } },
                        minLines = 3,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.labelSmall,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KfCyanAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
                            focusedTextColor = KfTextPrimary,
                            unfocusedTextColor = KfTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WhiteActionButton(
                            text = "+ Append Tap",
                            onClick = {
                                val clean = node.macroStepsJson.trim().removeSuffix("]").trimEnd(',')
                                val prefix = if (clean.length <= 1) "[" else "$clean,"
                                val appended = """$prefix{"type":"TAP","xRatio":0.5,"yRatio":0.5,"durationMs":40}]"""
                                onUpdate { it.copy(macroStepsJson = appended) }
                            }
                        )
                        WhiteActionButton(
                            text = "+ Delay 50ms",
                            onClick = {
                                val clean = node.macroStepsJson.trim().removeSuffix("]").trimEnd(',')
                                val prefix = if (clean.length <= 1) "[" else "$clean,"
                                val appended = """$prefix{"type":"DELAY","durationMs":50}]"""
                                onUpdate { it.copy(macroStepsJson = appended) }
                            }
                        )
                    }
                }
            }

            ConfigDashedDivider()

            StepperSliderRow(
                label = "Control Radius (dp)",
                value = node.radiusDp,
                range = 18f..52f,
                displayText = "${node.radiusDp.roundToInt()} dp",
                step = 2f,
                onChange = { v -> onUpdate { it.copy(radiusDp = v) } }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Accent", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                NodeColorTag.entries.forEach { tag ->
                    val c = colorForNodeTag(tag)
                    val selected = node.colorTag == tag
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .size(if (selected) 30.dp else 24.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                shape = CircleShape
                            )
                            .clickable { onUpdate { it.copy(colorTag = tag) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                onClick = onDelete,
                color = KfCoralError.copy(alpha = 0.22f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, KfCoralError.copy(alpha = 0.8f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("config_delete_node_button")
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = KfTextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete Component", style = MaterialTheme.typography.labelLarge, color = KfTextPrimary)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(KfConfigHeader.copy(alpha = 0.85f))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            WhiteActionButton(
                text = "Close",
                onClick = onClose,
                modifier = Modifier.align(Alignment.CenterEnd),
                testTag = "config_close_button"
            )
        }
    }

    if (captureTarget != null) {
        HotkeyCaptureDialog(
            title = when (captureTarget) {
                "switchMouse" -> "Set Mouse/View Mode Hotkey"
                "resetView" -> "Set Reset View Hotkey"
                "switchSens" -> "Set Switch Sensitivity Hotkey"
                else -> "Assign Hotkey (${node.label})"
            },
            onPicked = { code, label ->
                when (captureTarget) {
                    "switchMouse" -> onUpdate { it.copy(switchMouseHotkey = label) }
                    "resetView" -> onUpdate { it.copy(resetViewHotkey = label) }
                    "switchSens" -> onUpdate { it.copy(switchSensitivityHotkey = label) }
                    else -> onUpdate { it.copy(hotkeyCode = code, hotkeyLabel = label) }
                }
                captureTarget = null
            },
            onDismiss = { captureTarget = null }
        )
    }

    if (helpMessage != null) {
        val (title, body) = helpMessage!!
        AlertDialog(
            onDismissRequest = { helpMessage = null },
            containerColor = KfPanelSurface,
            titleContentColor = KfCyanAccent,
            textContentColor = KfTextPrimary,
            title = { Text(title, style = MaterialTheme.typography.titleLarge) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { helpMessage = null }) {
                    Text("Got it", color = KfCyanAccent)
                }
            }
        )
    }
}

@Composable
private fun FpsViewConfigSection(
    node: KeyNode,
    onUpdate: ((KeyNode) -> KeyNode) -> Unit,
    onRequestCapture: (String) -> Unit,
    onShowHelp: (String, String) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Switch Mouse/View Hotkey", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(node.switchMouseHotkey.ifBlank { "Empty" }, style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
        }
        WhiteActionButton("Modify", onClick = { onRequestCapture("switchMouse") })
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Reset View Hotkey", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(node.resetViewHotkey.ifBlank { "Empty" }, style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WhiteActionButton("Modify", onClick = { onRequestCapture("resetView") })
            WhiteActionButton("Clear", onClick = { onUpdate { it.copy(resetViewHotkey = "") } })
        }
    }

    Text("Mouse Display Position", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        MouseDisplayPosition.entries.forEach { pos ->
            val selected = node.mouseDisplayPosition == pos
            Surface(
                onClick = { onUpdate { it.copy(mouseDisplayPosition = pos) } },
                color = if (selected) KfTextPrimary else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = pos.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) KfConfigBlue else KfTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    ConfigDashedDivider()

    ConfigSwitchRow(
        label = "Hide Pointer in View Mode",
        checked = node.switchMouseDisplay,
        onCheckedChange = { c -> onUpdate { it.copy(switchMouseDisplay = c) } },
        onHelp = {
            onShowHelp("Hide Pointer", "Hides the mouse pointer while aiming so mouse deltas register cleanly.")
        }
    )
    ConfigSwitchRow(
        label = "Prevent View Freezing",
        checked = node.preventViewFreeze,
        onCheckedChange = { c -> onUpdate { it.copy(preventViewFreeze = c) } },
        onHelp = {
            onShowHelp("Prevent View Freezing", "Auto-recenters virtual aim anchor before reaching display edges.")
        }
    )
    ConfigSwitchRow(
        label = "Smooth Aim Curve",
        checked = node.smoothAimCurve,
        onCheckedChange = { c -> onUpdate { it.copy(smoothAimCurve = c) } },
        onHelp = {
            onShowHelp("Smooth Aim Curve", "Applies sub-pixel smoothing to eliminate staircase jitter on fast flicks.")
        }
    )

    StepperSliderRow(
        label = "Mouse Acceleration (Fast Flick Boost)",
        value = node.mouseAcceleration,
        range = 0f..3.0f,
        displayText = String.format("%.2f", node.mouseAcceleration),
        step = 0.1f,
        onChange = { v -> onUpdate { it.copy(mouseAcceleration = v.coerceIn(0f, 3.0f)) } }
    )

    StepperSliderRow(
        label = "Counter Acceleration (Higher = heavy)",
        value = node.counterAcceleration,
        range = 0f..15f,
        displayText = String.format("%.1f", node.counterAcceleration),
        step = 0.5f,
        onChange = { v -> onUpdate { it.copy(counterAcceleration = v) } }
    )

    ConfigSwitchRow(
        label = "Custom View Frame Bounds",
        checked = node.customViewFrame,
        onCheckedChange = { c -> onUpdate { it.copy(customViewFrame = c) } },
        onHelp = {
            onShowHelp(
                "Custom View Frame",
                "Restricts virtual camera swipes inside custom left/top/right/bottom screen ratios so edges never trigger unwanted buttons."
            )
        }
    )

    if (node.customViewFrame) {
        StepperSliderRow(
            label = "Frame Left (%)",
            value = node.viewFrameLeft * 100f,
            range = 10f..80f,
            displayText = "${(node.viewFrameLeft * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onUpdate { it.copy(viewFrameLeft = (v / 100f).coerceIn(0.1f, it.viewFrameRight - 0.1f)) } }
        )
        StepperSliderRow(
            label = "Frame Right (%)",
            value = node.viewFrameRight * 100f,
            range = 20f..98f,
            displayText = "${(node.viewFrameRight * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onUpdate { it.copy(viewFrameRight = (v / 100f).coerceIn(it.viewFrameLeft + 0.1f, 0.98f)) } }
        )
        StepperSliderRow(
            label = "Frame Top (%)",
            value = node.viewFrameTop * 100f,
            range = 5f..75f,
            displayText = "${(node.viewFrameTop * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onUpdate { it.copy(viewFrameTop = (v / 100f).coerceIn(0.05f, it.viewFrameBottom - 0.1f)) } }
        )
        StepperSliderRow(
            label = "Frame Bottom (%)",
            value = node.viewFrameBottom * 100f,
            range = 25f..98f,
            displayText = "${(node.viewFrameBottom * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onUpdate { it.copy(viewFrameBottom = (v / 100f).coerceIn(it.viewFrameTop + 0.1f, 0.98f)) } }
        )
    }

    ConfigDashedDivider()

    StepperSliderRow(
        label = "Horizontal Sensitivity",
        value = node.sensitivityX.toFloat(),
        range = 1f..1000f,
        displayText = "${node.sensitivityX}",
        step = 5f,
        onChange = { v ->
            val nv = v.roundToInt()
            onUpdate {
                if (it.linkSensitivity) it.copy(sensitivityX = nv, sensitivityY = nv)
                else it.copy(sensitivityX = nv)
            }
        }
    )

    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = { onUpdate { it.copy(linkSensitivity = !it.linkSensitivity) } }) {
            Icon(
                imageVector = if (node.linkSensitivity) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                contentDescription = "Link horizontal and vertical sensitivity",
                tint = if (node.linkSensitivity) KfCyanAccent else KfTextPrimary.copy(alpha = 0.7f)
            )
        }
    }

    StepperSliderRow(
        label = "Vertical Sensitivity",
        value = node.sensitivityY.toFloat(),
        range = 1f..1000f,
        displayText = "${node.sensitivityY}",
        step = 5f,
        onChange = { v ->
            val nv = v.roundToInt()
            onUpdate {
                if (it.linkSensitivity) it.copy(sensitivityX = nv, sensitivityY = nv)
                else it.copy(sensitivityY = nv)
            }
        }
    )

    ConfigDashedDivider()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Switch Sensitivity Hotkey", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(node.switchSensitivityHotkey.ifBlank { "Empty" }, style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WhiteActionButton("Modify", onClick = { onRequestCapture("switchSens") })
            WhiteActionButton("Clear", onClick = { onUpdate { it.copy(switchSensitivityHotkey = "") } })
        }
    }

    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(3.dp)
        ) {
            SensitivitySwitchMode.entries.forEach { mode ->
                val selected = node.switchSensitivityMode == mode
                Surface(
                    onClick = { onUpdate { it.copy(switchSensitivityMode = mode) } },
                    color = if (selected) KfTextPrimary else Color.Transparent,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) KfConfigBlue else KfTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    StepperSliderRow(
        label = "Horizontal Sensitivity (Switched)",
        value = node.switchedSensitivityX.toFloat(),
        range = 1f..1000f,
        displayText = "${node.switchedSensitivityX}",
        step = 5f,
        onChange = { v -> onUpdate { it.copy(switchedSensitivityX = v.roundToInt()) } }
    )
    StepperSliderRow(
        label = "Vertical Sensitivity (Switched)",
        value = node.switchedSensitivityY.toFloat(),
        range = 1f..1000f,
        displayText = "${node.switchedSensitivityY}",
        step = 5f,
        onChange = { v -> onUpdate { it.copy(switchedSensitivityY = v.roundToInt()) } }
    )

    ConfigDashedDivider()

    ConfigSwitchRow(
        label = "Only Release When Reach Edge",
        checked = node.onlyReleaseAtEdge,
        onCheckedChange = { c -> onUpdate { it.copy(onlyReleaseAtEdge = c) } },
        onHelp = {
            onShowHelp("Only Release When Reach Edge", "Keeps virtual finger pressed until pointer approaches screen boundary.")
        }
    )

    StepperSliderRow(
        label = "Release Delay (ms)",
        value = node.releaseDelayMs.toFloat(),
        range = 0f..500f,
        displayText = "${node.releaseDelayMs}",
        step = 5f,
        onChange = { v -> onUpdate { it.copy(releaseDelayMs = v.roundToInt()) } }
    )

    StepperSliderRow(
        label = "Press Delay (ms)",
        value = node.pressDelayMs.toFloat(),
        range = 0f..500f,
        displayText = "${node.pressDelayMs}",
        step = 5f,
        onChange = { v -> onUpdate { it.copy(pressDelayMs = v.roundToInt()) } }
    )
}

@Composable
private fun ConfigDashedDivider() {
    HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.25f))
}

@Composable
private fun ConfigSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onHelp: () -> Unit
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
            )
        )
        IconButton(onClick = onHelp) {
            Icon(Icons.Rounded.HelpOutline, contentDescription = "$label help", tint = KfTextPrimary.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun StepperSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    displayText: String,
    step: Float,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
            Text(displayText, style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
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
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease", tint = KfTextPrimary, modifier = Modifier.size(16.dp))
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
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onChange((value + step).coerceIn(range.start, range.endInclusive)) }) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase", tint = KfTextPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun WhiteActionButton(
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
fun HotkeyCaptureDialog(
    title: String,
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

    // Hook into live evdev stream (Root/Shizuku) so ANY keyboard key, mouse click, scroll,
    // or mouse movement is auto-detected immediately even if Android swallows it!
    DisposableEffect(app) {
        val bridge = app?.container?.inputBridge
        bridge?.setNextInputCaptureListener { code, label ->
            val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
            mainHandler.post {
                deliverCapture(code, label)
            }
        }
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
                                    PointerEventType.Move -> {
                                        val pos = event.changes.firstOrNull()?.position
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
                        text = "Press ANY keyboard key, click or scroll mouse,\nor move mouse — it binds automatically.",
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
