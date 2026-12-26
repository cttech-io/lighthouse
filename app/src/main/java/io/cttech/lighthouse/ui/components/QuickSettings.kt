package io.cttech.lighthouse.ui.components

import io.cttech.lighthouse.theme.switchedOn
import io.cttech.lighthouse.theme.button
import io.cttech.lighthouse.theme.inkOn
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import io.cttech.lighthouse.theme.Lh
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.system.BrightnessScale
import io.cttech.lighthouse.system.LocalAppSettings
import io.cttech.lighthouse.system.RootRadios
import io.cttech.lighthouse.system.Tailscale
import io.cttech.lighthouse.system.TailscaleState
import io.cttech.lighthouse.system.rememberEthernetState
import io.cttech.lighthouse.system.rememberTailscaleState
import io.cttech.lighthouse.system.hasLocationPermission
import io.cttech.lighthouse.system.isLocationOn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.input.pointer.pointerInput
import io.cttech.lighthouse.system.hasBluetoothPermission
import io.cttech.lighthouse.system.rememberBatteryState
import io.cttech.lighthouse.system.rememberBluetoothState
import io.cttech.lighthouse.system.rememberBrightness
import io.cttech.lighthouse.system.rememberVolume
import io.cttech.lighthouse.system.rememberWifiState

/** The pages of the Quick Settings panel: [Main], and the ones its tiles open. */
private enum class QuickPage { Main, Network, Bluetooth, Tailscale, Battery }

/** What X does on the highlighted control (open its page, or Android's own); the hint bar shows it only while there is one. */
private class MoreAction {
    private var owner: Any? = null
    var run by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun set(owner: Any, action: () -> Unit) { this.owner = owner; run = action }
    fun clear(owner: Any) { if (this.owner === owner) { this.owner = null; run = null } }
}

private val LocalMoreAction = compositionLocalOf { MoreAction() }

/** X on this control runs [action]. Goes before the modifier that makes it focusable. */
@Composable
private fun Modifier.more(action: (() -> Unit)?): Modifier {
    if (action == null) return this
    val host = LocalMoreAction.current
    val current by rememberUpdatedState(action)
    val owner = remember { Any() }
    DisposableEffect(host) { onDispose { host.clear(owner) } }
    return onFocusChanged { if (it.isFocused) host.set(owner) { current() } else host.clear(owner) }
        .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonX) { current(); true } else false }
}

/** The same by touch: a small arrow on the control. Not a stop for the D-pad, which has X. */
@Composable
private fun MoreArrow(tint: Color, modifier: Modifier = Modifier, action: () -> Unit) {
    val current by rememberUpdatedState(action)
    Box(modifier.width(40.dp).pointerInput(Unit) { detectTapGestures { current() } }, contentAlignment = Alignment.Center) { MenuGlyph(MenuIcon.Next, tint, 16) }
}

/**
 * The status icons in the top bar, as one button: it shows the state of each and opens the Quick Settings panel, so the
 * D-pad has one stop here however many controls there are. [requester] lets the caller return focus when the panel closes.
 */
