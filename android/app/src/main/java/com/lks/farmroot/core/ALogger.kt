package com.lks.farmroot.core

import android.content.Context
import com.lks.farmroot.data.FarmPaths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Forced verbose diagnostics logger (ALOGS).
 * Completely dormant (0 I/O, 0 memory churn) unless unlocked via 10 taps on the hero card.
 */
object ALogger {
    private const val MAX_LINES = 2000
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES + 32)
    private val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val tokenMask = Regex("""bot\d+:[A-Za-z0-9_-]{10,}""")
    private val embeddedTagRegex = Regex("""^(?:\d{2}:\d{2}:\d{2}(?:\.\d{3})?\s*\|\s*)?\[([A-Z0-9_-]{2,18})]\s*(.*)$""")

    private val _enabled = MutableStateFlow(false)
    val enabledFlow: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _text = MutableStateFlow("")
    val textFlow: StateFlow<String> = _text.asStateFlow()

    @Volatile
    var remoteSyncSink: ((String) -> Unit)? = null

    @Volatile
    private var localFile: File? = null

    private fun writeFlagFile(enabled: Boolean) {
        try {
            if (FarmPaths.stateDir.exists() || FarmPaths.detectFarmFilesExist()) {
                FarmPaths.stateDir.mkdirs()
                FarmPaths.alogsFlagFile.writeText(if (enabled) "1\n" else "0\n", Charsets.UTF_8)
            }
        } catch (_: Throwable) {
        }
    }

    fun init(context: Context, initialEnabled: Boolean) {
        localFile = File(context.applicationContext.filesDir, "alogs.log")
        _enabled.value = initialEnabled
        writeFlagFile(initialEnabled)
        if (initialEnabled) {
            reloadFromDisk()
        } else {
            clear(context)
        }
    }

    val isEnabled: Boolean get() = _enabled.value

    fun setEnabled(context: Context, enabled: Boolean, sourceTag: String = "LOCAL") {
        localFile = File(context.applicationContext.filesDir, "alogs.log")
        AppPrefs(context).alogsEnabled = enabled
        _enabled.value = enabled
        writeFlagFile(enabled)
        if (enabled) {
            log("ALOGS", "[$sourceTag] Forced ALOGS enabled — logging App/UI/Power/Net/Focus/Link/Happ/Macro/TG-XML/User-Ext")
        } else {
            clear(context)
        }
    }

    fun sanitize(raw: String): String {
        return raw.replace(tokenMask, "bot<REDACTED>")
    }

    fun logTaggedLine(defaultTag: String, rawLine: String, fromRemote: Boolean = false) {
        if (!_enabled.value) return
        val m = embeddedTagRegex.matchEntire(rawLine.trim())
        if (m != null) {
            val tag = m.groupValues[1]
            val msg = m.groupValues[2]
            log(tag, msg, fromRemote = fromRemote)
        } else {
            log(defaultTag, rawLine, fromRemote = fromRemote)
        }
    }

    fun log(tag: String, message: String, fromRemote: Boolean = false) {
        if (!_enabled.value) return
        val ts = synchronized(sdf) { sdf.format(Date()) }
        val cleanMsg = sanitize(message.replace("\r", " ").replace("\n", " | "))
        val entry = "$ts [$tag] $cleanMsg"
        val snapshotText: String
        synchronized(lock) {
            lines.addLast(entry)
            while (lines.size > MAX_LINES) {
                lines.removeFirst()
            }
            snapshotText = lines.joinToString("\n")
            try {
                localFile?.appendText("$entry\n", Charsets.UTF_8)
                val sdFile = FarmPaths.alogsLogFile
                if (sdFile.parentFile?.exists() == true || FarmPaths.detectFarmFilesExist()) {
                    FarmPaths.logsDir.mkdirs()
                    sdFile.appendText("$entry\n", Charsets.UTF_8)
                    if (sdFile.length() > 2_097_152L) {
                        val tail = sdFile.readLines(Charsets.UTF_8).takeLast(MAX_LINES).joinToString("\n") + "\n"
                        sdFile.writeText(tail, Charsets.UTF_8)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        _text.value = snapshotText
        if (!fromRemote) {
            try {
                remoteSyncSink?.invoke(entry)
            } catch (_: Throwable) {
            }
        }
    }

    fun clear(context: Context? = null) {
        synchronized(lock) {
            lines.clear()
            try { localFile?.writeText("", Charsets.UTF_8) } catch (_: Throwable) {}
            try {
                context?.let { File(it.applicationContext.filesDir, "alogs.log").writeText("", Charsets.UTF_8) }
            } catch (_: Throwable) {}
            try {
                if (FarmPaths.alogsLogFile.exists()) FarmPaths.alogsLogFile.writeText("", Charsets.UTF_8)
                if (FarmPaths.tgBotsOnlyLogFile.exists()) FarmPaths.tgBotsOnlyLogFile.writeText("", Charsets.UTF_8)
            } catch (_: Throwable) {}
        }
        _text.value = ""
    }

    fun currentText(): String = _text.value

    private fun reloadFromDisk() {
        synchronized(lock) {
            lines.clear()
            val candidate = when {
                FarmPaths.alogsLogFile.exists() && FarmPaths.alogsLogFile.length() > 0L -> FarmPaths.alogsLogFile
                localFile?.exists() == true -> localFile
                else -> null
            }
            if (candidate != null) {
                try {
                    candidate.readLines(Charsets.UTF_8).takeLast(MAX_LINES).forEach { lines.addLast(it) }
                } catch (_: Throwable) {
                }
            }
            _text.value = lines.joinToString("\n")
        }
    }
}

