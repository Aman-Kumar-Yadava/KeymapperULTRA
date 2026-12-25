package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.ComponentType
import com.example.data.model.GameEntry
import com.example.data.model.KeyNode
import com.example.data.model.KeymapProfile
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.NodeColorTag
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.TouchBehaviorType

@Entity(tableName = "games")
data class GameEntryEntity(
    @PrimaryKey val packageName: String,
    val displayName: String,
    val category: String,
    val lastPlayedAt: Long,
    val activeProfileId: Long,
    val isFavorite: Boolean
)

@Entity(
    tableName = "profiles",
    indices = [Index("gamePackageName")]
)
data class KeymapProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val gamePackageName: String,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
    val overlayOpacity: Float,
    val showKeyLabels: Boolean,
    val isActive: Boolean
)

@Entity(
    tableName = "key_nodes",
    foreignKeys = [
        ForeignKey(
            entity = KeymapProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class KeyNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val componentType: String,
    val label: String,
    val hotkeyCode: Int,
    val hotkeyLabel: String,
    val xRatio: Float,
    val yRatio: Float,
    val endXRatio: Float,
    val endYRatio: Float,
    val radiusDp: Float,
    val enabled: Boolean = true,
    val nodeOpacity: Float = 1.0f,
    val touchType: String,
    val crazyTapCps: Int,
    val loopIntervalMs: Int = 80,
    val loopTapDurationMs: Int = 35,
    val loopMaxDurationMs: Int = 0,
    val resetViewFinger: Boolean,
    val resetJoystick: Boolean,
    val switchMouseDisplay: Boolean,
    val colorTag: String,
    val switchMouseHotkey: String,
    val resetViewHotkey: String,
    val mouseDisplayPosition: String,
    val customViewFrame: Boolean,
    val viewFrameLeft: Float = 0.53f,
    val viewFrameTop: Float = 0.14f,
    val viewFrameRight: Float = 0.95f,
    val viewFrameBottom: Float = 0.86f,
    val sensitivityX: Int,
    val sensitivityY: Int,
    val linkSensitivity: Boolean,
    val switchSensitivityHotkey: String,
    val switchSensitivityMode: String,
    val switchedSensitivityX: Int,
    val switchedSensitivityY: Int,
    val onlyReleaseAtEdge: Boolean,
    val releaseDelayMs: Int,
    val pressDelayMs: Int,
    val mouseAcceleration: Float = 0.0f,
    val counterAcceleration: Float,
    val preventViewFreeze: Boolean,
    val smoothAimCurve: Boolean,
    val swipeDurationMs: Int,
    val macroStepsJson: String,
    val configJson: String = ""
)

fun GameEntryEntity.toDomain() = GameEntry(
    packageName = packageName,
    displayName = displayName,
    category = category,
    lastPlayedAt = lastPlayedAt,
    activeProfileId = activeProfileId,
    isFavorite = isFavorite
)

fun GameEntry.toEntity() = GameEntryEntity(
    packageName = packageName,
    displayName = displayName,
    category = category,
    lastPlayedAt = lastPlayedAt,
    activeProfileId = activeProfileId,
    isFavorite = isFavorite
)

fun KeymapProfileEntity.toDomain(nodes: List<KeyNode> = emptyList()) = KeymapProfile(
    id = id,
    gamePackageName = gamePackageName,
    name = name,
    description = description,
    createdAt = createdAt,
    updatedAt = updatedAt,
    overlayOpacity = overlayOpacity,
    showKeyLabels = showKeyLabels,
    isActive = isActive,
    nodes = nodes
)

fun KeymapProfile.toEntity() = KeymapProfileEntity(
    id = id,
    gamePackageName = gamePackageName,
    name = name,
    description = description,
    createdAt = createdAt,
    updatedAt = updatedAt,
    overlayOpacity = overlayOpacity,
    showKeyLabels = showKeyLabels,
    isActive = isActive
)

fun KeyNodeEntity.toDomain() = KeyNode(
    id = id,
    profileId = profileId,
    componentType = runCatching { ComponentType.valueOf(componentType) }.getOrDefault(ComponentType.TOUCH),
    label = label,
    hotkeyCode = hotkeyCode,
    hotkeyLabel = hotkeyLabel,
    xRatio = xRatio,
    yRatio = yRatio,
    endXRatio = endXRatio,
    endYRatio = endYRatio,
    radiusDp = radiusDp,
    enabled = enabled,
    nodeOpacity = nodeOpacity.coerceIn(0.15f, 1.0f),
    touchType = when (touchType) {
        "CRAZY_TAP" -> TouchBehaviorType.LOOP_TAP
        else -> runCatching { TouchBehaviorType.valueOf(touchType) }.getOrDefault(TouchBehaviorType.TAP)
    },
    crazyTapCps = crazyTapCps,
    loopIntervalMs = loopIntervalMs.coerceIn(15, 2000),
    loopTapDurationMs = loopTapDurationMs.coerceIn(10, 500),
    loopMaxDurationMs = loopMaxDurationMs.coerceIn(0, 15000),
    resetViewFinger = resetViewFinger,
    resetJoystick = resetJoystick,
    switchMouseDisplay = switchMouseDisplay,
    colorTag = runCatching { NodeColorTag.valueOf(colorTag) }.getOrDefault(NodeColorTag.INDIGO),
    switchMouseHotkey = switchMouseHotkey,
    resetViewHotkey = resetViewHotkey,
    mouseDisplayPosition = runCatching { MouseDisplayPosition.valueOf(mouseDisplayPosition) }.getOrDefault(MouseDisplayPosition.CENTER),
    customViewFrame = customViewFrame,
    viewFrameLeft = viewFrameLeft.coerceIn(0.05f, 0.90f),
    viewFrameTop = viewFrameTop.coerceIn(0.05f, 0.85f),
    viewFrameRight = viewFrameRight.coerceIn(0.15f, 0.98f),
    viewFrameBottom = viewFrameBottom.coerceIn(0.20f, 0.98f),
    sensitivityX = sensitivityX,
    sensitivityY = sensitivityY,
    linkSensitivity = linkSensitivity,
    switchSensitivityHotkey = switchSensitivityHotkey,
    switchSensitivityMode = runCatching { SensitivitySwitchMode.valueOf(switchSensitivityMode) }.getOrDefault(SensitivitySwitchMode.LONG_PRESS),
    switchedSensitivityX = switchedSensitivityX,
    switchedSensitivityY = switchedSensitivityY,
    onlyReleaseAtEdge = onlyReleaseAtEdge,
    releaseDelayMs = releaseDelayMs,
    pressDelayMs = pressDelayMs,
    mouseAcceleration = mouseAcceleration.coerceIn(0f, 3.0f),
    counterAcceleration = counterAcceleration,
    preventViewFreeze = preventViewFreeze,
    smoothAimCurve = smoothAimCurve,
    swipeDurationMs = swipeDurationMs,
    macroStepsJson = macroStepsJson,
    configJson = configJson
)

fun KeyNode.toEntity(profileIdOverride: Long = profileId) = KeyNodeEntity(
    id = id,
    profileId = profileIdOverride,
    componentType = componentType.name,
    label = label,
    hotkeyCode = hotkeyCode,
    hotkeyLabel = hotkeyLabel,
    xRatio = xRatio,
    yRatio = yRatio,
    endXRatio = endXRatio,
    endYRatio = endYRatio,
    radiusDp = radiusDp,
    enabled = enabled,
    nodeOpacity = nodeOpacity.coerceIn(0.15f, 1.0f),
    touchType = touchType.name,
    crazyTapCps = crazyTapCps,
    loopIntervalMs = loopIntervalMs,
    loopTapDurationMs = loopTapDurationMs,
    loopMaxDurationMs = loopMaxDurationMs,
    resetViewFinger = resetViewFinger,
    resetJoystick = resetJoystick,
    switchMouseDisplay = switchMouseDisplay,
    colorTag = colorTag.name,
    switchMouseHotkey = switchMouseHotkey,
    resetViewHotkey = resetViewHotkey,
    mouseDisplayPosition = mouseDisplayPosition.name,
    customViewFrame = customViewFrame,
    viewFrameLeft = viewFrameLeft.coerceIn(0.05f, 0.90f),
    viewFrameTop = viewFrameTop.coerceIn(0.05f, 0.85f),
    viewFrameRight = viewFrameRight.coerceIn(0.15f, 0.98f),
    viewFrameBottom = viewFrameBottom.coerceIn(0.20f, 0.98f),
    sensitivityX = sensitivityX,
    sensitivityY = sensitivityY,
    linkSensitivity = linkSensitivity,
    switchSensitivityHotkey = switchSensitivityHotkey,
    switchSensitivityMode = switchSensitivityMode.name,
    switchedSensitivityX = switchedSensitivityX,
    switchedSensitivityY = switchedSensitivityY,
    onlyReleaseAtEdge = onlyReleaseAtEdge,
    releaseDelayMs = releaseDelayMs,
    pressDelayMs = pressDelayMs,
    mouseAcceleration = mouseAcceleration.coerceIn(0f, 3.0f),
    counterAcceleration = counterAcceleration,
    preventViewFreeze = preventViewFreeze,
    smoothAimCurve = smoothAimCurve,
    swipeDurationMs = swipeDurationMs,
    macroStepsJson = macroStepsJson,
    configJson = configJson
)
