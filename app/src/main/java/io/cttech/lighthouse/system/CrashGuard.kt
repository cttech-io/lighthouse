package io.cttech.lighthouse.system

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import java.io.File

/**
 * Crash-loop guard. Lighthouse is usually the Home app, so if it crashes on every start the device has no way out
 * short of ADB; after [THRESHOLD] crashed starts in a row it opens [io.cttech.lighthouse.RecoveryActivity] instead.
 * The design follows Lumen's CrashGuard (github.com/mattxslv/Lumen, MIT).
 *
 * Plain files in [dir], read and written synchronously, so it works when nothing else does:
 * - [started] when the home screen starts: writes a marker with the time.
 * - [healthy] once it has been on screen for [HEALTHY_AFTER_MS]: clears the marker and the count.
 * - A start counts as crashed when Lighthouse crashes while the marker is there, or when the next start finds a recent
 *   marker and Android's record of the last exit says crash or ANR. Being killed for memory, an update or a restart
 *   after a restore leaves a marker too, but doesn't count. With no exit record, the marker counts.
 */
class CrashGuard(
    private val dir: File,
    private val lastExitWasCrash: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val marker get() = File(dir, "started")
    private val counter get() = File(dir, "crashed_starts")

    /** Lighthouse has crashed on its last [THRESHOLD] starts: show the recovery screen. */
    fun inLoop(): Boolean = crashedStarts() >= THRESHOLD

    @Synchronized
    fun started() {
        val now = clock()
        val previous = runCatching { marker.readText().trim().toLong() }.getOrNull()
        if (previous != null && now - previous in 0..WINDOW_MS && lastExitWasCrash()) setCrashedStarts(crashedStarts() + 1)
        write(marker, now.toString())
    }

    @Synchronized
    fun healthy() {
        marker.delete()
        counter.delete()
    }

    /** From the uncaught-exception handler: a crash before this start was [healthy] counts. */
    @Synchronized
    fun crashed() {
        if (!marker.exists()) return
        setCrashedStarts(crashedStarts() + 1)
        marker.delete()
    }

    /** "Try again" on the recovery screen. */
    @Synchronized
    fun reset() = healthy()

    private fun crashedStarts(): Int = runCatching { counter.readText().trim().toInt() }.getOrDefault(0)

    private fun setCrashedStarts(n: Int) = write(counter, n.toString())

    private fun write(file: File, text: String) {
        runCatching { dir.mkdirs(); file.writeText(text) }
    }

    companion object {
        const val THRESHOLD = 2
        const val HEALTHY_AFTER_MS = 10_000L
        /** A marker older than this is from a start long ago (the device was off, say), not a crash loop. */
        const val WINDOW_MS = 2 * 60_000L

        private val CRASH_REASONS = setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR)

        @Volatile private var instance: CrashGuard? = null

        /** The guard for Lighthouse's main process. Its files are kept out of backups (noBackupFilesDir). */
        fun get(context: Context): CrashGuard = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                CrashGuard(File(app.noBackupFilesDir, "crash_guard"), { lastExitWasCrash(app) }).also { instance = it }
            }
        }

        private fun lastExitWasCrash(context: Context): Boolean {
            val main = context.applicationInfo.processName ?: context.packageName
            val last = runCatching {
                context.getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(context.packageName, 0, 5)
                    .filter { it.processName == main }
                    .maxByOrNull { it.timestamp }
            }.getOrNull() ?: return true
            return last.reason in CRASH_REASONS
        }
    }
}
