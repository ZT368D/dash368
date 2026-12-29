#!/bin/bash
# Opens the built app on a virtual phone and keeps pictures of its pages and any crash.
P=my.dash368.app; N=dev.zanderp.opencfmoto; mkdir -p shots
adb root; sleep 3; adb wait-for-device
adb install -g app/build/outputs/apk/github/release/*.apk
shot(){ adb exec-out screencap -p > "shots/$1.png"; adb exec-out uiautomator dump /dev/tty > "shots/$1.xml" 2>/dev/null; }
cat > /tmp/tap.py <<'P'
import re,subprocess,sys,time
subprocess.run('adb exec-out uiautomator dump /dev/tty > /tmp/u.xml',shell=True)
m=re.search(r'text="'+re.escape(sys.argv[1])+r'"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',open('/tmp/u.xml',errors='ignore').read())
print(sys.argv[1],bool(m))
if m:
    a,b,c,d=map(int,m.groups());subprocess.run(['adb','shell','input','tap',str((a+c)//2),str((b+d)//2)]);time.sleep(5)
P
tap(){ python3 /tmp/tap.py "$1" | tee -a shots/taps.txt; }
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0
adb emu geo fix 101.6869 3.1390
adb logcat -c
top(){ adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tee -a shots/taps.txt; }
adb shell am start -W -n $P/$N.MainActivity; sleep 15
adb shell input keyevent BACK; sleep 5; shot 1-home
tap "Screen 2"; shot 2-screen2
tap "Full map"; shot 3-fullmap
tap "Screen 3"; tap "Change photo, colour, layout"; shot 4-editor
tap "Photo, no map"; tap "Done"; top; shot 5-after-done
tap "Where to?"; shot 6-search
adb shell input text "Petronas%sTwin%sTowers"; sleep 1; adb shell input keyevent 66; sleep 8; shot 7-results
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 2
adb shell am start -W -n $P/$N.MainActivity; sleep 3
adb shell input tap 1000 200; sleep 4; shot 8-settings
# the hand-over: opens the map app and must come back alone
adb shell pm list packages | grep -E "maps|waze" | tee -a shots/taps.txt
adb shell am start -W -n $P/$N.MainActivity; sleep 3
adb shell am start -n $P/$N.NavHandOffActivity --ed lat 3.1579 --ed lon 101.7116 --es name KLCC; sleep 4; top; shot 9-maps; sleep 7; top; shot 9b-back
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "DASH368|MY368|\[NAV\]|FATAL|E AndroidRuntime" | tail -100 > shots/log.txt
exit 0
