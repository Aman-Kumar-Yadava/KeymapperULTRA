package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppPreferences
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.InputDeviceInfo
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfCoralError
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

@Composable
fun DevicesDiagnosticsScreen(
    devices: List<InputDeviceInfo>,
    preferences: AppPreferences,
    status: SystemStatusSnapshot,
    diagnostics: InputBridgeDiagnostics,
    onRefreshDevices: (probeEvdev: Boolean) -> Unit,
    onSelectPreferredKeyboard: (String) -> Unit,
    onSelectPreferredMouse: (String) -> Unit,
    onReleaseAllPointers: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        onRefreshDevices(false)
    }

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
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("devices_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = KfTextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Devices & Diagnostics",
                        style = MaterialTheme.typography.headlineMedium,
                        color = KfTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "USB/BT peripherals, evdev mapping & live bridge health",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KfTextSecondary
                    )
                }
            }
        }

        // Live Diagnostics Card
        item {
            Text(
                text = "LIVE INPUT ENGINE TELEMETRY",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    when {
                        diagnostics.lastError != null -> KfCoralError.copy(alpha = 0.7f)
                        diagnostics.grabStatus.isWarning -> KfAmberWarning.copy(alpha = 0.7f)
                        diagnostics.isMultiTouchReady -> KfEmeraldConnected.copy(alpha = 0.65f)
                        else -> KfOutlineSubtle
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagRow("Active Engine", status.activeEngine.label, diagnostics.isMultiTouchReady)
                    DiagRow("Touch Backend", diagnostics.backendName, diagnostics.isMultiTouchReady)
                    DiagRow("Mouse Mode", diagnostics.mouseMode.label, true)
                    DiagRow("Cursor Grab", diagnostics.grabStatus.label, !diagnostics.grabStatus.isWarning)
                    DiagRow("Events In / Out", "${diagnostics.eventsCaptured} / ${diagnostics.injectionsSent}", true)
                    DiagRow("Failed Injections", "${diagnostics.failedInjections}", diagnostics.failedInjections == 0)
                    DiagRow("Active Slots / Held Keys", "${diagnostics.activeSlots} / ${diagnostics.heldKeyCount}", true)
                    DiagRow("SYN_DROPPED Recoveries", "${diagnostics.synDroppedCount}", diagnostics.synDroppedCount == 0)

                    diagnostics.grabWarning?.let { warn ->
                        Surface(
                            color = KfAmberWarning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, KfAmberWarning.copy(alpha = 0.6f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = KfAmberWarning, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(warn, style = MaterialTheme.typography.labelSmall, color = KfTextPrimary)
                            }
                        }
                    }

                    Text(
                        text = diagnostics.lastError ?: "Last Event: ${diagnostics.lastRawEvent}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (diagnostics.lastError != null) KfCoralError else KfTextSecondary
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onRefreshDevices(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("devices_probe_evdev_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Probe evdev")
                        }
                        OutlinedButton(
                            onClick = onReleaseAllPointers,
                            border = BorderStroke(1.dp, KfAmberWarning.copy(alpha = 0.8f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("devices_release_all_button")
                        ) {
                            Icon(Icons.Rounded.PanTool, contentDescription = null, tint = KfAmberWarning, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Release All", color = KfAmberWarning)
                        }
                    }
                }
            }
        }

        // Auto Filter Reset Row
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    onClick = { onSelectPreferredKeyboard("") },
                    color = if (preferences.preferredKeyboardDescriptor.isBlank()) KfIndigoPrimary else KfPanelSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (preferences.preferredKeyboardDescriptor.isBlank()) KfCyanAccent else KfOutlineSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("devices_kb_auto_chip")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (preferences.preferredKeyboardDescriptor.isBlank()) "KB: Auto (All)" else "Reset KB → Auto",
                            style = MaterialTheme.typography.labelMedium,
                            color = KfTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Surface(
                    onClick = { onSelectPreferredMouse("") },
                    color = if (preferences.preferredMouseDescriptor.isBlank()) KfIndigoPrimary else KfPanelSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (preferences.preferredMouseDescriptor.isBlank()) KfCyanAccent else KfOutlineSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("devices_mouse_auto_chip")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (preferences.preferredMouseDescriptor.isBlank()) "Mouse: Auto (All)" else "Reset Mouse → Auto",
                            style = MaterialTheme.typography.labelMedium,
                            color = KfTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "CONNECTED PERIPHERALS (${devices.size})",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
        }

        if (devices.isEmpty()) {
            item {
                Surface(
                    color = KfPanelSurface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, KfOutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Usb,
                            contentDescription = null,
                            tint = KfTextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No External Keyboard or Mouse Detected",
                            style = MaterialTheme.typography.titleMedium,
                            color = KfTextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Connect a USB keyboard/mouse, USB-C hub, or Bluetooth peripheral — KeyForge automatically detects hot-plugging and reconnects.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KfTextSecondary
                        )
                    }
                }
            }
        } else {
            items(devices, key = { it.descriptor }) { device ->
                val isSelectedKb = device.isKeyboard && preferences.preferredKeyboardDescriptor == device.descriptor
                val isSelectedMouse = device.isMouse && preferences.preferredMouseDescriptor == device.descriptor
                Surface(
                    color = KfPanelSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelectedKb || isSelectedMouse) KfCyanAccent else KfOutlineSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (device.isMouse && !device.isKeyboard) Icons.Rounded.Mouse else Icons.Rounded.Keyboard,
                                contentDescription = device.name,
                                tint = KfCyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KfTextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                val typeLabel = buildList {
                                    if (device.isKeyboard) add("Keyboard")
                                    if (device.isMouse) add("Mouse")
                                    if (device.hasRelativeMotion) add("Rel-XYZ")
                                    if (device.isExternal) add("External") else add("Internal")
                                }.joinToString(" • ")
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KfTextSecondary
                                )
                            }
                            if (isSelectedKb || isSelectedMouse) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = KfEmeraldConnected, modifier = Modifier.size(20.dp))
                            }
                        }

                        Text(
                            text = "ID: ${device.id} • VID:PID %04x:%04x • Node: %s".format(
                                device.vendorId,
                                device.productId,
                                device.evdevPath ?: "Tap Probe evdev"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = KfTextMuted
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (device.isKeyboard) {
                                OutlinedButton(
                                    onClick = { onSelectPreferredKeyboard(if (isSelectedKb) "" else device.descriptor) },
                                    border = BorderStroke(1.dp, if (isSelectedKb) KfEmeraldConnected else KfCyanAccent.copy(alpha = 0.6f)),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(if (isSelectedKb) "Preferred KB" else "Use as Keyboard", color = if (isSelectedKb) KfEmeraldConnected else KfCyanAccent)
                                }
                            }
                            if (device.isMouse) {
                                OutlinedButton(
                                    onClick = { onSelectPreferredMouse(if (isSelectedMouse) "" else device.descriptor) },
                                    border = BorderStroke(1.dp, if (isSelectedMouse) KfEmeraldConnected else KfCyanAccent.copy(alpha = 0.6f)),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(if (isSelectedMouse) "Preferred Mouse" else "Use as Mouse", color = if (isSelectedMouse) KfEmeraldConnected else KfCyanAccent)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun DiagRow(label: String, value: String, healthy: Boolean) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = KfTextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = if (healthy) KfTextPrimary else KfAmberWarning,
            fontWeight = FontWeight.Bold
        )
    }
}
