package io.cttech.lighthouse

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Restarts Lighthouse after a restore, so every setting, cache and screen is read again. Runs in its own process
 * (":restart"): it ends Lighthouse's process itself, then starts Lighthouse afresh, instead of leaving the relaunch to
 * Android. Android brings a Home app back after its process dies on some devices but not all, and where it didn't,
 * the old screens kept running with the old settings.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Process.killProcess(Process.myPid())
    }

    companion object {
        private const val EXTRA_PID = "pid"
        const val PROCESS_SUFFIX = ":restart"

        /** Restarts Lighthouse now. Settings must already be saved (commit, not apply). */
        fun restart(context: Context) {
            context.startActivity(
                Intent(context, RestartActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_PID, Process.myPid()),
            )
        }
    }
}
