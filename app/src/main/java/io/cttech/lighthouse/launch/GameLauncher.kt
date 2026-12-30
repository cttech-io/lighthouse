package io.cttech.lighthouse.launch

import io.cttech.lighthouse.library.MoonlightApp
import io.cttech.lighthouse.library.MoonlightSource
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.system.Root
import io.cttech.lighthouse.system.startActivityOnHomeDisplay
import io.cttech.lighthouse.system.readIdText
import io.cttech.lighthouse.library.PlatformCatalog
import java.io.File

/** An app that would play the game, and where to get it. */
data class MissingApp(val name: String, val website: String?)

private const val MOONLIGHT_WEBSITE = "https://github.com/moonlight-stream/moonlight-android/releases"

/** What happened when we tried to start a game; anything but [Started] is shown to the user with a fix. */
sealed interface LaunchResult {
    /** [pkg]: the app that was started (the emulator, game or Moonlight), whose time in front is the play time. */
    data class Started(val pkg: String?) : LaunchResult
    /** No profile for this platform has its app installed. [apps] are the ones that would work. */
    data class EmulatorMissing(val apps: List<MissingApp>) : LaunchResult
    /** e.g. RetroArch without storage permission: it can't open ROMs by path. */
    data class NeedsStoragePermission(val profile: LaunchProfile, val pkg: String) : LaunchResult
    /** [corePath] is the preferred core; [alternatives] are every core the profile accepts (including it). */
    data class CoreMissing(val profile: LaunchProfile, val corePath: String, val alternatives: List<String> = listOf(corePath)) : LaunchResult
    /**
     * A core-based game on a device where the core can't be checked (no root): the player is told once, per core, to
     * make sure it's downloaded. Not an error; playing anyway launches the game.
     */
    data class CoreUnchecked(val profile: LaunchProfile, val corePath: String, val alternatives: List<String>) : LaunchResult
    /** The game is on an SD card that isn't in the device (or can't be read). */
    data class CardOut(val title: String) : LaunchResult
    data class Failed(val message: String) : LaunchResult
}

/** One emulator for a platform as Settings shows it: installed?, can it read ROMs?, is its core there? */
data class EmulatorStatus(
    val profile: LaunchProfile,
    /** Installed package, or null when not installed. */
    val pkg: String?,
    val storageOk: Boolean,
    /** true/false when checkable (root), null when it can't be checked. */
    val corePresent: Boolean?,
)

/**
 * [preferredProfile]: platform id -> the profile id the user chose in Settings, if any.
 * [gameProfile]: game key -> the profile id chosen for that one game in its options, if any.
 */
