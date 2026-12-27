package com.microute.android.data

import android.content.Context
import com.microute.android.model.CapturePresets
import com.microute.android.model.MicDeviceKey

/**
 * Lightweight local preference store (no network, no backups) remembering the user's
 * last chosen mic, enabled app-preset categories, and whether MicRoute started a split
 * BT SCO virtual call (so Reset only stops SCO that MicRoute started).
 */
class MicRoutePrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLastSelectedKey(): MicDeviceKey? {
        if (!prefs.contains(KEY_DEVICE_TYPE)) return null
        val type = prefs.getInt(KEY_DEVICE_TYPE, -1)
        if (type <= 0) return null
        val address = prefs.getString(KEY_DEVICE_ADDR, "").orEmpty()
        return MicDeviceKey(type = type, address = address)
    }

    fun saveLastSelectedKey(key: MicDeviceKey) {
        prefs.edit()
            .putInt(KEY_DEVICE_TYPE, key.type)
            .putString(KEY_DEVICE_ADDR, key.address)
            .apply()
    }

    fun getLastSelectedLabel(): String? = prefs.getString(KEY_DEVICE_LABEL, null)

    fun saveLastSelected(key: MicDeviceKey, label: String, isBtSplit: Boolean) {
        prefs.edit()
            .putInt(KEY_DEVICE_TYPE, key.type)
            .putString(KEY_DEVICE_ADDR, key.address)
            .putString(KEY_DEVICE_LABEL, label)
            .putBoolean(KEY_LAST_IS_BT_SPLIT, isBtSplit)
            .apply()
    }

    fun isLastBtSplit(): Boolean = prefs.getBoolean(KEY_LAST_IS_BT_SPLIT, false)

    fun isBtSplitActive(): Boolean = prefs.getBoolean(KEY_BT_SPLIT_ACTIVE, false)

    fun setBtSplitActive(active: Boolean) {
        prefs.edit().putBoolean(KEY_BT_SPLIT_ACTIVE, active).apply()
    }

    fun getEnabledPresets(): Set<Int> {
        val raw = prefs.getString(KEY_ENABLED_PRESETS, null)
            ?: return CapturePresets.DEFAULT_ENABLED
        val parsed = raw.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in CapturePresets.ALL }
            .toSet()
        return if (parsed.isEmpty()) CapturePresets.DEFAULT_ENABLED else parsed
    }

    fun saveEnabledPresets(presets: Set<Int>) {
        val clean = presets.filter { it in CapturePresets.ALL }.toSortedSet()
        if (clean.isEmpty()) return
        prefs.edit()
            .putString(KEY_ENABLED_PRESETS, clean.joinToString(","))
            .apply()
    }

    fun isRouteExpectedActive(): Boolean = prefs.getBoolean(KEY_ROUTE_EXPECTED, false)

    fun setRouteExpectedActive(active: Boolean) {
        prefs.edit().putBoolean(KEY_ROUTE_EXPECTED, active).apply()
    }

    companion object {
        private const val PREFS_NAME = "microute_prefs"
        private const val KEY_DEVICE_TYPE = "last_device_type"
        private const val KEY_DEVICE_ADDR = "last_device_addr"
        private const val KEY_DEVICE_LABEL = "last_device_label"
        private const val KEY_LAST_IS_BT_SPLIT = "last_is_bt_split"
        private const val KEY_BT_SPLIT_ACTIVE = "bt_split_active"
        private const val KEY_ENABLED_PRESETS = "enabled_presets"
        private const val KEY_ROUTE_EXPECTED = "route_expected_active"
    }
}
