package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ActiveEngineState
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.components.CyberPrimaryButton
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfNavySurface
import com.example.ui.theme.KfOutlineSubtle
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextMuted
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary

@Composable
fun SetupPermissionsScreen(
    status: SystemStatusSnapshot,
    isProbing: Boolean,
    onRefresh: (probeRoot: Boolean) -> Unit,
    onRequestShizuku: () -> Unit,
    onLaunchShizuku: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onContinueReady: () -> Unit,
    onContinueLayoutMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Re-check overlay / Shizuku permissions immediately when returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefresh(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefresh(false)
    }

    val engineReady = status.activeEngine == ActiveEngineState.ROOT_READY ||
        status.activeEngine == ActiveEngineState.SHIZUKU_READY
    val allRequiredReady = engineReady && status.overlayPermissionGranted

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(KfMidnight, KfNavySurface, Color(0xFF0C122B))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 7.5f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, KfIndigoPrimary.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            ) {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_hero_keymapper)
                } else null
                AsyncImage(
                    model = R.drawable.img_hero_keymapper,
                    contentDescription = stringResource(R.string.cd_hero_banner),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(KfMidnight.copy(alpha = 0.92f), Color.Transparent)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    Text(
                        text = "KEYFORGE",
                        style = MaterialTheme.typography.displaySmall,
                        color = KfCyanAccent
                    )
                    Text(
                        text = "Permission & Input Engine Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = KfTextPrimary
                    )
                }
                Surface(
                    onClick = { onRefresh(false) },
                    shape = CircleShape,
                    color = KfMidnight.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, KfCyanAccent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .testTag("setup_recheck_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isProbing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = KfCyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Recheck permissions",
                                tint = KfCyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Live status message strip
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (allRequiredReady) KfEmeraldConnected.copy(alpha = 0.6f)
                    else KfOutlineSubtle
                )
            ) {
                Text(
                    text = status.lastCheckMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (allRequiredReady) KfEmeraldConnected else KfTextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            // STEP 1: Root OR Shizuku
            Text(
                text = "1. INPUT ENGINE (CHOOSE ONE)",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )

            PermissionCard(
                icon = Icons.Rounded.Bolt,
                title = "Shizuku (Non-Root)",
                subtitle = when {
                    status.shizukuPermissionGranted && status.shizukuRunning -> "Connected and authorized"
                    status.shizukuRunning -> "Running — tap Grant to authorize KeyForge"
                    status.shizukuInstalled -> "Installed — open Shizuku and start Wireless Debugging"
                    else -> "Recommended non-root backend (install Shizuku)"
                },
                isGranted = status.shizukuRunning && status.shizukuPermissionGranted,
                badgeText = when {
                    status.shizukuRunning && status.shizukuPermissionGranted -> "ACTIVE"
                    status.shizukuRunning -> "RUNNING"
                    status.shizukuInstalled -> "STOPPED"
                    else -> "NOT FOUND"
                },
                actionLabel = when {
                    status.shizukuRunning && status.shizukuPermissionGranted -> "Authorized"
                    status.shizukuRunning -> "Grant Shizuku"
                    status.shizukuInstalled -> "Open Shizuku"
                    else -> "Recheck"
                },
                onAction = {
                    when {
                        status.shizukuRunning && !status.shizukuPermissionGranted -> onRequestShizuku()
                        status.shizukuInstalled && !status.shizukuRunning -> onLaunchShizuku()
                        else -> onRefresh(false)
                    }
                },
                testTag = "shizuku_permission_button"
            )

            PermissionCard(
                icon = Icons.Rounded.Terminal,
                title = "Root Access (su)",
                subtitle = when {
                    status.rootGranted -> "Superuser shell verified (uid=0)"
                    status.rootAvailable -> "su binary detected — tap Grant Root to test"
                    else -> "Use Magisk / KernelSU if device is rooted"
                },
                isGranted = status.rootGranted,
                badgeText = when {
                    status.rootGranted -> "GRANTED"
                    status.rootAvailable -> "AVAILABLE"
                    else -> "UNAVAILABLE"
                },
                actionLabel = if (status.rootGranted) "Verified" else "Grant Root",
                onAction = { onRefresh(true) },
                testTag = "root_permission_button"
            )

            // STEP 2: Display over other apps
            Text(
                text = "2. FLOATING OVERLAY PERMISSION",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )

            PermissionCard(
                icon = Icons.Rounded.Layers,
                title = "Display Over Other Apps",
                subtitle = if (status.overlayPermissionGranted) {
                    "Granted — floating edit icon will appear over launched games"
                } else {
                    "Required to draw the small in-game edit icon and touch HUD"
                },
                isGranted = status.overlayPermissionGranted,
                badgeText = if (status.overlayPermissionGranted) "GRANTED" else "REQUIRED",
                actionLabel = if (status.overlayPermissionGranted) "Granted" else "Allow Overlay",
                onAction = onOpenOverlaySettings,
                testTag = "overlay_permission_button"
            )

            // STEP 3: Notifications (API 33+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionCard(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Foreground Notification",
                    subtitle = if (status.notificationPermissionGranted) {
                        "Granted — keeps overlay service stable while gaming"
                    } else {
                        "Recommended on Android 13+ for Quick Stop / Edit actions"
                    },
                    isGranted = status.notificationPermissionGranted,
                    badgeText = if (status.notificationPermissionGranted) "GRANTED" else "OPTIONAL",
                    actionLabel = if (status.notificationPermissionGranted) "Granted" else "Allow",
                    onAction = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    testTag = "notification_permission_button"
                )
            }

            // Hardware Peripherals Readout
            Surface(
                color = KfPanelSurface.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, KfOutlineSubtle)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Keyboard,
                            contentDescription = "Keyboard status",
                            tint = if (status.connectedKeyboardName != null) KfEmeraldConnected else KfTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.connectedKeyboardName ?: "No Keyboard",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (status.connectedKeyboardName != null) KfTextPrimary else KfTextMuted,
                            maxLines = 1
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mouse,
                            contentDescription = "Mouse status",
                            tint = if (status.connectedMouseName != null) KfEmeraldConnected else KfTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.connectedMouseName ?: "No Mouse",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (status.connectedMouseName != null) KfTextPrimary else KfTextMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Primary Continue CTA
            CyberPrimaryButton(
                text = if (allRequiredReady) "Continue to Add Games" else "Waiting for Permissions…",
                enabled = allRequiredReady,
                onClick = onContinueReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                testTag = "continue_to_games_button"
            )

            // Explicit honest fallback to configure layouts without pretending Root/Shizuku is active
            TextButton(
                onClick = onContinueLayoutMode,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .height(48.dp)
                    .testTag("continue_layout_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = KfAmberWarning,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Set Up Later — Continue in Layout Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = KfAmberWarning
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    badgeText: String,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    val borderColor = if (isGranted) KfEmeraldConnected.copy(alpha = 0.7f) else KfOutlineSubtle
    Surface(
        color = KfPanelSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isGranted) KfEmeraldConnected.copy(alpha = 0.16f) else KfPanelElevated)
            ) {
                Icon(
                    imageVector = if (isGranted) Icons.Rounded.CheckCircle else icon,
                    contentDescription = title,
                    tint = if (isGranted) KfEmeraldConnected else KfCyanAccent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = KfTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = if (isGranted) KfEmeraldConnected.copy(alpha = 0.18f)
                        else KfIndigoPrimary.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isGranted) KfEmeraldConnected else KfCyanAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KfTextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isGranted) {
                OutlinedButton(
                    onClick = onAction,
                    border = BorderStroke(1.dp, KfEmeraldConnected.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag)
                ) {
                    Text(actionLabel, color = KfEmeraldConnected, style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag)
                ) {
                    Text(actionLabel, color = KfTextPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
