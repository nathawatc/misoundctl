# Mi Sound CTL

Keep the CLI a one-shot, rootless ADB shell client (UID 2000). Leave audio
processing to Android and MediaTek Aurisys. No APK, resident controller,
custom DSP, or system changes.

> [!NOTE]
> Check [README.md](README.md) for device compatibility and build requirements.
> Keep the device and incremental-build checks in `src/MiSound.java` until
> you verify the protocol on another build.

## CLI Changes

| File | Responsibility |
| --- | --- |
| `misoundctl` | Transport only. Quote remote arguments and propagate exit codes. |
| `src/Command.java` | Validate the entire request before loading Android classes. |
| `src/MiSound.java` | Isolate reflection, vendor parameters, and handle lifetime. |
| `src/MiSoundCtl.java` | Sequence operations, verify writes, and format output. |

For command or output changes, update `Command.USAGE`,
[Usage](README.md#usage), and `test/CliTest.java` together. `test/device.sh`
reads column three of `eq get` and compares `status` line for line with
`test/Observe.java`. Keep test classes out of the release DEX.

## MiSound Protocol

Before changing the protocol, compare `/system_ext/framework/miui-framework.jar`
with the registration in `/vendor/etc/audio_effects.xml` (`libmisoundfx.so`,
UUID `5b8e36a5-144a-4c38-b1d7-0002a5d5c51b`). Method names and stock UI flags
alone don’t establish behavior. Read state through framework getters, not
preferences, global settings, or logs.

### Global switch

Write parameter `25` with `setParameter(int, int)` and verify `getEnabled()`.
Xiaomi’s `setEnabled(boolean)` also changes AudioFlinger’s separate flag.
Neither that flag nor `getMusic()` reports HAL `EQEnable`.

### Equalizer

Pass `[2, band]` and a NUL-terminated US-ASCII decimal to
`setParameter(int[], byte[])`. Xiaomi’s `setLevel()` omits the terminator;
`0.0` once read back as `0.08`. Verify with `getLevel(int)`.

The [gain limits and step](README.md#adjust-the-equalizer) reflect tested
readback, not DSP specifications. `REFERENCE_HZ` comes from another Xiaomi
`SPEffectGeqView`, not measured filter centers.

### Sound scenarios

Use `setScenario(int)` and `getScenario()` (parameter `15`), not legacy mode
switches. Keep `SCENARIOS` in framework ID order. On the tested speaker route,
logs showed `SpkMode=1` for default and auto, `2` for movie, and `3` for vocal.
Music read back as ID `1` without a new `SpkMode` write.

## Write Verification

1. Resolve all required methods, especially `release()`, before constructing
   `android.media.audiofx.MiSound(0, 0)` (priority 0, global session 0).
   Even reads can temporarily compete for control.
2. Read the starting state. Reject unknown scenario IDs and skip redundant
   switch or scenario writes.
3. Check `hasControl()` immediately before each mutation. Count attempts before
   calling the setter: a thrown call may already have changed state.
4. Require zero from `setParameter`. Verify each write, then reread the full
   curve after EQ writes. Stop at the first failure and report attempted and
   verified bands separately. There’s no rollback.
5. Release via try-with-resources before reporting success. If release fails
   after a write attempt, use the [post-write exit code](README.md#exit-codes).

## Validation

### Local checks

Run the relevant checks from the repository root. Fix any remaining issues.

| Change | Commands |
| --- | --- |
| Markdown | `rumdl fmt .` then `rumdl check .` |
| Java | `./test/run.sh` |
| Release DEX | `./build.sh` |
| Shell | `shellcheck build.sh misoundctl test/*.sh` |

### Device checks

Run `./test/device.sh` on an authorized target to compare fresh-process reads
with an independent observer. Framework readback, HAL delivery, and measured
audio output are separate checks. Persistence across reboots and output changes
and cold startup without the stock APK remain unverified.

> [!WARNING]
> Get explicit permission before device writes. Stop playback, prevent autoplay,
> verify the original state is restorable, and save the printed recovery command.
> `--switch` toggles global MiSound. `--write` and `--manual` temporarily apply
> **+12.01 dB**. `--manual` then prompts for playback, route changes, and a
> user-performed reboot. Verify restoration after any interruption; losing ADB
> can prevent cleanup.
