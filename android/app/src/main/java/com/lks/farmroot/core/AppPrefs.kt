package com.lks.farmroot.core

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import java.security.MessageDigest
import java.util.UUID

class AppPrefs(context: Context) {
    private val appCtx = context.applicationContext
    private val bootPrefs: SharedPreferences = run {
        val dpCtx = appCtx.createDeviceProtectedStorageContext()
        dpCtx.getSharedPreferences("farm_root_boot", Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedCePrefs: SharedPreferences? = null

    private fun cePrefsOrNull(): SharedPreferences? {
        cachedCePrefs?.let { return it }
        return try {
            val um = appCtx.getSystemService(Context.USER_SERVICE) as? UserManager
            if (um != null && !um.isUserUnlocked) return null
            appCtx.getSharedPreferences("farm_root_prefs", Context.MODE_PRIVATE).also {
                cachedCePrefs = it
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun ce(): SharedPreferences = cePrefsOrNull() ?: bootPrefs

    var role: DeviceRole
        get() = DeviceRole.fromId((cePrefsOrNull()?.getString("role", null)) ?: bootPrefs.getString("role", DeviceRole.UNSET.id))
        set(value) {
            cePrefsOrNull()?.edit()?.putString("role", value.id)?.apply()
            bootPrefs.edit().putString("role", value.id).apply()
        }

    var onboardingDone: Boolean
        get() = cePrefsOrNull()?.getBoolean("onboarding_done", false) ?: bootPrefs.getBoolean("onboarding_done", false)
        set(value) {
            cePrefsOrNull()?.edit()?.putBoolean("onboarding_done", value)?.apply()
            bootPrefs.edit().putBoolean("onboarding_done", value).apply()
        }

    var transport: TransportType
        get() = TransportType.fromId(ce().getString("transport", TransportType.BLUETOOTH.id))
        set(value) { ce().edit().putString("transport", value.id).apply() }

    var passwordKey: String
        get() = ce().getString("password_key", "") ?: ""
        set(value) { ce().edit().putString("password_key", value).apply() }

    fun setRawPassword(raw: String) {
        passwordKey = if (raw.isEmpty()) "" else sha256("farmroot:$raw")
    }

    fun hasPassword(): Boolean = passwordKey.isNotEmpty()

    var wifiHost: String
        get() = ce().getString("wifi_host", "") ?: ""
        set(value) { ce().edit().putString("wifi_host", value.trim()).apply() }

    var wifiPort: Int
        get() = ce().getInt("wifi_port", 30310)
        set(value) { ce().edit().putInt("wifi_port", value.coerceIn(1024, 65535)).apply() }

    var btDeviceAddress: String
        get() = ce().getString("bt_address", "") ?: ""
        set(value) { ce().edit().putString("bt_address", value).apply() }

    var btDeviceName: String
        get() = ce().getString("bt_name", "") ?: ""
        set(value) { ce().edit().putString("bt_name", value).apply() }

    var themeId: String
        get() = ce().getString("theme_id", "theme-cream") ?: "theme-cream"
        set(value) { ce().edit().putString("theme_id", value).apply() }

    var hapticEnabled: Boolean
        get() = ce().getBoolean("haptic_enabled", true)
        set(value) { ce().edit().putBoolean("haptic_enabled", value).apply() }

    var hapticIntensity: Int
        get() = ce().getInt("haptic_intensity", 70)
        set(value) { ce().edit().putInt("haptic_intensity", value.coerceIn(0, 100)).apply() }

    var powerSave: Boolean
        get() = ce().getBoolean("power_save", false)
        set(value) { ce().edit().putBoolean("power_save", value).apply() }

    var alogsEnabled: Boolean
        get() = ce().getBoolean("alogs_enabled", false)
        set(value) { ce().edit().putBoolean("alogs_enabled", value).apply() }

    var language: AppLanguage
        get() = AppLanguage.fromCode(ce().getString("language", "RU"))
        set(value) { ce().edit().putString("language", value.code).apply() }

    var notifySystemEnabled: Boolean
        get() = ce().getBoolean("notify_system_enabled", true)
        set(value) { ce().edit().putBoolean("notify_system_enabled", value).apply() }

    var bootAutostartEnabled: Boolean
        get() = cePrefsOrNull()?.getBoolean("boot_autostart_enabled", true) ?: bootPrefs.getBoolean("boot_autostart_enabled", true)
        set(value) {
            cePrefsOrNull()?.edit()?.putBoolean("boot_autostart_enabled", value)?.apply()
            bootPrefs.edit().putBoolean("boot_autostart_enabled", value).apply()
        }

    var bootAutostartDelaySec: Int
        get() = cePrefsOrNull()?.getInt("boot_autostart_delay_sec", 10) ?: bootPrefs.getInt("boot_autostart_delay_sec", 10)
        set(value) {
            val v = value.coerceIn(3, 300)
            cePrefsOrNull()?.edit()?.putInt("boot_autostart_delay_sec", v)?.apply()
            bootPrefs.edit().putInt("boot_autostart_delay_sec", v).apply()
        }

    var osBrainMode: OsBrainMode
        get() = OsBrainMode.fromId(
            cePrefsOrNull()?.getString("os_brain_mode", null)
                ?: bootPrefs.getString("os_brain_mode", OsBrainMode.AUTO.id)
        )
        set(value) {
            cePrefsOrNull()?.edit()?.putString("os_brain_mode", value.id)?.apply()
            bootPrefs.edit().putString("os_brain_mode", value.id).apply()
        }

    fun effectiveOsBrain(): OsBrainMode = when (osBrainMode) {
        OsBrainMode.AOSP -> OsBrainMode.AOSP
        OsBrainMode.COLOROS -> OsBrainMode.COLOROS
        OsBrainMode.AUTO -> RomOptimizer.recommendedOsBrain()
    }

    fun isColorOsBrain(): Boolean = effectiveOsBrain() == OsBrainMode.COLOROS

    fun isAospBrain(): Boolean = effectiveOsBrain() == OsBrainMode.AOSP

    var scriptManuallyStopped: Boolean
        get() = ce().getBoolean("script_manually_stopped", false)
        set(value) {
            cePrefsOrNull()?.edit()?.putBoolean("script_manually_stopped", value)?.apply()
            bootPrefs.edit().putBoolean("script_manually_stopped", value).apply()
        }

    var lastBootIdHandled: String
        get() = bootPrefs.getString("last_boot_id_handled", "") ?: ""
        set(value) { bootPrefs.edit().putString("last_boot_id_handled", value).apply() }

    var lastSeenEventId: Long
        get() = ce().getLong("last_seen_event_id", 0L)
        set(value) { ce().edit().putLong("last_seen_event_id", value).apply() }

    var lastSeenAdminEventId: Long
        get() = ce().getLong("last_seen_admin_event_id", 0L)
        set(value) { ce().edit().putLong("last_seen_admin_event_id", value).apply() }

    val localDeviceId: String
        get() {
            val existing = ce().getString("local_device_id", null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString().replace("-", "").take(16)
            ce().edit().putString("local_device_id", created).apply()
            return created
        }

    fun getTrustedAdminKeys(): Set<String> =
        ce().getStringSet("trusted_admin_keys", emptySet())?.toSet() ?: emptySet()

    fun isAdminKeyTrusted(key: String): Boolean {
        if (key.isBlank()) return false
        return getTrustedAdminKeys().contains(key)
    }

    fun addTrustedAdminKey(key: String) {
        if (key.isBlank()) return
        val next = getTrustedAdminKeys().toMutableSet()
        next.add(key)
        ce().edit().putStringSet("trusted_admin_keys", next).apply()
    }

    fun removeTrustedAdminKey(key: String) {
        if (key.isBlank()) return
        val next = getTrustedAdminKeys().toMutableSet()
        if (next.remove(key)) {
            ce().edit().putStringSet("trusted_admin_keys", next).apply()
        }
    }

    fun isChannelAppEnabled(channelId: String): Boolean {
        val p = ce()
        if (channelId == NotificationHelper.CH_INFO && !p.contains("ch_enabled_$channelId") && p.contains("ch_enabled_farm_info")) {
            val legacy = p.getBoolean("ch_enabled_farm_info", true)
            p.edit().putBoolean("ch_enabled_$channelId", legacy).apply()
            return legacy
        }
        return p.getBoolean("ch_enabled_$channelId", true)
    }

    fun setChannelAppEnabled(channelId: String, enabled: Boolean) {
        ce().edit().putBoolean("ch_enabled_$channelId", enabled).apply()
    }

    fun syncBootPrefsSnapshot() {
        val ceP = cePrefsOrNull() ?: return
        bootPrefs.edit()
            .putString("role", DeviceRole.fromId(ceP.getString("role", DeviceRole.UNSET.id)).id)
            .putString("os_brain_mode", OsBrainMode.fromId(ceP.getString("os_brain_mode", OsBrainMode.AUTO.id)).id)
            .putBoolean("onboarding_done", ceP.getBoolean("onboarding_done", false))
            .putBoolean("boot_autostart_enabled", ceP.getBoolean("boot_autostart_enabled", true))
            .putInt("boot_autostart_delay_sec", ceP.getInt("boot_autostart_delay_sec", 10))
            .apply()
    }

    fun readBootOsBrainMode(): OsBrainMode =
        OsBrainMode.fromId(
            bootPrefs.getString(
                "os_brain_mode",
                cePrefsOrNull()?.getString("os_brain_mode", OsBrainMode.AUTO.id) ?: OsBrainMode.AUTO.id
            )
        )

    fun readBootEffectiveOsBrain(): OsBrainMode = when (readBootOsBrainMode()) {
        OsBrainMode.AOSP -> OsBrainMode.AOSP
        OsBrainMode.COLOROS -> OsBrainMode.COLOROS
        OsBrainMode.AUTO -> RomOptimizer.recommendedOsBrain()
    }

    fun readBootRole(): DeviceRole =
        DeviceRole.fromId(bootPrefs.getString("role", cePrefsOrNull()?.getString("role", DeviceRole.UNSET.id) ?: DeviceRole.UNSET.id))

    fun readBootOnboardingDone(): Boolean =
        bootPrefs.getBoolean("onboarding_done", cePrefsOrNull()?.getBoolean("onboarding_done", false) ?: false)

    fun readBootAutostartEnabled(): Boolean =
        bootPrefs.getBoolean("boot_autostart_enabled", cePrefsOrNull()?.getBoolean("boot_autostart_enabled", true) ?: true)

    fun readBootAutostartDelaySec(): Int =
        bootPrefs.getInt("boot_autostart_delay_sec", cePrefsOrNull()?.getInt("boot_autostart_delay_sec", 10) ?: 10)

    companion object {
        fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

