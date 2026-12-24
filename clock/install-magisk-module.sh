#!/usr/bin/env bash
# Installs clock/magisk as a Magisk module on the clock (over adb, USB), with:
#   - the current APK as a privileged system app,
#   - the clock's own Wi-Fi firmware, patched by clock/patch_wifi_fw.py (generated here, never
#     committed: it's MediaTek's file),
#   - the Wi-Fi watchdog (service.sh),
#   - Bluetooth speaker mode: system.prop plus an overlay for the Bluetooth app, built here from
#     clock/bluetooth-overlay (needs the Android SDK's build-tools and platform, and JDK 17+),
#   - the app's runtime permissions (pm grant) and its notification listener.
# Build the APK first. Takes effect after a reboot. Undo: delete /data/adb/modules/smartclock on
# the clock and reboot. With more than one device connected, set ANDROID_SERIAL first.
set -euo pipefail
cd "$(dirname "$0")/.."
APK=app/build/outputs/apk/release/app-release.apk
STAGE=/data/local/tmp/smartclock-module
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

adb pull /vendor/firmware/WIFI_RAM_CODE_8167 "$WORK/fw.orig" >/dev/null
python3 clock/patch_wifi_fw.py "$WORK/fw.orig" "$WORK/WIFI_RAM_CODE_8167"

# Bluetooth overlay: compile, link against the platform, sign with the debug key.
SDK=$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)
SDK=${SDK:-${ANDROID_HOME:-$HOME/Android/Sdk}}
BT=$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)
PLATFORM=$(ls -d "$SDK"/platforms/android-*/ | sort -V | tail -1)android.jar
"$BT/aapt2" compile --dir clock/bluetooth-overlay/res -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/overlay-unsigned.apk" -I "$PLATFORM" \
  --manifest clock/bluetooth-overlay/AndroidManifest.xml --min-sdk-version 33 --target-sdk-version 33 "$WORK/res.zip"
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android \
  --out "$WORK/BedsideClockBluetooth.apk" "$WORK/overlay-unsigned.apk"

adb shell "rm -rf $STAGE && mkdir -p $STAGE"
adb push clock/magisk/. "$STAGE/" >/dev/null
adb shell "mkdir -p $STAGE/system/priv-app/SmartClock $STAGE/system/vendor/firmware $STAGE/system/product/overlay"
adb push "$WORK/BedsideClockBluetooth.apk" "$STAGE/system/product/overlay/BedsideClockBluetooth.apk" >/dev/null
adb push "$APK" "$STAGE/system/priv-app/SmartClock/SmartClock.apk" >/dev/null
adb push "$WORK/WIFI_RAM_CODE_8167" "$STAGE/system/vendor/firmware/WIFI_RAM_CODE_8167" >/dev/null
adb shell "su -c 'rm -rf /data/adb/modules/smartclock && cp -r $STAGE /data/adb/modules/smartclock \
  && chmod 755 /data/adb/modules/smartclock/service.sh \
  && chmod 644 /data/adb/modules/smartclock/system/priv-app/SmartClock/SmartClock.apk \
     /data/adb/modules/smartclock/system/vendor/firmware/WIFI_RAM_CODE_8167 \
     /data/adb/modules/smartclock/system/product/overlay/BedsideClockBluetooth.apk \
     /data/adb/modules/smartclock/system.prop \
  && chcon -R u:object_r:system_file:s0 /data/adb/modules/smartclock/system \
  && chcon u:object_r:vendor_file:s0 /data/adb/modules/smartclock/system/vendor/firmware/WIFI_RAM_CODE_8167 \
  && rm -rf $STAGE'"
# This ROM (LineageOS) blocks the network for apps not in uids_allowed_on_restricted_networks
# ("restricted networking"; App info → Network access). A fresh install or a wiped app is dropped
# from that list, so add the clock app back. Done on the PC: the list's ";" would split a device
# shell command.
allow_network() {
  local uid list
  uid=$(adb shell dumpsys package local.smartclock | grep -m1 -oE "userId=[0-9]+" | cut -d= -f2 | tr -d '\r')
  list=$(adb shell settings get global uids_allowed_on_restricted_networks | tr -d '\r')
  [ -n "$uid" ] || return 0
  case ";$list;" in *";$uid;"*) return 0 ;; esac
  [ "$list" = null ] && list=""
  adb shell "settings put global uids_allowed_on_restricted_networks '${list:+${list%;};}$uid'"
}
allow_network
# Runtime permissions survive reinstalls; the app works without them (no rename, no pairing button).
adb shell pm grant local.smartclock android.permission.BLUETOOTH_CONNECT || true
adb shell pm grant local.smartclock android.permission.BLUETOOTH_ADVERTISE || true
# Photo face: read photos, and see "accept this Bluetooth file?" to show the clock's own prompt.
adb shell pm grant local.smartclock android.permission.READ_MEDIA_IMAGES || true
adb shell appops set local.smartclock MANAGE_EXTERNAL_STORAGE allow || true  # photo manager deletes silently
adb shell cmd notification allow_listener local.smartclock/local.smartclock.photos.IncomingFiles || true
echo "Installed. Reboot the clock to apply: adb reboot"
