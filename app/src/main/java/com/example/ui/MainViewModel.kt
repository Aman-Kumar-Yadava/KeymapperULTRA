package com.example.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.KeyForgeRepository
import com.example.data.SettingsDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.BattlegroundButtonTemplate
import com.example.data.model.CustomCursorStyle
import com.example.data.model.EnginePreference
import com.example.data.model.FireViewConfig
import com.example.data.model.FpsViewConfig
import com.example.data.model.GameEntry
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.InputDeviceInfo
import com.example.data.model.InstalledAppInfo
import com.example.data.model.KeyNode
import com.example.data.model.KeymapProfile
import com.example.data.model.PresetTemplate
import com.example.data.model.SystemStatusSnapshot
import com.example.data.model.resolveControlConfig
import com.example.data.model.withControlConfig
import com.example.data.model.withSyncedAnchor
import com.example.engine.DeviceRegistry
import com.example.engine.GameInputBridge
import com.example.engine.PrivilegeManager
import com.example.service.KeymapOverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EditorUiState(
    val profileId: Long = 0L,
    val gamePackageName: String = "",
    val gameName: String = "Keymap",
    val profileName: String = "Default",
    val nodes: List<KeyNode> = emptyList(),
    val selectedNodeIndex: Int? = null,
    val isConfigPanelOpen: Boolean = false,
    val pendingCaptureNodeIndex: Int? = null,
    val overlayOpacity: Float = 0.72f,
    val showKeyLabels: Boolean = true,
    val isAddComponentDialogOpen: Boolean = false,
    val isTestMode: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val lastTriggeredLabel: String? = null
)