@Composable
fun QuickSettingsButton(requester: FocusRequester, btEpoch: Int, onOpen: () -> Unit) {
    val wifi = rememberWifiState()
    val ethernet = rememberEthernetState()
    val tailscale = rememberTailscaleState()
    val bt = rememberBluetoothState(btEpoch)
    val (vol, _) = rememberVolume()
    val battery = rememberBatteryState()
    val compact = LocalCompactChrome.current
    val btConnected = !bt.connectedDevices.isNullOrEmpty()
    val says = listOfNotNull(
        "Quick settings",
        networkDescription(wifi.enabled, wifi.connected, wifi.level, ethernet.connected, tailscale.connected),
        if (bt.available) bluetoothDescription(bt.enabled, btConnected) else null,
        volumeDescription(vol.level, vol.max, vol.muted),
        if (battery.level >= 0) batteryDescription(battery.level, battery.plugged, battery.powerSave) else null,
    ).joinToString(", ")
    StatusButton(requester, says, onOpen, wide = true) { tint ->
        Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                if (ethernet.connected) EthernetGlyph(tint) else WifiGlyph(wifi.enabled, wifi.connected, wifi.level, tint)
                if (tailscale.connected) VpnBadge(tint)
            }
            if (bt.available) BluetoothGlyph(bt.enabled, btConnected, tint)
            VolumeGlyph(vol.level, vol.max, vol.muted, tint)
            if (battery.level >= 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BatteryGlyph(battery.level, battery.plugged, battery.powerSave, tint)
                    if (!compact) Text("${battery.level}%", color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** Opens Search; sits before the status icons so the D-pad reaches it the same way. */
@Composable
fun SearchButton(requester: FocusRequester, onClick: () -> Unit) {
    StatusButton(requester, "Search", onClick) { tint -> SearchGlyph(tint) }
}

@Composable
private fun StatusButton(requester: FocusRequester, description: String, onClick: () -> Unit, wide: Boolean = false, glyph: @Composable (Color) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            // The glyph is a drawing (and the battery's "80%" would be read twice), so the button says it all.
            .clearAndSetSemantics { contentDescription = description; role = Role.Button; onClick { onClick(); true } }
            .then(if (wide) Modifier.height(36.dp).padding(horizontal = 0.dp) else Modifier.size(if (LocalCompactChrome.current) 30.dp else 36.dp))
            .clip(if (wide) RoundedCornerShape(50) else CircleShape)
            .then(if (wide) Modifier.background(Color.Transparent).padding(horizontal = 0.dp) else Modifier)
            .background(if (focused) Lh.colors.text else Color.Transparent)
            .focusRequester(requester)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onClick(); true } else false }
            .clickable(onClick = onClick)
            .then(if (wide) Modifier.padding(horizontal = 10.dp) else Modifier),
        contentAlignment = Alignment.Center,
    ) { glyph(if (focused) inkOn(Lh.colors.text) else Lh.colors.text) }
}

/**
 * Drop-down panel under the top bar: sliders, and a tile for each thing that switches. X on one opens its page or
 * Android's settings for it, so nothing is listed twice. B / Back goes back a page, then closes it ([onClose]); focus is trapped inside while open.
 * Rule: in-app control where Android allows it, else the system's floating panel, else full settings.
 */
@Composable
fun QuickSettingsPanel(btEpoch: Int, onBtPermission: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    var page by remember { mutableStateOf(QuickPage.Main) }
    // The page just left: its button is where focus goes back to.
    var from by remember { mutableStateOf<QuickPage?>(null) }
    fun back() { if (page == QuickPage.Main) onClose() else { from = page; page = QuickPage.Main } }
    BackHandler { back() } // the back gesture; keys are handled below
    val more = remember { MoreAction() }
    val tailscale = rememberTailscaleSwitch()
    val hints = popupHints(if (page == QuickPage.Main) "Close" else "Back")
    ProvideHints(if (more.run != null) listOf(hints.first(), "X" to "More") + hints.drop(1) else hints) {
        when (it) { "B" -> back(); "X" -> more.run?.invoke() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .trapFocus() // D-pad can't wander behind the pop-up
            .background(Color.Black.copy(alpha = 0.35f))
            .onTap(onClose)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Back || e.key == Key.Escape)) { back(); true } else false
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        key(page) { CompositionLocalProvider(LocalMoreAction provides more) {
            Column(
                Modifier
                    .padding(top = 56.dp, end = 4.dp, bottom = HintBarHeight)
                    .popupWidth(380.dp)
                    .background(Lh.colors.surface, RoundedCornerShape(18.dp))
                    .onTap {} // swallow taps inside
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (page == QuickPage.Main) 10.dp else 14.dp),
            ) {
                when (page) {
                    QuickPage.Main -> MainPage(first, from, btEpoch, onBtPermission, tailscale) { page = it }
                    QuickPage.Network -> NetworkPanel(first)
                    QuickPage.Bluetooth -> BluetoothPanel(first, btEpoch, onBtPermission)
                    QuickPage.Tailscale -> TailscalePanel(first, tailscale)
                    QuickPage.Battery -> BatteryPanel(first)
                }
            }
        } }
    }
    FocusOnAppear(first, page)
}

