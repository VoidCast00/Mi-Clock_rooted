#!/usr/bin/env bash
# Publishes the current version as a GitHub release; clocks then offer it under
# Nastavenia → Aktualizácie → Skontrolovať.
#   1. Raise versionCode and versionName in app/build.gradle.kts, commit, push.
#   2. ./release.sh "What changed, in one line (shown on the clock)"
# Needs: gh (logged in), JDK 17+ (JAVA_HOME), and the signing key the clocks were installed with
# (~/.config/bedside-clock/signing.properties). A build signed with another key is refused.
set -euo pipefail
cd "$(dirname "$0")"
NOTES=${1:?usage: ./release.sh "one-line description"}
[ -f "$HOME/.config/bedside-clock/signing.properties" ] || { echo "No release signing key" >&2; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first" >&2; exit 1; }
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
TAG="v$VERSION"
gh release view "$TAG" >/dev/null 2>&1 && { echo "$TAG is already released; raise the version" >&2; exit 1; }
git fetch -q origin && [ "$(git rev-parse HEAD)" = "$(git rev-parse @{u})" ] || { echo "Push first" >&2; exit 1; }

./gradlew -q assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
cp "$APK" "/tmp/hodiny-$VERSION.apk"
gh release create "$TAG" "/tmp/hodiny-$VERSION.apk" --title "Hodiny $VERSION" --notes "$NOTES"
rm "/tmp/hodiny-$VERSION.apk"
echo "Released $TAG"
