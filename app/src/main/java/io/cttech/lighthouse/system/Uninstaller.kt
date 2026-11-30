package io.cttech.lighthouse.system

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Uninstalls apps in the background. Android's "uninstall this app" screen (ACTION_DELETE) stays over
 * Lighthouse, dimmed and taking every press, until a big app is gone, which can take seconds. Going through
 * PackageInstaller instead, Android still asks to confirm, then the uninstall runs on its own and
 * [UninstallReceiver] hears how it ended; meanwhile Lighthouse stays usable and shows "Uninstalling…".
 */
object Uninstaller {
    data class Job(val packageName: String, val label: String)

    private val _running = MutableStateFlow<List<Job>>(emptyList())
    /** Uninstalls the user confirmed (or is being asked about) that haven't finished. */
    val running: StateFlow<List<Job>> = _running

    private val _finished = MutableStateFlow(0)
    /** Goes up each time one ends, so app lists can reload. */
    val finished: StateFlow<Int> = _finished

    fun start(context: Context, packageName: String, label: String) {
        val app = context.applicationContext
        val callback = Intent(app, UninstallReceiver::class.java)
            .putExtra(EXTRA_PACKAGE, packageName).putExtra(EXTRA_LABEL, label)
        // Mutable: PackageInstaller adds the status (and the confirmation screen) to it.
        val pending = PendingIntent.getBroadcast(app, packageName.hashCode(), callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        runCatching { app.packageManager.packageInstaller.uninstall(packageName, pending.intentSender) }
            .onFailure {
                Log.w(TAG, "PackageInstaller uninstall failed, using the system screen", it)
                val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { app.startActivity(intent) }
            }
    }

    internal fun began(job: Job) = _running.update { list -> list.filterNot { it.packageName == job.packageName } + job }

    internal fun ended(packageName: String) {
        _running.update { list -> list.filterNot { it.packageName == packageName } }
        _finished.update { it + 1 }
    }

    internal const val EXTRA_PACKAGE = "io.cttech.lighthouse.UNINSTALL_PACKAGE"
    internal const val EXTRA_LABEL = "io.cttech.lighthouse.UNINSTALL_LABEL"
    private const val TAG = "LighthouseUninstall"
}

/** How an uninstall went: first "ask the user" (shows Android's confirmation), then success or failure. */
class UninstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(Uninstaller.EXTRA_PACKAGE) ?: return
        val label = intent.getStringExtra(Uninstaller.EXTRA_LABEL) ?: pkg
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return Uninstaller.ended(pkg)
                // Shown from when Lighthouse is back in front, i.e. once the user has answered; Cancel ends it at once.
                Uninstaller.began(Uninstaller.Job(pkg, label))
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Uninstaller.ended(pkg) }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Uninstaller.ended(pkg)
                Toast.makeText(context, "$label uninstalled", Toast.LENGTH_SHORT).show()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> Uninstaller.ended(pkg) // the user said no
            else -> {
                Uninstaller.ended(pkg)
                Log.w("LighthouseUninstall", "$pkg: status $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                Toast.makeText(context, "Couldn't uninstall $label", Toast.LENGTH_LONG).show()
            }
        }
    }
}