/** Brightness, volume and the on/off switches; [open] shows the page of one. */
@Composable
private fun MainPage(first: FocusRequester, from: QuickPage?, btEpoch: Int, onBtPermission: () -> Unit, tailscale: TailscaleSwitch, open: (QuickPage) -> Unit) {
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val scope = rememberCoroutineScope()
    val wifi = rememberWifiState(resolveNameWithRoot = true)
    val bt = rememberBluetoothState(btEpoch)
    val battery = rememberBatteryState()
    val (vol, volume) = rememberVolume()
    val (brightness, control, refresh) = rememberBrightness()
    val toggleWifi = rememberWifiSwitch(wifi.enabled)
    val toggleBluetooth = rememberBluetoothSwitch(bt.enabled, onBtPermission)
    val toggleSaver = rememberBatterySaverSwitch(battery.powerSave)
    val slider = remember { FocusRequester() }
    var asked by remember { mutableStateOf(false) }
    // The button goes away once it's allowed, so focus moves to the slider that takes its place.
    LaunchedEffect(brightness.allowed) {
        if (brightness.allowed && asked) { asked = false; withFrameNanos { }; runCatching { slider.requestFocus() } }
    }
    fun Modifier.startIf(here: Boolean) = if (here) focusRequester(first) else this

    PanelTitle("Quick settings")
    if (brightness.allowed) {
        LevelSlider(
            "Brightness", "${(brightness.position * 100).roundToInt()}%", brightness.position, read = { control.read().position }, levels = BrightnessScale.MAX,
            Modifier.focusRequester(slider).startIf(from == null), onStep = { up, repeat -> control.step(up, held = repeat > 0) }, onSet = control::set,
            onMore = { context.openFirst(Settings.ACTION_DISPLAY_SETTINGS) },
        )
    } else {
        StatusLine("To change the screen brightness, Lighthouse needs Android's \"Modify system settings\" permission.")
        PillButton("Allow brightness control") { asked = true; scope.launch { control.allow(); refresh() } }
    }
    LevelSlider(
        "Media volume", if (vol.muted) "Muted" else "${vol.level} / ${vol.max}", vol.position, read = { volume.read().position }, levels = vol.max,
        Modifier.startIf(from == null && !brightness.allowed), onStep = volume::step, onSet = { volume.set((it * vol.max).roundToInt()) },
        onMore = { context.openFirst(Settings.Panel.ACTION_VOLUME, Settings.ACTION_SOUND_SETTINGS) },
    )

    fun page(p: QuickPage): () -> Unit = { open(p) }
    val tiles = listOfNotNull<@Composable (Modifier) -> Unit>(
        { m -> SwitchTile("Wi-Fi", if (!wifi.enabled) "Off" else wifi.name ?: if (wifi.connected) "Connected" else "On", wifi.enabled, m.startIf(from == QuickPage.Network), page(QuickPage.Network), toggleWifi) },
        if (bt.available) { m -> SwitchTile("Bluetooth", if (!bt.enabled) "Off" else bt.connectedDevices?.firstOrNull() ?: "On", bt.enabled, m.startIf(from == QuickPage.Bluetooth), page(QuickPage.Bluetooth), toggleBluetooth) } else null,
        { m -> SwitchTile("Mute", if (vol.muted) "On" else "Off", vol.muted, m) { volume.toggleMute() } },
        { m -> SwitchTile("Haptics", if (settings.hapticsEnabled) "On" else "Off", settings.hapticsEnabled, m) { settings.toggleHaptics() } },
        if (battery.level >= 0) { m -> SwitchTile("Battery saver", if (battery.powerSave) "On" else "Off", battery.powerSave, m.startIf(from == QuickPage.Battery), page(QuickPage.Battery), toggleSaver) } else null,
        brightness.adaptive?.takeIf { brightness.allowed }?.let { on -> { m -> SwitchTile("Auto brightness", if (on) "On" else "Off", on, m) { control.setAdaptive(!on) } } },
        if (tailscale.state.installed) { m -> SwitchTile("Tailscale", tailscale.label, tailscale.state.connected, m.startIf(from == QuickPage.Tailscale), page(QuickPage.Tailscale), tailscale::toggle) } else null,
    )
    Pairs(tiles) { tile, m -> tile(m) }
}

