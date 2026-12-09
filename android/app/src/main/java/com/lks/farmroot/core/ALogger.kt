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
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Forced verbose diagnostics logger (ALOGS).
 * Completely dormant unless unlocked via 10 taps on the hero card.
 * All disk I/O, string joins, and remote sync happen off the calling/UI thread.
 */
object ALogger {
    private const val MAX_LINES = 1000
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES + 32)
    private val pendingQueue = ConcurrentLinkedQueue<Pair<String, Boolean>>()
    private val flushScheduled = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "farm-alogs-io").apply { isDaemon = true }
    }
    private val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val tokenMask = Regex("""bot\d+:[A-Za-z0-9_-]{10,}""")
    private val embeddedTagRegex = Regex("""^(?:\d{2}:\d{2}:\d{2}(?:\.\d{3})?\s*\|\s*)?\[([A-Z0-9_-]{2,18})]\s*(.*)$""")

    private val _enabled = MutableStateFlow(false)
    val enabledFlow: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _text = MutableStateFlow("")
    val textFlow: StateFlow<String> = _text.asStateFlow()

    @Volatile
    private var lastUiEmitMs = 0L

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
        executor.execute {
            writeFlagFile(initialEnabled)
            if (initialEnabled) {
                reloadFromDisk()
            } else {
                clearSync(context)
            }
        }
    }

    val isEnabled: Boolean get() = _enabled.value

    fun setEnabled(context: Context, enabled: Boolean, sourceTag: String = "LOCAL") {
        localFile = File(context.applicationContext.filesDir, "alogs.log")
        AppPrefs(context).alogsEnabled = enabled
        _enabled.value = enabled
        executor.execute {
            writeFlagFile(enabled)
            if (!enabled) {
                clearSync(context)
            }
        }
        if (enabled) {
            log("ALOGS", "[$sourceTag] Forced ALOGS enabled — logging App/UI/Power/Net/Focus/Link/Happ/Macro/TG-XML/User-Ext")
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
        pendingQueue.add(entry to fromRemote)
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (flushScheduled.compareAndSet(false, true)) {
            executor.execute {
                try {
                    flushPending()
                } finally {
                    flushScheduled.set(false)
                    if (!pendingQueue.isEmpty()) {
                        scheduleFlush()
                    }
                }
            }
        }
    }

    private fun flushPending() {
        val batch = mutableListOf<Pair<String, Boolean>>()
        while (batch.size < 100) {
            val item = pendingQueue.poll() ?: break
            batch.add(item)
        }
        if (batch.isEmpty()) return

        val fileBlock = StringBuilder(batch.size * 64)
        synchronized(lock) {
            for ((entry, _) in batch) {
                lines.addLast(entry)
                while (lines.size > MAX_LINES) {
                    lines.removeFirst()
                }
                fileBlock.append(entry).append('\n')
            }
            try {
                localFile?.appendText(fileBlock.toString(), Charsets.UTF_8)
                val sdFile = FarmPaths.alogsLogFile
                if (sdFile.parentFile?.exists() == true || FarmPaths.detectFarmFilesExist()) {
                    FarmPaths.logsDir.mkdirs()
                    sdFile.appendText(fileBlock.toString(), Charsets.UTF_8)
                    if (sdFile.length() > 1_048_576L) {
                        val tail = sdFile.readLines(Charsets.UTF_8).takeLast(MAX_LINES).joinToString("\n") + "\n"
                        sdFile.writeText(tail, Charsets.UTF_8)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        val now = System.currentTimeMillis()
        if (now - lastUiEmitMs >= 300L || pendingQueue.isEmpty()) {
            lastUiEmitMs = now
            _text.value = synchronized(lock) { lines.joinToString("\n") }
        }

        val sink = remoteSyncSink
        if (sink != null) {
            for ((entry, fromRemote) in batch) {
                if (!fromRemote) {
                    try {
                        sink.invoke(entry)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun clear(context: Context? = null) {
        pendingQueue.clear()
        executor.execute { clearSync(context) }
    }

    private fun clearSync(context: Context? = null) {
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

    fun currentTailText(maxLines: Int = 80): String {
        return synchronized(lock) {
            if (lines.isEmpty()) ""
            else lines.takeLast(maxLines).joinToString("\n")
        }
    }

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
