package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AimScopeConfig
import com.example.data.model.AimScopeMode
import com.example.data.model.FireViewConfig
import com.example.data.model.FpsViewConfig
import com.example.data.model.HoldBehavior
import com.example.data.model.HoldConfig
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.MacroConfig
import com.example.data.model.MacroStep
import com.example.data.model.MacroStepCodec
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.MousePickActivation
import com.example.data.model.MousePickConfig
import com.example.data.model.MovementConfig
import com.example.data.model.ReleaseBehavior
import com.example.data.model.RepeatActivationMode
import com.example.data.model.RepeatCancelBehavior
import com.example.data.model.RepeatedTapConfig
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.SwipeConfig
import com.example.data.model.TapConfig
import com.example.data.model.TouchBehaviorType
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfMagentaMacro
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfTextPrimary
import kotlin.math.roundToInt

/**
 * Dedicated WASD / Movement Joystick settings panel.
 * Deliberately contains ZERO Tap / Hold / Loop Tap / Press Delay / Release Delay controls.
 */
@Composable
fun MovementWasdSettingsPanel(
    config: MovementConfig,
    onChange: (MovementConfig) -> Unit,
    onRequestCapture: (String) -> Unit,
    onShowHelp: (String, String) -> Unit
) {
    ConfigSectionLabel("Movement Keys")
    HotkeyBindRow("Move Forward (Up)", config.keyUpLabel, onModify = { onRequestCapture("wasd_up") }, testTag = "wasd_bind_up")
    HotkeyBindRow("Move Left", config.keyLeftLabel, onModify = { onRequestCapture("wasd_left") }, testTag = "wasd_bind_left")
    HotkeyBindRow("Move Backward (Down)", config.keyDownLabel, onModify = { onRequestCapture("wasd_down") }, testTag = "wasd_bind_down")
    HotkeyBindRow("Move Right", config.keyRightLabel, onModify = { onRequestCapture("wasd_right") }, testTag = "wasd_bind_right")

    ConfigDashedDivider()
    ConfigSectionLabel("Joystick Geometry")

    StepperSliderRow(
        label = "Center X Position (%)",
        value = config.centerXRatio * 100f,
        range = 6f..45f,
        displayText = "${(config.centerXRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { v -> onChange(config.copy(centerXRatio = (v / 100f).coerceIn(0.06f, 0.45f))) }
    )
    StepperSliderRow(
        label = "Center Y Position (%)",
        value = config.centerYRatio * 100f,
        range = 20f..90f,
        displayText = "${(config.centerYRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { v -> onChange(config.copy(centerYRatio = (v / 100f).coerceIn(0.20f, 0.90f))) }
    )
    StepperSliderRow(
        label = "Joystick Radius (dp)",
        value = config.radiusDp,
        range = 24f..76f,
        displayText = "${config.radiusDp.roundToInt()} dp",
        step = 2f,
        onChange = { v -> onChange(config.copy(radiusDp = v.coerceIn(24f, 76f))) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Vector Response & Calibration")

    StepperSliderRow(
        label = "Movement Sensitivity",
        value = config.movementSensitivity,
        range = 0.25f..2.0f,
        displayText = String.format("%.2fx", config.movementSensitivity),
        step = 0.05f,
        onChange = { v -> onChange(config.copy(movementSensitivity = v.coerceIn(0.25f, 2.0f))) }
    )
    StepperSliderRow(
        label = "Diagonal Movement Adjustment",
        value = config.diagonalScale,
        range = 0.50f..1.40f,
        displayText = String.format("%.2fx", config.diagonalScale),
        step = 0.05f,
        onChange = { v -> onChange(config.copy(diagonalScale = v.coerceIn(0.50f, 1.40f))) }
    )
    StepperSliderRow(
        label = "Dead Zone (%)",
        value = config.deadZone * 100f,
        range = 0f..45f,
        displayText = "${(config.deadZone * 100).roundToInt()}%",
        step = 1f,
        onChange = { v -> onChange(config.copy(deadZone = (v / 100f).coerceIn(0f, 0.45f))) }
    )
    StepperSliderRow(
        label = "Movement Response Curve",
        value = config.responseCurve,
        range = 0.50f..2.50f,
        displayText = String.format("%.2f", config.responseCurve),
        step = 0.10f,
        onChange = { v -> onChange(config.copy(responseCurve = v.coerceIn(0.50f, 2.50f))) }
    )

    ConfigSwitchRow(
        label = "Normalize Diagonal Vectors",
        checked = config.normalizeDiagonals,
        onCheckedChange = { onChange(config.copy(normalizeDiagonals = it)) },
        onHelp = {
            onShowHelp(
                "Normalize Diagonals",
                "Keeps diagonal speed identical to straight movement instead of overshooting by 1.41x."
            )
        }
    )
    ConfigSwitchRow(
        label = "Invert Horizontal (Left ↔ Right)",
        checked = config.invertHorizontal,
        onCheckedChange = { onChange(config.copy(invertHorizontal = it)) }
    )
    ConfigSwitchRow(
        label = "Invert Vertical (Up ↔ Down)",
        checked = config.invertVertical,
        onCheckedChange = { onChange(config.copy(invertVertical = it)) }
    )
    ConfigSwitchRow(
        label = "Show Joystick Visualization",
        checked = config.showVisualization,
        onCheckedChange = { onChange(config.copy(showVisualization = it)) }
    )

    if (config.showVisualization) {
        Surface(
            color = KfMidnight.copy(alpha = 0.5f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Canvas(modifier = Modifier.size(84.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = (size.minDimension / 2f) - 4f
                    drawCircle(color = KfCyanAccent.copy(alpha = 0.14f), radius = r, center = c)
                    drawCircle(color = KfCyanAccent.copy(alpha = 0.8f), radius = r, center = c, style = Stroke(2f))
                    // Dead zone ring
                    val dzR = r * config.deadZone.coerceIn(0f, 0.45f)
                    if (dzR > 1f) {
                        drawCircle(color = KfAmberWarning.copy(alpha = 0.45f), radius = dzR, center = c, style = Stroke(1.5f))
                    }
                    // Diagonal throw preview
                    val diagLen = r * 0.7f * config.diagonalScale.coerceIn(0.5f, 1.4f)
                    drawLine(KfEmeraldConnected, c, Offset(c.x + diagLen * 0.707f, c.y - diagLen * 0.707f), 2.5f)
                    drawCircle(KfEmeraldConnected, 5f, Offset(c.x + diagLen * 0.707f, c.y - diagLen * 0.707f))
                    drawCircle(Color.White, 4f, c)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Vector Preview", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                    Text("Center: ${(config.centerXRatio * 100).roundToInt()}%, ${(config.centerYRatio * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = KfTextPrimary)
                    Text("Keys: ${config.keyUpLabel}/${config.keyLeftLabel}/${config.keyDownLabel}/${config.keyRightLabel}", style = MaterialTheme.typography.bodySmall, color = KfTextPrimary)
                    Text("Dead zone shown in amber; diagonal vector in green.", style = MaterialTheme.typography.labelSmall, color = KfTextPrimary.copy(alpha = 0.75f))
                }
            }
        }
    }

    WhiteActionButton(
        text = "Reset Joystick Position",
        onClick = {
            onChange(config.copy(centerXRatio = 0.16f, centerYRatio = 0.72f, radiusDp = 52f))
        },
        modifier = Modifier.fillMaxWidth(),
        testTag = "wasd_reset_position_button"
    )
}

/**
 * Dedicated FPS View / Camera Look settings panel.
 * Horizontal & Vertical sensitivity are strictly independent.
 * Zero Tap / Hold / Loop Tap controls.
 */
@Composable
fun FpsViewSettingsPanel(
    config: FpsViewConfig,
    diagnostics: InputBridgeDiagnostics?,
    onChange: (FpsViewConfig) -> Unit,
    onRequestCapture: (String) -> Unit,
    onShowHelp: (String, String) -> Unit
) {
    val grabLabel = diagnostics?.grabStatus?.label ?: "Inactive"
    val cursorStateLabel = diagnostics?.systemCursorState?.label ?: "System Cursor Visible"
    val statusAccent = if (diagnostics?.systemCursorState?.isHiddenConfirmed == true) KfEmeraldConnected else KfAmberWarning
    ConfigInfoCard(
        title = "Pointer Capture & Cursor Status",
        body = "Grab: $grabLabel\nOS Cursor: $cursorStateLabel\nCustom cursor auto-hides inside FPS View Mode.",
        accent = statusAccent
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Camera Hotkeys & Cursor Mode")

    HotkeyBindRow(
        "View Input (Move / Key)",
        config.inputBindingLabel,
        onModify = { onRequestCapture("viewInput") },
        onClear = { onChange(config.copy(inputBindingCode = 0, inputBindingLabel = "Unset")) },
        testTag = "fps_bind_view_input"
    )
    Text(
        text = "Tap Modify and move your mouse or press any key/button to bind View manually.",
        style = MaterialTheme.typography.bodySmall,
        color = KfTextPrimary.copy(alpha = 0.72f)
    )
    HotkeyBindRow("View Activation Hotkey", config.switchMouseHotkey, onModify = { onRequestCapture("switchMouse") }, testTag = "fps_bind_toggle")
    HotkeyBindRow(
        "Reset View Hotkey",
        config.resetViewHotkey,
        onModify = { onRequestCapture("resetView") },
        onClear = { onChange(config.copy(resetViewHotkey = "")) },
        testTag = "fps_bind_reset"
    )

    ConfigSwitchRow(
        label = "Hide Cursor in View Mode",
        checked = config.hidePointerInViewMode,
        onCheckedChange = { onChange(config.copy(hidePointerInViewMode = it)) },
        onHelp = {
            onShowHelp(
                "Cursor Visibility",
                "Requests privileged OS cursor suppression and hides KeyForge's custom cursor while FPS View Mode is active."
            )
        }
    )

    Text("Cursor Restore Position (Outside View Mode)", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = MouseDisplayPosition.entries.map { it to it.label },
        selected = config.mouseDisplayPosition,
        onSelect = { onChange(config.copy(mouseDisplayPosition = it)) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Independent Aim Sensitivity")

    StepperSliderRow(
        label = "Horizontal Sensitivity (X)",
        value = config.sensitivityX.toFloat(),
        range = 1f..1000f,
        displayText = "${config.sensitivityX}",
        step = 5f,
        onChange = { v -> onChange(config.copy(sensitivityX = v.roundToInt().coerceIn(1, 1000))) },
        testTag = "fps_sens_x_slider"
    )
    StepperSliderRow(
        label = "Vertical Sensitivity (Y)",
        value = config.sensitivityY.toFloat(),
        range = 1f..1000f,
        displayText = "${config.sensitivityY}",
        step = 5f,
        onChange = { v -> onChange(config.copy(sensitivityY = v.roundToInt().coerceIn(1, 1000))) },
        testTag = "fps_sens_y_slider"
    )
    ConfigSwitchRow(
        label = "Invert X-Axis (Horizontal)",
        checked = config.invertX,
        onCheckedChange = { onChange(config.copy(invertX = it)) }
    )
    ConfigSwitchRow(
        label = "Invert Y-Axis (Vertical)",
        checked = config.invertY,
        onCheckedChange = { onChange(config.copy(invertY = it)) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Speed, Acceleration & Smoothing")

    StepperSliderRow(
        label = "Camera Movement Speed",
        value = config.cameraSpeed,
        range = 0.3f..2.5f,
        displayText = String.format("%.2fx", config.cameraSpeed),
        step = 0.05f,
        onChange = { v -> onChange(config.copy(cameraSpeed = v.coerceIn(0.3f, 2.5f))) }
    )
    StepperSliderRow(
        label = "Mouse Acceleration",
        value = config.mouseAcceleration,
        range = 0f..3.0f,
        displayText = String.format("%.2f", config.mouseAcceleration),
        step = 0.1f,
        onChange = { v -> onChange(config.copy(mouseAcceleration = v.coerceIn(0f, 3.0f))) }
    )
    StepperSliderRow(
        label = "Counter Acceleration (Heavy Flick Damping)",
        value = config.counterAcceleration,
        range = 0f..15f,
        displayText = String.format("%.1f", config.counterAcceleration),
        step = 0.5f,
        onChange = { v -> onChange(config.copy(counterAcceleration = v.coerceIn(0f, 15f))) }
    )
    ConfigSwitchRow(
        label = "Mouse Smoothing Curve",
        checked = config.smoothAimCurve,
        onCheckedChange = { onChange(config.copy(smoothAimCurve = it)) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Anchor & View Boundaries")

    StepperSliderRow(
        label = "Camera Anchor X (%)",
        value = config.anchorXRatio * 100f,
        range = 10f..92f,
        displayText = "${(config.anchorXRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { v -> onChange(config.copy(anchorXRatio = (v / 100f).coerceIn(0.10f, 0.92f))) }
    )
    StepperSliderRow(
        label = "Camera Anchor Y (%)",
        value = config.anchorYRatio * 100f,
        range = 10f..90f,
        displayText = "${(config.anchorYRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { v -> onChange(config.copy(anchorYRatio = (v / 100f).coerceIn(0.10f, 0.90f))) }
    )
    ConfigSwitchRow(
        label = "Edge Re-Anchoring (Prevent View Freeze)",
        checked = config.preventViewFreeze,
        onCheckedChange = { onChange(config.copy(preventViewFreeze = it)) }
    )
    ConfigSwitchRow(
        label = "Only Release Finger At Edge",
        checked = config.onlyReleaseAtEdge,
        onCheckedChange = { onChange(config.copy(onlyReleaseAtEdge = it)) }
    )
    ConfigSwitchRow(
        label = "Custom View Boundaries",
        checked = config.customViewFrame,
        onCheckedChange = { onChange(config.copy(customViewFrame = it)) }
    )

    if (config.customViewFrame) {
        StepperSliderRow(
            label = "Left Boundary (%)",
            value = config.viewFrameLeft * 100f,
            range = 10f..80f,
            displayText = "${(config.viewFrameLeft * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onChange(config.copy(viewFrameLeft = (v / 100f).coerceIn(0.05f, config.viewFrameRight - 0.1f))) }
        )
        StepperSliderRow(
            label = "Right Boundary (%)",
            value = config.viewFrameRight * 100f,
            range = 20f..98f,
            displayText = "${(config.viewFrameRight * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onChange(config.copy(viewFrameRight = (v / 100f).coerceIn(config.viewFrameLeft + 0.1f, 0.98f))) }
        )
        StepperSliderRow(
            label = "Top Boundary (%)",
            value = config.viewFrameTop * 100f,
            range = 5f..75f,
            displayText = "${(config.viewFrameTop * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onChange(config.copy(viewFrameTop = (v / 100f).coerceIn(0.05f, config.viewFrameBottom - 0.1f))) }
        )
        StepperSliderRow(
            label = "Bottom Boundary (%)",
            value = config.viewFrameBottom * 100f,
            range = 25f..98f,
            displayText = "${(config.viewFrameBottom * 100).roundToInt()}%",
            step = 1f,
            onChange = { v -> onChange(config.copy(viewFrameBottom = (v / 100f).coerceIn(config.viewFrameTop + 0.1f, 0.98f))) }
        )
    }

    ConfigDashedDivider()
    ConfigSectionLabel("Switched Aim Sensitivity")

    HotkeyBindRow(
        "Switch Sensitivity Hotkey",
        config.switchSensitivityHotkey,
        onModify = { onRequestCapture("switchSens") },
        onClear = { onChange(config.copy(switchSensitivityHotkey = "")) }
    )
    ConfigSegmentedRow(
        options = SensitivitySwitchMode.entries.map { it to it.label },
        selected = config.switchSensitivityMode,
        onSelect = { onChange(config.copy(switchSensitivityMode = it)) }
    )
    StepperSliderRow(
        label = "Switched Horizontal (X)",
        value = config.switchedSensitivityX.toFloat(),
        range = 1f..1000f,
        displayText = "${config.switchedSensitivityX}",
        step = 5f,
        onChange = { v -> onChange(config.copy(switchedSensitivityX = v.roundToInt().coerceIn(1, 1000))) }
    )
    StepperSliderRow(
        label = "Switched Vertical (Y)",
        value = config.switchedSensitivityY.toFloat(),
        range = 1f..1000f,
        displayText = "${config.switchedSensitivityY}",
        step = 5f,
        onChange = { v -> onChange(config.copy(switchedSensitivityY = v.roundToInt().coerceIn(1, 1000))) }
    )
}

@Composable
fun NormalTapSettingsPanel(
    config: TapConfig,
    onChange: (TapConfig) -> Unit,
    onConvertToRepeatTap: () -> Unit,
    onConvertToHold: () -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigSectionLabel("Tap Control")
    HotkeyBindRow("Keyboard / Mouse Key", config.hotkeyLabel, onModify = { onRequestCapture("primary") })

    StepperSliderRow("Screen X (%)", config.xRatio * 100f, 3f..97f, "${(config.xRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Screen Y (%)", config.yRatio * 100f, 5f..95f, "${(config.yRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })

    Text("Tap Behavior", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = listOf(
            TouchBehaviorType.TAP to "Tap",
            TouchBehaviorType.DOWN_UP_TAP to "Down/Up",
            TouchBehaviorType.UP_TRIGGER to "On Release",
            TouchBehaviorType.COOLDOWN_06 to "0.6 mode"
        ),
        selected = config.tapBehavior,
        onSelect = { onChange(config.copy(tapBehavior = it)) },
        scrollable = true
    )
    if (config.tapBehavior == TouchBehaviorType.COOLDOWN_06) {
        ConfigInfoCard(
            title = "0.6 mode Active",
            body = "Fires once per 0.6 seconds. Extra triggers inside the 0.6s window (such as multiple scroll-up ticks per flick) are ignored so Sprint stays engaged cleanly.",
            accent = KfCyanAccent
        )
    }

    StepperSliderRow("Press Delay (ms)", config.pressDelayMs.toFloat(), 0f..500f, "${config.pressDelayMs} ms", 5f, onChange = {
        onChange(config.copy(pressDelayMs = it.roundToInt()))
    })
    StepperSliderRow("Release / Hold Length (ms)", config.releaseDelayMs.toFloat(), 10f..250f, "${config.releaseDelayMs} ms", 5f, onChange = {
        onChange(config.copy(releaseDelayMs = it.roundToInt()))
    })

    ConfigDashedDivider()
    ConfigSectionLabel("Switch Control Mode")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        WhiteActionButton("Use Repeated Tap", onClick = onConvertToRepeatTap, modifier = Modifier.weight(1f), testTag = "convert_to_repeat_tap")
        WhiteActionButton("Use Hold Mode", onClick = onConvertToHold, modifier = Modifier.weight(1f), testTag = "convert_to_hold")
    }
}

@Composable
fun HoldSettingsPanel(
    config: HoldConfig,
    onChange: (HoldConfig) -> Unit,
    onConvertToTap: () -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigInfoCard(
        title = "Paired Touch Guarantee",
        body = "Every pointer-DOWN is paired with a guaranteed pointer-UP on release, cancel, disconnect, or app switch.",
        accent = KfEmeraldConnected
    )
    ConfigSectionLabel("Hold Control")
    HotkeyBindRow("Keyboard / Mouse Key", config.hotkeyLabel, onModify = { onRequestCapture("primary") })

    StepperSliderRow("Screen X (%)", config.xRatio * 100f, 3f..97f, "${(config.xRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Screen Y (%)", config.yRatio * 100f, 5f..95f, "${(config.yRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })

    Text("Hold Behavior", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = HoldBehavior.entries.map { it to it.label },
        selected = config.holdBehavior,
        onSelect = { b ->
            onChange(
                config.copy(
                    holdBehavior = b,
                    releaseBehavior = if (b == HoldBehavior.TOGGLE_LATCH) ReleaseBehavior.SECOND_PRESS_RELEASE else ReleaseBehavior.RELEASE_ON_UP
                )
            )
        }
    )

    Text("Release Behavior", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = ReleaseBehavior.entries.map { it to it.label },
        selected = config.releaseBehavior,
        onSelect = { onChange(config.copy(releaseBehavior = it)) }
    )

    StepperSliderRow("Press Delay (ms)", config.pressDelayMs.toFloat(), 0f..500f, "${config.pressDelayMs} ms", 5f, onChange = {
        onChange(config.copy(pressDelayMs = it.roundToInt()))
    })
    StepperSliderRow("Release Delay (ms)", config.releaseDelayMs.toFloat(), 0f..500f, "${config.releaseDelayMs} ms", 5f, onChange = {
        onChange(config.copy(releaseDelayMs = it.roundToInt()))
    })

    WhiteActionButton("Switch to Normal Tap", onClick = onConvertToTap, modifier = Modifier.fillMaxWidth())
}

@Composable
fun RepeatedTapSettingsPanel(
    config: RepeatedTapConfig,
    onChange: (RepeatedTapConfig) -> Unit,
    onConvertToTap: () -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigSectionLabel("Repeated Tap Control")
    HotkeyBindRow("Keyboard / Mouse Key", config.hotkeyLabel, onModify = { onRequestCapture("primary") })

    StepperSliderRow("Screen X (%)", config.xRatio * 100f, 3f..97f, "${(config.xRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Screen Y (%)", config.yRatio * 100f, 5f..95f, "${(config.yRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })

    StepperSliderRow("Repeat Interval (ms)", config.repeatIntervalMs.toFloat(), 20f..1000f, "${config.repeatIntervalMs} ms", 10f, onChange = {
        onChange(config.copy(repeatIntervalMs = it.roundToInt()))
    })
    StepperSliderRow("Each Tap Length (ms)", config.tapDurationMs.toFloat(), 10f..250f, "${config.tapDurationMs} ms", 5f, onChange = {
        onChange(config.copy(tapDurationMs = it.roundToInt()))
    })

    Text("Activation Mode", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = RepeatActivationMode.entries.map { it to it.label },
        selected = config.activationMode,
        onSelect = { m ->
            onChange(
                config.copy(
                    activationMode = m,
                    maxDurationMs = if (m == RepeatActivationMode.WHILE_HELD) 0 else config.maxDurationMs.coerceAtLeast(1000)
                )
            )
        }
    )

    if (config.activationMode == RepeatActivationMode.FIXED_DURATION) {
        StepperSliderRow("Total Loop Duration (ms)", config.maxDurationMs.coerceAtLeast(200).toFloat(), 200f..5000f, "${config.maxDurationMs} ms", 100f, onChange = {
            onChange(config.copy(maxDurationMs = it.roundToInt()))
        })
    }

    Text("Cancellation Behavior", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = RepeatCancelBehavior.entries.map { it to it.label },
        selected = config.cancelBehavior,
        onSelect = { onChange(config.copy(cancelBehavior = it)) }
    )

    WhiteActionButton("Switch to Normal Tap", onClick = onConvertToTap, modifier = Modifier.fillMaxWidth())
}

@Composable
fun MousePickSettingsPanel(
    config: MousePickConfig,
    onChange: (MousePickConfig) -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigSectionLabel("Mouse Pick Control")
    HotkeyBindRow("Mouse Button Assignment", config.mouseButtonLabel, onModify = { onRequestCapture("primary") })

    StepperSliderRow("Screen X (%)", config.xRatio * 100f, 3f..97f, "${(config.xRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Screen Y (%)", config.yRatio * 100f, 5f..95f, "${(config.yRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })

    Text("Activation Behavior", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = MousePickActivation.entries.map { it to it.label },
        selected = config.activationBehavior,
        onSelect = { onChange(config.copy(activationBehavior = it)) }
    )

    Text("Cursor Restore Position", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = MouseDisplayPosition.entries.map { it to it.label },
        selected = config.cursorDisplayPosition,
        onSelect = { onChange(config.copy(cursorDisplayPosition = it)) }
    )

    ConfigSwitchRow(
        label = "Restore Custom Cursor When Active",
        checked = config.restoreCustomCursor,
        onCheckedChange = { onChange(config.copy(restoreCustomCursor = it)) }
    )
    ConfigSwitchRow(
        label = "Pass Clicks Through Overlay",
        checked = config.clickThroughWhenVisible,
        onCheckedChange = { onChange(config.copy(clickThroughWhenVisible = it)) }
    )
}

@Composable
fun AimScopeSettingsPanel(
    config: AimScopeConfig,
    onChange: (AimScopeConfig) -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigSectionLabel("Aim / Scope (ADS) Control")
    HotkeyBindRow("Scope Key / Mouse Button", config.hotkeyLabel, onModify = { onRequestCapture("primary") })

    StepperSliderRow("Screen X (%)", config.xRatio * 100f, 3f..97f, "${(config.xRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Screen Y (%)", config.yRatio * 100f, 5f..95f, "${(config.yRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })

    Text("Scope Mode", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = AimScopeMode.entries.map { it to it.label },
        selected = config.mode,
        onSelect = { onChange(config.copy(mode = it)) }
    )

    ConfigSwitchRow(
        label = "Override FPS Sensitivity While Scoped",
        checked = config.switchFpsSensitivity,
        onCheckedChange = { onChange(config.copy(switchFpsSensitivity = it)) }
    )
    if (config.switchFpsSensitivity) {
        StepperSliderRow("Scoped Horizontal (X)", config.scopedSensitivityX.toFloat(), 1f..1000f, "${config.scopedSensitivityX}", 5f, onChange = {
            onChange(config.copy(scopedSensitivityX = it.roundToInt().coerceIn(1, 1000)))
        })
        StepperSliderRow("Scoped Vertical (Y)", config.scopedSensitivityY.toFloat(), 1f..1000f, "${config.scopedSensitivityY}", 5f, onChange = {
            onChange(config.copy(scopedSensitivityY = it.roundToInt().coerceIn(1, 1000)))
        })
    }

    ConfigSwitchRow(
        label = "Reset View Finger on Scope Exit",
        checked = config.resetViewFingerOnExit,
        onCheckedChange = { onChange(config.copy(resetViewFingerOnExit = it)) }
    )
    StepperSliderRow("Activation Delay (ms)", config.pressDelayMs.toFloat(), 0f..500f, "${config.pressDelayMs} ms", 5f, onChange = {
        onChange(config.copy(pressDelayMs = it.roundToInt()))
    })
    StepperSliderRow("Release Delay (ms)", config.releaseDelayMs.toFloat(), 0f..500f, "${config.releaseDelayMs} ms", 5f, onChange = {
        onChange(config.copy(releaseDelayMs = it.roundToInt()))
    })
}

@Composable
fun SwipeSettingsPanel(
    config: SwipeConfig,
    onChange: (SwipeConfig) -> Unit,
    onRequestCapture: (String) -> Unit
) {
    ConfigSectionLabel("Swipe Trigger & Path")
    HotkeyBindRow(
        "Trigger Key / Mouse",
        config.hotkeyLabel,
        onModify = { onRequestCapture("primary") },
        testTag = "swipe_bind_trigger"
    )
    ConfigInfoCard(
        title = "Draggable Swipe Tape Stripe",
        body = "Drag the Start (S) badge and END handle directly on the canvas to set exact swipe points. Sensitivity scales swipe reach and Speed scales travel rate."
    )

    ConfigSectionLabel("Speed & Sensitivity")
    val effectiveMs = (config.durationMs / config.speedMultiplier.coerceIn(0.25f, 4.0f))
        .roundToInt()
        .coerceIn(16, 2000)
    StepperSliderRow(
        label = "Swipe Speed (${effectiveMs} ms actual)",
        value = config.speedMultiplier,
        range = 0.25f..4.0f,
        displayText = String.format("%.2fx", config.speedMultiplier),
        step = 0.1f,
        onChange = { onChange(config.copy(speedMultiplier = it.coerceIn(0.25f, 4.0f))) }
    )
    StepperSliderRow(
        label = "Swipe Sensitivity",
        value = config.sensitivity,
        range = 0.25f..3.0f,
        displayText = String.format("%.2fx", config.sensitivity),
        step = 0.1f,
        onChange = { onChange(config.copy(sensitivity = it.coerceIn(0.25f, 3.0f))) }
    )
    StepperSliderRow(
        label = "Base Duration (ms)",
        value = config.durationMs.toFloat(),
        range = 20f..1500f,
        displayText = "${config.durationMs} ms",
        step = 20f,
        onChange = { onChange(config.copy(durationMs = it.roundToInt().coerceIn(20, 1500))) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Start & End Coordinates")
    StepperSliderRow("Start X (%)", config.startXRatio * 100f, 3f..97f, "${(config.startXRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(startXRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("Start Y (%)", config.startYRatio * 100f, 5f..95f, "${(config.startYRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(startYRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })
    StepperSliderRow("End X (%)", config.endXRatio * 100f, 3f..97f, "${(config.endXRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(endXRatio = (it / 100f).coerceIn(0.03f, 0.97f)))
    })
    StepperSliderRow("End Y (%)", config.endYRatio * 100f, 5f..95f, "${(config.endYRatio * 100).roundToInt()}%", 1f, onChange = {
        onChange(config.copy(endYRatio = (it / 100f).coerceIn(0.05f, 0.95f)))
    })
    WhiteActionButton(
        text = "Swap Start ↔ End",
        onClick = {
            onChange(
                config.copy(
                    startXRatio = config.endXRatio,
                    startYRatio = config.endYRatio,
                    endXRatio = config.startXRatio,
                    endYRatio = config.startYRatio
                )
            )
        }
    )
}

@Composable
fun MacroSettingsPanel(
    config: MacroConfig,
    onChange: (MacroConfig) -> Unit,
    onRequestCapture: (String) -> Unit
) {
    val steps = MacroStepCodec.parse(config.stepsJson)
    val totalMs = MacroStepCodec.totalDurationMs(steps)

    fun commitSteps(next: List<MacroStep>) {
        onChange(config.copy(stepsJson = MacroStepCodec.encode(next)))
    }

    ConfigSectionLabel("Macro Trigger & Combo Builder")
    HotkeyBindRow(
        "Trigger Key / Mouse",
        config.hotkeyLabel,
        onModify = { onRequestCapture("primary") },
        testTag = "macro_bind_trigger"
    )
    ConfigInfoCard(
        title = "${steps.size} Steps • $totalMs ms Total",
        body = "Add multiple Clicks and Swipes with custom delays between each action. Drag numbered pins directly on the screen to position them over game buttons."
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        WhiteActionButton(
            text = "+ Click",
            onClick = {
                val offset = ((steps.size % 4) * 0.05f)
                val sx = (config.xRatio + offset).coerceIn(0.08f, 0.92f)
                val sy = (config.yRatio + (if (steps.size % 2 == 0) -0.04f else 0.06f)).coerceIn(0.10f, 0.90f)
                commitSteps(
                    steps + MacroStep(
                        type = "TAP",
                        xRatio = sx,
                        yRatio = sy,
                        durationMs = 40,
                        delayAfterMs = 60
                    )
                )
            },
            modifier = Modifier.weight(1f),
            testTag = "macro_add_click"
        )
        WhiteActionButton(
            text = "+ Swipe",
            onClick = {
                val sx = (config.xRatio - 0.06f).coerceIn(0.06f, 0.80f)
                val ex = (sx + 0.16f).coerceIn(0.12f, 0.94f)
                commitSteps(
                    steps + MacroStep(
                        type = "SWIPE",
                        xRatio = sx,
                        yRatio = config.yRatio,
                        endXRatio = ex,
                        endYRatio = config.yRatio,
                        durationMs = 140,
                        delayAfterMs = 60
                    )
                )
            },
            modifier = Modifier.weight(1f),
            testTag = "macro_add_swipe"
        )
        WhiteActionButton(
            text = "+ Wait",
            onClick = {
                commitSteps(steps + MacroStep(type = "DELAY", durationMs = 100))
            },
            modifier = Modifier.weight(1f),
            testTag = "macro_add_delay"
        )
    }

    if (steps.isEmpty()) {
        Text(
            text = "No macro steps yet. Tap + Click or + Swipe above to build your sequence.",
            style = MaterialTheme.typography.bodySmall,
            color = KfTextPrimary.copy(alpha = 0.78f)
        )
    } else {
        steps.forEachIndexed { idx, step ->
            val kind = step.type.uppercase()
            val accent = when (kind) {
                "SWIPE" -> KfAmberWarning
                "DELAY" -> KfCyanAccent
                else -> KfMagentaMacro
            }
            val title = when (kind) {
                "SWIPE" -> "#${idx + 1} SWIPE (${(step.xRatio * 100).roundToInt()}%,${(step.yRatio * 100).roundToInt()}% → ${(step.endXRatio * 100).roundToInt()}%,${(step.endYRatio * 100).roundToInt()}%)"
                "DELAY" -> "#${idx + 1} WAIT"
                else -> "#${idx + 1} CLICK (${(step.xRatio * 100).roundToInt()}%, ${(step.yRatio * 100).roundToInt()}%)"
            }

            Surface(
                color = KfMidnight.copy(alpha = 0.56f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (idx > 0) {
                            IconButton(
                                onClick = {
                                    val mutable = steps.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx - 1, item)
                                    commitSteps(mutable)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move step up", tint = KfTextPrimary)
                            }
                        }
                        if (idx < steps.lastIndex) {
                            IconButton(
                                onClick = {
                                    val mutable = steps.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx + 1, item)
                                    commitSteps(mutable)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move step down", tint = KfTextPrimary)
                            }
                        }
                        IconButton(
                            onClick = {
                                val mutable = steps.toMutableList()
                                mutable.removeAt(idx)
                                commitSteps(mutable)
                            }
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove step", tint = KfAmberWarning)
                        }
                    }

                    when (kind) {
                        "DELAY" -> {
                            StepperSliderRow(
                                label = "Wait Delay (ms)",
                                value = step.durationMs.toFloat(),
                                range = 10f..3000f,
                                displayText = "${step.durationMs} ms",
                                step = 10f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(durationMs = v.roundToInt().coerceIn(10, 3000))
                                    commitSteps(mutable)
                                }
                            )
                        }
                        "SWIPE" -> {
                            StepperSliderRow(
                                label = "Swipe Duration (ms)",
                                value = step.durationMs.toFloat(),
                                range = 20f..1500f,
                                displayText = "${step.durationMs} ms",
                                step = 20f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(durationMs = v.roundToInt().coerceIn(20, 1500))
                                    commitSteps(mutable)
                                }
                            )
                            MacroStepDelayRow(
                                stepIndex = idx,
                                kindLabel = "Swipe",
                                delayAfterMs = step.delayAfterMs,
                                onUpdateDelay = { nextDelay ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(delayAfterMs = nextDelay.coerceIn(0, 3000))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "Start X (%)",
                                value = step.xRatio * 100f,
                                range = 3f..97f,
                                displayText = "${(step.xRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(xRatio = (v / 100f).coerceIn(0.03f, 0.97f))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "Start Y (%)",
                                value = step.yRatio * 100f,
                                range = 5f..95f,
                                displayText = "${(step.yRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(yRatio = (v / 100f).coerceIn(0.05f, 0.95f))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "End X (%)",
                                value = step.endXRatio * 100f,
                                range = 3f..97f,
                                displayText = "${(step.endXRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(endXRatio = (v / 100f).coerceIn(0.03f, 0.97f))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "End Y (%)",
                                value = step.endYRatio * 100f,
                                range = 5f..95f,
                                displayText = "${(step.endYRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(endYRatio = (v / 100f).coerceIn(0.05f, 0.95f))
                                    commitSteps(mutable)
                                }
                            )
                        }
                        else -> {
                            StepperSliderRow(
                                label = "Click Hold (ms)",
                                value = step.durationMs.toFloat(),
                                range = 10f..400f,
                                displayText = "${step.durationMs} ms",
                                step = 10f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(durationMs = v.roundToInt().coerceIn(10, 400))
                                    commitSteps(mutable)
                                }
                            )
                            MacroStepDelayRow(
                                stepIndex = idx,
                                kindLabel = "Click",
                                delayAfterMs = step.delayAfterMs,
                                onUpdateDelay = { nextDelay ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(delayAfterMs = nextDelay.coerceIn(0, 3000))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "Click X (%)",
                                value = step.xRatio * 100f,
                                range = 3f..97f,
                                displayText = "${(step.xRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(xRatio = (v / 100f).coerceIn(0.03f, 0.97f))
                                    commitSteps(mutable)
                                }
                            )
                            StepperSliderRow(
                                label = "Click Y (%)",
                                value = step.yRatio * 100f,
                                range = 5f..95f,
                                displayText = "${(step.yRatio * 100).roundToInt()}%",
                                step = 1f,
                                onChange = { v ->
                                    val mutable = steps.toMutableList()
                                    mutable[idx] = step.copy(yRatio = (v / 100f).coerceIn(0.05f, 0.95f))
                                    commitSteps(mutable)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroStepDelayRow(
    stepIndex: Int,
    kindLabel: String,
    delayAfterMs: Int,
    onUpdateDelay: (Int) -> Unit
) {
    if (delayAfterMs > 0) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Delay After $kindLabel: $delayAfterMs ms",
                    style = MaterialTheme.typography.bodySmall,
                    color = KfTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onUpdateDelay(0) },
                    modifier = Modifier.testTag("macro_delete_delay_$stepIndex")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete delay after step ${stepIndex + 1}",
                        tint = KfAmberWarning
                    )
                }
            }
            StepperSliderRow(
                label = "Delay (ms)",
                value = delayAfterMs.toFloat(),
                range = 0f..3000f,
                displayText = "$delayAfterMs ms",
                step = 20f,
                onChange = { v -> onUpdateDelay(v.roundToInt().coerceIn(0, 3000)) }
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Delay After $kindLabel: Deleted (0 ms)",
                style = MaterialTheme.typography.bodySmall,
                color = KfTextPrimary.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f)
            )
            WhiteActionButton(
                text = "+ Add Delay",
                onClick = { onUpdateDelay(60) },
                testTag = "macro_add_delay_$stepIndex"
            )
        }
    }
}

/**
 * Dedicated Fire + View (Drag-Fire) settings panel.
 * Holds fire down at its placed coordinate and smoothly takes over camera control from VIEW
 * for as long as the trigger key/mouse button is pressed.
 */
@Composable
fun FireViewSettingsPanel(
    config: FireViewConfig,
    hasSeparateViewNode: Boolean = false,
    onChange: (FireViewConfig) -> Unit,
    onRequestCapture: (String) -> Unit,
    onShowHelp: (String, String) -> Unit
) {
    ConfigSectionLabel("Dual Input Bindings (View + Fire)")
    Surface(
        color = KfAmberWarning.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, KfAmberWarning.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Input 1 drives normal camera view (even if FPS View is deleted). Input 2 holds Fire at this button and drags camera smoothly without lifting until released.",
            style = MaterialTheme.typography.bodySmall,
            color = KfTextPrimary.copy(alpha = 0.92f),
            modifier = Modifier.padding(10.dp)
        )
    }

    HotkeyBindRow(
        label = "1. Camera View Input",
        valueLabel = config.viewInputLabel.ifBlank { "Mouse-Move" },
        onModify = { onRequestCapture("fireViewLook") },
        onClear = { onChange(config.copy(viewInputCode = -8, viewInputLabel = "Mouse-Move")) },
        testTag = "fire_view_bind_look"
    )
    HotkeyBindRow(
        label = "2. Fire Trigger (Hold + Drag)",
        valueLabel = config.hotkeyLabel.ifBlank { "Mouse-L" },
        onModify = { onRequestCapture("fireViewTrigger") },
        testTag = "fire_view_bind_fire"
    )

    StepperSliderRow(
        label = "Fire Button X (%)",
        value = config.xRatio * 100f,
        range = 3f..97f,
        displayText = "${(config.xRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { onChange(config.copy(xRatio = (it / 100f).coerceIn(0.03f, 0.97f))) }
    )
    StepperSliderRow(
        label = "Fire Button Y (%)",
        value = config.yRatio * 100f,
        range = 5f..95f,
        displayText = "${(config.yRatio * 100).roundToInt()}%",
        step = 1f,
        onChange = { onChange(config.copy(yRatio = (it / 100f).coerceIn(0.05f, 0.95f))) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("View Mode & Cursor Replacement")

    HotkeyBindRow(
        label = "View Mode Toggle Hotkey",
        valueLabel = config.switchMouseHotkey.ifBlank { "Unset" },
        onModify = { onRequestCapture("fireViewToggleMode") },
        onClear = { onChange(config.copy(switchMouseHotkey = "")) }
    )
    HotkeyBindRow(
        label = "Reset View Hotkey",
        valueLabel = config.resetViewHotkey.ifBlank { "Unset" },
        onModify = { onRequestCapture("fireViewReset") },
        onClear = { onChange(config.copy(resetViewHotkey = "")) }
    )
    ConfigSwitchRow(
        label = "Hide Cursor in View Mode",
        checked = config.hidePointerInViewMode,
        onCheckedChange = { onChange(config.copy(hidePointerInViewMode = it)) }
    )
    Text("Cursor Restore Position (Outside View Mode)", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
    ConfigSegmentedRow(
        options = MouseDisplayPosition.entries.map { it to it.label },
        selected = config.mouseDisplayPosition,
        onSelect = { onChange(config.copy(mouseDisplayPosition = it)) }
    )

    ConfigDashedDivider()
    ConfigSectionLabel("Camera Sensitivity & Feel")

    if (hasSeparateViewNode) {
        ConfigSwitchRow(
            label = "Match Separate FPS View Sensitivity",
            checked = config.useViewSensitivity,
            onCheckedChange = { onChange(config.copy(useViewSensitivity = it)) },
            onHelp = {
                onShowHelp(
                    "Match Separate FPS View Sensitivity",
                    "When enabled and an FPS View button is present, Fire + View inherits its sensitivity, ADS scope override, inversion, speed, and smoothing for an invisible handoff. Delete FPS View or turn this off to tune Fire + View directly."
                )
            }
        )
    }

    if (!hasSeparateViewNode || !config.useViewSensitivity) {
        StepperSliderRow(
            label = "Horizontal Sensitivity (X)",
            value = config.sensitivityX.toFloat(),
            range = 1f..1000f,
            displayText = "${config.sensitivityX}",
            step = 5f,
            onChange = { onChange(config.copy(sensitivityX = it.roundToInt().coerceIn(1, 1000))) }
        )
        StepperSliderRow(
            label = "Vertical Sensitivity (Y)",
            value = config.sensitivityY.toFloat(),
            range = 1f..1000f,
            displayText = "${config.sensitivityY}",
            step = 5f,
            onChange = { onChange(config.copy(sensitivityY = it.roundToInt().coerceIn(1, 1000))) }
        )
        StepperSliderRow(
            label = "Camera Speed",
            value = config.cameraSpeed,
            range = 0.3f..2.5f,
            displayText = String.format("%.2fx", config.cameraSpeed),
            step = 0.05f,
            onChange = { onChange(config.copy(cameraSpeed = it.coerceIn(0.3f, 2.5f))) }
        )
        StepperSliderRow(
            label = "Mouse Acceleration",
            value = config.mouseAcceleration,
            range = 0f..3.0f,
            displayText = String.format("%.2f", config.mouseAcceleration),
            step = 0.1f,
            onChange = { onChange(config.copy(mouseAcceleration = it.coerceIn(0f, 3.0f))) }
        )
        StepperSliderRow(
            label = "Counter Acceleration",
            value = config.counterAcceleration,
            range = 0f..15f,
            displayText = String.format("%.1f", config.counterAcceleration),
            step = 0.5f,
            onChange = { onChange(config.copy(counterAcceleration = it.coerceIn(0f, 15f))) }
        )
        ConfigSwitchRow(
            label = "Invert X Axis",
            checked = config.invertX,
            onCheckedChange = { onChange(config.copy(invertX = it)) }
        )
        ConfigSwitchRow(
            label = "Invert Y Axis",
            checked = config.invertY,
            onCheckedChange = { onChange(config.copy(invertY = it)) }
        )
        ConfigSwitchRow(
            label = "Smooth Aim Curve",
            checked = config.smoothAimCurve,
            onCheckedChange = { onChange(config.copy(smoothAimCurve = it)) }
        )
    }

    ConfigDashedDivider()
    ConfigSectionLabel("Drag & Spray Safety")

    ConfigSwitchRow(
        label = "Keep Firing at Edge (No Lift)",
        checked = config.keepFiringAtEdge,
        onCheckedChange = { onChange(config.copy(keepFiringAtEdge = it)) },
        onHelp = {
            onShowHelp(
                "Keep Firing at Edge",
                "Clamps the virtual firing finger inside the drag bounds instead of lifting and re-pressing, preventing dropped bullets during long sprays."
            )
        }
    )

    ConfigSwitchRow(
        label = "Custom Drag Bounds",
        checked = config.customDragBounds,
        onCheckedChange = { onChange(config.copy(customDragBounds = it)) }
    )
    if (config.customDragBounds) {
        StepperSliderRow(
            label = "Left Bound (%)",
            value = config.boundsLeft * 100f,
            range = 2f..85f,
            displayText = "${(config.boundsLeft * 100).roundToInt()}%",
            step = 1f,
            onChange = {
                val l = (it / 100f).coerceIn(0.02f, config.boundsRight - 0.10f)
                onChange(config.copy(boundsLeft = l))
            }
        )
        StepperSliderRow(
            label = "Top Bound (%)",
            value = config.boundsTop * 100f,
            range = 2f..80f,
            displayText = "${(config.boundsTop * 100).roundToInt()}%",
            step = 1f,
            onChange = {
                val t = (it / 100f).coerceIn(0.02f, config.boundsBottom - 0.10f)
                onChange(config.copy(boundsTop = t))
            }
        )
        StepperSliderRow(
            label = "Right Bound (%)",
            value = config.boundsRight * 100f,
            range = 15f..98f,
            displayText = "${(config.boundsRight * 100).roundToInt()}%",
            step = 1f,
            onChange = {
                val r = (it / 100f).coerceIn(config.boundsLeft + 0.10f, 0.98f)
                onChange(config.copy(boundsRight = r))
            }
        )
        StepperSliderRow(
            label = "Bottom Bound (%)",
            value = config.boundsBottom * 100f,
            range = 15f..98f,
            displayText = "${(config.boundsBottom * 100).roundToInt()}%",
            step = 1f,
            onChange = {
                val b = (it / 100f).coerceIn(config.boundsTop + 0.10f, 0.98f)
                onChange(config.copy(boundsBottom = b))
            }
        )
    }

    StepperSliderRow(
        label = "Press Delay (ms)",
        value = config.pressDelayMs.toFloat(),
        range = 0f..300f,
        displayText = "${config.pressDelayMs} ms",
        step = 5f,
        onChange = { onChange(config.copy(pressDelayMs = it.roundToInt())) }
    )
    StepperSliderRow(
        label = "Release Delay (ms)",
        value = config.releaseDelayMs.toFloat(),
        range = 0f..300f,
        displayText = "${config.releaseDelayMs} ms",
        step = 5f,
        onChange = { onChange(config.copy(releaseDelayMs = it.roundToInt())) }
    )
}