/** [items] in rows of two, each as wide as the other; one to a row when text is large, or the labels are cut short. */
@Composable
private fun <T> Pairs(items: List<T>, item: @Composable (T, Modifier) -> Unit) {
    val columns = if (textScale() >= 1.3f) 1 else 2
    items.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { item(it, Modifier.weight(1f)) }
            if (row.size < columns) Spacer(Modifier.weight(1f))
        }
    }
}

/** An on/off switch: filled when on, and [state] says it in words (or what it's connected to). X runs [onMore]. */
@Composable
private fun SwitchTile(label: String, state: String, on: Boolean, modifier: Modifier, onMore: (() -> Unit)? = null, onSwitch: () -> Unit) {
    val ticks = rememberTicks()
    val onToggle = { onSwitch(); ticks.press() }
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) inkOn(Lh.colors.focus) else Lh.colors.text
    Row(
        modifier
            .clearAndSetSemantics {
                contentDescription = "$label, $state"; role = Role.Switch; toggleableState = ToggleableState(on); onClick { onToggle(); true }
                if (onMore != null) customActions = listOf(CustomAccessibilityAction("More") { onMore(); true })
            }
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Lh.colors.focus else if (on) Lh.colors.switchedOn else Lh.colors.button)
            .more(onMore)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { onToggle(); true } else false }
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 14.dp, end = if (onMore == null) 14.dp else 0.dp, top = 7.dp, bottom = 7.dp)) {
            Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state, color = ink.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        onMore?.let { MoreArrow(ink.copy(alpha = 0.75f), Modifier.fillMaxHeight(), it) }
    }
}

/** Silent with root; otherwise Android 10+ only allows its own floating Wi-Fi panel to switch it. */
@Composable
private fun rememberWifiSwitch(enabled: Boolean): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { scope.launch { if (!RootRadios.setWifi(!enabled)) context.openFirst(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS) } }
}

/** Silent with root; without it, "on" is Android's small confirmation dialog over Lighthouse (not the settings app). */
@Composable
private fun rememberBluetoothSwitch(enabled: Boolean, onPermission: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val requestEnable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    return {
        scope.launch {
            if (RootRadios.setBluetooth(!enabled)) return@launch
            when {
                enabled -> context.openFirst(Settings.ACTION_BLUETOOTH_SETTINGS) // apps can't switch it off
                !context.hasBluetoothPermission() -> onPermission()
                else -> runCatching { requestEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    .onFailure { context.openFirst(Settings.ACTION_BLUETOOTH_SETTINGS) }
            }
        }
    }
}

/** Silent with root; otherwise the system battery-saver screen (apps can't switch it). */
@Composable
private fun rememberBatterySaverSwitch(on: Boolean): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { scope.launch { if (!RootRadios.setBatterySaver(!on)) context.openFirst(Settings.ACTION_BATTERY_SAVER_SETTINGS) } }
}

/** Wi-Fi's page, with Ethernet when wired. */
@Composable
private fun NetworkPanel(first: FocusRequester) {
    val ethernet = rememberEthernetState()
    PanelTitle(if (ethernet.connected) "Network" else "Wi-Fi")
    if (ethernet.connected) {
        PanelSubtitle("Ethernet")
        StatusLine(ethernet.address?.let { "Connected · $it" } ?: "Connected", Lh.colors.text)
        PanelSubtitle("Wi-Fi")
    }
    WifiSection(first)
}

