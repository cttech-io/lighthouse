# Emulator support

Which emulator Lighthouse starts for each system, and whether that launch has been checked on a real device.

- ✅ **Tested**: a game launched from Lighthouse reached gameplay on a device.
- 🟡 **Expected to work**: Lighthouse knows how to start it (package, activity and how it takes the game file come from the emulator's own manifest and source), but nobody has confirmed it on a device yet.
- 🧪 **Emulator-checked**: a launch from Lighthouse checked on an Android emulator (Android 17, no root) with free homebrew or test software, such as the [240p Test Suite](https://github.com/ArtemioUrbina/240pTestSuite). "Reaches gameplay" means the program ran; "launch confirmed" means the emulator opened the file Lighthouse gave it but couldn't run it there (usually graphics the emulator can't provide).
- ⚠️ **Known risk**: expected to work, with a specific way it might not.

Where a system has more than one emulator, the first one installed is used; choose another for the whole system in **Settings → Emulators**, or for one game in its options (**Emulator**). Lighthouse doesn't install emulators: get them from the links in Settings → Emulators, or from where you usually do.

Tested devices so far: **AYN Odin 2 Portal** (rooted), plus Android's emulator on a Mac (Android 17, unrooted) for the 🧪 rows (December 2026: RetroArch 1.22.2, Dolphin 2609b, Flycast 2.7, PPSSPP 1.20.4, melonDS 2.0.1, Azahar 2127.1). Results from other handhelds, especially **without root**, are very welcome: see [Reporting a result](#reporting-a-result).

## Consoles

| System | Emulator | Game files | Status | Notes |
|---|---|---|---|---|
| Switch | [Eden](https://eden-emu.dev/) | `.xci` `.nsp` `.nca` `.nro` `.nsz` `.xcz` | ✅ Tested | |
| Switch | [Eden Nightly](https://git.eden-emu.dev/eden-ci/nightly/releases) | as Eden | 🟡 Expected | Same launch as Eden. |
| Switch | [Lemon](https://github.com/Ghael-V/Lemon-Project/releases) | as Eden | 🟡 Expected | Opens compressed `.nsz` / `.xcz`. |
| Switch | [Peanuts Native](https://github.com/igawa6/peanuts-native/releases) | `.nup` | 🟡 Expected | Games built by Peanuts Native always open in it; a game it hasn't built yet opens Peanuts on it. |
| PS3 | [ARMSX3](https://github.com/ARMSX2/ARMSX3/releases) | `.iso` `.chd`, `.ps3` (Frontend Export), game folders (`PS3_GAME/USRDIR/EBOOT.BIN`) | ✅ Tested | Tested with a game folder on an AYN Odin 3 Portal; the other file types aren't tested yet. A game folder is listed by the title in its `PARAM.SFO`. ARMSX3 opens it itself, so it needs access to that folder: All files access, or the folder added in ARMSX3. |
| Xbox 360 | [Xendroid+](https://github.com/phforner0/Xendroid-Plus/releases) | `.iso` `.zar` | 🟡 Expected | |
| PS2 | [ARMSX2](https://github.com/ARMSX2/ARMSX2/releases) | `.iso` `.chd` `.cso` `.zso` `.cue` `.bin` `.gz` | ✅ Tested | |
| PS1 | [DuckStation](https://www.duckstation.org/) | `.cue` `.chd` `.pbp` `.m3u` `.iso` | 🟡 Expected | Fixed since the last device test: `.cue` + `.bin` games now get access to the whole folder. Needs a re-test. |
| PS1 | RetroArch · PCSX ReARMed | as DuckStation | 🟡 Expected | Used when DuckStation isn't installed. |
| PSP | [PPSSPP](https://www.ppsspp.org/download/) (or Gold) | `.iso` `.cso` `.chd` `.elf` | ✅ Tested | 🧪 also reaches gameplay on the emulator. |
| PSP | PPSSPP | `.pbp` | ⚠️ Known risk | PPSSPP treats a `.pbp` as a Memory Stick app and can't open one through Lighthouse's link ("Could not find executable"). Seen with homebrew; PSN-style `.pbp` games likely the same. Use the `.iso` / `.cso`. |
| GameCube | [Dolphin](https://dolphin-emu.org/download/) | `.iso` `.gcm` `.ciso` `.gcz` `.rvz` `.tgc` `.dol` `.elf` | 🧪 Launch confirmed | Dolphin opens and starts the file (its log says "Running" with the right path), then closes: it can't run its graphics on the emulator, launched by Lighthouse or by hand. Gameplay needs a device. |
| Wii | Dolphin | `.iso` `.wbfs` `.rvz` `.wia` `.ciso` `.gcz` `.dol` `.elf` | 🧪 Launch confirmed | As GameCube. |
| 3DS | [Azahar](https://azahar-emu.org/) | `.3ds` `.cci` `.cxi` `.3dsx` `.cia` | 🧪 Reaches gameplay | Checked with homebrew (`.3dsx`). Finish Azahar's own first-run setup (it asks for All files access and a user folder) before launching from Lighthouse, or Lighthouse's launch lands on that setup. |
| DS | [melonDS](https://github.com/rafaelvcaetano/melonDS-android/releases) | `.nds` `.dsi` `.srl` `.ids` | 🧪 Launch confirmed | melonDS opens and reads the file Lighthouse gives it (the only homebrew to hand was a DSi title, which needs DSi files). melonDS needs the DS BIOS/firmware set up in its own settings for some games. |
| Dreamcast | [Flycast](https://github.com/flyinghead/flycast/releases) | `.chd` `.cdi` | 🧪 Reaches gameplay | From Lighthouse 0.3.2: before that, Flycast refused Lighthouse's link ("Storage access failed: Invalid URI"). |
| Dreamcast | Flycast | `.gdi` `.cue` | ⚠️ Known risk | Split games name their track files; Flycast may not be able to open the tracks through the link Lighthouse gives it. `.chd` avoids this. |
| N64 | RetroArch · Mupen64Plus-Next | `.z64` `.n64` `.v64` `.zip` `.7z` | 🟡 Expected | Uses the GLES3 build of the core, else GLES2 (RetroArch's Android build has no plain one). Needs a re-test since that change. |
| GBA | RetroArch · mGBA | `.gba` `.zip` `.7z` | ✅ Tested | 🧪 also on the emulator. |
| Game Boy / Color | RetroArch · mGBA | `.gbc` `.gb` `.zip` `.7z` | ✅ Tested | 🧪 also on the emulator. |
| NES | RetroArch · FCEUmm (or Nestopia, QuickNES) | `.nes` `.unf` `.unif` `.fds` `.zip` `.7z` | 🧪 Reaches gameplay | |
| SNES | RetroArch · Snes9x (any Snes9x build) | `.smc` `.sfc` `.fig` `.swc` `.zip` `.7z` | 🧪 Reaches gameplay | |
| Mega Drive | RetroArch · Genesis Plus GX (or PicoDrive) | `.md` `.gen` `.smd` `.68k` `.bin` `.zip` `.7z` | 🧪 Reaches gameplay | |
| Master System | RetroArch · Genesis Plus GX (or PicoDrive) | `.sms` `.zip` `.7z` | 🟡 Expected | Same core and launch as Mega Drive (🧪). |
| Game Gear | RetroArch · Genesis Plus GX (or PicoDrive) | `.gg` `.zip` `.7z` | 🟡 Expected | Same core and launch as Mega Drive (🧪). |
| PC Engine | RetroArch · Beetle PCE Fast (or Beetle PCE) | `.pce` `.sgx` `.zip` `.7z` | 🧪 Reaches gameplay | |
| Atari 2600 | RetroArch · Stella (or Stella 2014) | `.a26` `.bin` `.zip` `.7z` | 🟡 Expected | |

## PC games and streaming

| Source | App | Status | Notes |
|---|---|---|---|
| Steam, Epic, GOG and others | DroidDeck | ✅ Tested (Steam) | Through its frontend sync. The other stores' games haven't been tested on a device yet. |
| Steam, Epic, GOG and others | [GameNative](https://github.com/utkarshdalal/GameNative/releases) | ✅ Tested | Through its frontend sync / Export for frontend. |
| Games on your PCs | Moonlight | ✅ Tested | Read from Moonlight; no folders needed. |

## RetroArch

RetroArch emulates many systems through **cores**, which are installed inside RetroArch. Lighthouse starts the right core for each system, and tells you when it isn't installed.

| | Status | Notes |
|---|---|---|
| A core is missing (no root) | 🧪 Checked | A one-time notice per core ("Check you have the core") explains how to download it in RetroArch (Main Menu → Online Updater → Core Downloader). If you play anyway without it, RetroArch opens to a black screen: press Home, and download the core. |
| A core is missing (root) | 🟡 Expected | **Download core** in the "Core not installed" pop-up installs it from libretro's build server. |

## Not supported yet

Only added when someone asks: Citron / Sudachi (Switch), NetherSX2 (PS2), DraStic (DS), Redream (Dreamcast), and a way to set up an emulator Lighthouse doesn't know yourself.

## Reporting a result

Tried one? Please file a [**Device report**](https://github.com/cttech-io/lighthouse/issues/new?template=device_report.yml) (see [Testing Lighthouse](TESTING.md)) or comment on [#20](https://github.com/cttech-io/lighthouse/issues/20) with:

- the system and emulator (and its version),
- your device and Android version, and whether it's rooted,
- whether the game reached gameplay, and if not, what happened (the emulator didn't open, opened on its menu, showed an error…).

Homebrew games are fine for this: what matters is that Lighthouse's launch gets the game running.
