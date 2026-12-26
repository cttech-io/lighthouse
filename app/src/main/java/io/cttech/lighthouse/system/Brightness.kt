package io.cttech.lighthouse.system

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Between Android's stored brightness (1 to 255, in even steps of light) and a slider position (0 to 1, in steps that
 * look even). The same curve as Android's own slider, so both show the same place for the same brightness.
 */
internal object BrightnessScale {
    const val MIN = 1
    const val MAX = 255
    private const val R = 0.5
    private const val A = 0.17883277
    private const val B = 0.28466892
    private const val C = 0.55991073

    fun position(raw: Int): Float {
        val light = (raw.coerceIn(MIN, MAX) - MIN) / (MAX - MIN).toDouble() * 12
        return (if (light <= 1) sqrt(light) * R else A * ln(light - B) + C).toFloat().coerceIn(0f, 1f)
    }

    fun raw(position: Float): Int {
        val p = position.coerceIn(0f, 1f).toDouble()
        val light = (if (p <= R) (p / R) * (p / R) else exp((p - C) / A) + B) / 12
        return (MIN + light * (MAX - MIN)).roundToInt().coerceIn(MIN, MAX)
    }

    /**
     * One press up or down from [raw]: 1% of the slider, or [HELD] times that for each repeat while the button is held.
     * Several positions near the dark end store the same value, so it goes on until it changes.
     */
    fun step(raw: Int, up: Boolean, held: Boolean = false): Int {
        val by = if (held) HELD else 1
        val steps = (position(raw) * STEPS).roundToInt()
        val range = if (up) steps + by..STEPS else steps - by downTo 0
        return range.map { raw(it / STEPS.toFloat()) }.firstOrNull { if (up) it > raw else it < raw } ?: if (up) MAX else MIN
    }

    private const val STEPS = 100
    private const val HELD = 3
}

/** [adaptive] is null on a device without a light sensor. */
data class BrightnessState(val raw: Int, val adaptive: Boolean?, val allowed: Boolean) {
    val position: Float get() = BrightnessScale.position(raw)
}

/** The whole device's screen brightness, which stays when a game opens (a window's own brightness wouldn't). */
class BrightnessControl(private val context: Context) {
    private val hasLightSensor = context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_LIGHT) != null

    fun read() = BrightnessState(
        raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128),
        adaptive = if (hasLightSensor) mode() == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else null,
        allowed = Settings.System.canWrite(context),
    )

    private fun mode() = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)

    fun step(up: Boolean, held: Boolean) = put(Settings.System.SCREEN_BRIGHTNESS, BrightnessScale.step(read().raw, up, held))
    fun set(position: Float) = put(Settings.System.SCREEN_BRIGHTNESS, BrightnessScale.raw(position))
    fun setAdaptive(on: Boolean) = put(
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
    )

    private fun put(name: String, value: Int) {
        // The permission can be taken away while the panel is open.
        runCatching { if (Settings.System.getInt(context.contentResolver, name, -1) != value) Settings.System.putInt(context.contentResolver, name, value) }
    }

    /** "Modify system settings": in one step with root, else Android's page for it. Only after the user asks. */
    suspend fun allow() {
        if (Root.run("appops set ${context.packageName} WRITE_SETTINGS allow") != null && Settings.System.canWrite(context)) return
        val page = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(page) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}

/** Screen brightness, updated live (Android's own slider and adaptive brightness included). */
@Composable
fun rememberBrightness(): Triple<BrightnessState, BrightnessControl, () -> Unit> {
    val context = LocalContext.current
    val control = remember(context) { BrightnessControl(context) }
    var state by remember { mutableStateOf(control.read()) }
    val refresh = { state = control.read() }
    DisposableEffect(control) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        listOf(Settings.System.SCREEN_BRIGHTNESS, Settings.System.SCREEN_BRIGHTNESS_MODE)
            .forEach { context.contentResolver.registerContentObserver(Settings.System.getUriFor(it), false, observer) }
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    // Back from Android's permission page.
    LifecycleResumeEffect(control) {
        refresh()
        onPauseOrDispose { }
    }
    return Triple(state, control, refresh)
}
