package com.example

import android.app.Application
import com.example.data.InstalledAppsRepository
import com.example.data.KeyForgeRepository
import com.example.data.SettingsDataStore
import com.example.data.local.KeyForgeDatabase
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
    var onMouseModeCallback: ((com.example.data.model.MouseControlMode) -> Unit)? = null

    val inputBridge: GameInputBridge = GameInputBridge(
        privilegeManager = privilegeManager,
        dispatcher = inputDispatcher,
        onMouseModeChanged = { mode -> onMouseModeCallback?.invoke(mode) }
    )
}

class KeyForgeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        super.onTerminate()
        container.inputBridge.stopCapture()
        container.privilegeManager.cleanup()
    }
}
