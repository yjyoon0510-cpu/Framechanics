# P6 decoded audio RMS timeline

## Observation and meaning

P6 computes non-overlapping 10 ms root-mean-square bins from the decoded PCM stream during the same streaming pass used by the existing transient analyzer. For each frame, it averages squared normalized channel samples, then takes the square root over observed frames in the bin. The value is normalized sample full scale. It is not pascals, dB SPL, loudness, a transient onset, a contact time, a resonance, or an object/source label.

Each bin is indexed by the audio stream time origin and stores its interval, observed sample-frame count, partial-window flag, and RMS value. For imported containers this uses audio presentation timestamps; separately captured PCM uses its sample-stream clock. Missing/gapped intervals are not synthesized as silence. A non-zero first timestamp remains non-zero in the timeline. Stereo channel energy is averaged before the bin RMS, so anti-phase channels do not cancel as they would in a mono sum. The accompanying clipping fraction counts frames where any channel sample is at least 0.999 full scale. A separate audio stream is not silently aligned to video.

The strongest bin is tracked over every decoded sample, even if storage reaches its explicit 60,000-bin limit. The persisted waveform bins are bounded; truncation and coverage are surfaced. Exact ties are counted, up to eight tied intervals are retained for explanation, and a tied maximum is never described as unique. Empty audio has no peak. Legacy result JSON may have no RMS timeline and must not receive a fabricated one.

## Presentation

Results and History show a compact waveform whose bars summarize groups of 10 ms bins. A caret appears only when the strongest stored interval is unique. Text reports sample full-scale units, the exact strongest-bin interval, sample coverage, truncation, and tie state. If the strongest bin is beyond stored waveform coverage, its interval is still shown textually without a false in-waveform marker. Imported audio/video share container PTS, while physical source/contact offset remains unresolved. Separately captured audio/video clocks are not calibrated. The user-facing copy states that peak amplitude does not establish onset, contact, resonance, or source.

## Visual/audio separation

For imported video, P7 tracklets and P12 body-candidate windows are selected without audio timing. Video activity supplies motion-interest windows; deterministic coverage windows fill long gaps between them, up to the configured window cap. A coverage window is extra sampling effort and carries no motion/body detection. Shifting audio timestamps therefore cannot alter which visual windows or tracklets are sampled, while events between activity peaks can still be observed. Audio candidates remain separate event-timing evidence for downstream coincidence checks; they do not select or label bodies. This addresses the demonstrated A/B defect in which identical encoded video produced different tracklet sets because the audio nomination moved by 400 ms. Long videos can still have unsampled intervals when the bounded cap is exhausted.

## Validation status

Validation status: RMS implementation has passed the P32 focused host tests and lint; the new video-only coverage correction is awaiting a fresh build and on-device suite. These software tests establish implementation behavior only. The supplied A/B/C/D clips can test app integration and prescribed signal checks, but are synthetic vectors rather than independent physical evidence. Acoustic amplitude and physical-event accuracy remain experimentally unvalidated.
