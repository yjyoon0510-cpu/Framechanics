# Generalized Gate 6 audiovisual-association validation specification

Frozen criteria: `framechanics_generalized_audiovisual_association_v1`, preregistered 2026-08-21 before implementation results were accepted. This is an additive analytic/synthetic software envelope. It does not modify the frozen local-acoustic criteria and grants no physical or experimental status.

## Scientific boundary

The forward model is `audio observation = typed clock map(visual physical-event interval) + emission delay + source-to-microphone propagation delay + measurement uncertainty`. Missing terms remain unknown; they never become zero. Compatibility does not establish event existence, physical contact, source body, component/body mode, material, mass, stiffness, density, or impact strength.

Inputs must be accepted lineage-bound generalized Gate 4 visual mixtures, generalized local Gate 6 acoustic mixtures, typed clock-relation evidence, and typed propagation/emission evidence. Physical-purpose admission additionally requires admitted physical clock and geometry/index lineage. Caller offsets, timestamps, edges, and post-computation attachments are inadmissible.

## Required hypotheses and invariants

- Preserve visual onset/duration support, PTS, exposure/readout widening, camera/world/topology/participant alternatives, and acoustic onset/window/sample-clock/source alternatives.
- Retain identical, comparable, affine offset/drift, reset/discontinuity, unsupported, and not-identifiable clock relations without averaging maps.
- Keep propagation distance/path, microphone/source location, sound-speed uncertainty, immediate/delayed/support-mediated/no-emission alternatives explicit.
- Preserve the `clock offset <-> propagation delay <-> emission delay` gauge and report only their sum when individual terms lack independent evidence.
- Always admit visual-with-no-acoustic, acoustic-with-no-visual, and unrelated-source branches.
- Represent zero/one/many event-to-transient relations and bounded many-to-many topologies globally; raw nearest-time selection is forbidden.
- Retain dependency groups, continuous timing uncertainty, separate discrete alternatives, relative-score semantics, pruning provenance, null branches, and alternative clocks.
- Bind exact visual event, transient/sample, visual/acoustic roots, clock/propagation evidence, algorithm/version, dependencies, identifiability, and hashes.

## Preregistered cases and metrics

`testdata/gate6_audiovisual/association_cases_v1.json` fixes 30 cases: exact/common clock; nonzero offset; known/uncertain propagation; unknown offset; delay gauge; drift/repetition; visual-only/acoustic-only; propagation and clock nearest traps; equal transient/event ambiguity; one-to-many/many-to-one/multiple/simultaneous association; hidden/support/body-support alternatives; microphone/sound-speed/emission uncertainty; missing audio/visual timing; broad event/transient intervals; duplicated dependency; and deliberate inadequacy. Each case separately declares physical truth and observation-identifiable truth.

Before tuning, the metrics are fixed as identifiable top-1 recall, top-K recall, null recall, false association, missed null, ambiguity retention, false-confidence collapse, clock-offset coverage, identifiable delay-combination coverage, topology coverage, pruning loss, runtime, and peak memory. Correct unresolved output is not scored as a confident error.

## Freeze requirements

Freeze requires all invariants above, all fourteen specified bypass attempts refusing, independent 30-case and false-confidence checks passing, bounded deterministic resources, full JVM/Python/reference/APK/lint success, and no physical status promotion. Acceptance criteria must not be weakened after results are observed. Physical association accuracy, probability calibration, interval coverage on devices, and real-world resource behavior remain deferred.
