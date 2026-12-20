#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
revision=78ef581a77a37fb471608150685686a5a4eb09dd
base="https://raw.githubusercontent.com/ikawn/mirror-android-sdk/$revision"
mkdir -p sdk src/main/assets
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fetch() {
    curl --fail --silent --show-error --proto '=https' "$base/$1" -o "$tmp/file"
    if command -v sha256sum >/dev/null; then
        actual=$(sha256sum "$tmp/file" | cut -d' ' -f1)
    else
        actual=$(shasum -a 256 "$tmp/file" | cut -d' ' -f1)
    fi
    [ "$actual" = "$2" ] || { echo "Checksum mismatch for $1" >&2; exit 1; }
    mv "$tmp/file" "$3"
}
fetch Binary/mirror-android-1.0.0.aar 09837059885dd6a7402c04d5b75659f79015860d09e5c340f9d898fc575b9f45 sdk/mirror-android-1.0.0.aar
fetch src/main/assets/Denim.jpg a75dbf055befd4d0230e7676e36227b2459a9a15eb9cd6914b5f4a2ac56b3202 src/main/assets/Denim.jpg
fetch src/main/assets/Rose.jpg 7e97f5d42316e4885f9ba46173653f57e83e0a1e533d842ee8a7443efea1db7e src/main/assets/Rose.jpg
echo "Verified Mirror Android SDK 1.0.0 and two sample items."
