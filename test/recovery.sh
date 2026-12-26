#!/usr/bin/env bash
# Run the real cleanup trap in isolation. No phone or Android tools required.
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/test"
cp device.sh "$tmp/test/"
cp ../misoundctl "$tmp/"
cd "$tmp"
mkdir build
echo MiSoundCtl > build/misoundctl.dex
export PATH="$tmp:$PATH"
cat > adb << 'SH'
#!/usr/bin/env bash
case $* in
	get-serialno) echo 'test phone' ;;
	*'id -u') echo 2000 ;;
	*'pm list'*) ;;
	*'dumpsys media.audio_flinger')
		echo 'Standby: yes'
		if [[ -f started ]]; then
			case $PLAYBACK in
				active) echo 'Standby: no' ;;
				unknown) exit 1 ;;
			esac
		fi
		touch started ;;
	*'app_process '*)
		mktemp() { command mktemp -d; }
		export -f mktemp
		exec bash -c "$3" ;;
	*) exit 1 ;;
esac
SH
cat > app_process << 'SH'
#!/usr/bin/env bash
[[ $(cat "$CLASSPATH") == "$2" ]] || exit 1
main=$2
shift 2
case "$main $*" in
	'MiSoundCtl status'|'Observe ')
		printf 'framework: available\nhasControl: true\neffectEnabled: true\nscenario: music\neqGains: %s\n' "$(cat curve)"
		if [[ $main == Observe ]]; then echo 'getMusic: 0'; fi ;;
	'MiSoundCtl eq get') echo 'Band Ref Gain'; tr ',' '\n' < curve | awk '{print NR-1, 0, $1}' ;;
	'MiSoundCtl eq set '*) echo "$3" > curve ;;
	'MiSoundCtl eq reset') echo '0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0' > curve ;;
	*) exit 1 ;;
esac
SH
cat > java << 'SH'
#!/usr/bin/env bash
while [[ $1 != --output ]]; do shift || exit 1; done
echo Observe > "$2/classes.dex"
SH
printf '#!/bin/sh\nexit 0\n' > build.sh
cp build.sh javac
chmod +x adb app_process java javac build.sh
before=-2.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0
echo "$before" > curve
# EOF while the user is on the alternate output must leave that output alone.
if printf '\n\n' | bash test/device.sh --manual > log 2>&1; then exit 1; fi
grep -q 'Gains on alternate route' log
printf -v recovery 'ANDROID_SERIAL=test\\ phone ./misoundctl eq set %q' "$before"
grep -Fxq "Recovery command: $recovery" log
grep -Fq "then run: $recovery" log
[[ $(cat curve) != "$before" ]]
for playback in active unknown; do
	rm -f started
	echo "$before" > curve
	if PLAYBACK=$playback bash test/device.sh --manual < /dev/null > log 2>&1; then exit 1; fi
	grep -q 'RESTORE DEFERRED' log
	[[ $(cat curve) != "$before" ]]
done
echo "$before" > curve
PLAYBACK=paused bash test/device.sh --write > log 2>&1
[[ $(cat curve) == "$before" ]]
