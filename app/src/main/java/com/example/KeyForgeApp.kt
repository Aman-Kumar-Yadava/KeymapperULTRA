package com.example

import android.app.Application
import com.example.data.InstalledAppsRepository
import com.example.data.KeyForgeRepository
import com.example.data.SettingsDataStore
import com.example.data.local.KeyForgeDatabase
import com.example.data.model.MouseControlMode
import com.example.engine.DeviceRegistry
import com.example.engine.GameInputBridge
import com.example.engine.InputDispatcher
import com.example.engine.PrivilegeManager

class AppContainer(application: Application) {
    val database: KeyForgeDatabase = KeyForgeDatabase.getInstance(application)
    val appsRepository: InstalledAppsRepository = InstalledAppsRepository(application)
    val repository: KeyForgeRepository = KeyForgeRepository(database.keyForgeDao(), appsRepository)
    val settingsStore: SettingsDataStore = SettingsDataStore(application)
    val privilegeManager: PrivilegeManager = PrivilegeManager(application)
    val inputDispatcher: InputDispatcher = InputDispatcher(
        privilegeManager = privilegeManager,
        appApkPath = application.applicationInfo.sourceDir.orEmpty()
    )

    @Volatile
    var onMouseModeCallback: ((MouseControlMode) -> Unit)? = null

    val deviceRegistry: DeviceRegistry = DeviceRegistry(
        context = application,
        onDeviceDisconnected = { device ->
            inputBridge.onDeviceDisconnected(device)
            syncDeviceFlags()
        },
        onDeviceConnected = { device ->
            inputBridge.onDeviceConnected(device)
            syncDeviceFlags()
        }
    )

    val inputBridge: GameInputBridge = GameInputBridge(
        privilegeManager = privilegeManager,
        dispatcher = inputDispatcher,
        onMouseModeChanged = { mode -> onMouseModeCallback?.invoke(mode) },
        appContext = application,
        autoMousePathProvider = { deviceRegistry.findBestMouse("")?.evdevPath }
    )

    fun syncDeviceFlags() {
        val list = deviceRegistry.devices.value
        inputBridge.updateConnectionStatus(
            keyboardConnected = list.any { it.isKeyboard },
            mouseConnected = list.any { it.isMouse }
        )
    }
}

class KeyForgeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.deviceRegistry.startMonitoring()
        container.syncDeviceFlags()
    }

    override fun onTerminate() {
        super.onTerminate()
        container.deviceRegistry.stopMonitoring()
        container.inputBridge.stopCapture()
        container.privilegeManager.cleanup()
    }
}
