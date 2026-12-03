package com.lks.farmroot.core

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.util.UUID

class AppPrefs(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs: SharedPreferences =
        appCtx.getSharedPreferences("farm_root_prefs", Context.MODE_PRIVATE)
    private val bootPrefs: SharedPreferences = run {
        val dpCtx = appCtx.createDeviceProtectedStorageContext()
        dpCtx.getSharedPreferences("farm_root_boot", Context.MODE_PRIVATE)
    }

    var role: DeviceRole
        get() = DeviceRole.fromId(prefs.getString("role", DeviceRole.UNSET.id))
        set(value) {
            prefs.edit().putString("role", value.id).apply()
            bootPrefs.edit().putString("role", value.id).apply()
        }

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit().putBoolean("onboarding_done", value).apply()

    var transport: TransportType
        get() = TransportType.fromId(prefs.getString("transport", TransportType.BLUETOOTH.id))
        set(value) = prefs.edit().putString("transport", value.id).apply()

    var passwordKey: String
        get() = prefs.getString("password_key", "") ?: ""
        set(value) = prefs.edit().putString("password_key", value).apply()

    fun setRawPassword(raw: String) {
        passwordKey = if (raw.isEmpty()) "" else sha256("farmroot:$raw")
    }

    fun hasPassword(): Boolean = passwordKey.isNotEmpty()

    var wifiHost: String
        get() = prefs.getString("wifi_host", "") ?: ""
        set(value) = prefs.edit().putString("wifi_host", value.trim()).apply()

    var wifiPort: Int
        get() = prefs.getInt("wifi_port", 30310)
        set(value) = prefs.edit().putInt("wifi_port", value.coerceIn(1024, 65535)).apply()

    var btDeviceAddress: String
        get() = prefs.getString("bt_address", "") ?: ""
        set(value) = prefs.edit().putString("bt_address", value).apply()

    var btDeviceName: String
        get() = prefs.getString("bt_name", "") ?: ""
        set(value) = prefs.edit().putString("bt_name", value).apply()

    var themeId: String
        get() = prefs.getString("theme_id", "theme-cream") ?: "theme-cream"
        set(value) = prefs.edit().putString("theme_id", value).apply()

    var hapticEnabled: Boolean
        get() = prefs.getBoolean("haptic_enabled", true)
        set(value) = prefs.edit().putBoolean("haptic_enabled", value).apply()

    var hapticIntensity: Int
        get() = prefs.getInt("haptic_intensity", 70)
        set(value) = prefs.edit().putInt("haptic_intensity", value.coerceIn(0, 100)).apply()

    var powerSave: Boolean
        get() = prefs.getBoolean("power_save", false)
        set(value) = prefs.edit().putBoolean("power_save", value).apply()

    var alogsEnabled: Boolean
        get() = prefs.getBoolean("alogs_enabled", false)
        set(value) = prefs.edit().putBoolean("alogs_enabled", value).apply()

    var language: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString("language", "RU"))
        set(value) = prefs.edit().putString("language", value.code).apply()

    var notifySystemEnabled: Boolean
        get() = prefs.getBoolean("notify_system_enabled", true)
        set(value) = prefs.edit().putBoolean("notify_system_enabled", value).apply()

    var bootAutostartEnabled: Boolean
        get() = prefs.getBoolean("boot_autostart_enabled", true)
        set(value) {
            prefs.edit().putBoolean("boot_autostart_enabled", value).apply()
            bootPrefs.edit().putBoolean("boot_autostart_enabled", value).apply()
        }

    var bootAutostartDelaySec: Int
        get() = prefs.getInt("boot_autostart_delay_sec", 10)
        set(value) {
            val v = value.coerceIn(3, 300)
            prefs.edit().putInt("boot_autostart_delay_sec", v).apply()
            bootPrefs.edit().putInt("boot_autostart_delay_sec", v).apply()
        }

    var lastSeenEventId: Long
        get() = prefs.getLong("last_seen_event_id", 0L)
        set(value) = prefs.edit().putLong("last_seen_event_id", value).apply()

    var lastSeenAdminEventId: Long
        get() = prefs.getLong("last_seen_admin_event_id", 0L)
        set(value) = prefs.edit().putLong("last_seen_admin_event_id", value).apply()

    val localDeviceId: String
        get() {
            val existing = prefs.getString("local_device_id", null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit().putString("local_device_id", created).apply()
            return created
        }

    fun getTrustedAdminKeys(): Set<String> =
        prefs.getStringSet("trusted_admin_keys", emptySet())?.toSet() ?: emptySet()

    fun isAdminKeyTrusted(key: String): Boolean {
        if (key.isBlank()) return false
        return getTrustedAdminKeys().contains(key)
    }

    fun addTrustedAdminKey(key: String) {
        if (key.isBlank()) return
        val next = getTrustedAdminKeys().toMutableSet()
        next.add(key)
        prefs.edit().putStringSet("trusted_admin_keys", next).apply()
    }

    fun removeTrustedAdminKey(key: String) {
        if (key.isBlank()) return
        val next = getTrustedAdminKeys().toMutableSet()
        if (next.remove(key)) {
            prefs.edit().putStringSet("trusted_admin_keys", next).apply()
        }
    }

    fun isChannelAppEnabled(channelId: String): Boolean {
        if (channelId == NotificationHelper.CH_INFO && !prefs.contains("ch_enabled_$channelId") && prefs.contains("ch_enabled_farm_info")) {
            val legacy = prefs.getBoolean("ch_enabled_farm_info", true)
            prefs.edit().putBoolean("ch_enabled_$channelId", legacy).apply()
            return legacy
        }
        return prefs.getBoolean("ch_enabled_$channelId", true)
    }

    fun setChannelAppEnabled(channelId: String, enabled: Boolean) {
        prefs.edit().putBoolean("ch_enabled_$channelId", enabled).apply()
    }

    fun readBootRole(): DeviceRole =
        DeviceRole.fromId(bootPrefs.getString("role", role.id))

    fun readBootAutostartEnabled(): Boolean =
        bootPrefs.getBoolean("boot_autostart_enabled", true)

    fun readBootAutostartDelaySec(): Int =
        bootPrefs.getInt("boot_autostart_delay_sec", 10)

    companion object {
        fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

