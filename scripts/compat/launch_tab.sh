#!/bin/bash
# launch_tab.sh <port> <tabIndex> <name> [wait]: HOME, R1 x tabIndex, A on the first game, screenshots and the
# RetroArch launch lines from logcat. A core's one-time notice needs one more A (Play anyway) by hand.
cd ~/lighthouse-compat
export PATH=$HOME/Library/Android/sdk/platform-tools:$PATH
S=emulator-$1
for p in com.retroarch.aarch64 org.dolphinemu.dolphinemu com.flycast.emulator org.azahar_emu.azahar me.magnum.melonds; do adb -s $S shell am force-stop $p; done
adb -s $S shell input keyevent KEYCODE_HOME; sleep 3
for i in $(seq 1 $2); do adb -s $S shell input keyevent KEYCODE_BUTTON_R1; sleep 0.4; done
sleep 1; ./compat.sh shot $1 "t-$3-0tab" >/dev/null
adb -s $S logcat -c
adb -s $S shell input keyevent KEYCODE_BUTTON_A; sleep 2
./compat.sh shot $1 "t-$3-1after" >/dev/null
sleep ${4:-15}
./compat.sh shot $1 "t-$3-2run" >/dev/null
adb -s $S logcat -d | grep -E "Libretro path|Auto-start game|\[ERROR\]|Failed|failed to load" | head -5
echo "focus: $(adb -s $S shell dumpsys window | grep mCurrentFocus)"
