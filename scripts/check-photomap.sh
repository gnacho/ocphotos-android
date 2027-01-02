#!/bin/sh
# app.photomap is the same in Gallery and in ocphotos-android. This says whether the copy here is still the one of
# REPO, the other app. Usage: check-photomap.sh gnacho/ocphotos-android
set -eu
other=$(mktemp -d)
trap 'rm -rf "$other"' EXIT
git clone -q --depth 1 "https://github.com/$1.git" "$other/repo"
for kind in main test; do
    path=app/src/$kind/java/app/photomap
    if ! diff -ru "$other/repo/$path" "$path"; then
        echo "$path is not the same in $1: take the change to the one that lacks it" >&2
        exit 1
    fi
done
echo "app.photomap is the same in $1"
