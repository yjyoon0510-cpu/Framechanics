# Gate 1 physical-device verification

## Status and scope

This is the reproducible procedure required before device-dependent Gate 1 capture can advance beyond `IMPLEMENTED`. It was executed on 2026-08-12 using a physical Samsung SM-N960N running Android 10/API 29. The retained report and session copies are in private Gate 1 device-evidence archive (omitted from this publication snapshot). One phone run is integration evidence, not `EXPERIMENTALLY_VALIDATED` scientific performance or a cross-device claim.

Retain the pulled session directories, command output, phone model/build fingerprint, Android version, app commit/content identifier, operator, date, and every deviation from this protocol as local validation evidence.

## Prerequisites

- A physical Android phone running API 29 or later with USB debugging enabled.
- Android SDK `adb` and a JDK 17 build environment.
- Optional local inspection tools: `ffprobe`/`ffplay` and a JSON parser. These tools must not modify the session under test.
- At least 256 MiB free in app-specific external storage, or an explicit test of the internal fallback.

## 1. Build, install, and record normally

1. From `android/`, run `./gradlew clean testDebugUnitTest assembleDebug` (on Windows, `gradlew.bat`). Record the full output.
2. Run `adb devices -l` and record the selected serial and device properties.
3. Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
4. Launch the app. Grant camera. Grant microphone for the preferred-path run.
5. Confirm the preview is live. Press `Record`, move/rotate the phone, include several quiet hand taps or another non-destructive broadband sound, continue for at least ten seconds, and press `Submit`.
6. Record the displayed session ID and confirmation/error verbatim. Do not uninstall the app before extracting evidence because app-specific files are removed on uninstall.

## 2. Extract without altering the app copy

The normal external location is:

```text
/sdcard/Android/data/org.framechanics.app/files/sessions/<session_id>/
```

List it with `adb shell ls -lR /sdcard/Android/data/org.framechanics.app/files/sessions` and pull the selected session using `adb pull`. If the manifest says `APP_SPECIFIC_INTERNAL_PERSISTENT_FALLBACK`, use the debuggable build's `run-as org.framechanics.app` access to list/copy `files/sessions`; record that the fallback occurred.

Treat the pulled directory as a validation copy. Never write into the on-device session.

## 3. Verify manifest and artifacts

For `manifest.json`, verify all of the following and record actual values:

- schema is `org.framechanics.recording_session` and the supported major version is `1`;
- lifecycle is `FINALIZED`, session ID equals the directory name, and device/app provenance is populated;
- every artifact path is relative, remains inside the session, and has the expected role/type/format;
- every `FINALIZED` artifact has nonzero `byte_length`, 64 hexadecimal SHA-256 characters, and actual file size/digest match. On PowerShell, use `Get-FileHash -Algorithm SHA256` for an independent digest calculation;
- `video.requested_*` and `video.configured_*` are separate, while actual capture-result timing is in `metadata/camera_capture_results.jsonl` rather than inferred from nominal FPS;
- audio records the selected source, capability result, fallback reason, processing status, actual client/device formats when reported, active effects, and client-silenced state when reported;
- accelerometer/gyroscope entries contain either captured sample counts/artifact IDs or explicit absence records;
- all clock-domain references resolve, offsets/drift remain unknown unless independently measured, and no relation has `mapping_applied=true` in Gate 1.

## 4. Verify simultaneous evidence

