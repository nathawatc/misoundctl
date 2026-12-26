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
route_confirmed=true
prepare_restore() {
	local args
	printf -v args ' %q' "$@"
	printf -v recovery 'ANDROID_SERIAL=%q ./misoundctl%s' "$serial" "$args"
	echo "Recovery command: $recovery"
	restore=("$@")
}
in_standby() {
	local state
	state=$(adb shell -T dumpsys media.audio_flinger) || return 1
	[[ $state == *'Standby: yes'* && $state != *'Standby: no'* ]]
}
cleanup() {
	code=$?
	trap - EXIT INT TERM
	if ((${#restore[@]})); then
		if ! "$route_confirmed" || ! in_standby; then
			echo "RESTORE DEFERRED; pause playback, return to the original output, then run: $recovery" >&2
			code=1
		elif ! ./misoundctl "${restore[@]}" || ! check "$before"; then
			echo "RESTORE FAILED; check device, then retry: $recovery" >&2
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
read_curve() {
	./misoundctl eq get | awk 'NR > 1 {print $3}' | paste -sd, -
}
before=$(read_curve)
snapshot=$(observe)
params=$(sed -n '6,$p' <<< "$snapshot")
check() {
	local actual state expected=${2:-$status}
	actual=$(read_curve) || return 1
	[[ $actual == "$1" ]] || {
		echo "Expected $1; got $actual" >&2
		return 1
	}
	state=$(observe) || return 1
	diff -u <(printf '%s\n%s\n' "${expected/eqGains: $before/eqGains: $1}" "$params") <(echo "$state")
}
check "$before"
echo "Read-only checks passed: $before"
[[ $# == 1 ]] || exit 0
[[ $status == *'hasControl: true'* ]] || {
	echo 'No control' >&2
	exit 1
}
if ! in_standby; then
	echo 'Pause all playback before changing audio settings and retry.' >&2
	exit 1
fi
if [[ $1 == --switch ]]; then
	case $status in
		*'effectEnabled: true'*)
			prepare_restore enable
			change=disable
			expected=${status/effectEnabled: true/effectEnabled: false}
			;;
		*'effectEnabled: false'*)
			prepare_restore disable
			change=enable
			expected=${status/effectEnabled: false/effectEnabled: true}
			;;
		*)
			echo 'Unknown effect state' >&2
			exit 1
			;;
	esac

	./misoundctl "$change"
	check "$before" "$expected"
	exit 0
fi
prepare_restore eq set "$before"
curve=-12.01,12.01,-6.09,0.01,-0.05,0.0,-2.2,0.03,0.08,-0.09
./misoundctl eq set "$curve"
check "$curve"
./misoundctl eq reset
check '0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0'
if [[ $1 == --manual ]]; then
	curve=-0.1,-4.83,-0.3,-0.4,-0.5,-0.6,-0.7,-0.8,-0.9,-1.0
	./misoundctl eq set "$curve"
	check "$curve"
	read -rp 'Restart playback at low volume, pause, then press Enter. '
	check "$curve"
	# Cleanup must not apply the original curve to a different output.
	route_confirmed=false
	read -rp 'Change the audio output, then press Enter. '
	routed=$(read_curve)
	echo "Gains on alternate route: $routed"
	read -rp 'Return to the original output. Press Enter to confirm. '
	check "$curve"
	route_confirmed=true
	read -rp 'Press Enter before rebooting manually. '
	route_confirmed=false
	read -rp 'Reboot, unlock, reconnect ADB and confirm the original output with Enter. '
	check "$curve"
	route_confirmed=true
	[[ $routed == "$curve" ]] || {
		echo 'Gains differed on alternate route' >&2
		exit 1
	}
fi
echo 'Write and fresh-process checks passed'
