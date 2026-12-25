package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppPreferences
import com.example.data.model.EnginePreference
import com.example.data.model.InputBridgeDiagnostics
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
                                text = diagnostics.grabWarning ?: diagnostics.lastError ?: diagnostics.lastRawEvent,
                                style = MaterialTheme.typography.labelSmall,
                                color = KfTextSecondary
                            )
                        }
                    }
                }
            }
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
