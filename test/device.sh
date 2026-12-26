#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case $#:${1:-} in
	0: | 1:--switch | 1:--write | 1:--manual) ;;
	*)
		echo 'usage: test/device.sh [--switch|--write|--manual]' >&2
		exit 2
		;;
esac
serial=$(adb get-serialno)
export ANDROID_SERIAL="$serial"
[[ $(adb shell -T id -u) == 2000 ]] || {
	echo 'Expected unprivileged adb shell' >&2
	exit 1
}
packages=$(adb shell -T pm list packages --user 0 com.miui.misound)
if grep -qx 'package:com.miui.misound' <<< "$packages"; then
	echo 'Stock APK installed for user 0'
elif [[ -z $packages ]]; then
	echo 'Testing without stock APK for user 0'
else
	echo "Unexpected package query: $packages" >&2
	exit 1
fi
./build.sh
tmp=$(mktemp -d)
restore=()
cleanup() {
	code=$?
	trap - EXIT INT TERM
	if ((${#restore[@]})); then
		echo "Restoring: ./misoundctl ${restore[*]}"
		if ! ./misoundctl "${restore[@]}" || ! check "$before"; then
			echo "RESTORE FAILED; check device, then retry: ./misoundctl ${restore[*]}" >&2
			code=1
		fi
	fi
	rm -rf "$tmp"
	exit "$code"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
javac --release 17 -encoding UTF-8 -d "$tmp" src/Command.java test/Observe.java
java -cp build/deps/r8lib.jar com.android.tools.r8.D8 --min-api 34 --output "$tmp" "$tmp"/*.class
observe() {
	# shellcheck disable=SC2016
	adb shell -T 'set -e; dir=$(mktemp -d /data/local/tmp/misound-test.XXXXXXXX)
        trap '\''rm -rf "$dir"'\'' EXIT
        export ANDROID_DATA="$dir" CLASSPATH="$dir/classes.dex"
        cat > "$CLASSPATH"; chmod 444 "$CLASSPATH"; app_process "$dir" Observe' < "$tmp/classes.dex"
}
status=$(./misoundctl status)
echo "$status"
before=$(./misoundctl get)
read -ra original <<< "$before"
[[ ${#original[@]} == 10 ]]
snapshot=$(observe)
params=$(sed -n '5,$p' <<< "$snapshot")
check() {
	local actual state
	actual=$(./misoundctl get) || return 1
	[[ $actual == "$1" ]] || {
		echo "Expected $1; got $actual" >&2
		return 1
	}
	state=$(observe) || return 1
	diff -u <(printf '%s\nset %s\n%s\n' "${2:-$status}" "$1" "$params") <(echo "$state")
}
check "$before"
echo "Read-only checks passed: $before"
[[ $# == 1 ]] || exit 0
[[ $status == *'hasControl: true'* ]] || {
	echo 'No control' >&2
	exit 1
}
standby=$(adb shell -T dumpsys media.audio_flinger)
if [[ $standby != *'Standby: yes'* || $standby == *'Standby: no'* ]]; then
	echo 'Pause all playback before changing audio settings and retry.' >&2
	exit 1
fi
if [[ $1 == --switch ]]; then
	case $status in
		*'effectEnabled: true')
			restore=(enable)
			change=disable
			target=false
			;;
		*'effectEnabled: false')
			restore=(disable)
			change=enable
			target=true
			;;
		*)
			echo 'Unknown effect state' >&2
			exit 1
			;;
	esac
	echo "Recovery command: ./misoundctl ${restore[*]}"
	./misoundctl "$change"
	check "$before" "${status% *} $target"
	exit 0
fi
echo "Recovery command: ./misoundctl set $before"
restore=(set "${original[@]}")
single=("${original[@]}")
single[1]=-4.82
[[ ${original[1]} != -4.82 ]] || single[1]=-4.83
./misoundctl set 1 "${single[1]}"
check "${single[*]}"
./misoundctl set -12.01 12.01 -6.09 0.01 -0.05 0.0 -2.2 0.03 0.08 -0.09
check '-12.01 12.01 -6.09 0.01 -0.05 0.0 -2.2 0.03 0.08 -0.09'
./misoundctl reset
check '0.0 0.0 0.0 0.0 0.0 0.0 0.0 0.0 0.0 0.0'
if [[ $1 == --manual ]]; then
	curve=(-0.1 -4.83 -0.3 -0.4 -0.5 -0.6 -0.7 -0.8 -0.9 -1.0)
	./misoundctl set "${curve[@]}"
	check "${curve[*]}"
	for action in 'Restart playback at low volume, then pause' 'Change the audio output' 'Return to the original output' 'Reboot manually, unlock and reconnect ADB'; do
		read -rp "$action. Press Enter when ready (Ctrl-C to stop and restore). "
		if [[ $action == 'Change the audio output' ]]; then
			# Headset and profile parameters can legitimately differ on another route.
			routed=$(./misoundctl get)
			echo "Gains on alternate route: $routed"
			continue
		fi
		check "${curve[*]}"
		echo "Passed: $action"
	done
	[[ $routed == "${curve[*]}" ]] || {
		echo 'Gains differed on alternate route' >&2
		exit 1
	}
fi
echo 'Write and fresh-process checks passed'
