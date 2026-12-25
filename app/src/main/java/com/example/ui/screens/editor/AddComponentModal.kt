package com.example.ui.screens.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ComponentType
import com.example.ui.theme.KfCyanAccent
import com.example.ui.theme.KfIndigoBright
import com.example.ui.theme.KfMidnight
import com.example.ui.theme.KfNavySurface
import com.example.ui.theme.KfPanelElevated
import com.example.ui.theme.KfPanelSurface
import com.example.ui.theme.KfTextPrimary
import com.example.ui.theme.KfTextSecondary

private data class ComponentGridItem(
    val type: ComponentType,
    val icon: ImageVector
)

private val componentItems = listOf(
    ComponentGridItem(ComponentType.TOUCH, Icons.Rounded.TouchApp),
    ComponentGridItem(ComponentType.SWIPE, Icons.Rounded.Swipe),
    ComponentGridItem(ComponentType.MOUSE_SCROLL, Icons.Rounded.Mouse),
    ComponentGridItem(ComponentType.MACRO, Icons.Rounded.AutoMode),
    ComponentGridItem(ComponentType.JOYSTICK, Icons.Rounded.ControlCamera),
    ComponentGridItem(ComponentType.FPS_VIEW, Icons.Rounded.CenterFocusStrong),
    ComponentGridItem(ComponentType.FREE_LOOK, Icons.Rounded.Visibility),
    ComponentGridItem(ComponentType.MOUSE_PICK, Icons.Rounded.MyLocation),
    ComponentGridItem(ComponentType.AIM_SCOPE, Icons.Rounded.CenterFocusStrong)
)

@Composable
fun AddComponentModal(
    onSelect: (ComponentType) -> Unit,
    onDismiss: () -> Unit
) {
    val frameShape = CutCornerShape(14.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.92f)
                .clip(frameShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF5141B4D), Color(0xF50B0F29))
                    )
                )
                .border(2.dp, KfCyanAccent.copy(alpha = 0.85f), frameShape)
                .padding(18.dp)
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
                            text = "Add component",
                            style = MaterialTheme.typography.headlineSmall,
                            color = KfTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select a component to place on keymap",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KfTextSecondary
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

                Spacer(modifier = Modifier.height(14.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                ) {
                    items(componentItems, key = { it.type.name }) { item ->
                        Surface(
                            color = KfPanelSurface.copy(alpha = 0.9f),
                            shape = CutCornerShape(8.dp),
                            border = BorderStroke(1.dp, KfIndigoBright.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .height(86.dp)
                                .clickable { onSelect(item.type) }
                                .testTag("add_comp_${item.type.name}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(KfPanelElevated)
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.type.displayName,
                                        tint = KfCyanAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.type.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KfTextPrimary,
                                    textAlign = TextAlign.Center,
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