class GameLauncher(
    private val context: Context,
    private val preferredProfile: (String) -> String? = { null },
    private val gameProfile: (String) -> String? = { null },
    /** Just after a boot: storage that isn't there may only be late. */
    private val storageStarting: () -> Boolean = { false },
) {
    private val pm = context.packageManager

    /**
     * The platform's profiles that open files with [extension] (see [LaunchProfiles.forExtension]); null for the
     * platform's emulator as Settings shows it.
     */
    private fun profiles(platformId: String, extension: String?): List<LaunchProfile> =
        LaunchProfiles.forExtension(LaunchProfiles.forPlatform(context, platformId), extension)

    /** The platform's profiles for [extension] whose emulator is installed, with the installed package, in profile order. */
    fun installedProfiles(platformId: String, extension: String? = null): List<Pair<LaunchProfile, String>> =
        profiles(platformId, extension).mapNotNull { p -> p.packages.firstOrNull(::isInstalled)?.let { p to it } }

    /**
     * Installed profile used for [platformId] (and a file with [extension]): the one chosen for the game with [gameKey],
     * else the platform's, else the first installed one. A choice whose emulator has been uninstalled, or that doesn't
     * open this type of file, is skipped.
     */
    fun activeProfile(platformId: String, gameKey: String? = null, extension: String? = null): Pair<LaunchProfile, String>? {
        val installed = installedProfiles(platformId, extension)
        val chosen = listOfNotNull(gameKey?.let(gameProfile), preferredProfile(platformId))
        return chosen.firstNotNullOfOrNull { id -> installed.firstOrNull { it.first.id == id } } ?: installed.firstOrNull()
    }

    /** Every known emulator for [platformId] (and files with [extension]), installed or not, for Settings → Emulators. */
    suspend fun status(platformId: String, extension: String? = null): List<EmulatorStatus> =
        profiles(platformId, extension).map { p ->
            val pkg = p.packages.firstOrNull(::isInstalled)
            val core = if (p.cores.isEmpty()) true else if (pkg != null) findCore(p.cores.map { it.replace("{package}", pkg) }).second else null
            EmulatorStatus(p, pkg, storageOk = pkg == null || !p.needsStorage || canReadStorage(pkg), corePresent = core)
        }

    /**
     * Android apps launch directly; ROMs and shortcuts go through the platform's launch profile.
     * [needsCoreHint] says whether a profile's one-time "download the core" notice is still due.
     */
    suspend fun launch(game: Game, needsCoreHint: (profileId: String) -> Boolean = { false }): LaunchResult {
        game.packageName?.let { pkg ->
            val intent = pm.getLaunchIntentForPackage(pkg) ?: return LaunchResult.Failed("${game.title} can't be opened")
            return start(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (game.platformId == PlatformCatalog.SHORTCUTS) {
            val (pkg, id) = game.key.substringAfter('|').split('/', limit = 2).takeIf { it.size == 2 } ?: return LaunchResult.Failed("Broken shortcut")
            return if (io.cttech.lighthouse.library.PinnedShortcuts.launch(context, pkg, id)) LaunchResult.Started(pkg)
            else LaunchResult.Failed("${game.title} couldn't be opened. Is Lighthouse still the default Home app?")
        }
        if (game.platformId == PlatformCatalog.MOONLIGHT) {
            if (!MoonlightSource.installed(context)) return LaunchResult.EmulatorMissing(listOf(MissingApp("Moonlight", MOONLIGHT_WEBSITE)))
            val locator = game.key.substringAfter('|')
            // The PC name and HDR flag come from the last read; without one, Moonlight looks the PC up by its id.
            val app = MoonlightSource.app(locator) ?: MoonlightApp(
                locator.substringBefore('/'), "", locator.substringAfter('/').toIntOrNull() ?: return LaunchResult.Failed("Unknown Moonlight game"),
                game.title, hdr = false,
            )
            Log.i(TAG, "launch ${game.title} via Moonlight on ${app.hostName} (${app.hostUuid}/${app.appId})")
            return start(MoonlightSource.launchIntent(app))
        }
        val path = game.path ?: return LaunchResult.Failed("No file for ${game.title}")
        // Said here, rather than leaving an emulator to fail on a file that isn't there.
        if (game.offline) return LaunchResult.CardOut(game.title)
        if (io.cttech.lighthouse.library.folderIsOffline(File(path).parent.orEmpty(), mountedRoots()) { true }) {
            return if (storageStarting() || io.cttech.lighthouse.library.onInternalStorage(path)) LaunchResult.Failed("The device's storage is still starting up. Try again in a moment.")
            else LaunchResult.CardOut(game.title)
        }
        if (!File(path).exists()) return LaunchResult.Failed("${File(path).name} isn't there any more. It may have been moved or deleted.")
        val extension = File(path).extension
        val (profile, pkg) = activeProfile(game.platformId, game.key, extension)
            ?: return LaunchResult.EmulatorMissing(profiles(game.platformId, extension).map { MissingApp(it.displayName, it.website) })

        if (profile.needsStorage && !canReadStorage(pkg)) return LaunchResult.NeedsStoragePermission(profile, pkg)
        val core = if (profile.cores.isEmpty()) null else {
            // Only checkable with root (it's inside the emulator's private data); without root, let it try the first.
            val candidates = profile.cores.map { it.expand(pkg, path) }
            val (core, present) = findCore(candidates)
            if (present == false) return LaunchResult.CoreMissing(profile, core, candidates)
            if (present == null && needsCoreHint(profile.id)) return LaunchResult.CoreUnchecked(profile, core, candidates)
            core
        }

        val intent = Intent(profile.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (profile.activity != null) intent.component = ComponentName(pkg, profile.activity) else intent.setPackage(pkg)
        val folder = File(path).isDirectory
        if (folder) {
            // A file link only opens that one file. The emulator reads a folder with its own storage access.
            val extra = profile.folderExtra ?: return LaunchResult.Failed("${profile.displayName} can't open a game that's a folder")
            intent.putExtra(extra, folderLink(path))
        } else when (profile.rom) {
            RomDelivery.CONTENT -> {
                val uri = romUri(File(path))
                intent.setDataAndType(uri, profile.mime ?: "application/octet-stream")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            RomDelivery.DOCUMENT -> {
                intent.setDataAndType(RomDocumentProvider.uriFor("${context.packageName}.romdocs", File(path)), profile.mime ?: "application/octet-stream")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            RomDelivery.EXTRAS -> Unit
            RomDelivery.STEAM_APP_ID -> {
                // A shortcut file holds one decimal game ID. Steam IDs fit an Int (GameNative reads an Int);
                // DroidDeck's own added games use the unsigned 64-bit range, which it accepts as a String.
                val file = File(path)
                val id = file.readIdText()?.takeIf { it.isNotEmpty() && it.length <= 20 && it.all(Char::isDigit) && !it.startsWith("0") }
                    ?: return LaunchResult.Failed("${file.name} doesn't contain a game ID")
                id.toIntOrNull()?.let { intent.putExtra("app_id", it) } ?: intent.putExtra("app_id", id)
                // Both apps also write .epic, .gog and so on for their other stores.
                intent.putExtra("game_source", PlatformCatalog.pcGameSource(game.platformId, file.extension))
            }
        }
        if (!folder) profile.extras.forEach { (k, v) ->
            when (v) {
                is Boolean -> intent.putExtra(k, v)
                else -> intent.putExtra(k, v.toString().expand(pkg, path).replace("{core}", core.orEmpty()))
            }
        }
        if (!folder && profile.extras.values.any { it is String && "{uri}" in it }) grantWithCompanions(intent, File(path))
        Log.i(TAG, "launch ${game.title} via ${profile.id} ($pkg): $intent extras=${intent.extras?.keySet()}")
        return start(intent)
    }

    private fun mountedRoots(): List<String> =
        context.getSystemService(android.os.storage.StorageManager::class.java).storageVolumes
            .filter { it.state == android.os.Environment.MEDIA_MOUNTED }.mapNotNull { it.directory?.absolutePath }

    /** Opens the emulator's app-info page so the user can allow storage ("Files and media"). */
    fun openAppInfo(pkg: String) {
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Root extra: grant an emulator storage access in one step (only after the user asks). */
    suspend fun grantStorageWithRoot(pkg: String): Boolean =
        Root.run(
            "pm grant $pkg ${Manifest.permission.READ_EXTERNAL_STORAGE}; " +
                "pm grant $pkg ${Manifest.permission.WRITE_EXTERNAL_STORAGE}; " +
                "appops set $pkg READ_EXTERNAL_STORAGE allow; appops set $pkg WRITE_EXTERNAL_STORAGE allow",
        ) != null && canReadStorage(pkg)

    private fun canReadStorage(pkg: String): Boolean =
        pm.checkPermission(Manifest.permission.READ_EXTERNAL_STORAGE, pkg) == PackageManager.PERMISSION_GRANTED

    /** Whether [core] exists: true/false only when root can see the emulator's data folder, else null (don't block). */
    private suspend fun corePresent(core: String): Boolean? =
        when (Root.run(coreCheckCommand(core))?.trim()) {
            "present" -> true
            "absent" -> false
            else -> null
        }

    /** The first of [cores] that's installed (true); else the first, with false if root saw none, null if it couldn't look. */
    private suspend fun findCore(cores: List<String>): Pair<String, Boolean?> {
        var unknown = false
        for (core in cores) when (corePresent(core)) {
            true -> return core to true
            null -> unknown = true
            false -> Unit
        }
        return cores.first() to if (unknown) null else false
    }

    private fun isInstalled(pkg: String): Boolean = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess

    private fun romUri(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.roms", file)

    /**
     * A link passed in an extra (not as the intent's data) only carries its read grant through ClipData. For a .cue or
     * .m3u that names other files, the grant covers the game's folder instead: emulators such as DuckStation build the
     * track links themselves (spaces left unencoded), which an exact-link grant doesn't match but a folder grant does.
     */
    private fun grantWithCompanions(intent: Intent, rom: File) {
        val clip = ClipData.newRawUri(null, romUri(rom))
        val folder = rom.absoluteFile.parentFile
        if (folder != null && RomCompanions.of(rom).isNotEmpty()) {
            clip.addItem(ClipData.Item(romUri(folder)))
            intent.addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
        }
        intent.clipData = clip
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun String.expand(pkg: String, path: String) = this
        .let { if ("{uri}" in it) it.replace("{uri}", romUri(File(path)).toString()) else it }
        .replace("{path}", path)
        .replace("{package}", pkg)
        .replace("{ime}", Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty())

    private fun start(intent: Intent): LaunchResult = try {
        context.startActivityOnHomeDisplay(intent)
        LaunchResult.Started(intent.component?.packageName ?: intent.`package`)
    } catch (e: ActivityNotFoundException) {
        LaunchResult.Failed("The emulator didn't accept the game (${e.message})")
    } catch (e: SecurityException) {
        LaunchResult.Failed("Android blocked the launch (${e.message})")
    }

    internal companion object {
        private const val TAG = "LighthouseLaunch"

        /**
         * The link Android's file picker gives for [path], which an emulator can match to a games folder picked there or
         * turn back into the path. The bare path if it isn't on a storage volume.
         */
        fun folderLink(path: String): String {
            val (volume, rest) = Regex("^/storage/(emulated/0|[^/]+)/(.+)$").find(path)?.destructured ?: return path
            val id = (if (volume == "emulated/0") "primary" else volume) + ":" + rest
            return "content://com.android.externalstorage.documents/document/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        }

        /**
         * Shell test for a core file in another app's private data. su inherits Lighthouse's mount namespace, where
         * Android 11+ app data isolation hides other apps' /data/user/0 folders, so look through init's root instead.
         * Reports "unknown" if even the emulator's data folder isn't visible, so a failed check never blocks a launch.
         */
        fun coreCheckCommand(core: String): String {
            val file = "/proc/1/root$core"
            val dataDir = file.substringBeforeLast('/').substringBeforeLast('/')
            return "if [ -f ${Root.quote(file)} ]; then echo present; " +
                "elif [ -d ${Root.quote(dataDir)} ]; then echo absent; else echo unknown; fi"
        }
    }
}
