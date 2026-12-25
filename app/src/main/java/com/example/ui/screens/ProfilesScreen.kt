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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PresetTemplates
import com.example.data.model.GameEntry
import com.example.data.model.KeymapProfile
import com.example.data.model.PresetTemplate
import com.example.ui.components.CyberOutlinedActionChip
import com.example.ui.components.colorForNodeTag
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
fun ProfilesScreen(
    games: List<GameEntry>,
    profiles: List<KeymapProfile>,
    onActivateProfile: (KeymapProfile) -> Unit,
    onEditProfile: (KeymapProfile, String) -> Unit,
    onShareProfile: (KeymapProfile) -> Unit,
    onDeleteProfile: (KeymapProfile) -> Unit,
    onApplyTemplate: (PresetTemplate, GameEntry) -> Unit,
    onImportJson: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var pendingTemplate by remember { mutableStateOf<PresetTemplate?>(null) }

    val gameNames = remember(games) { games.associateBy { it.packageName } }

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
                Column {
                    Text(
                        text = "Profiles",
                        style = MaterialTheme.typography.displaySmall,
                        color = KfTextPrimary
                    )
                    Text(
                        text = "Saved layouts, starter presets & JSON sharing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KfTextSecondary
                    )
                }
                CyberOutlinedActionChip(
                    text = "Import",
                    onClick = { showImportDialog = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Import JSON",
                            tint = KfCyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    testTag = "profiles_import_button"
                )
            }
        }

        // Starter Presets
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "STARTER PRESET TEMPLATES",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
        }

        items(PresetTemplates.allTemplates, key = { it.id }) { template ->
            val accent = colorForNodeTag(template.accentTag)
            Surface(
                color = KfPanelSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = template.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KfTextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${template.gameLabel} • ${template.keyCount} controls",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (games.size == 1) onApplyTemplate(template, games.first())
                                else pendingTemplate = template
                            },
                            enabled = games.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("apply_template_${template.id}")
                        ) {
                            Text("Apply", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = template.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = KfTextSecondary
                    )
                }
            }
        }

        // Saved User Profiles
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "SAVED GAME PROFILES (${profiles.size})",
                style = MaterialTheme.typography.labelLarge,
                color = KfCyanAccent
            )
        }

        if (profiles.isEmpty()) {
            item {
                Surface(
                    color = KfPanelSurface.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, KfOutlineSubtle)
                ) {
                    Text(
                        text = "Add a game on the Games screen to automatically generate its first keymap profile.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KfTextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                val gameLabel = gameNames[profile.gamePackageName]?.displayName
                    ?: profile.gamePackageName.substringAfterLast('.')
                Surface(
                    color = KfPanelSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (profile.isActive) KfEmeraldConnected.copy(alpha = 0.75f)
                        else KfOutlineSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KfTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (profile.isActive) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Active profile",
                                        tint = KfEmeraldConnected,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = "$gameLabel • Opacity ${(profile.overlayOpacity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = KfTextMuted,
                                maxLines = 1
                            )
                        }
                        if (!profile.isActive) {
                            TextButton(
                                onClick = { onActivateProfile(profile) },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Use", color = KfCyanAccent)
                            }
                        }
                        IconButton(onClick = { onEditProfile(profile, gameLabel) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit profile", tint = KfCyanAccent, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onShareProfile(profile) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share profile JSON", tint = KfTextPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDeleteProfile(profile) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete profile", tint = KfTextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = KfPanelSurface,
            title = { Text("Import KeyForge Profile JSON", color = KfTextPrimary) },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("Paste exported JSON here…") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetPkg = games.firstOrNull()?.packageName
                        onImportJson(importText, targetPkg)
                        showImportDialog = false
                        importText = ""
                    }
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (pendingTemplate != null) {
        val tmpl = pendingTemplate!!
        AlertDialog(
            onDismissRequest = { pendingTemplate = null },
            containerColor = KfPanelSurface,
            title = { Text("Apply \"${tmpl.title}\" to…", color = KfTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    games.forEach { game ->
                        Surface(
                            onClick = {
                                onApplyTemplate(tmpl, game)
                                pendingTemplate = null
                            },
                            color = KfPanelElevated,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(horizontal = 14.dp)
                            ) {
                                Text(game.displayName, style = MaterialTheme.typography.titleMedium, color = KfTextPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingTemplate = null }) { Text("Cancel") }
            }
        )
    }
}
