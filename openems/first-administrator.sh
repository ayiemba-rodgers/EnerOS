#!/usr/bin/env bash
# Asks Backend to make the first Platform Administrator at its next start. Works
# only while there is no Platform Administrator. Run it on the Backend host, as
# the user that runs Backend.
#
# Usage: openems/first-administrator.sh <directory folder> <User-ID> <Site-ID> <Edge-ID> <site name>
# The User-ID is the ID of the user in Keycloak. The site is registered with it.
set -euo pipefail

[ $# -eq 5 ] || { echo "Usage: $0 <directory folder> <User-ID> <Site-ID> <Edge-ID> <site name>" >&2; exit 2; }
FOLDER=$1
ID='^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$'

[[ $2 =~ $ID ]] || { echo "The User-ID is not valid. Copy the ID of the user from Keycloak." >&2; exit 1; }
[[ $3 =~ $ID && $4 =~ $ID ]] || {
	echo "The Site-ID and Edge-ID may contain only letters, digits, - and _." >&2; exit 1; }
case $5 in
"" | [[:space:]]* | *\\* | *$'\n'* | *$'\r'*) echo "The site name is not valid." >&2; exit 1 ;;
esac

umask 077
mkdir -p "$FOLDER"
printf 'user=%s\nsite=%s\nedge=%s\nname=%s\n' "$2" "$3" "$4" "$5" > "$FOLDER/first-administrator.properties"
echo "Now restart Backend. Its log shows whether the first Platform Administrator was added."
