package com.example.ui.screens

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.GameEntry
import com.example.data.model.SystemStatusSnapshot
import com.example.ui.components.AppIconImage
import com.example.ui.components.CyberOutlinedActionChip
import com.example.ui.components.CyberPrimaryButton
import com.example.ui.components.EngineStatusPill
import com.example.ui.components.LiveDotIndicator
import com.example.ui.theme.KfConfigBlue
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfEmeraldConnected
import com.example.ui.theme.KfIndigoBright
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfNavySurface
import com.example.ui.theme.KfOutlineSubtle
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary

@Composable
fun GamesHomeScreen(
    games: List<GameEntry>,
    systemStatus: SystemStatusSnapshot,
    overlayRunning: Boolean,
    getAppIcon: (String) -> Drawable?,
    onOpenSetup: () -> Unit,
    onAddGameClick: () -> Unit,
    onLaunchGame: (GameEntry) -> Unit,
    onEditKeymap: (GameEntry) -> Unit,
    onRemoveGame: (GameEntry) -> Unit,
    onStopOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedIndex by remember(games.size) { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, (games.size - 1).coerceAtLeast(0))
    val selectedGame = games.getOrNull(safeIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1A2358), KfMidnight),
                    radius = 1200f
                )
            )
    ) {
        val isWide = maxWidth >= 600.dp

        // Subtle tactical HUD background diagonal accent
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 64.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(
                    color = Color(0xFF28347A).copy(alpha = 0.14f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(
                    color = Color(0xFF28347A).copy(alpha = 0.14f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top bar matching Reference Screenshot 1 ("Games" + Connected pill)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Games",
                    style = MaterialTheme.typography.displaySmall,
                    color = KfTextPrimary
                )
                EngineStatusPill(
                    status = systemStatus,
                    onClick = onOpenSetup
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // "+ Add Game" action chip + active overlay pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                CyberOutlinedActionChip(
                    text = "Add Game",
                    onClick = onAddGameClick,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add game",
                            tint = KfCyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    testTag = "home_add_game_button"
                )

                AnimatedVisibility(visible = overlayRunning) {
                    Surface(
                        onClick = onStopOverlay,
                        color = KfEmeraldConnected.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, KfEmeraldConnected),
                        modifier = Modifier.testTag("stop_overlay_chip")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            LiveDotIndicator(color = KfEmeraldConnected)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Overlay Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = KfTextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = "Stop overlay",
                                tint = KfEmeraldConnected,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (games.isEmpty()) {
                // Clean inviting empty state
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Surface(
                        color = KfPanelSurface.copy(alpha = 0.92f),
                        shape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 6.dp, bottomStart = 6.dp),
                        border = BorderStroke(1.dp, KfIndigoBright.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(KfConfigBlue.copy(alpha = 0.65f))
                                    .border(1.dp, KfCyanAccent.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SportsEsports,
                                    contentDescription = "Add games",
                                    tint = KfCyanAccent,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "No Games Added Yet",
                                style = MaterialTheme.typography.headlineSmall,
                                color = KfTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Add PUBG, Call of Duty Mobile, Free Fire, or any installed game to launch it with your floating keymap overlay.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = KfTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            CyberPrimaryButton(
                                text = "Choose Games",
                                onClick = onAddGameClick,
                                testTag = "empty_choose_games_button"
                            )
                        }
                    }
                }
            } else {
                // Centered Game Card Carousel matching Screenshot 1
                val listState = rememberLazyListState()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    LazyRow(
                        state = listState,
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        contentPadding = PaddingValues(horizontal = if (isWide) 64.dp else 20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(games, key = { _, g -> g.packageName }) { index, game ->
                            val isSelected = index == safeIndex
                            GameCarouselCard(
                                game = game,
                                icon = getAppIcon(game.packageName),
                                isSelected = isSelected,
                                onSelect = { selectedIndex = index },
                                onEdit = { onEditKeymap(game) },
                                onRemove = { onRemoveGame(game) }
                            )
                        }
                    }
                }

                // Bottom action strip with "Start Game" & "Edit Keymap" directly below carousel
                if (selectedGame != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = "${selectedGame.displayName}  •  ${selectedGame.category}",
                            style = MaterialTheme.typography.labelMedium,
                            color = KfTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CyberOutlinedActionChip(
                                text = "Edit Keymap",
                                onClick = { onEditKeymap(selectedGame) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit keymap",
                                        tint = KfCyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.height(50.dp),
                                testTag = "home_edit_keymap_button"
                            )
                            CyberPrimaryButton(
                                text = "Start Game",
                                onClick = { onLaunchGame(selectedGame) },
                                modifier = Modifier
                                    .width(if (isWide) 220.dp else 184.dp)
                                    .height(50.dp),
                                testTag = "home_start_game_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameCarouselCard(
    game: GameEntry,
    icon: Drawable?,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.0f else 0.86f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "cardScale"
    )

    val cardWidth = if (isSelected) 204.dp else 172.dp
    val cardHeight = if (isSelected) 256.dp else 218.dp
    val borderColor = if (isSelected) KfCyanAccent else KfOutlineSubtle

    Box(
        modifier = Modifier
            .scale(scale)
            .width(cardWidth)
            .height(cardHeight)
            .clip(CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp))
            .background(
                Brush.linearGradient(
                    colors = if (isSelected) listOf(KfConfigBlue, KfPanelElevated, KfNavySurface)
                    else listOf(KfPanelSurface, KfNavySurface)
                )
            )
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp)
            )
            .clickable(onClick = onSelect)
            .testTag("game_card_${game.packageName}")
    ) {
        // Diagonal geometric facet accent mirroring Reference Screenshot 1
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(size.width * 0.42f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height * 0.52f)
                close()
            }
            drawPath(
                path = path,
                color = if (isSelected) KfCyanAccent.copy(alpha = 0.16f)
                else KfIndigoPrimary.copy(alpha = 0.10f)
            )
        }

        // Top actions on selected card
        if (isSelected) {
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
            ) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("card_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${game.displayName} keymap",
                        tint = KfCyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("card_remove_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove ${game.displayName}",
                        tint = KfTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Center icon
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) KfCyanAccent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(22.dp)
                    )
            ) {
                AppIconImage(
                    drawable = icon,
                    contentDescription = game.displayName,
                    size = if (isSelected) 92.dp else 72.dp
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            // Vertical-pip framed title bar matching Screenshot 1
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KfMidnight.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .border(1.dp, if (isSelected) KfIndigoBright else KfOutlineSubtle, RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = game.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = KfTextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
            }
            if (isSelected) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = KfCyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "READY TO LAUNCH",
                        style = MaterialTheme.typography.labelSmall,
                        color = KfCyanAccent
                    )
                }
            }
        }
    }
}
