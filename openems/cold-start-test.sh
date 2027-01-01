#!/usr/bin/env bash
# Starts an Edge jar several times with an empty cache and checks that a battery
# cluster really receives the commanded power. The start messages alone do not
# show the fault described in docs/developer/modules.md.
#
# Usage: openems/cold-start-test.sh <Edge jar> [number of starts, default 10]
# Simulated batteries only. It uses its own temporary settings and data.
# Needs Java 25. Set JAVA_HOME if it is not the default Java.
set -euo pipefail

[ $# -ge 1 ] || { echo "Usage: $0 <Edge jar> [number of starts]" >&2; exit 2; }
JAR=$1
RUNS=${2:-10}
PORT=${PORT:-18080}
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
WORK=$(mktemp -d "${TMPDIR:-/tmp}/eneros-cold-start.XXXXXX")
PID=

stop() {
	[ -n "$PID" ] || return 0
	kill "$PID" 2>/dev/null || true
	for _ in 1 2 3 4 5 6 7 8 9 10; do
		kill -0 "$PID" 2>/dev/null || break
		sleep 1
	done
	kill -9 "$PID" 2>/dev/null || true
	wait "$PID" 2>/dev/null || true
	PID=
}
trap stop EXIT

component() { # <settings folder> <factory> <id> <other settings>
	local dir
	dir=$1/$(echo "$2" | tr . /)
	mkdir -p "$dir"
	printf 'service.pid="%s.%s"\nservice.factoryPid="%s"\nid="%s"\nalias=""\nenabled=B"true"\n%b\n' \
		"$2" "$3" "$2" "$3" "$4" > "$dir/$3.config"
}

failed=0
for run in $(seq 1 "$RUNS"); do
	dir=$WORK/$run
	battery='maxApparentPower=I"10000"\ncapacity=I"10000"\ninitialSoc=I"50"\ngridMode="ON_GRID"'
	component "$dir/config" Simulator.EssSymmetric.Reacting ess1 "$battery"
	component "$dir/config" Simulator.EssSymmetric.Reacting ess2 "$battery"
	component "$dir/config" Ess.Cluster ess0 'startStop="START"\ness.ids=["ess1","ess2"]'
	component "$dir/config" Scheduler.AllAlphabetically scheduler0 'controllers.ids=[""]'
	component "$dir/config" Controller.Debug.Log ctrlDebugLog0 ''
	component "$dir/config" Controller.Ess.FixActivePower ctrlFix0 \
		'ess.id="ess0"\nmode="MANUAL_ON"\npower=I"4000"\nrelationship="EQUALS"\nphase="ALL"\nhybridEssMode="TARGET_DC"'

	"$JAVA" -Dorg.osgi.framework.storage="$dir/cache" -Dfelix.cm.dir="$dir/config" \
		-Dopenems.data.dir="$dir/data" -Dorg.osgi.service.http.port="$PORT" \
		-Dorg.apache.felix.http.host=127.0.0.1 -jar "$JAR" > "$dir/log" 2>&1 &
	PID=$!

	# Wait up to 2 minutes for the first control cycle, then let it settle.
	for _ in $(seq 1 120); do
		grep -q 'ctrlFix0\[' "$dir/log" && break
		kill -0 "$PID" 2>/dev/null || break
		sleep 1
	done
	sleep 10
	stop

	last=$(grep 'ctrlFix0\[' "$dir/log" | tail -n 1 || true)
	p1=$(echo "$last" | sed -n 's/.*ess1\[[^]]*|L:\(-\{0,1\}[0-9]*\) W.*/\1/p')
	p2=$(echo "$last" | sed -n 's/.*ess2\[[^]]*|L:\(-\{0,1\}[0-9]*\) W.*/\1/p')
	if [ -n "$p1" ] && [ -n "$p2" ] && [ $((p1 + p2)) -eq 4000 ]; then
		echo "Start $run: passed, batteries deliver $((p1 + p2)) W"
	else
		failed=$((failed + 1))
		echo "Start $run: FAILED, batteries deliver ${p1:-no value} W and ${p2:-no value} W instead of 4000 W. Log: $dir/log"
	fi
done

echo "$((RUNS - failed)) of $RUNS cold starts passed."
if [ "$failed" -eq 0 ]; then rm -rf "$WORK"; else exit 1; fi
