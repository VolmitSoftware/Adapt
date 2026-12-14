#!/usr/bin/env bash
#
# Bakes the stock resource pack and puts it on the ResourcePack release as its one asset,
# Adapt.Pack.zip, replacing the copy there. Servers fetch it from
# https://github.com/VolmitSoftware/Adapt/releases/download/ResourcePack/Adapt.Pack.zip.
#
# The bake fails when the zip is over its size budget (PackZips.BUDGET). Needs the gh CLI
# signed in with write access to the repository; GH_REPO overrides the target repository.
# Any extra arguments are forwarded to gradle.

set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
TAG="ResourcePack"
ZIP="$SCRIPT_DIR/pack/build/packs/Adapt.Pack.zip"
export GH_REPO="${GH_REPO:-VolmitSoftware/Adapt}"

cd "$SCRIPT_DIR"
./gradlew --console=plain :pack:bakeZip "$@"

if [[ ! -f "$ZIP" ]]; then
    echo "No pack at $ZIP" >&2
    exit 1
fi

if ! gh release view "$TAG" > /dev/null 2>&1; then
    gh release create "$TAG" --title "Resource pack" --latest=false \
        --notes "The Adapt resource pack. Adapt servers download Adapt.Pack.zip from here."
fi

gh release upload "$TAG" "$ZIP" --clobber
echo "Uploaded $(wc -c < "$ZIP" | tr -d ' ') bytes, sha1 $(shasum "$ZIP" | cut -d ' ' -f 1)"
