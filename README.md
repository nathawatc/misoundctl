# misoundctl

Configure Xiaomi’s global MiSound switch, ten-band equalizer and sound scenario from an authorized ADB shell. No root, APK, service, or replacement DSP.

**Tested target:** POCO M5 (`stone`), Android 14 / HyperOS `V816.0.12.0.ULUMIXM`. All commands except `status` require this device and build because the vendor parameter protocol is not a public Android contract. `status` can probe for the class independently. There is no compatibility claim for other builds. The CLI never calls the stock app; initialization with the app removed is still unverified.

## Run

From a fresh checkout, run `./build.sh` to create `build/misoundctl.dex` (see [Build and test](#build-and-test)). The launcher needs Bash, `realpath`, and a recent `adb` with shell exit-code support. Enable USB debugging, connect the phone, and authorize **only a trusted computer**. Use `ANDROID_SERIAL` if multiple devices are attached. No JDK is needed to run the built DEX.

```sh
chmod +x misoundctl
adb devices
./misoundctl status
./misoundctl eq get
```

Example output:

```text
framework: available
hasControl: true
effectEnabled: true
scenario: music
eqGains: 0.0,-4.83,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0
```

`status` reports the selected scenario and ten EQ gains in dB. On unverified builds these two fields show `unsupported`. The phone does not expose a verified independent EQ switch, so `enable` and `disable` stay global. Flat gains do not mean EQ is disabled.

`hasControl` describes **this command’s** session-0 handle while open, not permanent ownership. `effectEnabled` is Xiaomi’s `MiSound.getEnabled()` (parameter 25), not the graphic EQ switch, AudioFlinger’s generic enabled flag, or proof that the current output is processing audio. Even a read can temporarily compete for control.

```sh
./misoundctl disable   # effectEnabled: false
./misoundctl enable    # effectEnabled: true
```

`enable` and `disable` change **global MiSound**, not just the graphic EQ. They leave the curve alone. On this build, writing parameter 25 alone changed the HAL’s `MisoundEnable` without changing AudioFlinger’s separate flag, unlike Xiaomi’s `setEnabled(true)`. The CLI skips a write if already in the requested state. Otherwise it checks control, writes once, checks the native result and verifies `getEnabled()` before release. These commands never call `setMusic()` or write EQ gains. No other command switches MiSound on or off.

### Sound scenarios (experimental)

`./misoundctl scenario` prints the current Xiaomi scenario name. The accepted names are `default`, `music`, `movie`, `vocal` and `auto` (framework IDs 0–4). `scenario reset` is equivalent to `scenario default` (ID 0), not a bypass. These are MiSound scenarios, not Dolby modes. A matching `getScenario()` confirms framework state, not audible processing or persistence.

```sh
./misoundctl scenario          # note the original name before changing anything
./misoundctl eq get            # note the original gains
./misoundctl scenario music    # setScenario(1), then read back
./misoundctl scenario          # check again after the first process exits
./misoundctl eq get            # compare the gains
./misoundctl scenario reset    # return to default, leaving EQ gains alone
```

The command refuses unknown starting IDs, skips redundant writes and checks ownership before changing the scenario. It does not write gains, enable MiSound or call the separate Music/Movie switches. Test at low volume and restore the original name when finished. `eq reset` only flattens the EQ.

### Graphic equalizer

```sh
./misoundctl eq get
./misoundctl eq set 0.5,1.2,1.44,0,1.03,-3.21,-6.09,-5.48,-2.94,-4.16
./misoundctl eq reset
```

`eq get` prints each band index, reference frequency in Hz and current gain in dB. **The Hz values are labels from Xiaomi’s `SPEffectGeqView` in another app version, not measured POCO M5 filter centers.** MiSound reports only the gains.

| Band | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
|---|---|---|---|---|---|---|---|---|---|---|
| Ref (Hz) | 141 | 234 | 469 | 844 | 1300 | 2200 | 3700 | 5800 | 9000 | 13800 |

- `eq set` requires **one argument with exactly ten comma-separated gains** in the order above. No spaces, empty fields or trailing comma. The single-band and space-separated forms are no longer accepted.
- To save a curve, copy the values after `eqGains:` in `status`. Pass that string to `eq set` to restore it. `eq set` and `eq reset` print the verified curve in the same comma-separated format.
- Supply decimal gains from **−12.01 through +12.01 dB**, in **0.01 dB** steps. These are tested bounds and readback precision, not proven DSP limits. Extra trailing zeros are fine. No rounding, clamping, exponent notation, `NaN` or infinities. Positive gain can clip or cause abrupt volume changes; pause playback before large changes.
- The CLI validates every argument before opening MiSound. Gain writes require readable gains and control before each band. It stops at the first error. A full curve and `eq reset` are **not atomic**; a failed band may already have changed. Check `eq get` before retrying. Concurrent clients or the stock UI can overwrite gains.
- `eq reset` writes ten zeros only. No presets, private preferences, global settings, unrelated parameters, audio routing, or boot actions are modified by the CLI.

| Exit | Meaning |
|---|---|
| 0 | Status/read completed, or all writes and readbacks matched, and release succeeded |
| 2 | Invalid command or argument |
| 3 | Unsupported framework, method, build or readback |
| 4 | Permission denied or no control before writing |
| 5 | Other framework or cleanup failure before a write |
| 6 | Failure after a write was attempted; check `status` for the switch, `scenario` for the scenario or `eq get` for gains |

Transport, shell and `app_process` failures can return their own codes. Diagnostics go to stderr. The launcher streams the small DEX to a unique temporary directory on each run and removes it on shell exit. A disconnected device or hard kill can interrupt cleanup.

### Direct DEX execution

To run `build/misoundctl.dex` directly from the repository root, use `adb`. Replace `eq get` with any command above. Inside an existing Android shell, use the same `ANDROID_DATA`, `CLASSPATH` and `app_process` invocation with a readable, read-only DEX in a shell-owned directory.

```sh
adb shell -T 'set -e
  d=$(mktemp -d /data/local/tmp/misoundctl.XXXXXXXX)
  trap "rm -rf $d" EXIT
  export ANDROID_DATA="$d" CLASSPATH="$d/classes.dex"
  cat > "$CLASSPATH"
  chmod 444 "$CLASSPATH"
  app_process "$d" MiSoundCtl eq get' < build/misoundctl.dex
```

## Build and test

The reference build uses OpenJDK `27.0.1.1` (`javac --release 17`), Google D8 `8.9.35` (`r8lib.jar`), `curl`, and `sha256sum`. Other JDKs supporting release 17 may produce different bytes. No Gradle, SDK, or Android Studio. The first build downloads the pinned JAR from Google Cloud Storage; every build checks its SHA-256 before running it. Delete `build/deps/r8lib.jar` to replace a bad cache.

```sh
./build.sh             # writes build/misoundctl.dex and prints SHA-256
./test/run.sh          # offline JVM tests, no adb or D8 needed
./test/device.sh       # opt-in read-only checks on the target
```

`src/Command.java` parses the complete request. `src/MiSound.java` isolates reflection, parameter serialization and handle lifetime. `src/MiSoundCtl.java` sequences operations, verifies each write and the final ten-band snapshot, and formats results. Only `src/` is compiled into the standalone release. The host launcher transports arguments and DEX bytes, not EQ logic.

### Opt-in hardware tests

Run only on a device you control. Stop playback, prevent notifications or automatic playback, keep ADB connected and avoid other EQ clients. **Only `--write` and `--manual` temporarily apply +12.01 dB.** `--switch` changes only the global switch. It checks for standby, prints a recovery command, refuses an unrestorable starting curve, and attempts to restore and re-read the original on exit. Keep the recovery command: loss of ADB, power, ownership or the host process can prevent restoration.

```sh
./test/device.sh --switch  # invert MiSound, check gains and settings, restore and verify
./test/device.sh --write   # full curve, reset and fresh-process verification
./test/device.sh --manual  # also prompts for playback, output change/return and manual reboot
```

The test compares the CLI with a separate framework observer, including global enable, music, headset, scenario, mode, movie, Sound ID and ear-compensation settings. The observer is test-only. Manual checks measure framework persistence, not acoustic response. For the app-absent case, repeat `--write` on a phone where **you** have already removed the stock app for user 0. Check the package-state banner. For cold initialization, repeat after a manual reboot with the app still absent. No script uninstalls an app, reboots, starts playback or switches output.
