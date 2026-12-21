#!/usr/bin/env bash
# Moves the clock to another release signing key over USB, keeping alarms, settings and the lamp
# pairing. Use it when the key in ~/.config/bedside-clock/ was lost (then: --new-key) or replaced.
#
#   clock/reset-signing-key.sh            put the clock on the key in signing.properties
#   clock/reset-signing-key.sh --new-key  first make a new key (the old files are kept aside)
#
# Why it works: Android only installs an update signed like the installed app, but the clock app
# is also a system app (Magisk module), and a system app may change its signature at boot while
# keeping its data. So: back up the app's data to the PC, drop the installed updates, put a copy
# signed with the new key into the module, reboot. If Android dropped the data anyway, the backup
# is restored. Needs adb (USB) with root on the clock, JDK 17+ (JAVA_HOME) and the Android SDK.
# BEDSIDE_CLOCK_SIGNING may point at another signing.properties (for tests).
set -euo pipefail
cd "$(dirname "$0")/.."
DIR="$HOME/.config/bedside-clock"
PROPS="${BEDSIDE_CLOCK_SIGNING:-$DIR/signing.properties}"
PKG=local.smartclock
APK=app/build/outputs/apk/release/app-release.apk
SDK=$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)
SDK=${SDK:-${ANDROID_HOME:-$HOME/Android/Sdk}}
APKSIGNER="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)apksigner"
root() { adb shell "su -c '$1'"; }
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

if [ "${1:-}" = "--new-key" ]; then
  mkdir -p "$(dirname "$PROPS")" && chmod 700 "$(dirname "$PROPS")"
  STAMP=$(date +%Y%m%d-%H%M%S)
  JKS="$(dirname "$PROPS")/release.jks"
  for f in "$JKS" "$PROPS"; do [ -e "$f" ] && mv "$f" "$f.old-$STAMP"; done
  PASS=$(head -c 24 /dev/urandom | base64 | tr -d '/+=')
  "${JAVA_HOME:+$JAVA_HOME/bin/}keytool" -genkeypair -keystore "$JKS" -storetype PKCS12 -alias hodiny \
    -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Bedside clock" \
    -storepass "$PASS" -keypass "$PASS" >/dev/null 2>&1
  umask 077
  printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=hodiny\nkeyPassword=%s\n' "$JKS" "$PASS" "$PASS" > "$PROPS"
  chmod 600 "$JKS" "$PROPS"
  echo "New signing key in $(dirname "$PROPS"). Back this folder up."
fi
[ -f "$PROPS" ] || { echo "No signing key at $PROPS (use --new-key)" >&2; exit 1; }

echo "Building with the key from $PROPS…"
BEDSIDE_CLOCK_SIGNING="$PROPS" ./gradlew -q assembleRelease
cert() { "$APKSIGNER" verify --print-certs "$1" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1; }
NEW=$(cert "$APK")
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
adb pull "$(adb shell pm path $PKG | head -1 | sed 's/^package://' | tr -d '\r')" "$WORK/installed.apk" >/dev/null
if [ "$(cert "$WORK/installed.apk")" = "$NEW" ]; then
  echo "The clock already uses this key; nothing to do."; exit 0
fi

# 1. Back up the app's data (alarms, settings, lamp pairing: the lamp key is secret, so private).
BACKUP="$DIR/backups/hodiny-data-$(date +%Y%m%d-%H%M%S).tgz"
mkdir -p "$DIR/backups" && chmod 700 "$DIR/backups"
root "am force-stop $PKG; tar -C /data/data -czf /data/local/tmp/hodiny-data.tgz --exclude=$PKG/cache --exclude=$PKG/code_cache $PKG"
adb pull /data/local/tmp/hodiny-data.tgz "$BACKUP" >/dev/null && chmod 600 "$BACKUP"
echo "Data backed up to $BACKUP"

# 2. Drop the updates signed with the old key, 3. put the new build into the module, 4. reboot.
adb shell pm uninstall-system-updates $PKG >/dev/null 2>&1 || true
bash clock/install-magisk-module.sh
adb reboot
echo "Rebooting…"
sleep 20; adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 3; done
sleep 10

# 5. Check the key, and that the data is still there.
adb pull "$(adb shell pm path $PKG | head -1 | sed 's/^package://' | tr -d '\r')" "$WORK/now.apk" >/dev/null
[ "$(cert "$WORK/now.apk")" = "$NEW" ] || { echo "The clock still has the old key: see adb logcat -b all | grep -i signature" >&2; exit 1; }
if ! root "test -s /data/data/$PKG/shared_prefs/smartclock.xml"; then
  echo "Android dropped the app's data: restoring the backup…"
  adb push "$BACKUP" /data/local/tmp/hodiny-data.tgz >/dev/null
  root "am force-stop $PKG; U=\$(stat -c %u /data/data/$PKG); tar -C /data/data -xzf /data/local/tmp/hodiny-data.tgz && chown -R \$U:\$U /data/data/$PKG && restorecon -R /data/data/$PKG"
fi
root "rm -f /data/local/tmp/hodiny-data.tgz"
adb shell pm grant $PKG android.permission.BLUETOOTH_CONNECT || true
adb shell pm grant $PKG android.permission.BLUETOOTH_ADVERTISE || true
adb shell pm grant $PKG android.permission.READ_MEDIA_IMAGES || true
adb shell cmd notification allow_listener $PKG/$PKG.photos.IncomingFiles || true
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow || true
allow_network
adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1 || true
sleep 5
adb shell pidof $PKG >/dev/null && echo "Done: the clock now accepts updates signed with this key. Releases from now on must use it." \
  || { echo "The app isn't running: check adb logcat -b crash" >&2; exit 1; }
