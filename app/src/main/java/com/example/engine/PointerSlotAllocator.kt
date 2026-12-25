package com.example.engine

/**
 * Mode scope for each allocated virtual touch pointer so mode switches
 * (e.g. VIEW_LOCKED -> CURSOR_VISIBLE) only release pointers owned by the exited mode
 * without interrupting unrelated active controls such as WASD movement.
 */
enum class PointerScope {
    JOYSTICK,
    VIEW_CAMERA,
    GAME_ACTION,
    SWIPE_MACRO
}

data class ActivePointer(
    val slot: Int,
    val ownerKey: String,
    val scope: PointerScope,
    val x: Float,
    val y: Float
)

/**
 * Collision-free, thread-safe allocator for the 10 hardware multitouch slots:
 *   - Slot 0: Dedicated WASD Joystick
 *   - Slot 1: Dedicated FPS View Camera
 *   - Slots 2..8: Dynamic pool for simultaneous buttons & loop taps (no modulo collisions)
 *   - Slot 9: Dedicated Swipe / Macro channel
 */
class PointerSlotAllocator {

    companion object {
        const val MAX_SLOTS = 10
        const val SLOT_JOYSTICK = 0
        const val SLOT_VIEW = 1
        const val DYNAMIC_POOL_START = 2
        const val DYNAMIC_POOL_END = 8
        const val SLOT_SWIPE_MACRO = 9
    }

    private val lock = Any()
    private val slots = arrayOfNulls<ActivePointer>(MAX_SLOTS)
    private val ownerToSlot = HashMap<String, Int>()

    fun acquire(ownerKey: String, scope: PointerScope, x: Float, y: Float): ActivePointer? = synchronized(lock) {
        val existingSlot = ownerToSlot[ownerKey]
        if (existingSlot != null) {
            val updated = ActivePointer(existingSlot, ownerKey, scope, x, y)
            slots[existingSlot] = updated
            return updated
        }

        val targetSlot = when (scope) {
            PointerScope.JOYSTICK -> SLOT_JOYSTICK
            PointerScope.VIEW_CAMERA -> SLOT_VIEW
            PointerScope.SWIPE_MACRO -> if (slots[SLOT_SWIPE_MACRO] == null) SLOT_SWIPE_MACRO else findFreeDynamicSlot()
            PointerScope.GAME_ACTION -> findFreeDynamicSlot()
        } ?: return null

        // If reserved slot was somehow owned by another key, evict its tracking safely
        slots[targetSlot]?.let { previous ->
            ownerToSlot.remove(previous.ownerKey)
        }

        val pointer = ActivePointer(targetSlot, ownerKey, scope, x, y)
        slots[targetSlot] = pointer
        ownerToSlot[ownerKey] = targetSlot
        return pointer
    }

    fun update(ownerKey: String, x: Float, y: Float): ActivePointer? = synchronized(lock) {
        val slot = ownerToSlot[ownerKey] ?: return null
        val cur = slots[slot] ?: return null
        val updated = cur.copy(x = x, y = y)
        slots[slot] = updated
        return updated
    }

    fun release(ownerKey: String): ActivePointer? = synchronized(lock) {
        val slot = ownerToSlot.remove(ownerKey) ?: return null
        val removed = slots[slot]
        slots[slot] = null
        return removed
    }

    fun releaseSlot(slot: Int): ActivePointer? = synchronized(lock) {
        if (slot !in 0 until MAX_SLOTS) return null
        val removed = slots[slot] ?: return null
        slots[slot] = null
        ownerToSlot.remove(removed.ownerKey)
        return removed
    }

    fun releaseByScope(scope: PointerScope): List<ActivePointer> = synchronized(lock) {
        val released = mutableListOf<ActivePointer>()
        for (i in 0 until MAX_SLOTS) {
            val cur = slots[i]
            if (cur != null && cur.scope == scope) {
                slots[i] = null
                ownerToSlot.remove(cur.ownerKey)
                released.add(cur)
            }
        }
        return released
    }

    fun releaseAll(): List<ActivePointer> = synchronized(lock) {
        val released = mutableListOf<ActivePointer>()
        for (i in 0 until MAX_SLOTS) {
            val cur = slots[i]
            if (cur != null) {
                slots[i] = null
                released.add(cur)
            }
        }
        ownerToSlot.clear()
        return released
    }

    fun get(ownerKey: String): ActivePointer? = synchronized(lock) {
        val slot = ownerToSlot[ownerKey] ?: return null
        return slots[slot]
    }

    fun activeCount(): Int = synchronized(lock) {
        var count = 0
        for (i in 0 until MAX_SLOTS) if (slots[i] != null) count++
        count
    }

    fun snapshot(): List<ActivePointer> = synchronized(lock) {
        slots.filterNotNull()
    }

    private fun findFreeDynamicSlot(): Int? {
        for (i in DYNAMIC_POOL_START..DYNAMIC_POOL_END) {
            if (slots[i] == null) return i
        }
        return null
    }
}
