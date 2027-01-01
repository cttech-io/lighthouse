# Lighthouse

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/cttech-io/lighthouse)

An open-source, controller-first game launcher for Android handhelds.

Lighthouse puts your emulated games, Android games, PC games and streaming in one library. Each platform gets its own tab, switched with the shoulder buttons, and a console-style HOME page sits in front of them all. It's built to be driven entirely from a controller. It has **no analytics or tracking**, and needs **no root** (root unlocks a few optional extras).

> **Status:** v0.6.0. Developed and used daily as the Home app on AYN Odin 2 and Odin 3 Portals, and tested on Android emulators (Android 11 and 17) at the screen sizes of other popular handhelds (Odin 2 / Mini, Retroid Pocket Mini, Anbernic 4:3 and square). Expect rough edges, and please [report them](../../issues).

![HOME in the Showcase layout: Hollow Knight: Silksong's art, logo and description above the favourites](docs/screenshots/home.png)

| | |
|---|---|
| ![A PS2 tab in List + Details: Shadow of the Colossus](docs/screenshots/list.png) | ![Details page: Hollow Knight: Silksong](docs/screenshots/details.png) |
| List + Details: the focused game's cover, info and description | A game's details page (Start → Details), with its art, logo and screenshots |
| ![HOME with a favourite opened into a wide card: Shadow of the Colossus](docs/screenshots/wide.png) | ![GameCube tab in Carousel view, with the game's art behind it](docs/screenshots/tab.png) |
| Wide card: the highlighted cover opens into its art | Backdrop: the highlighted game's art behind any layout, here Carousel |
| ![A game's options in a panel on the right](docs/screenshots/menu.png) | ![Quick Settings: brightness, volume and switches](docs/screenshots/quick.png) |
| Start opens a game's options | Quick Settings: brightness, volume, Wi-Fi, Bluetooth and more, from the top bar |
| ![GBA tab in Grid view with box art](docs/screenshots/tab-gba.png) | ![HOME in the Daylight theme](docs/screenshots/daylight.png) |
| Grid view, with box art found automatically (Y switches layout) | Daylight, one of ten built-in themes, with HOME in rows |

<sub>Game artwork and trademarks belong to their respective owners.</sub>

## Features

**Your library, found for you**
- Detects platform folders under `Games/`, `ROMs/` or `Emulation/` on internal storage and SD cards, and watches them: copy a game in and it appears within seconds.
- Platforms: **Switch (including games built by Peanuts Native), PS1, PS2, PSP, PS3, Xbox 360, DS, 3DS, GameCube, Wii, Dreamcast, GBA, GBC/GB, N64, NES, SNES, Mega Drive, Master System, Game Gear, PC Engine, Atari 2600**, plus your **Android games and apps**.
- Cleans up No-Intro style names, skips BIOS files, keys, saves and Switch updates/DLC, and collapses duplicate copies across storage.
- PS3 games kept as a folder (`PS3_GAME/USRDIR/EBOOT.BIN`) are listed by their real title.
- Games on an SD card that's out stay in place, greyed out, until it's back.

**PC games and streaming**
- **DroidDeck** and **GameNative**: both apps keep a folder of one-file-per-game shortcuts in sync, and Lighthouse lists those games on their own tabs and launches them directly (Steam, Epic, GOG, Amazon and custom games).
- **Moonlight**: the games on your PCs (Sunshine/GameStream) get a Moonlight tab and an "On your PC" HOME row, with box art from your PC. A launches straight into the stream, and Moonlight wakes the PC first if needed. Reading the game list needs root; without root, use Moonlight's own "Create shortcut" on a game.
- **Streaming apps**: Moonlight, Steam Link, GeForce NOW, the Xbox app (Xbox Cloud Gaming), PS Remote Play and PXPlay are gathered in a Streaming row on HOME when installed.
- **Shortcuts from any app**: "Create shortcut" / "Add to home screen" lands on a Shortcuts tab.

**Launching**
- One button to play, using per-emulator launch profiles: **Eden**, **Eden Nightly** and **Lemon** (Switch), **Peanuts Native** (Switch `.nup` games), **DuckStation** (PS1), **ARMSX2** (PS2), **ARMSX3** (PS3), **PPSSPP** (PSP), **Xendroid+** (Xbox 360), **melonDS** (DS), **Azahar** (3DS), **Dolphin** (GameCube, Wii), **Flycast** (Dreamcast), **RetroArch** with PCSX ReARMed (PS1), mGBA (GBA/GBC), Mupen64Plus-Next (N64) and FCEUmm, Snes9x, Genesis Plus GX, Beetle PCE Fast and Stella (the 8- and 16-bit systems), **DroidDeck**, **GameNative**. You can choose the emulator per platform.
- Multi-disc games ask which disc to play, unless they have an `.m3u` playlist.
- Clear fixes when something's missing: emulator not installed, no storage permission, RetroArch core not downloaded.
- [Emulator support table](docs/EMULATORS.md): which emulator each system uses, and which launches have been confirmed on a device.
- **Help test it:** see [Testing Lighthouse](docs/TESTING.md), especially if you have a handheld other than an Odin 2 or Odin 3 Portal.
- **Play time** per game (optional): how long the game was actually in front, so sleep and switching to other apps don't count. It needs Android's Usage access, which you allow in Settings → Library.

**Covers and game art**
- Your own images first (a picture named like the ROM, or in `Lighthouse/covers/<platform>/`).
- Then, if you allow it: libretro box art, or SteamGridDB with a free API key. You can send the key from your phone by scanning a QR code.
- Backgrounds, logos and screenshots too, if you allow it, from Steam, libretro and, with a key, SteamGridDB. They fill the Showcase layout and the details pages, and can sit behind the other layouts (Backdrop) or open from the highlighted cover (Wide card).
- A cover picker for anything you want to change: select the cover on a game's details page.
- A details page for each game (Start → Details): genre, release date, developer, players and a description (from the libretro database for ROMs, the Steam store for Android and PC games, and Wikipedia for anything they miss), fetched when you ask or automatically, plus its screenshots, your play time and the emulator it opens in.
- Rename a game, or write your own description for one no database knows, such as a ROM hack.

**HOME and navigation**
- HOME page rows: Favourites, Continue playing, Recently added, Streaming, On your PC, Platforms. Reorder or hide any of them.
- **Showcase**, for HOME and platform tabs: the highlighted game's art, logo and description on top, covers below. HOME can also show its rows as they are.
- Carousel, grid or List + Details (names down the left, the game's cover and info on the right) for platform tabs, and three card sizes that scale with your screen.
- Quick settings behind one button in the top bar (brightness, volume, Wi-Fi, Bluetooth, mute, haptics, battery saver). A switches a tile and X opens the rest of its settings. With root, Wi-Fi, Bluetooth and battery saver switch silently. The Wi-Fi page also shows a wired (Ethernet) connection, and if **Tailscale** is installed it has a tile of its own, whose page can switch to an exit node you name in Settings → System.
- With root, a missing RetroArch core can be downloaded and installed from the "Core not installed" pop-up (from libretro's build server, only when you press the button).
- Can be your **default Home app**: Back never leaves Lighthouse, and the Home button always returns to HOME.
- Themes: ten built in (one of them light), or [write your own](docs/THEMES.md) with a `theme.json` and background images. Text size is adjustable, and controls are labelled for TalkBack.

**Backup and restore**
- One file with your whole setup: settings, favourites, collections, hidden items, play time, emulator choices, covers and game info (Settings → System → Backup), saved in `Lighthouse/backups/`. Optionally once a week.
- Restore it on a new device, after a reset or a card swap: games are matched by platform and file name, so they can be in different folders or on a different SD card. Your current setup is backed up first. First-run setup offers any backups it finds, so a new device is set up in one step.

## Controls

| Button | Action |
|---|---|
| D-pad / stick | Move |
| A | Play / select |
| B | All apps (on a shelf), back (anywhere else) |
| X | Favourite |
| Y | Switch layout: Carousel, Grid, List + Details, Showcase (search on HOME) |
| L1 / R1 | Previous / next tab |
| Select | Settings |
| Start (or long-press) | Game options: details, favourite, collections, rename, emulator, hide |
| Home | Back to HOME |

Settings → Controls has a Nintendo-style layout that swaps A and B everywhere.

## Install

Requires **Android 11 or newer**.

1. Download the latest `lighthouse-<version>.apk` from [Releases](../../releases) and install it, or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates automatically.
2. Open Lighthouse. First-run setup finds your games and emulators, offers covers, and can make Lighthouse your Home app.
3. Allow **All files access** when asked: that's how Lighthouse reads your ROM folders and notices new games.

To check a download, see [Verifying a release](SECURITY.md#verifying-a-release).

## Privacy

Lighthouse has no analytics, accounts, ads or tracking. It only goes online when you ask it to fetch covers (libretro's box art, from its server or GitHub, and SteamGridDB with your own key), game art (the same two, and the Steam store, which is sent the game's name) or game info (a platform's libretro database from GitHub, for Android and PC games the Steam store, and for games neither knows Wikipedia and Wikidata; Steam and Wikipedia are sent the game's name). Game info is only fetched when you press Get game info on a details page, or for the whole library if you choose Automatically in Settings → Covers. "Send from phone" runs a short-lived HTTPS page on your local network, only while that screen is open. Backups are files on your own storage; nothing is uploaded, and a backup includes your SteamGridDB key if you added one.

If Lighthouse crashes, it saves a crash report on the device and asks about it the next time it opens. Nothing is sent automatically: you can read the report, then send it yourself (a pre-filled GitHub issue, an email to lighthouse@cttech.io from your own email app, or the share sheet), or delete it. File paths under shared storage are removed from the report. The latest one stays in Settings → System → About until you delete it.

Play time is optional and needs Android's **Usage access**. With it, Lighthouse looks only at the app a game was started in, between starting the game from Lighthouse and coming back, and keeps the hours on the device.

## Building

Requires JDK 21 and the Android SDK (API 37.2).

```bash
./gradlew testSideloadDebugUnitTest      # unit tests
./gradlew assembleSideloadProfile        # release-optimised, debug-signed (judge smoothness on this)
scripts/deploy.sh [sideload|play] [profile|debug]   # build, install and launch on a USB device
```

| Flavour | Storage | Folder watching | Distribution |
|---|---|---|---|
| `sideload` | All files access | Instant (file observers) | GitHub Releases, Obtainium |
| `play` | Folders you pick | Rescans | A possible future Play Store build |

| Build type | Use |
|---|---|
| `debug` | Fast to build, slow to run ("Lighthouse Debug", ID suffix `.debug`) |
| `profile` | Release-optimised, debug-signed (ID suffix `.profile`) |
| `release` | Minified and release-signed: what's published |

CI builds both flavours and fails if the `play` APK ever requests `MANAGE_EXTERNAL_STORAGE`. Device-size testing on headless emulators: see [`scripts/compat/`](scripts/compat/).

### Project layout
```
app/src/main/java/io/cttech/lighthouse/
  library/       platforms, folder detection, ROM scanning, apps, Moonlight, pinned shortcuts
  launch/        launch profiles (assets/launch_profiles.json) and the launcher
  backup/        backup and restore (one zip; games re-matched by platform + file name)
  art/           backgrounds, logos and screenshots: finding and storing them
  covers/        cover sources (local, libretro, SteamGridDB) and storage
  metadata/      game info for the details page (libretro database, Steam, Wikipedia/Wikidata)
  data/db/       Room database; schemas in app/schemas/
  system/        settings, network/Bluetooth/battery, Tailscale, optional root helper
  ui/            HOME, shelves, settings, setup, pop-ups, theming
tools/themegen/  generator for the bundled theme backgrounds
```

## Contributing

Issues and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). New emulator support is usually just a launch profile in `app/src/main/assets/launch_profiles.json`.

## Security

Please report security problems privately; see [SECURITY.md](SECURITY.md).

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

Lighthouse is an independent project, written from scratch. It isn't affiliated with, and contains no code or assets from, any other launcher. It doesn't include any games, BIOS files or emulators.

Nintendo Switch, PlayStation 2, Game Boy Advance, Steam and other product names are trademarks of their owners. They're used only to describe compatibility; Lighthouse isn't affiliated with or endorsed by them. Bundled open-source libraries are listed in [NOTICE](NOTICE) and in the app (Settings → System → About).
