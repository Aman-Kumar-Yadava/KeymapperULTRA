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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.model.InstalledAppInfo
import com.example.ui.components.AppIconImage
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
fun AddGamesScreen(
    installedApps: List<InstalledAppInfo>,
    addedPackages: Set<String>,
    isLoading: Boolean,
    onLoadApps: () -> Unit,
    onAddGame: (InstalledAppInfo) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var onlyGames by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (installedApps.isEmpty()) onLoadApps()
    }

    val filtered = remember(installedApps, query, onlyGames) {
        installedApps.filter { app ->
            val matchQuery = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val matchType = !onlyGames || app.isKnownGame
            matchQuery && matchType
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(KfMidnight)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("add_games_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = KfTextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Add Games",
                    style = MaterialTheme.typography.headlineMedium,
                    color = KfTextPrimary
                )
                Text(
                    text = "Select PUBG, COD, Free Fire, or any installed app",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KfTextSecondary
                )
            }
            Surface(
                color = KfPanelElevated,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "${addedPackages.size} Added",
                    style = MaterialTheme.typography.labelMedium,
                    color = KfCyanAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search installed apps or games…", color = KfTextMuted) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = KfCyanAccent)
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = KfCyanAccent,
                unfocusedBorderColor = KfOutlineSubtle,
                focusedContainerColor = KfPanelSurface,
                unfocusedContainerColor = KfPanelSurface,
                focusedTextColor = KfTextPrimary,
                unfocusedTextColor = KfTextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_games_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !onlyGames,
                onClick = { onlyGames = false },
                label = { Text("All Installed (${installedApps.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = KfIndigoPrimary,
                    selectedLabelColor = KfTextPrimary
                ),
                modifier = Modifier.testTag("filter_all_apps_chip")
            )
            FilterChip(
                selected = onlyGames,
                onClick = { onlyGames = true },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.SportsEsports,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Detected Games") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = KfIndigoPrimary,
                    selectedLabelColor = KfTextPrimary
                ),
                modifier = Modifier.testTag("filter_games_only_chip")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isLoading) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                CircularProgressIndicator(color = KfCyanAccent)
            }
        } else if (filtered.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    text = if (onlyGames) {
                        "No auto-detected games found. Switch to \"All Installed\" to pick any app."
                    } else {
                        "No matching apps found."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = KfTextSecondary
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isAdded = app.packageName in addedPackages
                    Surface(
                        color = KfPanelSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isAdded) KfEmeraldConnected.copy(alpha = 0.6f)
                            else if (app.isKnownGame) KfIndigoPrimary.copy(alpha = 0.55f)
                            else KfOutlineSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            AppIconImage(
                                drawable = app.icon,
                                contentDescription = app.label,
                                size = 46.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KfTextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${app.categoryHint} • ${app.packageName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (app.isKnownGame) KfCyanAccent else KfTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (isAdded) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Added",
                                        tint = KfEmeraldConnected,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Added",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KfEmeraldConnected
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { onAddGame(app) },
                                    colors = ButtonDefaults.buttonColors(containerColor = KfIndigoPrimary),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("add_app_btn_${app.packageName}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
