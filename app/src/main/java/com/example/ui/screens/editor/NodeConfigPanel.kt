package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AimScopeConfig
import com.example.data.model.ComponentType
import com.example.data.model.FireViewConfig
import com.example.data.model.FpsViewConfig
import com.example.data.model.HoldConfig
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.KeyNode
import com.example.data.model.MacroConfig
import com.example.data.model.MousePickConfig
import com.example.data.model.MovementConfig
import com.example.data.model.NodeColorTag
import com.example.data.model.RepeatedTapConfig
import com.example.data.model.SwipeConfig
import com.example.data.model.TapConfig
import com.example.data.model.resolveControlConfig
import com.example.data.model.withControlConfig
import com.example.ui.components.colorForNodeTag
import com.example.ui.theme.KfConfigBlue
import com.example.ui.theme.KfConfigHeader
import com.example.ui.theme.KfCoralError
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import kotlin.math.roundToInt

/**
 * Dynamic per-control settings panel.
 * Inspects the selected mapping's typed ControlConfig and renders ONLY the settings
 * relevant to that specific control type.
 */
@Composable
fun NodeConfigPanel(
    node: KeyNode,
    onUpdate: ((KeyNode) -> KeyNode) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    diagnostics: InputBridgeDiagnostics? = null,
    hasSeparateViewNode: Boolean = false
) {
    val config = remember(node) { node.resolveControlConfig() }
    var captureTarget by remember { mutableStateOf<String?>(null) }
    var helpMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(
        modifier = modifier
            .background(KfConfigBlue.copy(alpha = 0.96f))
            .testTag("node_config_panel")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .background(KfConfigHeader)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = config.kind.title,
                style = MaterialTheme.typography.titleLarge,
                color = KfTextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.testTag("config_panel_title")
            )
            Text(
                text = "${node.label} • ${node.componentType.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = KfCyanAccent,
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
            ConfigSwitchRow(
                label = "Control Enabled",
                checked = node.enabled,
                onCheckedChange = { c -> onUpdate { it.copy(enabled = c) } }
            )

            OutlinedTextField(
                value = node.label,
                onValueChange = { txt -> onUpdate { it.copy(label = txt.take(14)) } },
                label = { Text("Display Label", color = KfTextPrimary.copy(alpha = 0.8f)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = KfCyanAccent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
                    focusedTextColor = KfTextPrimary,
                    unfocusedTextColor = KfTextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            ConfigDashedDivider()

            when (config) {
                is MovementConfig -> MovementWasdSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it },
                    onShowHelp = { t, m -> helpMessage = t to m }
                )
                is FpsViewConfig -> FpsViewSettingsPanel(
                    config = config,
                    diagnostics = diagnostics,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it },
                    onShowHelp = { t, m -> helpMessage = t to m }
                )
                is FireViewConfig -> FireViewSettingsPanel(
                    config = config,
                    hasSeparateViewNode = hasSeparateViewNode,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it },
                    onShowHelp = { t, m -> helpMessage = t to m }
                )
                is TapConfig -> NormalTapSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onConvertToRepeatTap = {
                        onUpdate {
                            it.withControlConfig(
                                RepeatedTapConfig(
                                    hotkeyCode = config.hotkeyCode,
                                    hotkeyLabel = config.hotkeyLabel,
                                    xRatio = config.xRatio,
                                    yRatio = config.yRatio
                                )
                            )
                        }
                    },
                    onConvertToHold = {
                        onUpdate {
                            it.withControlConfig(
                                HoldConfig(
                                    hotkeyCode = config.hotkeyCode,
                                    hotkeyLabel = config.hotkeyLabel,
                                    xRatio = config.xRatio,
                                    yRatio = config.yRatio
                                )
                            )
                        }
                    },
                    onRequestCapture = { captureTarget = it }
                )
                is HoldConfig -> HoldSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onConvertToTap = {
                        onUpdate {
                            it.withControlConfig(
                                TapConfig(
                                    hotkeyCode = config.hotkeyCode,
                                    hotkeyLabel = config.hotkeyLabel,
                                    xRatio = config.xRatio,
                                    yRatio = config.yRatio
                                )
                            )
                        }
                    },
                    onRequestCapture = { captureTarget = it }
                )
                is RepeatedTapConfig -> RepeatedTapSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onConvertToTap = {
                        onUpdate {
                            it.withControlConfig(
                                TapConfig(
                                    hotkeyCode = config.hotkeyCode,
                                    hotkeyLabel = config.hotkeyLabel,
                                    xRatio = config.xRatio,
                                    yRatio = config.yRatio
                                )
                            )
                        }
                    },
                    onRequestCapture = { captureTarget = it }
                )
                is MousePickConfig -> MousePickSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it }
                )
                is AimScopeConfig -> AimScopeSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it }
                )
                is SwipeConfig -> SwipeSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it }
                )
                is MacroConfig -> MacroSettingsPanel(
                    config = config,
                    onChange = { next -> onUpdate { it.withControlConfig(next) } },
                    onRequestCapture = { captureTarget = it }
                )
            }

            ConfigDashedDivider()
            ConfigSectionLabel("Overlay Visuals")

            StepperSliderRow(
                label = "Button Opacity",
                value = node.nodeOpacity,
                range = 0.15f..1.0f,
                displayText = "${(node.nodeOpacity * 100).roundToInt()}%",
                step = 0.05f,
                onChange = { v -> onUpdate { it.copy(nodeOpacity = v.coerceIn(0.15f, 1.0f)) } }
            )

            if (node.componentType != ComponentType.JOYSTICK) {
                StepperSliderRow(
                    label = "Control Radius (dp)",
                    value = node.radiusDp,
                    range = 18f..64f,
                    displayText = "${node.radiusDp.roundToInt()} dp",
                    step = 2f,
                    onChange = { v -> onUpdate { it.copy(radiusDp = v.coerceIn(18f, 64f)) } }
                )
            }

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

            Spacer(modifier = Modifier.height(6.dp))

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
        val target = captureTarget!!
        HotkeyCaptureDialog(
            title = when (target) {
                "wasd_up" -> "Set Move Forward Key"
                "wasd_left" -> "Set Move Left Key"
                "wasd_down" -> "Set Move Backward Key"
                "wasd_right" -> "Set Move Right Key"
                "viewInput" -> "Capture Input for View (Move Mouse or Press Key)"
                "switchMouse" -> "Set View Activation Hotkey"
                "resetView" -> "Set Reset View Hotkey"
                "switchSens" -> "Set Switch Sensitivity Hotkey"
                "fireViewLook" -> "Capture Camera View Input (Move Mouse or Press Key)"
                "fireViewTrigger" -> "Capture Fire Trigger for Fire + View"
                "fireViewToggleMode" -> "Set View Mode Toggle Hotkey"
                "fireViewReset" -> "Set Reset View Hotkey"
                else -> "Assign Key / Mouse (${node.label})"
            },
            allowMouseMove = target == "viewInput" || target == "fireViewLook",
            onPicked = { code, label ->
                onUpdate { current ->
                    when (val curCfg = current.resolveControlConfig()) {
                        is MovementConfig -> when (target) {
                            "wasd_up" -> current.withControlConfig(curCfg.copy(keyUpCode = code, keyUpLabel = label))
                            "wasd_left" -> current.withControlConfig(curCfg.copy(keyLeftCode = code, keyLeftLabel = label))
                            "wasd_down" -> current.withControlConfig(curCfg.copy(keyDownCode = code, keyDownLabel = label))
                            "wasd_right" -> current.withControlConfig(curCfg.copy(keyRightCode = code, keyRightLabel = label))
                            else -> current
                        }
                        is FpsViewConfig -> when (target) {
                            "viewInput" -> current.withControlConfig(curCfg.copy(inputBindingCode = code, inputBindingLabel = label))
                            "switchMouse" -> current.withControlConfig(curCfg.copy(switchMouseHotkey = label))
                            "resetView" -> current.withControlConfig(curCfg.copy(resetViewHotkey = label))
                            "switchSens" -> current.withControlConfig(curCfg.copy(switchSensitivityHotkey = label))
                            else -> current
                        }
                        is FireViewConfig -> when (target) {
                            "fireViewLook" -> current.withControlConfig(curCfg.copy(viewInputCode = code, viewInputLabel = label))
                            "fireViewToggleMode" -> current.withControlConfig(curCfg.copy(switchMouseHotkey = label))
                            "fireViewReset" -> current.withControlConfig(curCfg.copy(resetViewHotkey = label))
                            else -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        }
                        is TapConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        is HoldConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        is RepeatedTapConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        is MousePickConfig -> current.withControlConfig(curCfg.copy(mouseButtonCode = code, mouseButtonLabel = label))
                        is AimScopeConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        is SwipeConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                        is MacroConfig -> current.withControlConfig(curCfg.copy(hotkeyCode = code, hotkeyLabel = label))
                    }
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
