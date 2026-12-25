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
import com.example.data.model.ComponentType
import com.example.data.model.EnginePreference
import com.example.data.model.GameEntry
import com.example.data.model.InstalledAppInfo
import com.example.data.model.KeyNode
import com.example.data.model.KeymapProfile
import com.example.data.model.NodeColorTag
import com.example.data.model.PresetTemplate
import com.example.data.model.SystemStatusSnapshot
import com.example.engine.PrivilegeManager
import com.example.service.KeymapOverlayService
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
    val privilegeManager: PrivilegeManager
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = settingsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val systemStatus: StateFlow<SystemStatusSnapshot> = privilegeManager.status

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
                    "Root access granted."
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
            if (preferences.value.autoStartOverlayOnLaunch && systemStatus.value.overlayPermissionGranted) {
                KeymapOverlayService.startOverlay(
                    context = context,
                    profileId = game.activeProfileId,
                    gamePackage = game.packageName,
                    gameName = game.displayName
                )
            }
            val launchIntent = repository.appsRepository.getLaunchIntent(game.packageName)
            if (launchIntent != null) {
                runCatching { context.startActivity(launchIntent) }
                    .onFailure {
                        Toast.makeText(context, "Unable to launch ${game.displayName}", Toast.LENGTH_SHORT).show()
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
        _editorState.value = _editorState.value.copy(selectedNodeIndex = index)
    }

    fun toggleAddComponentDialog(open: Boolean) {
        _editorState.value = _editorState.value.copy(isAddComponentDialogOpen = open)
    }

    fun toggleEditorTestMode() {
        _editorState.value = _editorState.value.copy(
            isTestMode = !_editorState.value.isTestMode,
            selectedNodeIndex = null,
            lastTriggeredLabel = null
        )
    }

    fun onEditorKeyTestTriggered(label: String) {
        _editorState.value = _editorState.value.copy(lastTriggeredLabel = label)
    }

    fun addComponent(type: ComponentType) {
        val state = _editorState.value
        val count = state.nodes.size + 1
        val color = when (type) {
            ComponentType.JOYSTICK, ComponentType.FPS_VIEW, ComponentType.FREE_LOOK -> NodeColorTag.CYAN
            ComponentType.MACRO -> NodeColorTag.MAGENTA
            ComponentType.SWIPE, ComponentType.MOUSE_SCROLL -> NodeColorTag.AMBER
            ComponentType.AIM_SCOPE, ComponentType.MOUSE_PICK -> NodeColorTag.EMERALD
            ComponentType.TOUCH -> NodeColorTag.INDIGO
        }
        val radius = when (type) {
            ComponentType.JOYSTICK -> 42f
            ComponentType.FPS_VIEW -> 30f
            else -> 24f
        }
        val defaultLabel = when (type) {
            ComponentType.JOYSTICK -> "WASD"
            ComponentType.FPS_VIEW -> "View"
            ComponentType.FREE_LOOK -> "Eye"
            ComponentType.MOUSE_SCROLL -> "Scroll"
            ComponentType.MOUSE_PICK -> "Pick"
            ComponentType.MACRO -> "Macro"
            ComponentType.SWIPE -> "Swipe"
            ComponentType.AIM_SCOPE -> "Scope"
            ComponentType.TOUCH -> "K$count"
        }
        val offset = ((count % 5) - 2) * 0.04f
        val newNode = KeyNode(
            profileId = state.profileId,
            componentType = type,
            label = defaultLabel,
            hotkeyLabel = if (type == ComponentType.JOYSTICK) "WASD" else if (type == ComponentType.FPS_VIEW) "Mouse-M" else "K$count",
            xRatio = (0.5f + offset).coerceIn(0.15f, 0.85f),
            yRatio = (0.5f + offset).coerceIn(0.18f, 0.82f),
            endXRatio = (0.64f + offset).coerceIn(0.25f, 0.92f),
            endYRatio = (0.45f + offset).coerceIn(0.15f, 0.85f),
            radiusDp = radius,
            colorTag = color
        )
        val updated = state.nodes + newNode
        _editorState.value = state.copy(
            nodes = updated,
            selectedNodeIndex = updated.lastIndex,
            isAddComponentDialogOpen = false,
            hasUnsavedChanges = true
        )
    }

    fun moveNode(index: Int, xRatio: Float, yRatio: Float) {
        val state = _editorState.value
        if (index !in state.nodes.indices) return
        val updated = state.nodes.toMutableList()
        val n = updated[index]
        val dx = xRatio - n.xRatio
        val dy = yRatio - n.yRatio
        updated[index] = n.copy(
            xRatio = xRatio.coerceIn(0.04f, 0.96f),
            yRatio = yRatio.coerceIn(0.06f, 0.94f),
            endXRatio = (n.endXRatio + dx).coerceIn(0.04f, 0.96f),
            endYRatio = (n.endYRatio + dy).coerceIn(0.06f, 0.94f)
        )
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

    fun getAppIcon(packageName: String) = repository.appsRepository.getAppIcon(packageName)

    class Factory(
        private val repository: KeyForgeRepository,
        private val settingsStore: SettingsDataStore,
        private val privilegeManager: PrivilegeManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, settingsStore, privilegeManager) as T
        }
    }
}