- Open `raw/video_primary.mp4` read-only and verify it is playable. Use `ffprobe` to record codec, dimensions, duration, frame/sample timing, and confirm there is no audio track by design.
- Confirm `metadata/camera_capture_results.jsonl` contains `CAPTURE_STARTED` and `TOTAL_CAPTURE_RESULT` rows with increasing frame numbers. Count timestamp reversals/duplicates and compare with manifest diagnostics. Record which optional fields are populated versus explicitly missing in camera capabilities.
- If audio is captured, verify PCM byte count is even, `frames_captured * channel_count * 2 == byte_length`, the waveform is nonempty/not all zero, audio timestamp rows exist or their failure status is explicit, and the configuration sidecar records capture-start/stop snapshots. Audition a copy with the manifest's actual sample rate and one-channel signed-16 little-endian format; do not relabel it as calibrated/raw pressure.
- If the phone exposes accelerometer/gyroscope, verify each JSON Lines stream has a header and events with native timestamps, values, accuracy, units, axes, and capability fields. Recompute sample counts and reversal/gap diagnostics.
- Verify video, audio, and IMU artifacts overlap in wall-clock recording operation. This establishes simultaneous feasibility only; do not infer a physical synchronization offset from it.

## 5. Negative and recovery trials

Run each as a new unique session and retain evidence:

1. **Microphone denied:** revoke/deny microphone once. Recording must continue with video and available IMU, audio must be `ABSENT/PERMISSION_DENIED`, and the app must not repeatedly prompt.
2. **Camera denied:** revoke/deny camera. Recording must not start; the app must explain that camera is required and must not create a false finalized session.
3. **Background interruption:** begin recording and press Home. The session must be preserved as `INTERRUPTED` immediately or recovered as `INTERRUPTED` on next launch; open artifacts must be `INCOMPLETE`/`MISSING`, never `FINALIZED`.
4. **Process death:** begin recording and use `adb shell am force-stop org.framechanics.app`; relaunch. Confirm nonterminal recovery and preservation of partial bytes/hashes where present.
5. **Short/failed stop:** submit immediately after starting if safe. A MediaRecorder stop failure must produce `FINALIZATION_FAILED` or `INTERRUPTED`, never `FINALIZED`.
6. **Uniqueness/non-overwrite:** complete a second normal recording. Confirm a different session ID/directory and independently re-hash the first session to show it did not change.
7. **Rotation:** rotate before recording, then attempt rotation during recording. Confirm the activity is locked while recording and the MP4 orientation hint/configuration remains inspectable.
8. **Audio concurrency:** during a normal capture, inspect `client_silenced`, configuration changes, effect list, nonzero PCM frames, and simultaneous video success. Any device-specific silencing or reconfiguration is a recorded limitation, not a pass.

## 6. Result classification

For each phone/API combination, record `PASS`, `PARTIAL`, or `FAIL` for preview, video, camera metadata, PCM audio, audio timestamps/configuration, accelerometer, gyroscope, interruption recovery, atomic manifest behavior, hashes, and non-overwrite. Use:

- `IMPLEMENTED` when code/build/tests exist but physical behavior is not demonstrated;
- `EXPERIMENTALLY_VALIDATED` only after a pre-registered, replicated device protocol supports the specific claim;
- `UNVERIFIED`, `KNOWN_INVALID`, or an explicit absence/failure state whenever the evidence requires it.

Do not generalize one device result to other vendors, OS builds, camera hardware levels, audio policies, or sensor configurations.

## 7. Executed result: 2026-08-12

The SM-N960N/API 29 run passed the normal, permission-denial, background, process-death recovery, immediate-stop, non-overwrite, orientation, audio/video/IMU concurrency, app-private storage, and integrity scenarios after one implementation repair. The first preferred run preserved populated IMU JSONL artifacts but incorrectly retained initial zero sample counts in the manifest. Later sensor stop records now supersede earlier placeholders, including later `PARTIAL` state; three JVM regression tests and corrected device sessions verify the repair.

The final clean suite passed 22 JVM and 2 device instrumented tests. The representative corrected session retained a decodable video-only 1920×1080 AVC MP4, 403 Camera2 results, 730,560 PCM frames, 7,642 accelerometer events, 7,648 gyroscope events, exact sizes/hashes, explicit clock domains, and no applied mapping. Detailed values, deviations, limitations, and session purposes are in the retained report. Gate 1 is complete only for this documented integration envelope; its capture subsystems remain `IMPLEMENTED`, not `EXPERIMENTALLY_VALIDATED`.
