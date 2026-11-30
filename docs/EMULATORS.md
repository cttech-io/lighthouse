# Emulator support

Which emulator Lighthouse starts for each system, and whether that launch has been checked on a real device.

- ✅ **Tested**: a game launched from Lighthouse reached gameplay on a device.
- 🟡 **Expected to work**: Lighthouse knows how to start it (package, activity and how it takes the game file come from the emulator's own manifest and source), but nobody has confirmed it on a device yet.
- ⚠️ **Known risk**: expected to work, with a specific way it might not.

Where a system has more than one emulator, the first one installed is used; choose another for the whole system in **Settings → Emulators**, or for one game in its options (**Emulator**). Lighthouse doesn't install emulators: get them from the links in Settings → Emulators, or from where you usually do.

Tested devices so far: **AYN Odin 2 Portal** (rooted). Results from other handhelds, especially **without root**, are very welcome: see [Reporting a result](#reporting-a-result).

## Consoles

| System | Emulator | Game files | Status | Notes |
|---|---|---|---|---|
| Switch | [Eden](https://eden-emu.dev/) | `.xci` `.nsp` `.nca` `.nro` `.nsz` `.xcz` | ✅ Tested | |
| Switch | [Eden Nightly](https://git.eden-emu.dev/eden-ci/nightly/releases) | as Eden | 🟡 Expected | Same launch as Eden. |
| Switch | [Lemon](https://github.com/Ghael-V/Lemon-Project/releases) | as Eden | 🟡 Expected | Opens compressed `.nsz` / `.xcz`. |
| Switch | [Peanuts Native](https://github.com/igawa6/peanuts-native/releases) | `.nup` | 🟡 Expected | Games built by Peanuts Native always open in it; a game it hasn't built yet opens Peanuts on it. |
| PS3 | [ARMSX3](https://github.com/ARMSX2/ARMSX3/releases) | `.iso` `.chd`, `.ps3` (Frontend Export) | 🟡 Expected | Folder games (`PS3_GAME/USRDIR/EBOOT.BIN`) aren't listed. |
| Xbox 360 | [Xendroid+](https://github.com/phforner0/Xendroid-Plus/releases) | `.iso` `.zar` | 🟡 Expected | |
| PS2 | [ARMSX2](https://github.com/ARMSX2/ARMSX2/releases) | `.iso` `.chd` `.cso` `.zso` `.cue` `.bin` `.gz` | ✅ Tested | |
| PS1 | [DuckStation](https://www.duckstation.org/) | `.cue` `.chd` `.pbp` `.m3u` `.iso` | 🟡 Expected | Fixed since the last device test: `.cue` + `.bin` games now get access to the whole folder. Needs a re-test. |
| PS1 | RetroArch · PCSX ReARMed | as DuckStation | 🟡 Expected | Used when DuckStation isn't installed. |
| PSP | [PPSSPP](https://www.ppsspp.org/download/) (or Gold) | `.iso` `.cso` `.chd` `.pbp` `.elf` | ✅ Tested | |
| GameCube | [Dolphin](https://dolphin-emu.org/download/) | `.iso` `.gcm` `.ciso` `.gcz` `.rvz` `.tgc` `.dol` `.elf` | 🟡 Expected | Starts Dolphin; never run through to gameplay with a full game. |
| Wii | Dolphin | `.iso` `.wbfs` `.rvz` `.wia` `.ciso` `.gcz` `.dol` `.elf` | 🟡 Expected | |
| 3DS | [Azahar](https://azahar-emu.org/) | `.3ds` `.cci` `.cxi` `.3dsx` `.cia` | 🟡 Expected | |
| DS | [melonDS](https://github.com/rafaelvcaetano/melonDS-android/releases) | `.nds` `.dsi` `.srl` `.ids` | 🟡 Expected | melonDS needs the DS BIOS/firmware set up in its own settings for some games. |
| Dreamcast | [Flycast](https://github.com/flyinghead/flycast/releases) | `.chd` `.cdi` | 🟡 Expected | Single-file games. |
| Dreamcast | Flycast | `.gdi` `.cue` | ⚠️ Known risk | Split games name their track files; Flycast may not be able to open the tracks through the link Lighthouse gives it. `.chd` avoids this. |
| N64 | RetroArch · Mupen64Plus-Next | `.z64` `.n64` `.v64` `.zip` `.7z` | 🟡 Expected | Uses the GLES3 build of the core, else GLES2 (RetroArch's Android build has no plain one). Needs a re-test since that change. |
| GBA | RetroArch · mGBA | `.gba` `.zip` `.7z` | ✅ Tested | |
| Game Boy / Color | RetroArch · mGBA | `.gbc` `.gb` `.zip` `.7z` | ✅ Tested | |
| NES | RetroArch · FCEUmm (or Nestopia, QuickNES) | `.nes` `.unf` `.unif` `.fds` `.zip` `.7z` | 🟡 Expected | |
| SNES | RetroArch · Snes9x (any Snes9x build) | `.smc` `.sfc` `.fig` `.swc` `.zip` `.7z` | 🟡 Expected | |
| Mega Drive | RetroArch · Genesis Plus GX (or PicoDrive) | `.md` `.gen` `.smd` `.68k` `.bin` `.zip` `.7z` | 🟡 Expected | |
| Master System | RetroArch · Genesis Plus GX (or PicoDrive) | `.sms` `.zip` `.7z` | 🟡 Expected | |
| Game Gear | RetroArch · Genesis Plus GX (or PicoDrive) | `.gg` `.zip` `.7z` | 🟡 Expected | |
| PC Engine | RetroArch · Beetle PCE Fast (or Beetle PCE) | `.pce` `.sgx` `.zip` `.7z` | 🟡 Expected | |
| Atari 2600 | RetroArch · Stella (or Stella 2014) | `.a26` `.bin` `.zip` `.7z` | 🟡 Expected | |

## PC games and streaming

| Source | App | Status | Notes |
|---|---|---|---|
| Steam games | DroidDeck | ✅ Tested | Through its frontend sync (`.steam` files). |
| Steam, Epic, GOG and others | [GameNative](https://github.com/utkarshdalal/GameNative/releases) | ✅ Tested | Through its frontend sync / Export for frontend. |
| Games on your PCs | Moonlight | ✅ Tested | Read from Moonlight; no folders needed. |

## RetroArch

RetroArch emulates many systems through **cores**, which are installed inside RetroArch. Lighthouse starts the right core for each system, and tells you when it isn't installed.

| | Status | Notes |
|---|---|---|
| A core is missing (no root) | 🟡 Expected | A one-time notice explains how to download the core in RetroArch (Main Menu → Load Core → Download a Core). |
| A core is missing (root) | 🟡 Expected | **Download core** in the "Core not installed" pop-up installs it from libretro's build server. |

## Not supported yet

Only added when someone asks: Citron / Sudachi (Switch), NetherSX2 (PS2), DraStic (DS), Redream (Dreamcast), and a way to set up an emulator Lighthouse doesn't know yourself.

## Reporting a result

Tried one? Please [open an issue](https://github.com/cttech-io/lighthouse/issues/new) or comment on [#20](https://github.com/cttech-io/lighthouse/issues/20) with:

- the system and emulator (and its version),
- your device and Android version, and whether it's rooted,
- whether the game reached gameplay, and if not, what happened (the emulator didn't open, opened on its menu, showed an error…).

Homebrew games are fine for this: what matters is that Lighthouse's launch gets the game running.
