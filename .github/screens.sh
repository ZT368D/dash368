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
tap "Screen 3"; tap "Edit screen"; shot 4-editor
tap "Photo, no map"; tap "Done"; top; shot 5-after-done
tap "Themes"; sleep 6; shot 6-themes
tap "Get more"; sleep 10; shot 7-gallery
adb shell input keyevent BACK; sleep 3
tap "368 Sport"; sleep 3; shot 8-home-theme
tap "Full map"; shot 8b-fullmap
# a theme file opened from another app
adb push app/src/main/assets/dashpacks/grupo.rsdash /sdcard/Download/test.rsdash
tap "Theme: 368 Sport"; tap "Themes"; tap "Add a file"; sleep 5; shot 9-file
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "DASH368|MY368|\[NAV\]|FATAL|E AndroidRuntime" | tail -100 > shots/log.txt
exit 0
