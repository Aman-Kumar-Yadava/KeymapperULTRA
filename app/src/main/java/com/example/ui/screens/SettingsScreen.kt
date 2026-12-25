package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppPreferences
import com.example.data.model.CustomCursorStyle
import com.example.data.model.EnginePreference
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.SystemCursorState
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.components.EngineStatusPill
import com.example.ui.screens.editor.HotkeyCaptureDialog
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfOutlineSubtle
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextMuted
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    status: SystemStatusSnapshot,
    diagnostics: InputBridgeDiagnostics,
    onOpenSetupWizard: () -> Unit,
    onOpenDevicesScreen: () -> Unit = {},
    onRefreshStatus: () -> Unit,
    onSetEnginePreference: (EnginePreference) -> Unit,
    onSetDefaultOpacity: (Float) -> Unit,
    onSetBubbleSize: (Float) -> Unit,
    onSetAutoStartOverlay: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetShowRipples: (Boolean) -> Unit,
    onSetHighPolling: (Boolean) -> Unit,
    onSetHidePointerInViewMode: (Boolean) -> Unit,
    onSetMouseModeToggleHotkey: (Int, String) -> Unit,
    onSetEnableEvdevCapture: (Boolean) -> Unit,
    onSetCustomCursorEnabled: (Boolean) -> Unit = {},
    onSetCustomCursorStyle: (CustomCursorStyle) -> Unit = {},
    onSetCustomCursorSize: (Float) -> Unit = {},
    onSetCustomCursorColor: (String) -> Unit = {},
    onSetPreventDuplicateCursors: (Boolean) -> Unit = {},
    onSetCustomCursorSpeed: (Float) -> Unit = {},
    onSetCustomCursorStartPosition: (Float, Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var capturingModeHotkey by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .background(KfMidnight)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Settings", style = MaterialTheme.typography.displaySmall, color = KfTextPrimary)
                EngineStatusPill(status = status, onClick = onOpenSetupWizard)
            }
        }

        // Mouse Pointer Hide & Mode Changer Card (requested!)
        item {
            Text(
                text = "MOUSE POINTER & MODE CHANGER",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsToggleRow(
                        title = "Hide Mouse Pointer in View Mode",
                        subtitle = "Requests exclusive mouse grab on Root; warns cleanly if blocked on Shizuku/ROM",
                        checked = preferences.hideMousePointerInViewMode,
                        onCheckedChange = onSetHidePointerInViewMode
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = KfCyanAccent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mode Changer Hotkey", style = MaterialTheme.typography.titleMedium, color = KfTextPrimary)
                            }
                            Text(
                                text = "Toggles Cursor Mode (launch default) ↔ FPS View Mode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = KfTextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { capturingModeHotkey = true },
                            colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_mode_hotkey_button")
                        ) {
                            Text(preferences.mouseModeToggleHotkeyLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    SettingsToggleRow(
                        title = "Live Input Bridge (getevent)",
                        subtitle = "Reads physical keyboard & mouse events over Root/Shizuku when game runs",
                        checked = preferences.enableEvdevCapture,
                        onCheckedChange = onSetEnableEvdevCapture
                    )

                    // Live bridge diagnostics strip
                    Surface(
                        color = KfMidnight.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (diagnostics.isCapturing && !diagnostics.grabStatus.isWarning) KfEmeraldConnected.copy(alpha = 0.6f)
                            else KfAmberWarning.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Bridge: ${diagnostics.backendName} • Mode: ${diagnostics.mouseMode.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (diagnostics.isCapturing) KfEmeraldConnected else KfAmberWarning
                            )
                            Text(
                                text = "Grab: ${diagnostics.grabStatus.label} • Slots: ${diagnostics.activeSlots} • SYN_DROP: ${diagnostics.synDroppedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (diagnostics.grabStatus.isWarning) KfAmberWarning else KfTextPrimary
                            )
                            Text(
                                text = "Events In: ${diagnostics.eventsCaptured} • Touches Out: ${diagnostics.injectionsSent}",
                                style = MaterialTheme.typography.labelSmall,
                                color = KfTextPrimary
                            )
                            Text(
                                text = "OS Cursor: ${diagnostics.systemCursorState.label} • Custom: ${if (diagnostics.customCursorVisible) "Visible" else "Hidden"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (diagnostics.systemCursorState.isHiddenConfirmed) KfEmeraldConnected else KfAmberWarning
                            )
                            Text(
                                text = diagnostics.cursorStatusMessage ?: diagnostics.grabWarning ?: diagnostics.lastError ?: diagnostics.lastRawEvent,
                                style = MaterialTheme.typography.labelSmall,
                                color = KfTextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Custom Gaming Mouse Cursor Card
        item {
            CustomCursorSettingsCard(
                preferences = preferences,
                diagnostics = diagnostics,
                onSetCustomCursorEnabled = onSetCustomCursorEnabled,
                onSetCustomCursorStyle = onSetCustomCursorStyle,
                onSetCustomCursorSize = onSetCustomCursorSize,
                onSetCustomCursorColor = onSetCustomCursorColor,
                onSetPreventDuplicateCursors = onSetPreventDuplicateCursors,
                onSetCustomCursorSpeed = onSetCustomCursorSpeed,
                onSetCustomCursorStartPosition = onSetCustomCursorStartPosition
            )
        }

        // Engine Diagnostics Card
        item {
            Text(text = "ENGINE & PERMISSIONS", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KfOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusLine(Icons.Rounded.Terminal, "Root (su)", if (status.rootGranted) "Granted (uid=0)" else if (status.rootAvailable) "Binary detected" else "Unavailable", status.rootGranted)
                    StatusLine(Icons.Rounded.Bolt, "Shizuku", if (status.shizukuRunning && status.shizukuPermissionGranted) "Authorized" else if (status.shizukuRunning) "Permission Needed" else if (status.shizukuInstalled) "Stopped" else "Not Installed", status.shizukuRunning && status.shizukuPermissionGranted)
                    StatusLine(Icons.Rounded.Layers, "Display Over Apps", if (status.overlayPermissionGranted) "Allowed" else "Required", status.overlayPermissionGranted)
                    StatusLine(Icons.Rounded.Keyboard, "Keyboard", status.connectedKeyboardName ?: "None connected", status.connectedKeyboardName != null)
                    StatusLine(Icons.Rounded.Mouse, "Mouse", status.connectedMouseName ?: "None connected", status.connectedMouseName != null)

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenSetupWizard,
                            colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_open_wizard_button")
                        ) {
                            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Permission Wizard")
                        }
                        Surface(
                            onClick = onRefreshStatus,
                            color = KfPanelElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_refresh_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = KfCyanAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Surface(
                        onClick = onOpenDevicesScreen,
                        color = KfPanelElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_devices_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = KfCyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Devices & Diagnostics",
                                style = MaterialTheme.typography.labelLarge,
                                color = KfCyanAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Preferred Backend Selector
        item {
            Text(text = "PREFERRED INPUT BACKEND", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                EnginePreference.entries.forEach { pref ->
                    val selected = preferences.enginePreference == pref
                    Surface(
                        onClick = { onSetEnginePreference(pref) },
                        color = if (selected) KfIndigoPrimary else KfPanelSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (selected) KfCyanAccent else KfOutlineSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("engine_pref_${pref.name}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(pref.label, style = MaterialTheme.typography.labelSmall, color = KfTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Overlay Appearance & Behavior
        item {
            Text(text = "OVERLAY & INPUT", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KfOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Default Overlay Opacity", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                            Text("${(preferences.defaultOverlayOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                        }
                        Slider(
                            value = preferences.defaultOverlayOpacity,
                            onValueChange = onSetDefaultOpacity,
                            valueRange = 0.2f..1.0f,
                            colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                        )
                    }
                    Column {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Floating Bubble Size", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                            Text("${preferences.bubbleSizeDp.roundToInt()} dp", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                        }
                        Slider(
                            value = preferences.bubbleSizeDp,
                            onValueChange = onSetBubbleSize,
                            valueRange = 48f..68f,
                            colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                        )
                    }
                    SettingsToggleRow("Auto-Start Overlay on Launch", "Show floating edit bubble immediately when launching a game", preferences.autoStartOverlayOnLaunch, onSetAutoStartOverlay)
                    SettingsToggleRow("High Polling Mode", "Low-latency mouse look delta updates", preferences.highPollingMode, onSetHighPolling)
                    SettingsToggleRow("Show Touch Ripples", "Highlight triggered nodes inside Test Mode", preferences.showTouchRipples, onSetShowRipples)
                    SettingsToggleRow("Haptic Feedback", "Subtle vibration when snapping overlay nodes", preferences.hapticsEnabled, onSetHaptics)
                }
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (capturingModeHotkey) {
        HotkeyCaptureDialog(
            title = "Set Mouse Mode Changer Hotkey",
            onPicked = { code, label ->
                onSetMouseModeToggleHotkey(code, label)
                capturingModeHotkey = false
            },
            onDismiss = { capturingModeHotkey = false }
        )
    }
}

@Composable
private fun StatusLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isOk: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = label, tint = if (isOk) KfEmeraldConnected else KfTextMuted, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = if (isOk) KfEmeraldConnected else KfTextPrimary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = KfTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = KfTextSecondary)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = KfTextPrimary, checkedTrackColor = KfCyanAccent)
        )
    }
}

private val cursorColorPresets = listOf("#38BDF8", "#FFFFFF", "#10B981", "#F59E0B", "#D946EF")

@Composable
private fun CustomCursorSettingsCard(
    preferences: AppPreferences,
    diagnostics: InputBridgeDiagnostics,
    onSetCustomCursorEnabled: (Boolean) -> Unit,
    onSetCustomCursorStyle: (CustomCursorStyle) -> Unit,
    onSetCustomCursorSize: (Float) -> Unit,
    onSetCustomCursorColor: (String) -> Unit,
    onSetPreventDuplicateCursors: (Boolean) -> Unit,
    onSetCustomCursorSpeed: (Float) -> Unit,
    onSetCustomCursorStartPosition: (Float, Float) -> Unit
) {
    val accent = remember(preferences.customCursorColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(preferences.customCursorColorHex)) }
            .getOrDefault(KfCyanAccent)
    }
    Column {
        Text(
            text = "CUSTOM GAMING CURSOR",
            style = MaterialTheme.typography.labelLarge,
            color = KfCyanAccent
        )
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            color = KfPanelSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = KfMidnight,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, KfOutlineSubtle),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CursorStylePreview(
                                style = preferences.customCursorStyle,
                                color = accent,
                                modifier = Modifier.size(preferences.customCursorSizeDp.dp.coerceIn(22.dp, 48.dp))
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App-Controlled Cursor",
                            style = MaterialTheme.typography.titleMedium,
                            color = KfTextPrimary
                        )
                        val state = diagnostics.systemCursorState
                        val statusColor = when (state) {
                            SystemCursorState.HIDDEN_PRIVILEGED -> KfEmeraldConnected
                            SystemCursorState.HIDE_BLOCKED, SystemCursorState.UNAVAILABLE -> KfAmberWarning
                            SystemCursorState.VISIBLE -> KfTextSecondary
                        }
                        Text(
                            text = state.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Shown in Cursor & Mouse Pick modes; always hidden in FPS View Mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = KfTextSecondary
                        )
                    }
                }

                SettingsToggleRow(
                    title = "Enable Custom Gaming Cursor",
                    subtitle = "Draws KeyForge's cursor following raw mouse movement",
                    checked = preferences.customCursorEnabled,
                    onCheckedChange = onSetCustomCursorEnabled
                )
                SettingsToggleRow(
                    title = "Prevent Duplicate Cursors",
                    subtitle = "On by default so OS and custom cursors never appear together. Turn off only for dual preview if your ROM blocks hiding.",
                    checked = preferences.preventDuplicateCursors,
                    onCheckedChange = onSetPreventDuplicateCursors
                )

                Text("Cursor Appearance", style = MaterialTheme.typography.labelMedium, color = KfTextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    CustomCursorStyle.entries.forEach { style ->
                        val selected = preferences.customCursorStyle == style
                        Surface(
                            onClick = { onSetCustomCursorStyle(style) },
                            color = if (selected) KfIndigoPrimary else KfPanelElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (selected) KfCyanAccent else KfOutlineSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cursor_style_${style.name}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                Text(
                                    text = style.label.substringAfter(' '),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KfTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Color", style = MaterialTheme.typography.labelMedium, color = KfTextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    cursorColorPresets.forEach { hex ->
                        val swatchColor = remember(hex) { Color(android.graphics.Color.parseColor(hex)) }
                        val selected = preferences.customCursorColorHex.equals(hex, ignoreCase = true)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { onSetCustomCursorColor(hex) }
                                .testTag("cursor_color_$hex")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) Color.White else KfOutlineSubtle,
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                Column {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Cursor Size", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                        Text("${preferences.customCursorSizeDp.roundToInt()} dp", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                    }
                    Slider(
                        value = preferences.customCursorSizeDp,
                        onValueChange = onSetCustomCursorSize,
                        valueRange = 18f..48f,
                        colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                    )
                }

                Column {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Cursor Speed", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                        Text("${((preferences.customCursorSpeed * 100).roundToInt() / 100f)}x", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                    }
                    Slider(
                        value = preferences.customCursorSpeed,
                        onValueChange = onSetCustomCursorSpeed,
                        valueRange = 0.4f..2.5f,
                        colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                    )
                }

                Column {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Customized Restore X / Y", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                        Text(
                            "${(preferences.customCursorStartXRatio * 100).roundToInt()}% / ${(preferences.customCursorStartYRatio * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = KfCyanAccent
                        )
                    }
                    Slider(
                        value = preferences.customCursorStartXRatio,
                        onValueChange = { onSetCustomCursorStartPosition(it, preferences.customCursorStartYRatio) },
                        valueRange = 0.1f..0.9f,
                        colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                    )
                    Slider(
                        value = preferences.customCursorStartYRatio,
                        onValueChange = { onSetCustomCursorStartPosition(preferences.customCursorStartXRatio, it) },
                        valueRange = 0.1f..0.9f,
                        colors = SliderDefaults.colors(thumbColor = KfTextPrimary, activeTrackColor = KfCyanAccent)
                    )
                }
            }
        }
    }
}

@Composable
private fun CursorStylePreview(
    style: CustomCursorStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val outline = Color(0xE60B0F29)
        when (style) {
            CustomCursorStyle.ARROW -> {
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.10f)
                    lineTo(w * 0.14f, h * 0.86f)
                    lineTo(w * 0.36f, h * 0.66f)
                    lineTo(w * 0.54f, h * 0.92f)
                    lineTo(w * 0.66f, h * 0.86f)
                    lineTo(w * 0.48f, h * 0.60f)
                    lineTo(w * 0.80f, h * 0.56f)
                    close()
                }
                drawPath(p, color)
                drawPath(p, outline, style = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            CustomCursorStyle.GAMING_CHEVRON -> {
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.10f)
                    lineTo(w * 0.86f, h * 0.44f)
                    lineTo(w * 0.48f, h * 0.52f)
                    lineTo(w * 0.40f, h * 0.88f)
                    close()
                }
                drawPath(p, color)
                drawPath(p, outline, style = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            CustomCursorStyle.CROSSHAIR_DOT -> {
                val arm = w * 0.42f
                val gap = w * 0.14f
                drawLine(color, Offset(cx - arm, cy), Offset(cx - gap, cy), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(color, Offset(cx + gap, cy), Offset(cx + arm, cy), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(color, Offset(cx, cy - arm), Offset(cx, cy - gap), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(color, Offset(cx, cy + gap), Offset(cx, cy + arm), strokeWidth = 3f, cap = StrokeCap.Round)
                drawCircle(color, radius = w * 0.10f, center = Offset(cx, cy))
                drawCircle(Color.White, radius = w * 0.045f, center = Offset(cx, cy))
            }
            CustomCursorStyle.RING -> {
                drawCircle(outline, radius = w * 0.36f, center = Offset(cx, cy), style = Stroke(width = 5f))
                drawCircle(color, radius = w * 0.36f, center = Offset(cx, cy), style = Stroke(width = 2.8f))
                drawCircle(color, radius = w * 0.09f, center = Offset(cx, cy))
                drawCircle(Color.White, radius = w * 0.04f, center = Offset(cx, cy))
            }
        }
    }
}

