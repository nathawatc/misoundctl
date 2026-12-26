# Mi Sound CTL

Configure Xiaomi's MiSound, adjust its EQ, and select a sound scenario over ADB.

> [!NOTE]
> Tested only on the **POCO M5** (`stone`) running Android 14 / HyperOS `V816.0.12.0.ULUMIXM`.
> Other HyperOS phones and firmware versions may expose different controls.

> [!IMPORTANT]
> **Use at your own risk.** On untested builds, `misoundctl` warns before
> writing but allows changes when the required MiSound methods are available.
> Vendor parameters can differ even when reads work. Pause playback and save
> your current settings first. Writes can partially apply without rollback.

## Build from Source

### Requirements

#### Build

- JDK that supports `javac --release 17`
- POSIX shell
- `curl`
- `mktemp`
- `sha256sum`

#### Run

- Bash
- `realpath`
- `adb` from [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools).

From the repository root, run:

```sh
./build.sh
```

The first build downloads Google’s D8 compiler to `build/deps/r8lib.jar`.
The script verifies the SHA-256, writes `build/misoundctl.dex`, and prints its checksum.

## Usage

Enable USB debugging, connect the phone, and authorize your computer.
Check that `adb devices` lists the phone as `device`.
If several devices are connected, set `ANDROID_SERIAL` to the phone's serial number.

```sh
adb devices
./misoundctl status
```

Example output:

```text
framework: available
hasControl: true
effectEnabled: true
scenario: music
eqGains: 0.0,-4.83,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0
```

`status` checks the global switch, scenario, and EQ independently. If a getter
is missing or returns unsupported data, only that field shows `unsupported`.
The EQ requires a valid reading for all ten bands.

`hasControl` applies only while that command is running.
**Before making changes**, save the output of `status`.
To restore your curve, pass the values after `eqGains:` to `./misoundctl eq set`.

### Turn MiSound on or off

```sh
./misoundctl enable
./misoundctl disable
```

These commands change the **global MiSound switch** (`effectEnabled`) and leave
your EQ gains alone. The CLI doesn’t expose a separate EQ switch. Changing the
EQ or scenario won’t turn MiSound on or off.

### Adjust the equalizer

```sh
./misoundctl eq get
./misoundctl eq set 0,-4.83,0,0,-0.5,-3.21,-6.09,-5.48,-2.94,-4.16
./misoundctl eq reset
```

- `eq get` shows the current gains in dB. The frequencies in `Ref (Hz)` are
  labels from Xiaomi’s UI, not measured filter centers. They may differ from
  the actual frequencies on your phone.
- `eq set` takes **exactly ten comma-separated gains** in band order (0–9), with
  no spaces or trailing comma. Use decimal values from **−12.01 to +12.01 dB**
  in **0.01 dB** steps.
- `eq reset` sets all ten gains to zero. It leaves the scenario unchanged. A
  flat curve is not the same as turning MiSound off.
- Both commands write only changed bands and verify the full curve. They refuse
  to overwrite a curve that `eq set` cannot restore. You can still read it
  with `eq get`.

### Select a sound scenario

```sh
./misoundctl scenario          # Show the current scenario
./misoundctl scenario movie    # Select a scenario
./misoundctl scenario reset    # Return to default
```

Choose `default`, `music`, `movie`, `vocal`, or `auto`. These are MiSound
scenarios, not Dolby modes. You can use a scenario and a custom EQ curve
together. `scenario reset` selects `default`; it doesn’t bypass processing or
reset the EQ.

### Direct DEX Execution

To skip the Bash launcher, run this from the repository root. Replace `eq get`
with any command above, without the `./misoundctl` prefix.

```sh
adb shell -T 'set -e
  dir=$(mktemp -d /data/local/tmp/misoundctl.XXXXXXXX)
  trap "rm -rf $dir" EXIT
  export ANDROID_DATA="$dir" CLASSPATH="$dir/classes.dex"
  cat > "$CLASSPATH"
  chmod 444 "$CLASSPATH"
  app_process "$dir" MiSoundCtl eq get' < build/misoundctl.dex
```

Like the launcher, this streams the DEX to a temporary directory on the phone
and removes it when the shell exits.

### Exit codes

| Code | Meaning |
| --- | --- |
| `0` | Success |
| `2` | Invalid command or argument |
| `3` | Unsupported framework, method, or readback |
| `4` | Permission denied or no control before writing |
| `5` | Other framework or cleanup failure before a write |
| `6` | A write was attempted and the command failed. Check `status` before retrying. |

Diagnostics go to stderr. ADB, the shell, and `app_process` return their own exit.
