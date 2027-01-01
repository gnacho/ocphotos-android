#!/bin/bash
# Builds the dev channel APK (app.ocphotos.dev, #116) from the current commit
# and publishes it to the F-Droid repository at https://fdroid.cloudless.club.
#
#   scripts/publish-dev.sh              build, check, add, update and deploy
#   scripts/publish-dev.sh --no-deploy  stop after the index is regenerated
#
# Needs a clean work tree (local.properties aside): the versionCode comes from
# the commit time of HEAD, so local changes would ship under a commit's code.
# The dev signing key is read from ~/.android-keys/ocphotos-dev.properties (or
# $OCPHOTOS_DEV_KEYSTORE_PROPS). The F-Droid repository tooling is expected at
# ~/Documentos/Repos/cloudless-fdroid-git (or $CLOUDLESS_FDROID_DIR).
set -euo pipefail

EXPECTED_CERT=9ba566a445d4d0e72fd5f380904e57e05c064f1b654e6cc8bd2f2fd7253b9382
PACKAGE=app.ocphotos.dev
INDEX_URL=https://fdroid.cloudless.club/repo/index-v2.json
FDROID_DIR=${CLOUDLESS_FDROID_DIR:-$HOME/Documentos/Repos/cloudless-fdroid-git}

die() { echo "publish-dev: $*" >&2; exit 1; }

deploy=1
case ${1:-} in
    "") ;;
    --no-deploy) deploy=0 ;;
    *) sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
esac

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

dirty=$(git status --porcelain | grep -v ' local.properties$' || true)
[ -z "$dirty" ] || die "the work tree has local changes; commit or stash them first:
$dirty"
[ -x "$FDROID_DIR/publish.sh" ] || die "no publish.sh in $FDROID_DIR (set CLOUDLESS_FDROID_DIR)"

BT=$(ls -d "$HOME"/Android/Sdk/build-tools/*/ | tail -1)
[ -x "${BT}aapt2" ] && [ -x "${BT}apksigner" ] || die "no aapt2/apksigner in $BT"

./gradlew :app:assembleDev

APK=app/build/outputs/apk/dev/app-dev.apk
[ -f "$APK" ] || die "no signed dev APK at $APK (is the dev signing key configured?)"

cert=$("${BT}apksigner" verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | sed -n 1p)
[ "$cert" = "$EXPECTED_CERT" ] || die "signed with ${cert:-nothing}, expected $EXPECTED_CERT"

badging=$("${BT}aapt2" dump badging "$APK" | sed -n 1p)
pkg=$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<<"$badging")
code=$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$badging")
name=$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<<"$badging")
[ "$pkg" = "$PACKAGE" ] || die "the APK is $pkg, expected $PACKAGE"
echo "package:     $pkg"
echo "versionCode: $code"
echo "versionName: $name"
echo "signer:      $cert"

# add copies the APK into the repository state and regenerates the index.
"$FDROID_DIR/publish.sh" add "$ROOT/$APK"
"$FDROID_DIR/publish.sh" update

if [ "$deploy" = 0 ]; then
    echo "index regenerated, not deployed (--no-deploy): run $FDROID_DIR/publish.sh deploy"
    exit 0
fi

"$FDROID_DIR/publish.sh" deploy

served=$(curl -fsS "$INDEX_URL" | python3 -c '
import json, sys
versions = json.load(sys.stdin)["packages"].get(sys.argv[1], {}).get("versions", {})
print(" ".join(str(v["manifest"]["versionCode"]) for v in versions.values()))
' "$PACKAGE")
grep -qw "$code" <<<"$served" || die "$INDEX_URL does not list $PACKAGE $code (it lists: ${served:-nothing})"
echo "published $PACKAGE $name ($code)"
