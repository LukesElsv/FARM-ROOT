package com.lks.farmroot.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

object PermissionHelper {

    fun isNotificationGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.packageManager.canRequestPackageInstalls()
            } catch (_: Throwable) {
                true
            }
        } else {
            true
        }
    }

    fun isStorageGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isPackageInstalled(context: Context, pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun isBatteryUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isTermuxBatteryUnrestricted(context: Context): Boolean {
        if (!isPackageInstalled(context, "com.termux")) return false
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations("com.termux")
    }

    fun getChecklist(context: Context, role: DeviceRole): List<PermissionStatusItem> {
        val isFarm = role == DeviceRole.FARM
        val termuxInstalled = isPackageInstalled(context, "com.termux")
        return buildList {
            add(
                PermissionStatusItem(
                    key = "notifications",
                    titleRu = "Уведомления системы",
                    titleEn = "System Notifications",
                    descRu = "Отображение алертов, фоновой службы и закреплённых плашек",
                    descEn = "Show alerts, foreground service and pinned banners",
                    granted = isNotificationGranted(context),
                    requiredForRole = true
                )
            )
            add(
                PermissionStatusItem(
                    key = "bluetooth",
                    titleRu = "Bluetooth и поиск устройств",
                    titleEn = "Bluetooth & Device Discovery",
                    descRu = "Прямое управление без Wi-Fi и при сером IP провайдера",
                    descEn = "Direct link without Wi-Fi or ISP CGNAT issues",
                    granted = isBluetoothGranted(context),
                    requiredForRole = true
                )
            )
            add(
                PermissionStatusItem(
                    key = "battery",
                    titleRu = "Оптимизация батареи: FARM-ROOT",
                    titleEn = "Battery Optimization: FARM-ROOT",
                    descRu = "Отключите ограничения фона, чтобы ферма и связь не засыпали",
                    descEn = "Set to Unrestricted so background service & link never sleep",
                    granted = isBatteryUnrestricted(context),
                    requiredForRole = true
                )
            )
            if (isFarm) {
                add(
                    PermissionStatusItem(
                        key = "battery_termux",
                        titleRu = "Оптимизация батареи: Termux",
                        titleEn = "Battery Optimization: Termux",
                        descRu = if (termuxInstalled) {
                            "Отключите ограничения фона для Termux, чтобы скрипт не засыпал в Doze"
                        } else {
                            "Termux не установлен — установите Termux и отключите оптимизацию батареи"
                        },
                        descEn = if (termuxInstalled) {
                            "Set Termux to Unrestricted so the farm engine never freezes in Doze"
                        } else {
                            "Termux is not installed — install Termux and disable battery optimization"
                        },
                        granted = isTermuxBatteryUnrestricted(context),
                        requiredForRole = true
                    )
                )
            }
            add(
                PermissionStatusItem(
                    key = "storage",
                    titleRu = "Доступ ко всем файлам (/sdcard)",
                    titleEn = "All Files Access (/sdcard)",
                    descRu = if (isFarm) "Чтение и синхронизация базы фермы и скриптов в /sdcard/farmvers"
                    else "Опционально на админ-устройстве (только при импорте файлов)",
                    descEn = if (isFarm) "Read/write farm database & scripts in /sdcard/farmvers"
                    else "Optional on Admin device",
                    granted = isStorageGranted(context),
                    requiredForRole = isFarm,
                    optional = !isFarm
                )
            )
            add(
                PermissionStatusItem(
                    key = "install_packages",
                    titleRu = "Установка обновлений APK",
                    titleEn = "Install APK Updates",
                    descRu = "Нужно для приёма и установки сборок между Фермой и Админом",
                    descEn = "Required to install app updates synced between Farm & Admin",
                    granted = canInstallPackages(context),
                    requiredForRole = !isFarm,
                    optional = isFarm
                )
            )
            add(
                PermissionStatusItem(
                    key = "oem_autostart",
                    titleRu = "Автозапуск и замок в системе (OEM)",
                    titleEn = "OEM Autostart & Background Lock",
                    descRu = "Открывает настройки автозапуска ColorOS / MIUI / OriginOS / XOS",
                    descEn = "Opens ROM autostart settings for background stability",
                    granted = true,
                    requiredForRole = false,
                    optional = true
                )
            )
        }
    }

    fun runtimePermissionsToRequest(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
            list.add(Manifest.permission.BLUETOOTH_SCAN)
            list.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            list.add(Manifest.permission.ACCESS_FINE_LOCATION)
            list.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        return list.toTypedArray()
    }

    fun openManageAllFiles(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(i)
                return
            } catch (_: Throwable) {
            }
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            } catch (_: Throwable) {
            }
        }
        RomOptimizer.openAppDetailsSettings(context)
    }

    fun openIgnoreBatteryOptimization(context: Context) {
        try {
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(i)
        } catch (_: Throwable) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Throwable) {
                RomOptimizer.openAppDetailsSettings(context)
            }
        }
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(i)
                return
            } catch (_: Throwable) {
            }
        }
        RomOptimizer.openAppDetailsSettings(context)
    }

    fun openTermuxBatterySettings(context: Context) {
        if (isPackageInstalled(context, "com.termux")) {
            try {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:com.termux")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(i)
                return
            } catch (_: Throwable) {
            }
        }
        try {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            RomOptimizer.openAppDetailsSettings(context)
        }
    }

    /**
     * Grants runtime permissions, appops (MANAGE_EXTERNAL_STORAGE, REQUEST_INSTALL_PACKAGES,
     * restricted settings, background execution), and Doze whitelist entries via root.
     * Essential on ColorOS 15/16 where sideloaded apps are locked down by default, while remaining
     * safe and idempotent on AOSP/ColorOS/Magisk.
     */
    fun grantAllPermissionsViaRoot(context: Context, happPackage: String = ""): Pair<Boolean, String> {
        val (hasRoot, mgr) = RootShell.checkRoot()
        if (!hasRoot) {
            return false to "Root-права недоступны"
        }
        val pkg = context.packageName
        val happPkg = happPackage.ifBlank {
            listOf("com.happproxy", "su.happ.proxyutility", "com.happ.proxyutility", "com.happ.vpn", "org.happ.proxy")
                .firstOrNull { isPackageInstalled(context, it) }
                ?: "com.happproxy"
        }
        val runtimePerms = listOf(
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_ADVERTISE",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE"
        )
        val cmd = buildString {
            for (p in runtimePerms) {
                append("pm grant $pkg $p >/dev/null 2>&1 || true; ")
            }
            for (op in listOf(
                "MANAGE_EXTERNAL_STORAGE",
                "REQUEST_INSTALL_PACKAGES",
                "ACCESS_RESTRICTED_SETTINGS",
                "POST_NOTIFICATION",
                "BLUETOOTH_CONNECT",
                "BLUETOOTH_SCAN",
                "BLUETOOTH_ADVERTISE",
                "RUN_IN_BACKGROUND",
                "RUN_ANY_IN_BACKGROUND",
                "START_FOREGROUND",
                "WAKE_LOCK",
                "BOOT_COMPLETED",
                "AUTO_START"
            )) {
                append("cmd appops set $pkg $op allow >/dev/null 2>&1 || true; ")
            }
            append("for p in $pkg com.termux $happPkg; do ")
            append("dumpsys deviceidle whitelist +\$p >/dev/null 2>&1 || true; ")
            append("am set-standby-bucket \$p active >/dev/null 2>&1 || true; ")
            append("cmd activity set-inactive \$p false >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p START_FOREGROUND allow >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p WAKE_LOCK allow >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p BOOT_COMPLETED allow >/dev/null 2>&1 || true; ")
            append("cmd appops set \$p AUTO_START allow >/dev/null 2>&1 || true; ")
            append("done; ")
            if (isPackageInstalled(context, "com.termux")) {
                append("pm grant com.termux android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true; ")
                append("pm grant com.termux android.permission.READ_EXTERNAL_STORAGE >/dev/null 2>&1 || true; ")
                append("pm grant com.termux android.permission.WRITE_EXTERNAL_STORAGE >/dev/null 2>&1 || true; ")
                append("cmd appops set com.termux MANAGE_EXTERNAL_STORAGE allow >/dev/null 2>&1 || true; ")
            }
            append("echo ROOT_PERMS_DONE")
        }
        val res = RootShell.exec(cmd, 12L)
        val ok = res.ok && res.stdout.contains("ROOT_PERMS_DONE")
        val itemCount = getChecklist(context, DeviceRole.FARM).count { it.requiredForRole && it.granted }
        val totalReq = getChecklist(context, DeviceRole.FARM).count { it.requiredForRole }
        ALogger.log("PERM-ROOT", "ok=$ok mgr=$mgr granted=$itemCount/$totalReq")
        return ok to "Выдано через Root ($mgr): $itemCount/$totalReq обязательных"
    }
}