class MainViewModel(
    private val repository: KeyForgeRepository,
    private val settingsStore: SettingsDataStore,
    val privilegeManager: PrivilegeManager,
    private val inputBridge: GameInputBridge,
    private val deviceRegistry: DeviceRegistry? = null
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = settingsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val systemStatus: StateFlow<SystemStatusSnapshot> = privilegeManager.status
    val bridgeDiagnostics: StateFlow<InputBridgeDiagnostics> = inputBridge.diagnostics
    val inputDevices: StateFlow<List<InputDeviceInfo>> =
        deviceRegistry?.devices ?: MutableStateFlow(emptyList())

    val games: StateFlow<List<GameEntry>> = repository.gamesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProfiles: StateFlow<List<KeymapProfile>> = repository.allProfilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val overlayRunning: StateFlow<Boolean> = KeymapOverlayService.isRunning

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _editorState = MutableStateFlow(EditorUiState())
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _isProbingEngine = MutableStateFlow(false)
    val isProbingEngine: StateFlow<Boolean> = _isProbingEngine.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = settingsStore.preferencesFlow.first()
            privilegeManager.refreshStatus(prefs.enginePreference, probeRootInteractive = false)
        }
    }

    fun clearBannerMessage() {
        _statusBannerMessage.value = null
    }

    fun showMessage(msg: String) {
        _statusBannerMessage.value = msg
    }

    fun refreshSystemStatus(probeRoot: Boolean = false) {
        viewModelScope.launch {
            _isProbingEngine.value = true
            val snapshot = privilegeManager.refreshStatus(
                preference = preferences.value.enginePreference,
                probeRootInteractive = probeRoot
            )
            _isProbingEngine.value = false
            if (probeRoot) {
                _statusBannerMessage.value = if (snapshot.rootGranted) {
                    "Root access granted. Live input injection ready."
                } else {
                    "Root access not granted. Try Shizuku or Layout Mode."
                }
            }
        }
    }

    fun requestShizukuPermission() {
        val triggered = privilegeManager.requestShizukuPermission()
        if (!triggered) {
            _statusBannerMessage.value = if (systemStatus.value.shizukuInstalled) {
                "Start the Shizuku service first, then tap Grant Shizuku."
            } else {
                "Shizuku app is not installed on this device."
            }
        }
    }

    fun launchShizukuApp() {
        if (!privilegeManager.launchShizukuApp()) {
            _statusBannerMessage.value = "Shizuku app not found on device."
        }
    }

    fun completeSetup(useLayoutMode: Boolean) {
        viewModelScope.launch {
            if (useLayoutMode) {
                settingsStore.setEnginePreference(EnginePreference.LAYOUT_ONLY)
                privilegeManager.refreshStatus(EnginePreference.LAYOUT_ONLY)
            }
            settingsStore.setSetupCompleted(true)
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            _appsLoading.value = true
            _installedApps.value = repository.appsRepository.loadInstalledApps()
            _appsLoading.value = false
        }
    }

    fun addGame(app: InstalledAppInfo, onAdded: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val profileId = repository.addGameWithDefaultProfile(
                packageName = app.packageName,
                displayName = app.label,
                category = app.categoryHint
            )
            _statusBannerMessage.value = "Added ${app.label} with ${bestPresetTitle(app.packageName)} preset."
            onAdded(profileId)
        }
    }

    private fun bestPresetTitle(pkg: String): String {
        val p = pkg.lowercase()
        return when {
            p.contains("pubg") || p.contains("tencent.ig") || p.contains("bgmi") -> "PUBG/BGMI"
            p.contains("callofduty") || p.contains("codm") -> "COD Mobile"
            else -> "Free Fire"
        }
    }

    fun removeGame(packageName: String) {
        viewModelScope.launch {
            repository.removeGame(packageName)
            _statusBannerMessage.value = "Game removed from KeyForge."
        }
    }

    fun toggleFavorite(game: GameEntry) {
        viewModelScope.launch {
            repository.toggleFavorite(game)
        }
    }

    fun launchGame(context: Context, game: GameEntry) {
        viewModelScope.launch {
            repository.markGameLaunched(game.packageName)
            val launchIntent = repository.appsRepository.getLaunchIntent(game.packageName)
            if (launchIntent != null) {
                val launched = runCatching {
                    context.startActivity(launchIntent)
                    true
                }.onFailure {
                    Toast.makeText(context, "Unable to launch ${game.displayName}", Toast.LENGTH_SHORT).show()
                }.getOrDefault(false)

                if (launched && preferences.value.autoStartOverlayOnLaunch && systemStatus.value.overlayPermissionGranted) {
                    delay(500L)
                    KeymapOverlayService.startOverlay(
                        context = context.applicationContext,
                        profileId = game.activeProfileId,
                        gamePackage = game.packageName,
                        gameName = game.displayName
                    )
                }
            } else {
                _statusBannerMessage.value = "Launch intent unavailable for ${game.displayName}."
            }
        }
    }

    fun stopOverlayService(context: Context) {
        KeymapOverlayService.stopOverlay(context)
        _statusBannerMessage.value = "Floating overlay stopped."
    }

    fun loadEditorForGame(game: GameEntry, onLoaded: () -> Unit) {
        viewModelScope.launch {
            val profile = repository.getProfileWithNodes(game.activeProfileId)
                ?: repository.getActiveProfileForGame(game.packageName)
            if (profile != null) {
                _editorState.value = EditorUiState(
                    profileId = profile.id,
                    gamePackageName = profile.gamePackageName,
                    gameName = game.displayName,
                    profileName = profile.name,
                    nodes = profile.nodes,
                    selectedNodeIndex = null,
                    isConfigPanelOpen = false,
                    pendingCaptureNodeIndex = null,
                    overlayOpacity = profile.overlayOpacity,
                    showKeyLabels = profile.showKeyLabels,
                    isAddComponentDialogOpen = false,
                    isTestMode = false,
                    hasUnsavedChanges = false
                )
                onLoaded()
            } else {
                _statusBannerMessage.value = "No keymap profile found for ${game.displayName}."
            }
        }
    }

    fun loadEditorForProfile(profileId: Long, gameLabel: String, onLoaded: () -> Unit) {
        viewModelScope.launch {
            val profile = repository.getProfileWithNodes(profileId) ?: return@launch
            _editorState.value = EditorUiState(
                profileId = profile.id,
                gamePackageName = profile.gamePackageName,
                gameName = gameLabel,
                profileName = profile.name,
                nodes = profile.nodes,
                selectedNodeIndex = null,
                isConfigPanelOpen = false,
                pendingCaptureNodeIndex = null,
                overlayOpacity = profile.overlayOpacity,
                showKeyLabels = profile.showKeyLabels,
                isAddComponentDialogOpen = false,
                isTestMode = false,
                hasUnsavedChanges = false
            )
            onLoaded()
        }
    }

    fun selectNode(index: Int?) {
        _editorState.value = _editorState.value.copy(
            selectedNodeIndex = index,
            isConfigPanelOpen = if (index == null) false else _editorState.value.isConfigPanelOpen
        )
    }

    fun openNodeSettings(index: Int) {
        _editorState.value = _editorState.value.copy(
            selectedNodeIndex = index,
            isConfigPanelOpen = true
        )
    }

    fun closeNodeSettings() {
        _editorState.value = _editorState.value.copy(isConfigPanelOpen = false)
    }

    fun toggleAddComponentDialog(open: Boolean) {
        _editorState.value = _editorState.value.copy(isAddComponentDialogOpen = open)
    }

    fun toggleEditorTestMode() {
        _editorState.value = _editorState.value.copy(
            isTestMode = !_editorState.value.isTestMode,
            selectedNodeIndex = null,
            isConfigPanelOpen = false,
            lastTriggeredLabel = null
        )
    }

    fun onEditorKeyTestTriggered(label: String) {
        _editorState.value = _editorState.value.copy(lastTriggeredLabel = label)
    }

    /**
     * Adds a battleground button from the categorized picker and immediately triggers
     * live Keyboard/Mouse capture for the newly added button!
     */
    fun addBattlegroundTemplate(tmpl: BattlegroundButtonTemplate) {
        val state = _editorState.value
        val starterMacroJson = if (tmpl.componentType == com.example.data.model.ComponentType.MACRO) {
            com.example.data.model.MacroStepCodec.defaultStarterMacro(tmpl.defaultX, tmpl.defaultY)
        } else {
            "[]"
        }
        val newNode = KeyNode(
            profileId = state.profileId,
            componentType = tmpl.componentType,
            label = tmpl.label,
            hotkeyCode = tmpl.defaultHotkeyCode,
            hotkeyLabel = tmpl.defaultHotkeyLabel,
            xRatio = tmpl.defaultX,
            yRatio = tmpl.defaultY,
            endXRatio = (tmpl.defaultX + 0.18f).coerceAtMost(0.94f),
            endYRatio = tmpl.defaultY,
            radiusDp = tmpl.defaultRadiusDp,
            touchType = tmpl.defaultTouchType,
            colorTag = tmpl.defaultColor,
            swipeDurationMs = 180,
            swipeSpeed = 1.0f,
            swipeSensitivity = 1.0f,
            macroStepsJson = starterMacroJson,
            switchMouseDisplay = tmpl.componentType == com.example.data.model.ComponentType.FPS_VIEW ||
                tmpl.componentType == com.example.data.model.ComponentType.FIRE_VIEW ||
                tmpl.componentType == com.example.data.model.ComponentType.MOUSE_PICK ||
                tmpl.label == "Backpack" || tmpl.label == "Map"
        )
        val updated = state.nodes + newNode
        val newIndex = updated.lastIndex
        _editorState.value = state.copy(
            nodes = updated,
            selectedNodeIndex = newIndex,
            isConfigPanelOpen = false,
            pendingCaptureNodeIndex = if (tmpl.componentType == com.example.data.model.ComponentType.JOYSTICK) null else newIndex,
            isAddComponentDialogOpen = false,
            hasUnsavedChanges = true
        )
    }

    fun addEmptyNodeAt(xRatio: Float, yRatio: Float) {
        val state = _editorState.value
        val newNode = KeyNode(
            profileId = state.profileId,
            componentType = com.example.data.model.ComponentType.TOUCH,
            label = "Key",
            hotkeyCode = 0,
            hotkeyLabel = "Unset",
            xRatio = xRatio.coerceIn(0.04f, 0.96f),
            yRatio = yRatio.coerceIn(0.06f, 0.94f),
            radiusDp = 24f,
            touchType = com.example.data.model.TouchBehaviorType.TAP,
            colorTag = com.example.data.model.NodeColorTag.CYAN
        )
        val updated = state.nodes + newNode
        val newIndex = updated.lastIndex
        _editorState.value = state.copy(
            nodes = updated,
            selectedNodeIndex = newIndex,
            isConfigPanelOpen = false,
            pendingCaptureNodeIndex = newIndex,
            isAddComponentDialogOpen = false,
            hasUnsavedChanges = true
        )
    }

    fun bindCapturedHotkey(index: Int, code: Int, label: String) {
        updateNode(index) { node ->
            when (val cfg = node.resolveControlConfig()) {
                is FpsViewConfig -> node.withControlConfig(
                    cfg.copy(inputBindingCode = code, inputBindingLabel = label)
                )
                is FireViewConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.SwipeConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.MacroConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.TapConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.HoldConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.RepeatedTapConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                is com.example.data.model.MousePickConfig -> node.withControlConfig(
                    cfg.copy(mouseButtonCode = code, mouseButtonLabel = label)
                )
                is com.example.data.model.AimScopeConfig -> node.withControlConfig(
                    cfg.copy(hotkeyCode = code, hotkeyLabel = label)
                )
                else -> node.copy(hotkeyCode = code, hotkeyLabel = label, configJson = "")
            }
        }
        _editorState.value = _editorState.value.copy(pendingCaptureNodeIndex = null)
        _statusBannerMessage.value = "Bound \"$label\" to control."
    }

    fun dismissAutoCapture() {
        _editorState.value = _editorState.value.copy(pendingCaptureNodeIndex = null)
    }

    fun moveNode(index: Int, xRatio: Float, yRatio: Float) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val updated = state.nodes.toMutableList()
        updated[index] = updated[index].withSyncedAnchor(
            newXRatio = xRatio,
            newYRatio = yRatio,
            shiftSwipeEnd = false
        )
        _editorState.value = state.copy(nodes = updated, hasUnsavedChanges = true)
    }

    fun moveSwipeEnd(index: Int, endXRatio: Float, endYRatio: Float) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val n = state.nodes[index]
        val ex = endXRatio.coerceIn(0.03f, 0.97f)
        val ey = endYRatio.coerceIn(0.05f, 0.95f)
        val updatedNode = when (val cfg = n.resolveControlConfig()) {
            is com.example.data.model.SwipeConfig -> n.withControlConfig(
                cfg.copy(endXRatio = ex, endYRatio = ey)
            )
            else -> n.copy(endXRatio = ex, endYRatio = ey)
        }
        val updated = state.nodes.toMutableList()
        updated[index] = updatedNode
        _editorState.value = state.copy(nodes = updated, hasUnsavedChanges = true)
    }

    fun moveMacroStepPoint(
        nodeIndex: Int,
        stepIndex: Int,
        isEnd: Boolean,
        xRatio: Float,
        yRatio: Float
    ) {
        val state = _editorState.value
        if (nodeIndex !in state.nodes.indices) return
        val n = state.nodes[nodeIndex]
        val cfg = n.resolveControlConfig() as? com.example.data.model.MacroConfig ?: return
        val steps = com.example.data.model.MacroStepCodec.parse(cfg.stepsJson).toMutableList()
        if (stepIndex !in steps.indices) return
        val cur = steps[stepIndex]
        val nx = xRatio.coerceIn(0.03f, 0.97f)
        val ny = yRatio.coerceIn(0.05f, 0.95f)
        steps[stepIndex] = if (isEnd) {
            cur.copy(endXRatio = nx, endYRatio = ny)
        } else {
            cur.copy(xRatio = nx, yRatio = ny)
        }
        val updated = state.nodes.toMutableList()
        updated[nodeIndex] = n.withControlConfig(
            cfg.copy(stepsJson = com.example.data.model.MacroStepCodec.encode(steps))
        )
        _editorState.value = state.copy(nodes = updated, hasUnsavedChanges = true)
    }

    fun resizeNode(index: Int, radiusDp: Float) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val updated = state.nodes.toMutableList()
        updated[index] = updated[index].copy(radiusDp = radiusDp.coerceIn(18f, 76f))
        _editorState.value = state.copy(nodes = updated, hasUnsavedChanges = true)
    }

    fun updateNode(index: Int, transform: (KeyNode) -> KeyNode) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val updated = state.nodes.toMutableList()
        updated[index] = transform(updated[index])
        _editorState.value = state.copy(nodes = updated, hasUnsavedChanges = true)
    }

    fun deleteNode(index: Int) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val updated = state.nodes.toMutableList().apply { removeAt(index) }
        _editorState.value = state.copy(
            nodes = updated,
            selectedNodeIndex = null,
            isConfigPanelOpen = false,
            hasUnsavedChanges = true
        )
    }

    fun setEditorOpacity(opacity: Float) {
        _editorState.value = _editorState.value.copy(
            overlayOpacity = opacity.coerceIn(0.15f, 1.0f),
            hasUnsavedChanges = true
        )
    }

    fun saveEditorChanges(onSaved: () -> Unit = {}) {
        val state = _editorState.value
        if (state.profileId <= 0L) return
        viewModelScope.launch {
            repository.saveProfileNodes(
                profileId = state.profileId,
                nodes = state.nodes,
                overlayOpacity = state.overlayOpacity,
                showKeyLabels = state.showKeyLabels
            )
            _editorState.value = state.copy(hasUnsavedChanges = false)
            _statusBannerMessage.value = "Keymap saved (${state.nodes.size} controls)."
            onSaved()
        }
    }

    fun exportEditorProfileJson(onJsonReady: (String, String) -> Unit) {
        val state = _editorState.value
        viewModelScope.launch {
            repository.saveProfileNodes(state.profileId, state.nodes, state.overlayOpacity, state.showKeyLabels)
            repository.exportProfileJson(state.profileId)
                .onSuccess { json -> onJsonReady(state.profileName, json) }
                .onFailure { _statusBannerMessage.value = "Export failed: ${it.message}" }
        }
    }

    fun exportProfileJsonById(profile: KeymapProfile, onJsonReady: (String, String) -> Unit) {
        viewModelScope.launch {
            repository.exportProfileJson(profile.id)
                .onSuccess { json -> onJsonReady(profile.name, json) }
                .onFailure { _statusBannerMessage.value = "Export failed: ${it.message}" }
        }
    }

    fun importProfileJson(json: String, targetPackageName: String?, onSuccess: (Long) -> Unit = {}) {
        viewModelScope.launch {
            repository.importProfileJson(json, targetPackageName)
                .onSuccess { id ->
                    _statusBannerMessage.value = "Profile imported successfully."
                    if (_editorState.value.profileId > 0L) {
                        val imported = repository.getProfileWithNodes(id)
                        if (imported != null) {
                            _editorState.value = _editorState.value.copy(
                                nodes = imported.nodes,
                                overlayOpacity = imported.overlayOpacity,
                                selectedNodeIndex = null,
                                isConfigPanelOpen = false,
                                hasUnsavedChanges = true
                            )
                        }
                    }
                    onSuccess(id)
                }
                .onFailure {
                    _statusBannerMessage.value = "Invalid keymap JSON format."
                }
        }
    }

    fun applyTemplateToGame(template: PresetTemplate, game: GameEntry) {
        viewModelScope.launch {
            val newId = repository.createProfileFromTemplate(game.packageName, template)
            repository.setActiveProfile(game.packageName, newId)
            _statusBannerMessage.value = "Applied \"${template.title}\" to ${game.displayName}."
        }
    }

    fun activateProfile(profile: KeymapProfile) {
        viewModelScope.launch {
            repository.setActiveProfile(profile.gamePackageName, profile.id)
            _statusBannerMessage.value = "Activated profile \"${profile.name}\"."
        }
    }

    fun deleteProfile(profile: KeymapProfile) {
        viewModelScope.launch {
            repository.deleteProfile(profile.id)
            _statusBannerMessage.value = "Deleted \"${profile.name}\"."
        }
    }

    fun shareJsonIntent(context: Context, title: String, json: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "KeyForge Profile: $title")
            putExtra(Intent.EXTRA_TEXT, json)
        }
        context.startActivity(Intent.createChooser(intent, "Share Keymap Profile"))
    }

    // Settings updates
    fun setEnginePreference(pref: EnginePreference) {
        viewModelScope.launch {
            settingsStore.setEnginePreference(pref)
            privilegeManager.refreshStatus(pref, probeRootInteractive = pref == EnginePreference.ROOT)
        }
    }

    fun setDefaultOpacity(opacity: Float) {
        viewModelScope.launch { settingsStore.setDefaultOpacity(opacity) }
    }

    fun setBubbleSize(sizeDp: Float) {
        viewModelScope.launch { settingsStore.setBubbleSize(sizeDp) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHapticsEnabled(enabled) }
    }

    fun setShowRipples(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowTouchRipples(enabled) }
    }

    fun setAutoStartOverlay(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoStartOverlay(enabled) }
    }

    fun setHighPolling(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHighPollingMode(enabled) }
    }

    fun setHideMousePointerInViewMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setHideMousePointerInViewMode(enabled)
            inputBridge.setHidePointerInViewMode(enabled)
        }
    }

    fun setMouseModeToggleHotkey(code: Int, label: String) {
        viewModelScope.launch {
            settingsStore.setMouseModeToggleHotkey(code, label)
            _statusBannerMessage.value = "Mouse Mode Changer hotkey set to \"$label\"."
        }
    }

    fun setEnableEvdevCapture(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setEnableEvdevCapture(enabled) }
    }

    fun setCustomCursorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setCustomCursorEnabled(enabled)
            syncCursorPrefsNow(preferences.value.copy(customCursorEnabled = enabled))
        }
    }

    fun setCustomCursorStyle(style: CustomCursorStyle) {
        viewModelScope.launch { settingsStore.setCustomCursorStyle(style) }
    }

    fun setCustomCursorSize(sizeDp: Float) {
        viewModelScope.launch { settingsStore.setCustomCursorSize(sizeDp) }
    }

    fun setCustomCursorColor(hex: String) {
        viewModelScope.launch { settingsStore.setCustomCursorColor(hex) }
    }

    fun setPreventDuplicateCursors(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setPreventDuplicateCursors(enabled)
            syncCursorPrefsNow(preferences.value.copy(preventDuplicateCursors = enabled))
        }
    }

    fun setCustomCursorSpeed(speed: Float) {
        viewModelScope.launch {
            settingsStore.setCustomCursorSpeed(speed)
            syncCursorPrefsNow(preferences.value.copy(customCursorSpeed = speed))
        }
    }

    fun setCustomCursorStartPosition(xRatio: Float, yRatio: Float) {
        viewModelScope.launch {
            settingsStore.setCustomCursorStartPosition(xRatio, yRatio)
            syncCursorPrefsNow(
                preferences.value.copy(
                    customCursorStartXRatio = xRatio,
                    customCursorStartYRatio = yRatio
                )
            )
        }
    }

    private fun syncCursorPrefsNow(prefs: AppPreferences) {
        inputBridge.updateCursorPreferences(
            customCursorEnabled = prefs.customCursorEnabled,
            preventDuplicateCursors = prefs.preventDuplicateCursors,
            cursorSpeed = prefs.customCursorSpeed,
            startXRatio = prefs.customCursorStartXRatio,
            startYRatio = prefs.customCursorStartYRatio
        )
    }

    fun refreshInputDevices(probeEvdev: Boolean = false) {
        viewModelScope.launch {
            val registry = deviceRegistry ?: return@launch
            if (probeEvdev) {
                val raw = withContext(Dispatchers.IO) { privilegeManager.probeEvdevDevices() }
                val rootReady = privilegeManager.status.value.rootGranted
                registry.updatePrivilegedEvdevMap(raw, rootReady)
                _statusBannerMessage.value = if (raw != null) {
                    "Scanned /dev/input/event* nodes."
                } else {
                    "Listed Android InputDevices (enable Root/Shizuku for evdev paths)."
                }
            } else {
                registry.refreshNow()
            }
            val list = registry.devices.value
            inputBridge.updateConnectionStatus(
                keyboardConnected = list.any { it.isKeyboard },
                mouseConnected = list.any { it.isMouse }
            )
            applyDeviceFilters(preferences.value)
        }
    }

    fun setPreferredKeyboard(descriptor: String) {
        viewModelScope.launch {
            settingsStore.setPreferredKeyboard(descriptor)
            val kbPath = deviceRegistry?.findBestKeyboard(descriptor)?.evdevPath
            val mousePath = preferences.value.preferredMouseDescriptor
                .takeIf { it.isNotBlank() }
                ?.let { deviceRegistry?.findBestMouse(it)?.evdevPath }
            inputBridge.updateDeviceFilters(
                if (descriptor.isBlank()) null else kbPath,
                mousePath
            )
            _statusBannerMessage.value = if (descriptor.isBlank()) {
                "Keyboard selection set to Auto (all connected)."
            } else {
                "Preferred keyboard updated."
            }
        }
    }

    fun setPreferredMouse(descriptor: String) {
        viewModelScope.launch {
            settingsStore.setPreferredMouse(descriptor)
            val kbPath = preferences.value.preferredKeyboardDescriptor
                .takeIf { it.isNotBlank() }
                ?.let { deviceRegistry?.findBestKeyboard(it)?.evdevPath }
            val mousePath = deviceRegistry?.findBestMouse(descriptor)?.evdevPath
            inputBridge.updateDeviceFilters(
                kbPath,
                if (descriptor.isBlank()) null else mousePath
            )
            _statusBannerMessage.value = if (descriptor.isBlank()) {
                "Mouse selection set to Auto (all connected)."
            } else {
                "Preferred mouse updated."
            }
        }
    }

    private fun applyDeviceFilters(prefs: AppPreferences) {
        val kbPath = prefs.preferredKeyboardDescriptor
            .takeIf { it.isNotBlank() }
            ?.let { deviceRegistry?.findBestKeyboard(it)?.evdevPath }
        val mousePath = prefs.preferredMouseDescriptor
            .takeIf { it.isNotBlank() }
            ?.let { deviceRegistry?.findBestMouse(it)?.evdevPath }
        inputBridge.updateDeviceFilters(kbPath, mousePath)
    }

    fun safeReleaseAllPointers() {
        inputBridge.safeReleaseAllPointers()
        _statusBannerMessage.value = "Released all active virtual touch pointers."
    }

    fun getAppIcon(packageName: String) = repository.appsRepository.getAppIcon(packageName)

    class Factory(
        private val repository: KeyForgeRepository,
        private val settingsStore: SettingsDataStore,
        private val privilegeManager: PrivilegeManager,
        private val inputBridge: GameInputBridge,
        private val deviceRegistry: DeviceRegistry? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, settingsStore, privilegeManager, inputBridge, deviceRegistry) as T
        }
    }
}
