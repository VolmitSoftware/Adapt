#!/usr/bin/env bash
#
# Refreshes the GitHub prerelease mirror for manual downloads. The default server URL
# points to Cloudflare R2. Publish the same baked ZIP there separately, for example
# rclone copyto pack/build/packs/Adapt.Pack.zip r2:volmit-docs-media/packs/adapt/Adapt.Pack.v3.0.0.zip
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
    gh release create "$TAG" --title "Resource pack" --prerelease --latest=false \
        --notes "Manual download of the Adapt resource pack. Adapt servers use Cloudflare by default."
fi

gh release upload "$TAG" "$ZIP" --clobber
echo "Uploaded $(wc -c < "$ZIP" | tr -d ' ') bytes, sha1 $(shasum "$ZIP" | cut -d ' ' -f 1)"
