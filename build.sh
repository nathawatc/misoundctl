#!/bin/sh
set -eu
cd "$(dirname "$0")"
jdk=27.0.1.1
version=8.9.35
sha=204b2fc2b0f4e888dc0ef748b58090def1bf4185068d36abbb94841dbc7107a8
jar=build/deps/r8lib.jar
dex=build/misoundctl.dex
if [ "$(javac -version)" != "javac $jdk" ]; then
	echo "Release builds use javac $jdk; this build may differ." >&2
fi
mkdir -p build/deps
work=$(mktemp -d build/dex.XXXXXXXX)
trap 'rm -rf "$work"' EXIT
candidate=$jar
if [ ! -f "$jar" ]; then
	candidate="$work/r8lib.jar"
	curl -fsS --max-time 120 "https://storage.googleapis.com/r8-releases/raw/$version/r8lib.jar" -o "$candidate"
fi
printf '%s  %s\n' "$sha" "$candidate" | sha256sum -c -
if [ "$candidate" != "$jar" ]; then
	mv "$candidate" "$jar"
fi
javac --release 17 -encoding UTF-8 -g:none -d "$work" src/*.java
java -cp "$jar" com.android.tools.r8.D8 --release --min-api 34 --output "$work" "$work"/*.class
mv "$work/classes.dex" "$dex"
sha256sum "$dex"
