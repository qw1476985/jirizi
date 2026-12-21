#!/bin/bash
set -x
OUT=shots; mkdir -p $OUT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant com.qiao.jirizi android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n com.qiao.jirizi/.MainActivity
sleep 6
shot() { adb exec-out screencap -p > $OUT/$1.png; }
tap_text() { # tap center of first node whose text contains $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null
  xy=$(python3 - "$1" <<'PY'
import re,sys
t=sys.argv[1]; s=open('/tmp/ui.xml',encoding='utf-8').read()
for m in re.finditer(r'<node [^>]*>',s):
    n=m.group(0)
    tx=re.search(r' text="([^"]*)"',n); cd=re.search(r'content-desc="([^"]*)"',n)
    if (tx and t in tx.group(1)) or (cd and t in cd.group(1)):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()
        b=list(map(int,b)); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
PY
)
  echo "tap $1 -> $xy"; [ -n "$xy" ] && adb shell input tap $xy; sleep 3
}
shot 1-home
tap_text "元旦"; shot 2-detail
adb shell input tap 540 1000; sleep 2; shot 3-detail-weeks
tap_text "编辑"; shot 4-edit
adb shell input swipe 540 1800 540 700 400; sleep 2; shot 5-edit-scrolled
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
tap_text "春节"; shot 6-spring
adb shell input keyevent 4; sleep 2
tap_text "添加"; shot 7-new
adb shell input keyevent 4; sleep 2
# dark mode check of home
adb shell cmd uimode night yes; sleep 3; shot 8-home-night; adb shell cmd uimode night no
adb shell pidof com.qiao.jirizi > $OUT/alive.txt || echo "DEAD" > $OUT/alive.txt
adb logcat -d -s AndroidRuntime:E > $OUT/crash.txt
adb logcat -d *:E | grep -i jirizi > $OUT/errors.txt || true
ls -la $OUT
