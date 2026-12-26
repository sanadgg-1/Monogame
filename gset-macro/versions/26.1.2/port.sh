#!/bin/bash
# Makes a copy of the mods for Minecraft 26.1.2 and builds the macro there. The 26.3 sources stay as they are.
# usage: port.sh <new empty folder>
set -e
here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$here/../../.." && pwd)
to=$1; [ -n "$to" ] && mkdir -p "$to" && [ -z "$(ls -A "$to")" ] || { echo "Give a new or empty folder"; exit 1; }
to=$(cd "$to" && pwd)
mods="kit-tracker kit-autopilot stick-trader grind-worker"
(cd "$repo" && tar --exclude=build --exclude=run --exclude=.gradle --exclude='*.jar' --exclude=versions -cf - $mods gset-macro test-tools) | tar -C "$to" -xf -
(cd "$repo" && tar -cf - $(git ls-files '*/gradle-wrapper.jar')) | tar -C "$to" -xf -
(cd "$to" && patch -p1 --quiet < "$here/changes.patch")
cp "$here/baritone-api-fabric-1.18.0.jar" "$to/gset-macro/bundled/baritone/"
for mod in $mods gset-macro; do
	(cd "$to/$mod" && ${GRADLE:-./gradlew} jar)
	mkdir -p "$to/$mod/download"
	cp "$to/$mod"/build/libs/*+26.1.2.jar "$to/$mod/download/$mod-26.1.2.jar"
done
echo "Done: $to/gset-macro/download/gset-macro-26.1.2.jar"
