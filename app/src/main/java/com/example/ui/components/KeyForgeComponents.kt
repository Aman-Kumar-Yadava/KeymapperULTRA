package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.model.ActiveEngineState
import com.example.data.model.NodeColorTag
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.theme.KfAmberDark
import com.example.ui.theme.KfAmberWarning
import com.example.ui.theme.KfCoralError
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfEmeraldDark
import com.example.ui.theme.KfIndigoBright
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMagentaMacro
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary

fun colorForNodeTag(tag: NodeColorTag): Color = when (tag) {
    NodeColorTag.CYAN -> KfCyanAccent
    NodeColorTag.INDIGO -> KfIndigoBright
    NodeColorTag.MAGENTA -> KfMagentaMacro
    NodeColorTag.EMERALD -> KfEmeraldConnected
    NodeColorTag.AMBER -> KfAmberWarning
}

@Composable
fun EngineStatusPill(
    status: SystemStatusSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bgColor, borderColor, text, icon) = when {
        status.activeEngine == ActiveEngineState.ROOT_READY && status.overlayPermissionGranted ->
            Quad(KfEmeraldDark, KfEmeraldConnected, "Root Ready", Icons.Rounded.CheckCircle)
        status.activeEngine == ActiveEngineState.SHIZUKU_READY && status.overlayPermissionGranted ->
            Quad(KfEmeraldDark, KfEmeraldConnected, "Shizuku Ready", Icons.Rounded.CheckCircle)
        status.activeEngine == ActiveEngineState.LAYOUT_ONLY ->
            Quad(KfAmberDark, KfAmberWarning, "Layout Mode", Icons.Rounded.Layers)
        else ->
            Quad(Color(0xFF450A0A), KfCoralError, "Setup Needed", Icons.Rounded.ErrorOutline)
    }

    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.testTag("engine_status_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = borderColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = KfTextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun AppIconImage(
    drawable: Drawable?,
    contentDescription: String,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val bitmap: Bitmap? = remember(drawable) {
        drawable?.let {
            runCatching { it.toBitmap(width = 160, height = 160) }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(16.dp))
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(KfIndigoPrimary, KfPanelElevated)
                    )
                )
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = contentDescription,
                tint = KfTextPrimary,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

@Composable
fun CyberPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentBrush: Brush = Brush.horizontalGradient(listOf(KfIndigoPrimary, KfCyanAccent)),
    testTag: String = "cyber_primary_button"
) {
    val shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(if (enabled) accentBrush else Brush.horizontalGradient(listOf(KfPanelSurface, KfPanelSurface)))
            .border(
                width = 1.dp,
                color = if (enabled) KfCyanAccent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp)
            .testTag(testTag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) KfMidnight else KfTextPrimary.copy(alpha = 0.45f),
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun CyberOutlinedActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
    testTag: String = "cyber_chip"
) {
    val border = if (selected) KfCyanAccent else KfIndigoBright.copy(alpha = 0.6f)
    val bg = if (selected) KfPanelElevated else KfPanelSurface.copy(alpha = 0.9f)
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border),
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = KfTextPrimary
            )
        }
    }
}

@Composable
fun LiveDotIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
    )
}
