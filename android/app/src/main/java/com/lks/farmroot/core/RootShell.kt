package com.lks.farmroot.core

import java.io.File
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val ok: Boolean get() = exitCode == 0
}

object RootShell {

    private val suCandidates = listOf(
        "su",
        "/product/bin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su"
    )

    @Volatile
    private var mountMasterFlag: String? = null

    private fun resolveSuBinary(): String {
        for (p in suCandidates) {
            if (p == "su") return p
            if (File(p).exists()) return p
        }
        return "su"
    }

    private fun runRawSu(args: List<String>, timeoutSec: Long): ShellResult {
        return try {
            val pb = ProcessBuilder(args)
            pb.redirectErrorStream(false)
            val proc = pb.start()
            val outBuilder = StringBuilder()
            val errBuilder = StringBuilder()
            val tOut = Thread {
                proc.inputStream.bufferedReader().use { r ->
                    var line: String?
                    while (r.readLine().also { line = it } != null) {
                        outBuilder.append(line).append('\n')
                    }
                }
            }
            val tErr = Thread {
                proc.errorStream.bufferedReader().use { r ->
                    var line: String?
                    while (r.readLine().also { line = it } != null) {
                        errBuilder.append(line).append('\n')
                    }
                }
            }
            tOut.start()
            tErr.start()
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return ShellResult(-1, outBuilder.toString(), "timeout after ${timeoutSec}s")
            }
            tOut.join(500)
            tErr.join(500)
            ShellResult(proc.exitValue(), outBuilder.toString().trim(), errBuilder.toString().trim())
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: "su failed")
        }
    }

    fun exec(command: String, timeoutSec: Long = 8L): ShellResult {
        val t0 = System.currentTimeMillis()
        val suBin = resolveSuBinary()
        val flag = mountMasterFlag ?: run {
            val probeMm = runRawSu(listOf(suBin, "-mm", "-c", "id"), 4L)
            if (probeMm.ok && probeMm.stdout.contains("uid=0")) {
                mountMasterFlag = "-mm"
                "-mm"
            } else {
                val probeM = runRawSu(listOf(suBin, "-M", "-c", "id"), 4L)
                if (probeM.ok && probeM.stdout.contains("uid=0")) {
                    mountMasterFlag = "-M"
                    "-M"
                } else {
                    ""
                }
            }
        }
        val res = if (flag.isNotEmpty()) {
            runRawSu(listOf(suBin, flag, "-c", command), timeoutSec)
        } else {
            // Fallback: if nsenter is available (KernelSU/SukiSU/APatch), enter init mount namespace
            val wrapped = "if [ ! -d /data/data/com.termux/files ] && command -v nsenter >/dev/null 2>&1; then " +
                "nsenter -t 1 -m -- /system/bin/sh -c '${command.replace("'", "'\"'\"'")}'; else $command; fi"
            runRawSu(listOf(suBin, "-c", wrapped), timeoutSec)
        }
        if (ALogger.isEnabled) {
            val dt = System.currentTimeMillis() - t0
            val preview = command.replace("\n", " ").take(110)
            ALogger.log("ROOT", "rc=${res.exitCode} ${dt}ms | cmd=$preview")
        }
        return res
    }

    fun checkRoot(): Pair<Boolean, String> {
        mountMasterFlag = null
        val res = exec(
            "id && (" +
                "[ -d /data/adb/ksu ] && echo MGR:KSU; " +
                "[ -d /data/adb/ap ] && echo MGR:APATCH; " +
                "[ -d /data/adb/magisk ] && echo MGR:MAGISK; " +
                "su -v 2>/dev/null || true)",
            5L
        )
        val granted = res.ok && res.stdout.contains("uid=0")
        val mgr = when {
            !granted -> "No Root"
            res.stdout.contains("MGR:KSU") || res.stdout.contains("sukisu", true) -> "SukiSU / KernelSU"
            res.stdout.contains("MGR:APATCH") -> "APatch"
            res.stdout.contains("MGR:MAGISK") || res.stdout.contains("MAGISKSU", true) -> "Magisk"
            else -> "Root (su)"
        }
        return granted to mgr
    }
}
