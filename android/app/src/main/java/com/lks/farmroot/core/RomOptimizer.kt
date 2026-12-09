package com.lks.farmroot.core

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import java.io.BufferedReader
import java.io.InputStreamReader

object RomOptimizer {

    @Volatile
    private var cachedImei: String? = null
    @Volatile
    private var cachedRomProfile: RomProfile? = null
    @Volatile
    private var cachedSimText: String? = null
    @Volatile
    private var simTextCachedAtMs: Long = 0L

    private fun getProp(key: String): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("getprop", key))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readLine() }
            proc.destroy()
            out?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    fun detect(): RomProfile {
        cachedRomProfile?.let { return it }
        val manu = Build.MANUFACTURER.orEmpty().trim()
        val brand = Build.BRAND.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val display = Build.DISPLAY.orEmpty().trim()
        val sdk = Build.VERSION.SDK_INT
        val rel = Build.VERSION.RELEASE.orEmpty().trim()

        val rising = getProp("ro.rising.version")
        val lineage = getProp("ro.lineage.version")
        val oplus = getProp("ro.build.version.opporom").ifEmpty { getProp("ro.oplus.display.version") }
        val miui = getProp("ro.miui.ui.version.name")
        val vivoOs = getProp("ro.vivo.os.version")
        val transsionOs = getProp("ro.os.version").ifEmpty { getProp("ro.tr.os.version") }

        val rawMarket = sequenceOf(
            "ro.product.marketname",
            "ro.vendor.oplus.market.name",
            "ro.product.odm.marketname",
            "ro.product.vendor.marketname",
            "ro.oppo.market.name",
            "ro.config.marketing_name"
        ).map { getProp(it) }.firstOrNull { it.isNotBlank() }.orEmpty()

        val baseDevice = when {
            rawMarket.isNotBlank() && !rawMarket.equals(model, ignoreCase = true) -> {
                if (rawMarket.contains(manu, ignoreCase = true)) rawMarket else "$manu $rawMarket"
            }
            model.contains(manu, ignoreCase = true) -> model
            else -> "$manu $model"
        }.replace(Regex("\\s+"), " ").trim()

        val regionRaw = sequenceOf(
            "ro.boot.hwc",
            "ro.boot.hwcountry",
            "ro.boot.country",
            "ro.vendor.oplus.regionmark",
            "ro.product.locale.region"
        ).map { getProp(it) }.firstOrNull { it.isNotBlank() && it.length <= 8 }.orEmpty().uppercase()
        val marketingName = if (regionRaw.isNotEmpty() && !baseDevice.contains("($regionRaw)")) {
            "$baseDevice ($regionRaw)"
        } else {
            baseDevice
        }

        val (family, isAosp) = when {
            rising.isNotEmpty() || display.contains("rising", true) -> "RisingOS" to true
            lineage.isNotEmpty() || display.contains("lineage", true) -> "LineageOS" to true
            oplus.isNotEmpty() || manu.contains("oppo", true) || manu.contains("oneplus", true) || manu.contains("realme", true) ->
                "ColorOS / Oplus" to false
            miui.isNotEmpty() || manu.contains("xiaomi", true) || manu.contains("poco", true) || manu.contains("redmi", true) ->
                "MIUI / Xiaomi" to false
            vivoOs.isNotEmpty() || manu.contains("vivo", true) || manu.contains("iqoo", true) ->
                "OriginOS / FuntouchOS" to false
            transsionOs.isNotEmpty() || manu.contains("infinix", true) || manu.contains("tecno", true) || manu.contains("itel", true) ->
                "XOS / HiOS" to false
            manu.contains("samsung", true) -> "One UI" to false
            else -> "AOSP / Stock" to true
        }

        val fullRomLine = "$marketingName · $family · API $sdk"

        val tipsRu = buildList {
            when {
                family.contains("ColorOS") -> {
                    add("ColorOS: отключите оптимизацию батареи и разрешите автозапуск в фоне.")
                    add("ColorOS: закрепите FARM-ROOT в недавних (иконка замка), чтобы не рвался Bluetooth/Wi-Fi.")
                    add("ColorOS 15–17: отключите «Приостанавливать работу неиспользуемого приложения».")
                }
                family.contains("MIUI") -> {
                    add("MIUI: включите «Автозапуск» в Безопасности и режим «Без ограничений» для батареи.")
                    add("MIUI: закрепите Termux и FARM-ROOT в списке недавних приложений.")
                }
                family.contains("OriginOS") -> {
                    add("OriginOS: включите «Высокое энергопотребление в фоне» и Autostart в iManager.")
                }
                family.contains("XOS") || family.contains("HiOS") -> {
                    add("XOS/HiOS: добавьте FARM-ROOT в белый список Phone Master / AutoStart.")
                }
                else -> {
                    add("AOSP/RisingOS: отключите ограничение батареи («Без ограничений») для стабильной службы.")
                    if (sdk >= 35) add("Android 15/16+: проверьте разрешение на фоновую работу и уведомления.")
                }
            }
        }

        val tipsEn = buildList {
            when {
                family.contains("ColorOS") -> {
                    add("ColorOS: disable battery optimization and allow background autostart.")
                    add("ColorOS: lock FARM-ROOT in Recents so Bluetooth/Wi-Fi stays alive.")
                    add("ColorOS 15–17: disable 'Pause app activity if unused'.")
                }
                family.contains("MIUI") -> {
                    add("MIUI: enable Autostart in Security and set Battery saver to 'No restrictions'.")
                    add("MIUI: lock Termux and FARM-ROOT in Recents.")
                }
                family.contains("OriginOS") -> {
                    add("OriginOS: enable Background High Power Usage and Autostart in iManager.")
                }
                family.contains("XOS") || family.contains("HiOS") -> {
                    add("XOS/HiOS: whitelist FARM-ROOT in Phone Master / AutoStart.")
                }
                else -> {
                    add("AOSP/RisingOS: set Battery usage to Unrestricted for reliable foreground service.")
                    if (sdk >= 35) add("Android 15/16+: verify background activity and notification permissions.")
                }
            }
        }

        return RomProfile(
            manufacturer = "$manu ($brand)",
            model = model,
            marketingName = marketingName,
            displayId = display,
            androidVersion = rel,
            sdkInt = sdk,
            family = family,
            fullRomLine = fullRomLine,
            isAospLike = isAosp,
            tipsRu = tipsRu,
            tipsEn = tipsEn
        ).also { cachedRomProfile = it }
    }

    fun recommendedOsBrain(): OsBrainMode {
        val prof = detect()
        return if (
            prof.family.contains("ColorOS", ignoreCase = true) ||
            prof.family.contains("Oplus", ignoreCase = true) ||
            Build.MANUFACTURER.contains("oppo", ignoreCase = true) ||
            Build.MANUFACTURER.contains("oneplus", ignoreCase = true) ||
            Build.MANUFACTURER.contains("realme", ignoreCase = true)
        ) {
            OsBrainMode.COLOROS
        } else {
            OsBrainMode.AOSP
        }
    }

    @SuppressLint("MissingPermission", "HardwareIds")
    fun collectTechInfo(
        context: Context,
        roleLabel: String,
        connected: Boolean,
        transportLabel: String,
        endpoint: String,
        hasRoot: Boolean,
        rootManager: String,
        vpnActive: Boolean,
        includeSensitiveImei: Boolean,
        appVersion: String = "3.03.100"
    ): PeerDeviceInfo {
        val prof = detect()
        val nowMs = System.currentTimeMillis()
        val simText = cachedSimText?.takeIf { nowMs - simTextCachedAtMs < 30_000L } ?: run {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val resolved = try {
                if (tm == null) "—"
                else {
                    val stateLabel = when (tm.simState) {
                        TelephonyManager.SIM_STATE_READY -> "READY"
                        TelephonyManager.SIM_STATE_ABSENT -> "ABSENT"
                        TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN_LOCK"
                        else -> "STATE_${tm.simState}"
                    }
                    val op = tm.networkOperatorName.orEmpty().ifBlank { tm.simOperatorName.orEmpty() }.ifBlank { "No operator" }
                    val iso = tm.simCountryIso.orEmpty().uppercase()
                    if (iso.isNotBlank()) "$op ($iso) · $stateLabel" else "$op · $stateLabel"
                }
            } catch (_: Throwable) {
                "N/A"
            }
            cachedSimText = resolved
            simTextCachedAtMs = nowMs
            resolved
        }

        val imeiText = if (!includeSensitiveImei) {
            "—"
        } else {
            cachedImei ?: run {
                val resolved = if (hasRoot) {
                    val res = RootShell.exec(
                        "service call iphonesubinfo 1 2>/dev/null | grep -oE \"'[^']*'\" | tr -d \"'. \" | tr -d '\\n\\r'",
                        2L
                    )
                    val digits = res.stdout.filter { it.isDigit() }
                    if (digits.length >= 14) digits else "Root granted (slot empty / protected)"
                } else {
                    try {
                        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                            ?.let { "AndroidID:$it (no root IMEI)" } ?: "Restricted (Android ${prof.sdkInt})"
                    } catch (_: Throwable) {
                        "Restricted (no root)"
                    }
                }
                cachedImei = resolved
                resolved
            }
        }

        return PeerDeviceInfo(
            roleLabel = roleLabel,
            connected = connected,
            deviceName = prof.marketingName,
            romLine = prof.fullRomLine,
            transportLabel = transportLabel,
            endpoint = endpoint,
            appVersion = appVersion,
            imeiInfo = imeiText,
            simInfo = simText,
            rootInfo = if (hasRoot) "Root ($rootManager)" else "No Root",
            vpnInfo = if (vpnActive) "Happ VPN Active (tun)" else "Off"
        )
    }

    fun openOemAutostartSettings(context: Context): Boolean {
        val prof = detect()
        if (prof.family.contains("ColorOS") && AppPrefs(context).role == DeviceRole.FARM) {
            // On ColorOS 15/16, com.oplus.battery activities require OPLUS_COMPONENT_SAFE;
            // launching via root bypasses the signature guard cleanly while keeping non-root fallback below.
            val res = RootShell.exec(
                "am start -n com.oplus.battery/com.oplus.startupapp.view.StartupAppListActivity >/dev/null 2>&1 || " +
                    "am start -a com.oplus.battery.permission.startup.StartupAppListActivity >/dev/null 2>&1",
                4L
            )
            if (res.ok) return true
        }
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"),
            ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.autostart.AutoStartActivity"),
            ComponentName("com.itel.autobootmanager", "com.itel.autobootmanager.activity.AutoBootActivity"),
            ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity")
        )
        for (cn in candidates) {
            try {
                val intent = Intent().apply {
                    component = cn
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            } catch (_: Throwable) {
            }
        }
        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

