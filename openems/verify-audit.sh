#!/usr/bin/env bash
# Checks that no audit record was changed, added, or deleted. Works on the
# Backend host, on a copy, and on a backup.
#
# Usage: openems/verify-audit.sh <Backend jar> <audit folder> [reference value...]
# A reference value is the last line of an earlier check. Without one, a change
# at the end of the records cannot be found. Keep it outside the Backend host.
# Needs unzip and Java 25. Set JAVA_HOME if it is not the default Java.
set -euo pipefail

[ $# -ge 2 ] || { echo "Usage: $0 <Backend jar> <audit folder> [reference value...]" >&2; exit 2; }
JAR=$1
shift
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
unzip -q -j "$JAR" 'jar/io.eneros.backend.audit.jar' -d "$TMP"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$TMP/io.eneros.backend.audit.jar" io.eneros.backend.audit.Verify "$@"
