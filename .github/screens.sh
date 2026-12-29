#!/bin/bash
# Opens the built app on a virtual phone and keeps pictures of its pages and any crash.
P=my.dash368.app; N=dev.zanderp.opencfmoto; mkdir -p shots
adb root; sleep 3; adb wait-for-device
adb install -g app/build/outputs/apk/github/release/*.apk
shot(){ adb exec-out screencap -p > "shots/$1.png"; adb exec-out uiautomator dump /dev/tty > "shots/$1.xml" 2>/dev/null; }
adb logcat -c
adb shell am start -W -n $P/$N.MainActivity; sleep 12; shot 1-first
adb shell am force-stop $P; adb shell am start -W -n $P/$N.MainActivity; sleep 8; shot 2-home
adb shell input swipe 540 1700 540 700 300; sleep 2; shot 3-home-lower
adb shell am start -W -n $P/$N.My368Activity; sleep 6; shot 4-editor
adb shell input swipe 540 1800 540 700 300; sleep 2; shot 5-editor-lower
python3 - <<'P'
import re,subprocess,time
def tap(label):
    subprocess.run('adb exec-out uiautomator dump /dev/tty > /tmp/u.xml',shell=True)
    m=re.search(r'text="'+re.escape(label)+r'"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',open('/tmp/u.xml',errors='ignore').read())
    print(label,bool(m))
    if m:
        a,b,c,d=map(int,m.groups());subprocess.run(['adb','shell','input','tap',str((a+c)//2),str((b+d)//2)]);time.sleep(4)
tap('Save and use')
P
adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $P/$N.MainActivity; sleep 6; shot 6-home-after-save
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -iE "DASH368|MY368|FATAL|AndroidRuntime" | tail -100 > shots/log.txt
exit 0
