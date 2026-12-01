#!/bin/bash
# ui.sh <port> dump            -> lists clickable/text nodes with centre coordinates
# ui.sh <port> tap "<text>"    -> taps the first node whose text or content-desc contains <text>
export PATH=$HOME/Library/Android/sdk/platform-tools:$PATH
S=emulator-$1
adb -s $S exec-out uiautomator dump /dev/tty 2>/dev/null | tr '>' '\n' | python3 -c '
import sys,re
mode=sys.argv[1]; want=sys.argv[2] if len(sys.argv)>2 else None
for line in sys.stdin:
    t=re.search(r"text=\"([^\"]*)\"",line); d=re.search(r"content-desc=\"([^\"]*)\"",line); b=re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",line)
    if not b: continue
    label=(t.group(1) if t else "") or (d.group(1) if d else "")
    if not label: continue
    x=(int(b.group(1))+int(b.group(3)))//2; y=(int(b.group(2))+int(b.group(4)))//2
    if mode=="dump": print(f"{x},{y}  {label}")
    elif want.lower() in label.lower(): print(f"{x} {y}"); break
' "$2" "$3" | { if [ "$2" = tap ]; then read x y; [ -n "$x" ] && adb -s $S shell input tap $x $y && echo "tapped $3 at $x,$y" || echo "not found: $3"; else cat; fi; }
