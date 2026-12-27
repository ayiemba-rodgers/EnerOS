#!/usr/bin/env bash
# Builds Edge, Backend, and the Edge listener from the pinned OpenEMS source,
# with the EnerOS module lists in this folder and the EnerOS modules in
# ../modules. It changes no OpenEMS file: the lists and modules are copied in
# under their own names and removed at the end.
#
# Usage: openems/build.sh <OpenEMS source folder> [output folder]
# Needs Java 25. Set JAVA_HOME if it is not the default Java.
set -euo pipefail

COMMIT=126d9dbe71a2f3df63dd5b54cb84c54a8f911c3b
HERE=$(cd "$(dirname "$0")" && pwd)
[ $# -ge 1 ] || { echo "Usage: $0 <OpenEMS source folder> [output folder]" >&2; exit 2; }
SRC=$(cd "$1" && pwd)
OUT=${2:-$SRC/build/eneros}

LISTS="EnerosEdge:io.openems.edge.application:eneros-edge.jar
EnerosBackend:io.openems.backend.application:eneros-backend.jar
EnerosBackendEdge:io.openems.backend.edge.application:eneros-backend-edge.jar"

MODULES=$(cd "$HERE/../modules" && ls -d io.eneros.*)

[ "$(git -C "$SRC" rev-parse HEAD)" = "$COMMIT" ] || {
	echo "The OpenEMS source is not at the pinned commit $COMMIT." >&2; exit 1; }
git -C "$SRC" diff --quiet HEAD -- || {
	echo "The OpenEMS source has changed files. Build from an unchanged copy." >&2; exit 1; }

cleanup() {
	while IFS=: read -r name project _; do
		rm -f "$SRC/$project/$name.bndrun"
	done <<< "$LISTS"
	for module in $MODULES; do
		rm -rf "${SRC:?}/$module"
	done
}
trap cleanup EXIT

exports=()
while IFS=: read -r name project _; do
	cp "$HERE/$name.bndrun" "$SRC/$project/$name.bndrun"
	rm -f "$SRC/$project/generated/distributions/executable/$name.jar"
	exports+=(":$project:export.$name")
done <<< "$LISTS"

modules=()
for module in $MODULES; do
	rm -rf "${SRC:?}/$module"
	cp -R "$HERE/../modules/$module" "$SRC/$module"
	modules+=(":$module:assemble" ":$module:test")
done

cd "$SRC"
./gradlew assembleEdge assembleBackend
./gradlew "${modules[@]}"
./gradlew "${exports[@]}"

mkdir -p "$OUT"
while IFS=: read -r name project jar; do
	cp "$project/generated/distributions/executable/$name.jar" "$OUT/$jar"
	echo "Built $OUT/$jar"
done <<< "$LISTS"
