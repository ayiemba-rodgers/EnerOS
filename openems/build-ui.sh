#!/usr/bin/env bash
# Builds the UI for Backend from the pinned OpenEMS source, and adds the EnerOS
# scripts in ../ui to the result. It changes no OpenEMS file.
#
# Usage: openems/build-ui.sh <OpenEMS source folder> [output folder]
# Needs Node.js 22 and an internet connection.
set -euo pipefail

COMMIT=126d9dbe71a2f3df63dd5b54cb84c54a8f911c3b
HERE=$(cd "$(dirname "$0")" && pwd)
[ $# -ge 1 ] || { echo "Usage: $0 <OpenEMS source folder> [output folder]" >&2; exit 2; }
SRC=$(cd "$1" && pwd)
OUT=${2:-$SRC/build/eneros/ui}
SCRIPTS="eneros-login.js"

[ "$(git -C "$SRC" rev-parse HEAD)" = "$COMMIT" ] || {
	echo "The OpenEMS source is not at the pinned commit $COMMIT." >&2; exit 1; }
git -C "$SRC" diff --quiet HEAD -- || {
	echo "The OpenEMS source has changed files. Build from an unchanged copy." >&2; exit 1; }

[ ! -e "$OUT" ] || [ -e "$OUT/eneros-login.js" ] || {
	echo "$OUT exists and is not an earlier build. Choose another output folder." >&2; exit 1; }
mkdir -p "$(dirname "$OUT")"
OUT=$(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")
NEW=$(mktemp -d "$OUT.XXXXXX")
trap 'rm -rf "$NEW"' EXIT

cd "$SRC/ui"
npm ci --ignore-scripts
# Use the Sass compiler in JavaScript. The native one, of the same version, needs macOS 14.
export NG_BUILD_SASS_EMBEDDED=0
npx ng build -c "openems,openems-backend-prod,prod" --output-path "$NEW"
UI=$NEW/browser

# The scripts must run before the UI, so they stand directly after the base address.
tags=
for script in $SCRIPTS; do
	cp "$HERE/../ui/$script" "$UI/$script"
	hash=$(openssl dgst -sha256 "$UI/$script" | awk '{print substr($NF, 1, 12)}')
	tags="$tags<script src=\"$script?v=$hash\"></script>"
done
awk -v tags="$tags" '{ if (!done && sub(/<base href="\/"[^>]*>/, "&" tags)) done = 1; print } END { exit !done }' \
	"$UI/index.html" > "$NEW/index.html" || {
	echo "The EnerOS scripts could not be added to index.html." >&2; exit 1; }
mv "$NEW/index.html" "$UI/index.html"

# Replace an earlier build only now, when the new one is complete
rm -rf "$OUT"
mv "$UI" "$OUT"
chmod 755 "$OUT"
echo "Built $OUT"
