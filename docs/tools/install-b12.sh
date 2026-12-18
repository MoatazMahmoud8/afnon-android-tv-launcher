#!/bin/bash
ADB=$HOME/workspace/tools/platform-tools/adb
S=127.0.0.1:5556
APK=$HOME/workspace/afnon-b12/build-12.apk
PKG=tv.afnon.home

echo "== pre-state =="
"$ADB" -s $S shell cmd role get-role-holders android.app.role.HOME
"$ADB" -s $S shell settings get secure dream_service

echo "== backup prefs (build-11) =="
"$ADB" -s $S shell "run-as $PKG cat shared_prefs/afnon.xml" > ~/workspace/tools/afnon-prefs-backup-b11.xml
wc -c ~/workspace/tools/afnon-prefs-backup-b11.xml

echo "== uninstall + install build-12 =="
"$ADB" -s $S uninstall $PKG
"$ADB" -s $S install "$APK"

echo "== launch once, then restore prefs =="
"$ADB" -s $S shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 7
"$ADB" -s $S shell am force-stop $PKG
sleep 1
"$ADB" -s $S push ~/workspace/tools/afnon-prefs-backup-b11.xml /data/local/tmp/afnon.xml
"$ADB" -s $S shell "run-as $PKG cp /data/local/tmp/afnon.xml shared_prefs/afnon.xml"

echo "== grants + appops =="
"$ADB" -s $S shell pm grant $PKG android.permission.RECORD_AUDIO
"$ADB" -s $S shell pm grant $PKG android.permission.ACCESS_FINE_LOCATION
"$ADB" -s $S shell cmd appops set $PKG SCHEDULE_EXACT_ALARM allow
"$ADB" -s $S shell cmd appops set $PKG REQUEST_INSTALL_PACKAGES allow

echo "== home role + dream + accessibility =="
"$ADB" -s $S shell cmd role add-role-holder android.app.role.HOME $PKG 0
"$ADB" -s $S shell settings put secure dream_service $PKG/.AfnonDream
"$ADB" -s $S shell settings put secure enabled_accessibility_services $PKG/.RemoteKeys
"$ADB" -s $S shell settings put secure accessibility_enabled 1

echo "== relaunch =="
"$ADB" -s $S shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 9

echo "== verify =="
"$ADB" -s $S shell cmd role get-role-holders android.app.role.HOME
"$ADB" -s $S shell settings get secure dream_service
"$ADB" -s $S shell "run-as $PKG cat shared_prefs/afnon.xml" | grep -oE "(alarm_at|reminder_at|reminder_prayer|city|method|kahf_alarm_at)\"[^<]*<[^>]*>[^<]*" | head -20
"$ADB" -s $S shell "run-as $PKG cat shared_prefs/afnon.xml" | grep -E "alarm_at|reminder" | head -5
"$ADB" -s $S exec-out screencap -p > ~/workspace/tv-shots/home-b12.png
echo "INSTALL_B12_DONE"
