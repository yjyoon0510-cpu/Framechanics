# ADR-G1-001: Android capture and evidence-preservation stack

## Status

Accepted for Gate 1 implementation; single-device integration verified on a Samsung SM-N960N/API 29 on 2026-08-12. Scientific accuracy and cross-device behavior remain unverified.

## Problem

Gate 1 must preserve encoded video, camera timing/metadata, minimally destructive microphone evidence, raw accelerometer/gyroscope events, capability failures, and original clock domains during one simultaneous local recording. The stack must not imply synchronization or achieved settings that Android does not report.

## Alternatives considered

1. CameraX video capture with its embedded audio track.
2. CameraX plus Camera2 interop and independent `AudioRecord`.
3. Camera2 capture session, video-only `MediaRecorder`, independent PCM `AudioRecord`, and `SensorManager` listeners.
4. A custom `MediaCodec`/`MediaMuxer` video pipeline plus independent audio and sensors.

CameraX supplies lifecycle-friendly use cases, but its Camera2 interop surface is explicitly experimental and would still be required for low-level capture controls/metadata. A custom codec/muxer pipeline would add significant timing and container complexity without adding evidence required in Gate 1.

## Decision

Use option 3:

- Camera2 owns the camera and records preview plus an H.264 video-only MP4 through one capture session.
- A `CameraCaptureSession.CaptureCallback` writes `onCaptureStarted`, `TotalCaptureResult`, and capture-failure evidence to a JSON Lines sidecar.
- Independent `AudioRecord` writes mono PCM signed 16-bit little-endian samples. It requests 48 kHz, tries 44.1 kHz only if necessary, selects `UNPROCESSED` only after the documented capability property reports support, then tries `VOICE_RECOGNITION`, then `MIC`.
- `AudioRecord.getTimestamp(..., TIMEBASE_BOOTTIME)` evidence and active recording-configuration/effect/silencing snapshots are separate JSON Lines artifacts.
- `SensorManager` writes original accelerometer and gyroscope `SensorEvent` values, accuracy, and timestamps without filtering, fusion, or remapping.
- JSON is the Gate 1 human-readable manifest and streaming JSON Lines is used for sparse metadata/event streams. PCM and MP4 remain byte artifacts rather than being embedded in JSON.
- App-specific persistent storage uses a unique session directory, atomic manifest replacement, application-level non-overwrite guards, terminal lifecycle states, SHA-256 hashes, and recovery of nonterminal manifests as `INTERRUPTED`.

The minimum OS is API 29 so active audio-recording configuration, effects, and silencing can be preserved. Compile/target API is 36. The build baseline is AGP 8.13.0, Gradle 8.13, and JDK 17.

## Official API evidence

- Camera2 capture callbacks return capture results and failures for requests, while parallel output surfaces can receive one repeating request: [Camera capture sessions and requests](https://developer.android.com/media/camera/camera2/capture-sessions-requests).
- `SENSOR_TIMESTAMP` is the first-row exposure start. `REALTIME` uses the `elapsedRealtimeNanos` time base; `UNKNOWN` is only monotonic within camera and cannot be compared to other subsystems: [CaptureResult](https://developer.android.com/reference/android/hardware/camera2/CaptureResult) and [CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics).
- Camera2 exposes exposure time, frame duration, rolling-shutter skew where supported, focal/focus/crop/stabilization state, and optional static intrinsics/distortion/readout capabilities through those same official references.
- CameraX Camera2 interop APIs are experimental: [CameraX architecture](https://developer.android.com/media/camera/camerax/architecture).
- Android documents probing `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED`; when unavailable, `VOICE_RECOGNITION` is a fallback that does not employ AGC or noise suppression: [MediaRecorder overview](https://developer.android.com/media/platform/mediarecorder).
- `AudioRecord.getTimestamp` can request `TIMEBASE_BOOTTIME`, and the returned frame position/time is an estimated capture time: [AudioRecord](https://developer.android.com/reference/android/media/AudioRecord) and [AudioTimestamp](https://developer.android.com/reference/android/media/AudioTimestamp).
- Active audio capture can be reconfigured or silenced by concurrency policy; the configuration exposes silencing, device/client formats, device, and effects: [Sharing audio input](https://developer.android.com/media/platform/sharing-audio-input) and [AudioRecordingConfiguration](https://developer.android.com/reference/android/media/AudioRecordingConfiguration).
- `SensorEvent.timestamp` uses nanoseconds in the same time base as `elapsedRealtimeNanos`; sensor rates remain device/capability dependent: [SensorEvent](https://developer.android.com/reference/kotlin/android/hardware/SensorEvent) and [Sensor](https://developer.android.com/reference/android/hardware/Sensor).
- App-specific external files require no storage permission on supported Android versions, can be unavailable/removable, and are removed on uninstall: [App-specific storage](https://developer.android.com/training/data-storage/app-specific).
- AGP 8.13 supports API 36.1 and requires JDK 17 and at least Gradle 8.13: [AGP 8.13 release notes](https://developer.android.com/build/releases/agp-8-13-0-release-notes).

## Scientific consequences

- The MP4 contains no microphone track. This deliberately avoids microphone competition with the independent PCM evidence stream. There is therefore no redundant compressed-audio stream to preserve.
- Requested 30 fps, resolution, bitrate, stabilization-off setting, and audio sample rate remain requests/configuration. Capture-result timing and active audio configurations are the reported evidence; neither is silently equated with the request.
- Camera, MP4 presentation-time, audio-frame/BOOTTIME, IMU/BOOTTIME, elapsed-realtime, and wall-clock domains remain distinct records. Documented common time bases are comparability evidence, not a measured offset/drift mapping.
- `UNPROCESSED` means only that the capability was reported and that Android source was selected. It is not a calibration claim; active effects and `processing_status` remain evidence.
- MediaRecorder stop failure leaves the MP4 incomplete. A file's existence is never sufficient for `FINALIZED`.

## Limitations and required validation

- The correspondence between Camera2 frame numbers/results and encoded MP4 samples is not established in Gate 1.
- No offset/drift calibration is performed among streams.
- Camera metadata availability varies by hardware level and vendor.
- Audio concurrency, actual effects, timestamp production, and IMU sampling passed on the documented SM-N960N/API 29 run; other devices and audio policies remain unverified.
- App-specific files are durable for normal application use but not uninstall-proof archival storage.
- The procedure in [GATE1_DEVICE_VALIDATION.md](../GATE1_DEVICE_VALIDATION.md) has one retained execution. Device capture remains `IMPLEMENTED`, not `EXPERIMENTALLY_VALIDATED`, because one integration run does not establish calibrated scientific or cross-device performance.
