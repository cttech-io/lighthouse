# Device compatibility runs

Headless Android emulators, either on a Linux PC with KVM (any x86-64 distro; Android SDK in `~/Android/Sdk`
with `system-images;android-{30,33};google_apis;x86_64`) or on an Apple Silicon Mac (SDK in
`~/Library/Android/sdk`, Homebrew's `android-commandlinetools`, `system-images;android-{30,37.0};google_apis;arm64-v8a`;
run the scripts locally instead of over SSH). Both need cmdline-tools, platform-tools and the emulator. The
working folder is `~/lighthouse-compat`, holding `lighthouse.apk`, a `Games/` folder of test files named like
ROMs (contents don't matter), and `shots/` for screenshots. `HOST` below is that PC's SSH name.

```bash
scp app/build/outputs/apk/sideload/profile/app-sideload-profile.apk $HOST:lighthouse-compat/lighthouse.apk
scp scripts/compat/*.sh $HOST:lighthouse-compat/
ssh $HOST 'cd ~/lighthouse-compat && ./compat.sh boot 33 5560 && ./compat.sh boot 30 5562'
ssh $HOST '~/lighthouse-compat/sweep.sh 5562 p'      # 7 device profiles x 4 screens -> shots/p-*.png
ssh $HOST 'cd ~/lighthouse-compat && ./compat.sh stop 5560 && ./compat.sh stop 5562'
```

Profiles (`sweep.sh`): Odin 2 Portal, Odin 2, Odin 2 Mini, Retroid Pocket Mini, RG406H (960×720),
RG Cube (720×720), RG405M (640×480 @240dpi, the smallest at ~427×320dp).
Emulator quirks: reinstalling can hand Home back to the Pixel launcher (compat.sh re-asserts the
role); Android's one-time "Viewing full screen" tip swallows the first key press after a reset.

README screenshots show real games (since December 2026), with no ROMs involved: empty files named
exactly like the releases (No-Intro / Redump names) and given realistic sizes (`truncate -s 32M`, sparse), with
Lighthouse finding their real box art and game info itself. A Steam game is a DroidDeck `.steam` file holding its
app id, with Steam's `library_600x900.jpg` beside it as its cover. `make_kit.py` (made-up games with placeholder
covers) is kept for tests that shouldn't depend on online covers.

## Launch checks (docs/EMULATORS.md 🧪 rows)

Free test software instead of games: the 240p Test Suite ([GB/GBA/NES builds](https://github.com/pinobatch/240p-test-mini/releases),
[other systems](https://sourceforge.net/projects/testsuite240p/files/)), [Checkpoint](https://github.com/BernardoGiordano/Checkpoint/releases)
(`.3dsx`) and pspautotests' `HelloWorldPSP.pbp` (packed into an ISO as `PSP_GAME/SYSDIR/EBOOT.BIN`, since PPSSPP
won't open a `.pbp` through a link). Install the emulators' own APKs, push the files to `/sdcard/Games/<System>/`,
then from HOME: `./launch_tab.sh <port> <tab index> <name> [seconds]` (tab 1 = the first tab after HOME).
RetroArch cores can be pushed into `/data/user/0/com.retroarch.aarch64/cores/` with `adb root` (owner = the app's uid).
Between launches, force-stop the previous emulator; an A pressed while RetroArch is still loading makes it hang.
`./ui.sh <port> dump` lists what's on screen with tap coordinates, `./ui.sh <port> tap "<text>"` taps it.

