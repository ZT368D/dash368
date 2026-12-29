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
adb logcat -c
adb shell am start -W -n $P/$N.MainActivity; sleep 12
adb shell input keyevent BACK; sleep 5; shot 1-home
tap "+ Screen 2"; shot 2-editor
tap "Photo, no map"; shot 3-editor-photo
tap "Save and use"; adb shell input keyevent BACK; sleep 5; shot 4-home-after-save
adb shell input swipe 540 1500 540 500 300; sleep 2; shot 5-home-lower
adb shell input swipe 540 500 540 1500 300; sleep 2
tap "Edit my screen"; shot 6-edit-again
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "DASH368|MY368|FATAL|E AndroidRuntime" | tail -100 > shots/log.txt
exit 0
