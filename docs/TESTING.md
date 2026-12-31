# Testing Lighthouse

Lighthouse is built and used daily on one handheld (an AYN Odin 2 Portal). It's also been tested on Android emulators at the screen sizes of other handhelds, but nothing beats a real device. If you have an Android handheld and some time, here's what helps most.

## Install

- **Obtainium** (updates automatically): add `https://github.com/cttech-io/lighthouse`.
- **Or** download the APK from [Releases](https://github.com/cttech-io/lighthouse/releases) and check it against `SHA256SUMS`.

Lighthouse doesn't need root, and it doesn't replace your current launcher unless you choose it as the Home app (setup offers it, and you can switch back in Android's **Default apps** at any time). Uninstalling it brings your previous launcher back.

## What to try

Use your controller only, if you can; Lighthouse is meant to work without touching the screen.

1. **First run.** Does setup find your game folders and emulators? Does the first button press do something?
2. **Starting games.** For each emulator you use, start a game from Lighthouse. Does it reach gameplay, or stop at the emulator's menu or an error? The [support table](EMULATORS.md) lists what's been checked; the 🟡 rows are the ones we most need.
3. **Your screen.** Do HOME, a platform tab (press **Y** to try Carousel, Grid, List and Showcase), a game's details page (**Start → Details**) and Settings (**Select**) fit, with nothing cut off?
4. **Your controller.** Do the button hints at the bottom match the buttons you press? Does **B** always go back?
5. **Backup and restore** (Settings → System → Backup): back up, change something, restore. Setup's Backup step offers the backups it finds too. On a second device, or after moving your games to another folder or card, do your favourites and covers come back?
6. **Anything that feels wrong**: slow scrolling, focus getting lost, confusing wording.

## Reporting

Open a [**Device report**](https://github.com/cttech-io/lighthouse/issues/new?template=device_report.yml): device, Android version, rooted or not, Lighthouse version, and a line for each game you started. One line is useful; you don't have to try everything.

For a crash, Lighthouse offers its crash report the next time it opens (it's never sent automatically): **Report on GitHub** fills in an issue for you.

## What Lighthouse sends

Nothing in the background, and no analytics. It only goes online for covers and game info, when you ask or turn on the automatic options. (Obtainium, if you use it, checks GitHub for updates on its own.) See [Privacy](../README.md#privacy).
