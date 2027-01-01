# cfg <folder> <pid> <factory or -> <settings...>
cfg() { local d=$1 pid=$2 f=$3; shift 3; local p="$d/$(echo "$pid" | tr . /).config"; mkdir -p "$(dirname "$p")"
 { echo "service.pid=\"$pid\""; [ "$f" = - ] || { echo "service.factoryPid=\"$f\""; }; printf '%s\n' "$@"; } > "$p"; }
