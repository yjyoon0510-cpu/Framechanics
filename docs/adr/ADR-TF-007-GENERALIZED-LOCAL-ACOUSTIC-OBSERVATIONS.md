# ADR-TF-007: Generalized local acoustic evidence before audiovisual or material inference

- Status: accepted for bounded analytic/synthetic software envelope
- Date: 2026-08-21
- Physical validation: deferred; no status promotion

## Problem

Phone PCM is the output of latent excitations, body/support structural responses, propagation, room response, microphone/device transfer, Android processing, unrelated sources, and noise. A transient is not necessarily an impact, a spectral peak is not necessarily a body mode, and digital amplitude is not calibrated pressure. Gate 6 therefore needs a lineage-bound local observation layer before audiovisual association or modal/material inference.

## Alternatives

1. Match each transient to the nearest visual event. Rejected: clock offset, propagation delay, unrelated sounds, silent visual events, and event uncertainty make proximity insufficient.
2. Treat FFT peaks as body eigenmodes and fit one shared decay. Rejected: finite-window resolution, overlapping components, support/room/device paths, and component-specific damping invalidate that interpretation.
3. Build a bounded local acoustic mixture over exact admitted PCM and retain source/count/model alternatives. Chosen.

## Decision

`org.framechanics.generalized_pcm_evidence` and `org.framechanics.generalized_local_acoustic_mixture`, both version `1.0.0`, bind exact S16LE PCM bytes, sample ranges, sample rate, channels, clock evidence, device-processing state, preprocessing, window specifications, transient intervals, local spectral components, component-specific damping/Q candidates, provisional repeated modal-candidate fingerprints, dependencies, identifiability, model adequacy, performance, and complete derivation lineage.

The implementation streams deterministically bounded multi-scale windows and uses an in-repository radix-2 FFT with Hann windowing, DC removal, and no zero padding. Log-power interpolation refines a peak location but its uncertainty retains the finite-support floor, noise, and sample-clock terms. Component count remains a discrete alternative because finite windows cannot exclude sub-resolution components. Damping/Q require sufficient ring-down duration, an adequate component-specific demodulated log-envelope fit, compatible cross-window estimates, and safe clipping/gain/AGC evidence. Frequency may survive when amplitude or damping does not.

Every transient/component retains body, support, room, device, speech, music, unrelated, mixture, and unresolved source alternatives. Repetition retains shared PCM/window/clock/device dependencies and never establishes body identity. The strict audiovisual handoff contains transient intervals and component temporal support but no selected visual event; the modal handoff contains no body, material, or mass.

The audiovisual-association subsystem has begun only as a strict admission/refusal boundary. It admits the complete visual-event alternatives and local acoustic handoff in one lineage scope, verifies ancestry and integrity, and returns no association until typed cross-clock and propagation-delay evidence exists. It contains no nearest-event operation and appends no association node.

## Assumptions and limitations

- The base product supports signed 16-bit little-endian PCM only.
- The local peak model is not full source separation, room deconvolution, or a global Bayesian time-frequency model.
- Frequency intervals are conservative local bounds, not population-calibrated confidence intervals.
- Damping/Q are conditional on a lightly damped free-response model and are withheld aggressively.
- Source roles, body association, contact, material, pressure, energy, and mass remain `NOT_IDENTIFIABLE`.
- Synthetic speech/music/room/support cases establish representation and refusal behavior, not real-world classification accuracy.

## Required validation

Physical P6 remains mandatory: calibrated timing and audio-device characterization, controlled source/body/support/room ground truth, harsh-mixture source studies, frequency/damping uncertainty coverage, and cross-device resource measurements. Audiovisual association additionally requires independently validated audio-to-visual clock relations and propagation-delay models. No retained recording was read or tuned against for this decision.
