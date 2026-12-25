package com.example.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.InputDevice
import androidx.core.content.ContextCompat
import com.example.data.model.ActiveEngineState
import com.example.data.model.EnginePreference
import com.example.data.model.SystemStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.lang.reflect.Method

class PrivilegeManager(private val context: Context) {

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val REQUEST_CODE_SHIZUKU = 4107
    }

    private val _status = MutableStateFlow(SystemStatusSnapshot())
    val status: StateFlow<SystemStatusSnapshot> = _status.asStateFlow()

    private var rootProcess: Process? = null
    private var rootWriter: OutputStreamWriter? = null

    private var shizukuShellProcess: Process? = null
    private var shizukuWriter: OutputStreamWriter? = null

    private var currentPreference: EnginePreference = EnginePreference.AUTO

    private val shizukuNewProcessMethod: Method? by lazy {
        runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatusSync(currentPreference, "Shizuku binder connected.")
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        closeShizukuShell()
        refreshStatusSync(currentPreference, "Shizuku binder disconnected.")
    }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                val msg = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    "Shizuku permission granted."
                } else {
                    "Shizuku permission denied."
                }
                refreshStatusSync(currentPreference, msg)
            }
        }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
            Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        }
    }

    fun cleanup() {
        runCatching {
            Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
            Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        }
        closeRootShell()
        closeShizukuShell()
    }

    suspend fun refreshStatus(
        preference: EnginePreference = currentPreference,
        probeRootInteractive: Boolean = false
    ): SystemStatusSnapshot = withContext(Dispatchers.IO) {
        currentPreference = preference
        val overlayGranted = Settings.canDrawOverlays(context)
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val shizukuInstalled = isPackageInstalled(SHIZUKU_PACKAGE)
        val shizukuRunning = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuPerm = if (shizukuRunning) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }

        val rootBinaryFound = checkSuBinaryExists()
        val rootGranted = if (probeRootInteractive || (_status.value.rootGranted && rootBinaryFound)) {
            verifyRootShell()
        } else {
            false
        }

        val (keyboardName, mouseName) = detectHardwarePeripherals()

        val activeEngine = resolveActiveEngine(
            preference = preference,
            rootGranted = rootGranted,
            shizukuInstalled = shizukuInstalled,
            shizukuRunning = shizukuRunning,
            shizukuPerm = shizukuPerm
        )

        val summary = when (activeEngine) {
            ActiveEngineState.ROOT_READY -> "Root shell verified. Live evdev capture & injection ready."
            ActiveEngineState.SHIZUKU_READY -> "Shizuku authorized. Live ADB-shell input injection ready."
            ActiveEngineState.SHIZUKU_PERMISSION_NEEDED -> "Shizuku is running. Tap Grant Shizuku to authorize."
            ActiveEngineState.SHIZUKU_NOT_RUNNING -> "Shizuku app detected. Start Shizuku via Wireless Debugging."
            ActiveEngineState.LAYOUT_ONLY -> "Layout Mode active. Map controls freely; enable Root/Shizuku for live in-game input."
            ActiveEngineState.UNAVAILABLE -> if (rootBinaryFound) {
                "Root binary detected. Tap Grant Root or start Shizuku."
            } else {
                "Grant Root or Shizuku for live touch injection, or enter Layout Mode."
            }
        }

        SystemStatusSnapshot(
            rootAvailable = rootBinaryFound,
            rootGranted = rootGranted,
            shizukuInstalled = shizukuInstalled,
            shizukuRunning = shizukuRunning,
            shizukuPermissionGranted = shizukuPerm,
            overlayPermissionGranted = overlayGranted,
            notificationPermissionGranted = notifGranted,
            connectedKeyboardName = keyboardName,
            connectedMouseName = mouseName,
            activeEngine = activeEngine,
            lastCheckMessage = summary
        ).also { _status.value = it }
    }

    private fun refreshStatusSync(preference: EnginePreference, message: String) {
        val prev = _status.value
        val shizukuRunning = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuPerm = if (shizukuRunning) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }
        val activeEngine = resolveActiveEngine(
            preference = preference,
            rootGranted = prev.rootGranted,
            shizukuInstalled = isPackageInstalled(SHIZUKU_PACKAGE),
            shizukuRunning = shizukuRunning,
            shizukuPerm = shizukuPerm
        )
        _status.value = prev.copy(
            shizukuInstalled = isPackageInstalled(SHIZUKU_PACKAGE),
            shizukuRunning = shizukuRunning,
            shizukuPermissionGranted = shizukuPerm,
            overlayPermissionGranted = Settings.canDrawOverlays(context),
            activeEngine = activeEngine,
            lastCheckMessage = message
        )
    }

    private fun resolveActiveEngine(
        preference: EnginePreference,
        rootGranted: Boolean,
        shizukuInstalled: Boolean,
        shizukuRunning: Boolean,
        shizukuPerm: Boolean
    ): ActiveEngineState {
        return when (preference) {
            EnginePreference.LAYOUT_ONLY -> ActiveEngineState.LAYOUT_ONLY
            EnginePreference.ROOT -> if (rootGranted) ActiveEngineState.ROOT_READY else ActiveEngineState.UNAVAILABLE
            EnginePreference.SHIZUKU -> when {
                shizukuRunning && shizukuPerm -> ActiveEngineState.SHIZUKU_READY
                shizukuRunning -> ActiveEngineState.SHIZUKU_PERMISSION_NEEDED
                shizukuInstalled -> ActiveEngineState.SHIZUKU_NOT_RUNNING
                else -> ActiveEngineState.UNAVAILABLE
            }
            EnginePreference.AUTO -> when {
                rootGranted -> ActiveEngineState.ROOT_READY
                shizukuRunning && shizukuPerm -> ActiveEngineState.SHIZUKU_READY
                shizukuRunning -> ActiveEngineState.SHIZUKU_PERMISSION_NEEDED
                shizukuInstalled -> ActiveEngineState.SHIZUKU_NOT_RUNNING
                else -> ActiveEngineState.UNAVAILABLE
            }
        }
    }

    suspend fun requestRootAccess(): Boolean {
        val snapshot = refreshStatus(currentPreference, probeRootInteractive = true)
        return snapshot.rootGranted
    }

    fun requestShizukuPermission(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshStatusSync(currentPreference, "Shizuku already authorized.")
                return true
            }
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        }.getOrDefault(false)
    }

    fun launchShizukuApp(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openOverlayPermissionSettings(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Opens a streaming privileged process (used for `getevent -l` live capture)
     * through whichever backend is active: Root (`su`) OR Shizuku (`adb shell`).
     */
    fun openPrivilegedStreamProcess(shellCommand: String): Process? {
        return when (_status.value.activeEngine) {
            ActiveEngineState.ROOT_READY -> {
                runCatching {
                    ProcessBuilder("su", "-c", shellCommand).redirectErrorStream(true).start()
                }.getOrNull()
            }
            ActiveEngineState.SHIZUKU_READY -> {
                openShizukuProcess(arrayOf("sh", "-c", shellCommand))
            }
            else -> null
        }
    }

    /**
     * Queries Linux input node paths and names via `getevent -p` without hardcoded IDs.
     */
    fun probeEvdevDevices(): String? {
        return readPrivilegedCommandOutput("getevent -p", timeoutMs = 2000L)
    }

    /**
     * Honestly reports whether exclusive mouse grabbing (to suppress OS cursor while
     * keeping the fullscreen game focused) is available on the active privilege backend.
     * Note: Shizuku (UID 2000) is blocked by SELinux from exclusive cursor suppression on
     * most modern Android ROMs, so we warn honestly rather than faking pointer hiding.
     */
    fun evaluatePointerGrabStatus(hidePointerRequested: Boolean): com.example.data.model.PointerGrabStatus {
        if (!hidePointerRequested) return com.example.data.model.PointerGrabStatus.DISABLED_BY_USER
        return when (_status.value.activeEngine) {
            ActiveEngineState.ROOT_READY -> com.example.data.model.PointerGrabStatus.ACTIVE_ROOT_GRAB
            ActiveEngineState.SHIZUKU_READY -> com.example.data.model.PointerGrabStatus.UNAVAILABLE_SHIZUKU
            else -> com.example.data.model.PointerGrabStatus.UNAVAILABLE_PERMISSION
        }
    }

    /**
     * Executes a shell command over a persistent Root or Shizuku shell pipe.
     */
    @Synchronized
    fun executePrivilegedCommand(command: String): Boolean {
        return when (_status.value.activeEngine) {
            ActiveEngineState.ROOT_READY -> executeRootCommand(command)
            ActiveEngineState.SHIZUKU_READY -> executeShizukuShellCommand(command)
            else -> false
        }
    }

    /**
     * Runs a short one-shot privileged shell command and returns its stdout (used to query
     * the current foreground app package via `dumpsys` without interfering with the input pipe).
     */
    fun readPrivilegedCommandOutput(command: String, timeoutMs: Long = 1500L): String? {
        val proc = when (_status.value.activeEngine) {
            ActiveEngineState.ROOT_READY -> {
                runCatching {
                    ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
                }.getOrNull()
            }
            ActiveEngineState.SHIZUKU_READY -> {
                openShizukuProcess(arrayOf("sh", "-c", command))
            }
            else -> null
        } ?: return null

        return runCatching {
            val sb = StringBuilder()
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                while (reader.ready()) {
                    val line = reader.readLine() ?: break
                    sb.append(line).append('\n')
                }
                val exited = runCatching {
                    proc.exitValue()
                    true
                }.getOrDefault(false)
                if (exited) {
                    while (reader.ready()) {
                        val line = reader.readLine() ?: break
                        sb.append(line).append('\n')
                    }
                    break
                }
                Thread.sleep(25L)
            }
            runCatching { reader.close() }
            runCatching { proc.destroy() }
            sb.toString().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    @Synchronized
    fun executeRootCommand(command: String): Boolean {
        if (!_status.value.rootGranted) return false
        return runCatching {
            val writer = ensureRootWriter() ?: return false
            writer.write(command)
            writer.write("\n")
            writer.flush()
            true
        }.getOrElse {
            closeRootShell()
            false
        }
    }

    @Synchronized
    private fun executeShizukuShellCommand(command: String): Boolean {
        return runCatching {
            val writer = ensureShizukuWriter()
            if (writer != null) {
                writer.write(command)
                writer.write("\n")
                writer.flush()
                true
            } else {
                // One-shot fallback via Shizuku newProcess
                val proc = openShizukuProcess(arrayOf("sh", "-c", command)) ?: return false
                proc.waitFor() == 0
            }
        }.getOrElse {
            closeShizukuShell()
            false
        }
    }

    private fun openShizukuProcess(args: Array<String>): Process? {
        val m = shizukuNewProcessMethod ?: return null
        return runCatching {
            m.invoke(null, args, null, null) as? Process
        }.getOrNull()
    }

    private fun ensureRootWriter(): OutputStreamWriter? {
        val existing = rootProcess
        if (existing != null && runCatching { existing.exitValue() }.isFailure) {
            return rootWriter
        }
        return runCatching {
            val proc = Runtime.getRuntime().exec("su")
            rootProcess = proc
            OutputStreamWriter(proc.outputStream).also { rootWriter = it }
        }.getOrNull()
    }

    private fun ensureShizukuWriter(): OutputStreamWriter? {
        val existing = shizukuShellProcess
        if (existing != null && runCatching { existing.exitValue() }.isFailure) {
            return shizukuWriter
        }
        return runCatching {
            val proc = openShizukuProcess(arrayOf("sh")) ?: return null
            shizukuShellProcess = proc
            OutputStreamWriter(proc.outputStream).also { shizukuWriter = it }
        }.getOrNull()
    }

    private fun closeRootShell() {
        runCatching { rootWriter?.close() }
        runCatching { rootProcess?.destroy() }
        rootWriter = null
        rootProcess = null
    }

    private fun closeShizukuShell() {
        runCatching { shizukuWriter?.close() }
        runCatching { shizukuShellProcess?.destroy() }
        shizukuWriter = null
        shizukuShellProcess = null
    }

    private fun verifyRootShell(): Boolean {
        return runCatching {
            val proc = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val output = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            val finished = proc.waitFor()
            finished == 0 && output.contains("uid=0")
        }.getOrDefault(false)
    }

    private fun checkSuBinaryExists(): Boolean {
        val commonPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/sd/xbin/su",
            "/data/local/su",
            "/data/local/bin/su",
            "/data/local/xbin/su",
            "/su/bin/su",
            "/magisk/.core/bin/su"
        )
        if (commonPaths.any { File(it).exists() }) return true
        return runCatching {
            val proc = ProcessBuilder("which", "su").start()
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor() == 0 && out.trim().isNotEmpty()
        }.getOrDefault(false)
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    private fun detectHardwarePeripherals(): Pair<String?, String?> {
        var keyboard: String? = null
        var mouse: String? = null
        val im = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        val ids = im?.inputDeviceIds ?: InputDevice.getDeviceIds()
        for (id in ids) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.isVirtual) continue
            val src = dev.sources
            if (keyboard == null &&
                (src and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
                dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            ) {
                keyboard = dev.name
            }
            if (mouse == null &&
                ((src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
                    (src and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE)
            ) {
                mouse = dev.name
            }
        }
        return keyboard to mouse
    }
}
