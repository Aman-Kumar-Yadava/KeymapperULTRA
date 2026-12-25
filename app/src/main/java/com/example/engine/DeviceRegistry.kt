package com.example.engine

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import com.example.data.model.InputDeviceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dynamic external peripheral manager monitoring USB/Bluetooth keyboards, mice,
 * combo dongles, and USB-C hubs via InputManager.InputDeviceListener.
 * Never relies on hardcoded device IDs.
 */
class DeviceRegistry(
    context: Context,
    private val onDeviceDisconnected: (InputDeviceInfo) -> Unit = {},
    private val onDeviceConnected: (InputDeviceInfo) -> Unit = {}
) {
    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val knownDevices = LinkedHashMap<Int, InputDeviceInfo>()

    private val _devices = MutableStateFlow<List<InputDeviceInfo>>(emptyList())
    val devices: StateFlow<List<InputDeviceInfo>> = _devices.asStateFlow()

    @Volatile
    private var evdevPathByName: Map<String, String> = emptyMap()

    @Volatile
    private var grabSupportedByBackend: Boolean = false

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            val info = readDeviceInfo(deviceId) ?: return
            knownDevices[deviceId] = info
            publishSnapshot()
            onDeviceConnected(info)
        }

        override fun onInputDeviceRemoved(deviceId: Int) {
            val removed = knownDevices.remove(deviceId)
            publishSnapshot()
            if (removed != null) {
                onDeviceDisconnected(removed)
            }
        }

        override fun onInputDeviceChanged(deviceId: Int) {
            val info = readDeviceInfo(deviceId)
            if (info != null) {
                knownDevices[deviceId] = info
            } else {
                knownDevices.remove(deviceId)
            }
            publishSnapshot()
        }
    }

    fun startMonitoring() {
        refreshNow()
        runCatching {
            inputManager?.registerInputDeviceListener(listener, mainHandler)
        }
    }

    fun stopMonitoring() {
        runCatching {
            inputManager?.unregisterInputDeviceListener(listener)
        }
    }

    fun updatePrivilegedEvdevMap(geteventPOutput: String?, rootGrabSupported: Boolean) {
        grabSupportedByBackend = rootGrabSupported
        evdevPathByName = parseGeteventP(geteventPOutput)
        refreshNow()
    }

    fun refreshNow(): List<InputDeviceInfo> {
        knownDevices.clear()
        val ids = inputManager?.inputDeviceIds ?: InputDevice.getDeviceIds()
        for (id in ids) {
            val info = readDeviceInfo(id) ?: continue
            knownDevices[id] = info
        }
        return publishSnapshot()
    }

    fun findBestKeyboard(preferredDescriptor: String): InputDeviceInfo? {
        val list = _devices.value.filter { !it.isVirtual && it.isKeyboard }
        if (preferredDescriptor.isNotBlank()) {
            list.firstOrNull { it.descriptor == preferredDescriptor }?.let { return it }
        }
        return list.firstOrNull { it.isExternal } ?: list.firstOrNull()
    }

    fun findBestMouse(preferredDescriptor: String): InputDeviceInfo? {
        val list = _devices.value.filter { !it.isVirtual && it.isMouse }
        if (preferredDescriptor.isNotBlank()) {
            list.firstOrNull { it.descriptor == preferredDescriptor }?.let { return it }
        }
        return list.firstOrNull { it.isExternal } ?: list.firstOrNull()
    }

    private fun readDeviceInfo(deviceId: Int): InputDeviceInfo? {
        val dev = InputDevice.getDevice(deviceId) ?: return null
        val src = dev.sources
        val isKeyboard = (src and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
            dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
        val isMouse = (src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
            (src and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
        val hasRelative = (src and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE ||
            isMouse
        val matchedPath = evdevPathByName[dev.name]
            ?: evdevPathByName.entries.firstOrNull { dev.name.contains(it.key, ignoreCase = true) || it.key.contains(dev.name, ignoreCase = true) }?.value

        return InputDeviceInfo(
            id = dev.id,
            descriptor = dev.descriptor ?: "dev_${dev.vendorId}_${dev.productId}_${dev.name}",
            name = dev.name ?: "Input Device #$deviceId",
            vendorId = dev.vendorId,
            productId = dev.productId,
            isExternal = dev.isExternal,
            isKeyboard = isKeyboard,
            isMouse = isMouse,
            hasRelativeMotion = hasRelative,
            isVirtual = dev.isVirtual,
            evdevPath = matchedPath,
            supportsGrabProbe = grabSupportedByBackend && matchedPath != null
        )
    }

    private fun publishSnapshot(): List<InputDeviceInfo> {
        val sorted = knownDevices.values
            .filter { !it.isVirtual && (it.isKeyboard || it.isMouse) }
            .sortedWith(compareByDescending<InputDeviceInfo> { it.isExternal }.thenBy { it.name })
        _devices.value = sorted
        return sorted
    }

    companion object {
        private val addDeviceRegex = Regex("""add device \d+:\s*(/dev/input/event\d+)""")
        private val nameRegex = Regex("""name:\s*"([^"]+)"""")

        fun parseGeteventP(output: String?): Map<String, String> {
            if (output.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            val relBackedNames = HashSet<String>()
            var currentPath: String? = null
            var currentName: String? = null
            var currentHasRel = false

            fun flushCurrent() {
                val path = currentPath ?: return
                val name = currentName ?: return
                if (!result.containsKey(name) || (currentHasRel && !relBackedNames.contains(name))) {
                    result[name] = path
                    if (currentHasRel) relBackedNames.add(name)
                }
            }

            output.lineSequence().forEach { line ->
                val addMatch = addDeviceRegex.find(line)
                if (addMatch != null) {
                    flushCurrent()
                    currentPath = addMatch.groupValues[1]
                    currentName = null
                    currentHasRel = false
                    return@forEach
                }
                val nameMatch = nameRegex.find(line)
                if (nameMatch != null && currentPath != null) {
                    currentName = nameMatch.groupValues[1].trim()
                    return@forEach
                }
                if (currentPath != null && (line.contains("REL_X") || line.contains("REL_Y") || line.contains("0002 : 0000"))) {
                    currentHasRel = true
                }
            }
            flushCurrent()
            return result
        }
    }
}
