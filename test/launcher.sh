#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp misoundctl "$tmp/"
cd "$tmp"
mkdir build
printf 'dex\n\000\377' > build/misoundctl.dex
cat > adb << 'SH'
#!/usr/bin/env bash
set -eu
[[ $# == 3 && $1 == shell && $2 == -T ]]
mktemp() {
	mkdir device
	printf '%s/device\n' "$PWD"
}
app_process() {
	[[ $1 == "$ANDROID_DATA" && $2 == MiSoundCtl ]]
	cmp build/misoundctl.dex "$CLASSPATH"
	shift 2
	printf '%s\0' "$@" > received
	return 6
}
export -f mktemp app_process
exec bash -c "$3"
SH
chmod +x adb
args=(eq set '0,-4.83,0,0,0,0,0,0,0,0' 'two words' "it's" '' '; echo unexpected' '*')
printf '%s\0' "${args[@]}" > expected
code=0
PATH="$tmp:$PATH" ./misoundctl "${args[@]}" || code=$?
[[ $code == 6 && ! -e device ]]
cmp expected received
