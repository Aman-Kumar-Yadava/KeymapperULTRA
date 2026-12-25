package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BattlegroundButtonCatalog
import com.example.data.model.BattlegroundButtonTemplate
import com.example.data.model.ButtonCategory
import com.example.data.model.ComponentType
import com.example.data.model.TouchBehaviorType
import com.example.ui.components.colorForNodeTag
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfIndigoPrimary
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary

private fun iconForTemplate(tmpl: BattlegroundButtonTemplate): ImageVector = when {
    tmpl.defaultTouchType == TouchBehaviorType.LOOP_TAP -> Icons.Rounded.FlashOn
    tmpl.componentType == ComponentType.JOYSTICK -> Icons.Rounded.ControlCamera
    tmpl.componentType == ComponentType.FPS_VIEW -> Icons.Rounded.CenterFocusStrong
    tmpl.componentType == ComponentType.FIRE_VIEW -> Icons.Rounded.MyLocation
    tmpl.componentType == ComponentType.FREE_LOOK -> Icons.Rounded.Visibility
    tmpl.componentType == ComponentType.MOUSE_PICK -> Icons.Rounded.MyLocation
    tmpl.componentType == ComponentType.MOUSE_SCROLL -> Icons.Rounded.Mouse
    tmpl.componentType == ComponentType.SWIPE -> Icons.Rounded.Swipe
    tmpl.componentType == ComponentType.MACRO -> Icons.Rounded.AutoMode
    tmpl.componentType == ComponentType.AIM_SCOPE -> Icons.Rounded.CenterFocusStrong
    else -> Icons.Rounded.TouchApp
}

@Composable
fun AddComponentModal(
    onSelectTemplate: (BattlegroundButtonTemplate) -> Unit,
    onDismiss: () -> Unit
) {
    val frameShape = CutCornerShape(14.dp)
    var selectedCategory by remember { mutableStateOf(ButtonCategory.MOVEMENT) }
    val items = remember(selectedCategory) { BattlegroundButtonCatalog.byCategory(selectedCategory) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.94f)
                .clip(frameShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF5141B4D), Color(0xF50B0F29))
                    )
                )
                .border(2.dp, KfCyanAccent.copy(alpha = 0.85f), frameShape)
                .padding(16.dp)
                .testTag("add_component_modal")
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Spacer(modifier = Modifier.size(48.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Add Control",
                            style = MaterialTheme.typography.headlineSmall,
                            color = KfTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick a category — next input (key/mouse/move) auto-binds",
                            style = MaterialTheme.typography.labelSmall,
                            color = KfCyanAccent,
                            textAlign = TextAlign.Center
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("add_component_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = KfCyanAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Category tabs (Movement / Aim & View / Combat / Loot & Utility / Advanced)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    ButtonCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = {
                                Text(
                                    cat.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KfIndigoPrimary,
                                selectedLabelColor = KfTextPrimary,
                                containerColor = KfPanelSurface,
                                labelColor = KfTextSecondary
                            ),
                            modifier = Modifier.testTag("cat_chip_${cat.name}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp)
                ) {
                    items(items, key = { it.id }) { tmpl ->
                        val accent = colorForNodeTag(tmpl.defaultColor)
                        Surface(
                            color = KfPanelSurface.copy(alpha = 0.92f),
                            shape = CutCornerShape(8.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .height(98.dp)
                                .clickable { onSelectTemplate(tmpl) }
                                .testTag("add_tmpl_${tmpl.id}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(6.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(KfPanelElevated)
                                ) {
                                    Icon(
                                        imageVector = iconForTemplate(tmpl),
                                        contentDescription = tmpl.label,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = tmpl.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KfTextPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tmpl.defaultTouchType.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, KfCyanAccent, Color.Transparent)
                            )
                        )
                )
            }
        }
    }
}
