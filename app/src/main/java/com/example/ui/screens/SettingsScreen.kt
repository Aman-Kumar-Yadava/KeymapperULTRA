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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppPreferences
import com.example.data.model.EnginePreference
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.components.EngineStatusPill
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
    onOpenSetupWizard: () -> Unit,
    onRefreshStatus: () -> Unit,
    onSetEnginePreference: (EnginePreference) -> Unit,
    onSetDefaultOpacity: (Float) -> Unit,
    onSetBubbleSize: (Float) -> Unit,
    onSetAutoStartOverlay: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetShowRipples: (Boolean) -> Unit,
    onSetHighPolling: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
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
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displaySmall,
                    color = KfTextPrimary
                )
                EngineStatusPill(status = status, onClick = onOpenSetupWizard)
            }
        }

        // Engine Diagnostics Card
        item {
            Text(
                text = "ENGINE & PERMISSIONS",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KfOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = KfCyanAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Preferred Backend Selector
        item {
            Text(
                text = "PREFERRED INPUT BACKEND",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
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
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = KfTextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Overlay Appearance & Behavior
        item {
            Text(
                text = "OVERLAY & INPUT",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KfOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Default Overlay Opacity", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                            Text("${(preferences.defaultOverlayOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                        }
                        Slider(
                            value = preferences.defaultOverlayOpacity,
                            onValueChange = onSetDefaultOpacity,
                            valueRange = 0.2f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = KfTextPrimary,
                                activeTrackColor = KfCyanAccent
                            )
                        )
                    }

                    Column {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Floating Bubble Size", style = MaterialTheme.typography.bodyMedium, color = KfTextPrimary)
                            Text("${preferences.bubbleSizeDp.roundToInt()} dp", style = MaterialTheme.typography.labelLarge, color = KfCyanAccent)
                        }
                        Slider(
                            value = preferences.bubbleSizeDp,
                            onValueChange = onSetBubbleSize,
                            valueRange = 48f..68f,
                            colors = SliderDefaults.colors(
                                thumbColor = KfTextPrimary,
                                activeTrackColor = KfCyanAccent
                            )
                        )
                    }

                    SettingsToggleRow(
                        title = "Auto-Start Overlay on Launch",
                        subtitle = "Show floating edit bubble immediately when launching a game",
                        checked = preferences.autoStartOverlayOnLaunch,
                        onCheckedChange = onSetAutoStartOverlay
                    )
                    SettingsToggleRow(
                        title = "High Polling Mode",
                        subtitle = "Low-latency mouse look delta updates",
                        checked = preferences.highPollingMode,
                        onCheckedChange = onSetHighPolling
                    )
                    SettingsToggleRow(
                        title = "Show Touch Ripples",
                        subtitle = "Highlight triggered nodes inside Test Mode",
                        checked = preferences.showTouchRipples,
                        onCheckedChange = onSetShowRipples
                    )
                    SettingsToggleRow(
                        title = "Haptic Feedback",
                        subtitle = "Subtle vibration when snapping overlay nodes",
                        checked = preferences.hapticsEnabled,
                        onCheckedChange = onSetHaptics
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatusLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isOk: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isOk) KfEmeraldConnected else KfTextMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextSecondary, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = if (isOk) KfEmeraldConnected else KfTextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = KfTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = KfTextSecondary)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = KfTextPrimary,
                checkedTrackColor = KfCyanAccent
            )
        )
    }
}
