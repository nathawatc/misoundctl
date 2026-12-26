#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
javac --release 17 -encoding UTF-8 -d "$classes" src/*.java
code=0
java -cp "$classes" MiSoundCtl status > "$classes/out" 2> "$classes/err" || code=$?
test "$code" = 3
grep -qx 'framework: unavailable' "$classes/out"
grep -q 'unsupported:' "$classes/err"
javac --release 17 -cp "$classes" -d "$classes" -sourcepath test test/CliTest.java test/CompatibilityTest.java test/Observe.java
java -ea -cp "$classes" CliTest
java -ea -cp "$classes" CompatibilityTest
java -ea -cp "$classes" Observe > "$classes/snapshot"
grep -qx 'getMusic: 0' "$classes/snapshot"
grep -qx 'getMovie: unsupported' "$classes/snapshot"
bash test/recovery.sh
bash test/launcher.sh