@Composable
private fun WifiSection(first: FocusRequester) {
    val context = LocalContext.current
    var epoch by remember { mutableIntStateOf(0) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { epoch++ }
    val wifi = rememberWifiState(resolveNameWithRoot = true, epoch = epoch)
    StatusLine(
        when {
            !wifi.enabled -> "Off"
            !wifi.connected -> "Not connected"
            wifi.name != null -> "Connected to ${wifi.name}"
            else -> "Connected"
        },
        if (wifi.connected) Lh.colors.text else Lh.colors.textMuted,
    )
    // One button: Android's panel for choosing a network leads to its Wi-Fi settings.
    PillButton(if (wifi.enabled) "Choose network" else "Wi-Fi settings", Modifier.focusRequester(first)) {
        if (wifi.enabled) context.openFirst(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS) else context.openFirst(Settings.ACTION_WIFI_SETTINGS)
    }
    val nameSource = io.cttech.lighthouse.system.LocalAppSettings.current.wifiNameSource
    if (wifi.connected && wifi.name == null && nameSource in setOf(io.cttech.lighthouse.system.WifiNameSource.Auto, io.cttech.lighthouse.system.WifiNameSource.Location)) {
        // Without root, Android only reveals network names with location permission AND Location switched on.
        when {
            !context.hasLocationPermission() -> {
                StatusLine("Android shares the network name only with apps allowed to use location. Lighthouse uses it just for this.")
                PillButton("Show network name") { askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            }
            !context.isLocationOn() -> {
                StatusLine("Location is off, so Android hides the network name.")
                PillButton("Turn on Location") { context.openFirst(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
            }
        }
    }
}

/**
 * Turns Tailscale on and off through its own broadcasts. Tailscale doesn't report back, so Lighthouse watches the VPN
 * appear or go, and says so if nothing happens.
 */
private class TailscaleSwitch(private val context: Context) {
    var state by mutableStateOf(TailscaleState(installed = false, connected = false))
    /** The state just asked for, until the VPN matches it or [TAILSCALE_WAIT_MS] passes. */
    var asked by mutableStateOf<Boolean?>(null)
    var noResponse by mutableStateOf(false)

    val label get() = when {
        asked == true -> "Connecting…"
        asked == false -> "Disconnecting…"
        noResponse -> "No response"
        else -> if (state.connected) "On" else "Off"
    }

    fun toggle() {
        noResponse = false
        asked = !state.connected
        if (state.connected) Tailscale.disconnect(context) else Tailscale.connect(context)
    }
}

@Composable
private fun rememberTailscaleSwitch(): TailscaleSwitch {
    val context = LocalContext.current
    val now = rememberTailscaleState()
    val switch = remember(context) { TailscaleSwitch(context) }
    switch.state = now
    LaunchedEffect(now.connected) { switch.noResponse = false } // it did, only later
    LaunchedEffect(switch.asked, now.connected) {
        val want = switch.asked ?: return@LaunchedEffect
        if (want != now.connected) {
            kotlinx.coroutines.delay(TAILSCALE_WAIT_MS)
            switch.noResponse = true
        }
        switch.asked = null
    }
    return switch
}

/** Tailscale's state, and the exit node from Settings → System. */
@Composable
private fun TailscalePanel(first: FocusRequester, switch: TailscaleSwitch) {
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val ts = switch.state
    var exitNote by remember { mutableStateOf<String?>(null) }
    PanelTitle("Tailscale")
    StatusLine(
        if (ts.connected && switch.asked == null) "On" + (ts.address?.let { " · $it" } ?: "") else switch.label,
        if (ts.connected) Lh.colors.text else Lh.colors.textMuted,
    )
    if (switch.noResponse) StatusLine("Tailscale didn't respond. Open it to sign in or allow its VPN; it may also have shown a notification.")
    PillButton("Open Tailscale", Modifier.focusRequester(first)) { Tailscale.launchIntent(context)?.let { runCatching { context.startActivity(it) } } }
    val exitNode = settings.tailscaleExitNode.trim()
    if (ts.connected && exitNode.isNotEmpty()) {
        PillButton("Use exit node $exitNode") {
            Tailscale.useExitNode(context, exitNode, settings.tailscaleExitNodeLan)
            exitNote = "Asked Tailscale to use $exitNode. If it can't, Tailscale shows a notification."
        }
        PillButton("Stop using exit node") {
            Tailscale.useExitNode(context, null, allowLanAccess = false)
            exitNote = "Asked Tailscale to stop using an exit node."
        }
    }
    exitNote?.let { StatusLine(it) }
}

private const val TAILSCALE_WAIT_MS = 10_000L

@Composable
private fun BluetoothPanel(first: FocusRequester, btEpoch: Int, onPermission: () -> Unit) {
    val context = LocalContext.current
    val bt = rememberBluetoothState(btEpoch)
    PanelTitle("Bluetooth")
    StatusLine(if (bt.enabled) "On" else "Off", if (bt.enabled) Lh.colors.text else Lh.colors.textMuted)
    if (bt.enabled) {
        when {
            bt.connectedDevices == null -> PillButton("Show connected devices", onClick = onPermission)
            bt.connectedDevices.isEmpty() -> StatusLine("No devices connected")
            else -> bt.connectedDevices.forEach { StatusLine("• $it", Lh.colors.text) }
        }
    }
    // Pairing new devices stays a system screen.
    PillButton("Pair a device", Modifier.focusRequester(first)) { context.openFirst(Settings.ACTION_BLUETOOTH_SETTINGS) }
}

@Composable
private fun BatteryPanel(first: FocusRequester) {
    val context = LocalContext.current
    val b = rememberBatteryState()
    PanelTitle("Battery")
    StatusLine(
        "${b.level}% · " + when {
            b.full && b.plugged -> "Fully charged · plugged in"
            b.full -> "Fully charged"
            b.charging -> b.chargeTimeRemainingMs?.let { "Charging · ${formatDuration(it)} to full" } ?: "Charging"
            else -> "On battery"
        },
        Lh.colors.text,
    )
    StatusLine(listOfNotNull(b.temperatureC?.let { "Temperature %.0f °C".format(it) }, "Health ${b.health.lowercase()}").joinToString(" · "))
    PillButton("Battery usage", Modifier.focusRequester(first)) { context.openFirst(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS) }
}

private fun formatDuration(ms: Long): String {
    val mins = (ms / 60_000).coerceAtLeast(1)
    return if (mins >= 60) "${mins / 60} h ${mins % 60} m" else "$mins min"
}

/**
 * Focusable slider: D-pad left/right steps it; touch drags or taps to any place. [position] and what [onSet] gets run
 * from 0 to 1; [read] is where it is right now, out of [levels] (for the haptic tick); [value] is how it's written ("8 / 15", "60%").
 */
@Composable
private fun LevelSlider(
    label: String, value: String, position: Float, read: () -> Float, levels: Int, modifier: Modifier = Modifier,
    onStep: (up: Boolean, repeat: Int) -> Unit, onSet: (Float) -> Unit, onMore: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    // [read] rather than [position], which only catches up a moment after a change.
    val change by rememberUpdatedState { press: Boolean, act: () -> Unit ->
        val before = read()
        act()
        if (SliderTicks.ticks(before, read(), levels, press)) ticks.step()
    }
    val set by rememberUpdatedState { to: Float, press: Boolean -> change(press) { onSet(to) } }
    Column(modifier
        .fillMaxWidth()
        .more(onMore)
        .tickOnFocus()
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val repeat = e.nativeKeyEvent.repeatCount // 0 for the press itself, then counts while it's held
            when (e.key) {
                Key.DirectionLeft -> { change(repeat == 0) { onStep(false, repeat) }; true }
                Key.DirectionRight -> { change(repeat == 0) { onStep(true, repeat) }; true }
                else -> false
            }
        }
        .semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..1f)
            setProgress { set(it.coerceIn(0f, 1f), true); true }
            customActions = listOf(CustomAccessibilityAction("More") { onMore(); true })
        }
        .focusable(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Lh.colors.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(value, color = Lh.colors.textMuted, fontSize = 14.sp)
            MoreArrow(Lh.colors.textMuted, Modifier.height(20.dp).offset(x = 12.dp), onMore)
        }
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(28.dp) // generous touch target around a thin track
                .pointerInput(Unit) { detectTapGestures { set((it.x / size.width).coerceIn(0f, 1f), true) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { set((it.x / size.width).coerceIn(0f, 1f), true) }) { pointer, _ ->
                        set((pointer.position.x / size.width).coerceIn(0f, 1f), false)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val track = if (focused) 10.dp else 8.dp
            Box(Modifier.fillMaxWidth().height(track).clip(RoundedCornerShape(50)).background(Lh.colors.text.copy(alpha = 0.14f)))
            Box(Modifier.fillMaxWidth(position).height(track).clip(RoundedCornerShape(50)).background(if (focused) Lh.colors.text else Lh.colors.accent))
            val thumb = 22.dp
            Box(
                Modifier
                    .offset(x = (maxWidth - thumb) * position)
                    .size(thumb)
                    .clip(CircleShape)
                    .background(Lh.colors.text),
            )
        }
        if (focused) {
            Spacer(Modifier.height(4.dp))
            Text("◀ ▶ to adjust", color = Lh.colors.textMuted, fontSize = 12.sp, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

@Composable
private fun PanelTitle(text: String) = Text(text, color = Lh.colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })

@Composable
private fun PanelSubtitle(text: String) = Text(text, color = Lh.colors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp).semantics { heading() })

@Composable
private fun StatusLine(text: String, color: Color = Lh.colors.textMuted) = Text(text, color = color, fontSize = 15.sp, lineHeight = 20.sp)

/** [switch]: it turns something on or off, which can be felt. [says]: what TalkBack reads when [label] is a symbol. */
@Composable
fun PillButton(label: String, modifier: Modifier = Modifier, switch: Boolean = false, says: String? = null, onClick: () -> Unit) {
    val ticks = rememberTicks()
    val act = { onClick(); if (switch) ticks.press() }
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (focused) Lh.colors.focus else Lh.colors.button)
            .tickOnFocus()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.ButtonA) { act(); true } else false }
            .clickable(role = Role.Button, onClick = act)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(
            label, color = if (focused) inkOn(Lh.colors.focus) else Lh.colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = if (says != null) Modifier.clearAndSetSemantics { contentDescription = says } else Modifier,
        )
    }
}

/**
 * For actions that can't be undone: the first press asks ([confirmLabel]), the second does it.
 * Moving away, or a few seconds without a second press, cancels.
 */
@Composable
fun ConfirmPillButton(label: String, confirmLabel: String, modifier: Modifier = Modifier, onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    val ticks = rememberTicks()
    LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
    PillButton(if (armed) confirmLabel else label, modifier.onFocusChanged { if (!it.isFocused) armed = false }) {
        if (armed) { armed = false; onConfirm() } else { armed = true; ticks.press() }
    }
}

/** Starts the first intent action that resolves (system panel, then full settings page). */
private fun Context.openFirst(vararg actions: String) {
    for (action in actions) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(intent) }.isSuccess) return
    }
}

/** Runtime BLUETOOTH_CONNECT request; [onResult] bumps the epoch so Bluetooth state re-reads. */
@Composable
fun rememberBluetoothPermissionRequest(onResult: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult() }
    return { launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
}

@Composable
fun rememberBtEpoch(): Pair<Int, () -> Unit> {
    var epoch by remember { mutableIntStateOf(0) }
    return epoch to { epoch++ }
}
