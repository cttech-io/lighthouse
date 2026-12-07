package io.cttech.lighthouse

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.cttech.lighthouse.system.CrashGuard
import io.cttech.lighthouse.system.CrashReports
import kotlin.math.roundToInt

/**
 * Shown instead of the home screen when Lighthouse has crashed on its last few starts ([CrashGuard]), so a crash on
 * start can't lock the player out of their device. Plain Views in a process of its own (":recovery"): no Compose,
 * no database, no settings, no images, so it still works when whatever crashes Lighthouse is broken.
 * Modelled on Lumen's RecoveryActivity (github.com/mattxslv/Lumen, MIT).
 */
class RecoveryActivity : Activity() {
    private lateinit var status: TextView
    private var px = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bounds = windowManager.currentWindowMetrics.bounds
        // Sized from the short side of the screen, like a 1080p layout scaled to fit.
        px = minOf(bounds.width(), bounds.height()) / 1080f
        setContentView(content())
    }

    private fun dp(v: Float) = (v * px).roundToInt().coerceAtLeast(1)

    private fun content(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(120f), dp(80f), dp(120f), dp(80f))
        }
        column.addView(text("Lighthouse keeps stopping", 52f, bold = true, alpha = 1f))
        column.addView(
            text(
                "It stopped on its last starts, so this screen opens instead. Your games, settings and play time are untouched.",
                26f, alpha = 0.75f,
            ).apply { setPadding(0, dp(16f), 0, dp(36f)) },
        )
        val first = button("Open another home screen", ::openOtherHome)
        column.addView(first)
        column.addView(button("Choose the Home app") { open(Intent(Settings.ACTION_HOME_SETTINGS)) })
        column.addView(button("Reset Lighthouse's settings", ::resetSettings))
        column.addView(button("Try again", ::tryAgain))
        status = text("", 24f, alpha = 0.7f).apply { setPadding(0, dp(20f), 0, 0) }
        column.addView(status)
        CrashReports.latest(this)?.let { report ->
            column.addView(text("Last crash", 24f, bold = true, alpha = 0.6f).apply { setPadding(0, dp(36f), 0, dp(8f)) })
            column.addView(text(report.text.lineSequence().take(18).joinToString("\n"), 18f, alpha = 0.6f).apply { typeface = Typeface.MONOSPACE })
        }
        first.post { first.requestFocus() }
        return ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.rgb(0x16, 0x20, 0x33), Color.rgb(0x07, 0x0B, 0x14)))
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun text(value: String, size: Float, bold: Boolean = false, alpha: Float) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * px)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.argb((alpha * 255).roundToInt(), 255, 255, 255))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 30f * px)
        setTextColor(Color.WHITE)
        stateListAnimator = null
        setPadding(dp(32f), dp(22f), dp(32f), dp(22f))
        background = StateListDrawable().apply {
            fun shape(focused: Boolean) = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(Color.argb(if (focused) 70 else 34, 255, 255, 255))
                setStroke(dp(3f), if (focused) Color.WHITE else Color.TRANSPARENT)
            }
            addState(intArrayOf(android.R.attr.state_focused), shape(true))
            addState(intArrayOf(android.R.attr.state_pressed), shape(true))
            addState(intArrayOf(), shape(false))
        }
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12f) }
    }

    /** A controller's A presses the focused row (Android only does that for Enter and D-pad centre). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            if (event.action == KeyEvent.ACTION_UP) currentFocus?.performClick()
            return true
        }
        // Back has nowhere to go: this is the home screen until Lighthouse starts properly again.
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_B) return true
        return super.dispatchKeyEvent(event)
    }

    /** The device's own launcher, or a choice when there are several. */
    private fun openOtherHome() {
        val others = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo }.filter { it.packageName != packageName && it.packageName != "com.android.settings" }
        when (others.size) {
            0 -> status.text = "There's no other home screen on this device. Try again, or reset Lighthouse's settings."
            1 -> open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(others[0].packageName, others[0].name))
            else -> open(Intent.createChooser(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Open a home screen"))
        }
    }

    /** Settings only: favourites, collections, play time and covers live elsewhere and stay. Setup runs again. */
    private fun resetSettings() {
        status.text = if (deleteSharedPreferences(SETTINGS_FILE)) {
            "Settings reset. Choose Try again: setup runs again, and your favourites, collections and play time are still there."
        } else {
            "Couldn't reset them. Clear Lighthouse's storage in Android's Settings → Apps instead."
        }
    }

    private fun tryAgain() {
        CrashGuard.get(this).reset()
        // A fresh start: Lighthouse's own process may still be around with the old settings in memory.
        getSystemService(android.app.ActivityManager::class.java).runningAppProcesses.orEmpty()
            .filter { it.processName == packageName }.forEach { android.os.Process.killProcess(it.pid) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            status.text = "Couldn't open that on this device."
        }
    }

    companion object {
        const val PROCESS_SUFFIX = ":recovery"
        /** AppSettings' file; read here by name so nothing of AppSettings runs. */
        private const val SETTINGS_FILE = "lighthouse_settings"

        fun intent(context: Context): Intent =
            Intent(context, RecoveryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
