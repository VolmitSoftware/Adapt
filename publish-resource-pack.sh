#!/usr/bin/env bash
#
# Uploads the pack of the version in gradle.properties to the GitHub prerelease for manual
# downloads, as Adapt.Pack.v<version>.zip. Servers download it from Cloudflare R2 under the
# same name; publish the same baked ZIP there separately, for example for 3.1.0
# rclone copyto pack/build/packs/Adapt.Pack.zip r2:volmit-docs-media/packs/adapt/Adapt.Pack.v3.1.0.zip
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
VERSION="$(sed -n 's/^adaptVersion=//p' gradle.properties)"
./gradlew --console=plain :pack:bakeZip "$@"

if [[ ! -f "$ZIP" ]]; then
    echo "No pack at $ZIP" >&2
    exit 1
fi

if ! gh release view "$TAG" > /dev/null 2>&1; then
    gh release create "$TAG" --title "Resource pack" --prerelease --latest=false \
        --notes "Manual download of the Adapt resource pack. Adapt servers use Cloudflare by default."
fi

STAGED="$(mktemp -d)"
trap 'rm -rf "$STAGED"' EXIT
NAMED="$STAGED/Adapt.Pack.v$VERSION.zip"
cp "$ZIP" "$NAMED"
gh release upload "$TAG" "$NAMED" --clobber
echo "Uploaded $(basename "$NAMED"): $(wc -c < "$ZIP" | tr -d ' ') bytes, sha1 $(shasum "$ZIP" | cut -d ' ' -f 1)"
