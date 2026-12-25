# Framechanics P5 release capability manifest

Candidate: `0.9.0-product-candidate.5` (version code `6`)

APK: `[local path redacted]`

SHA-256: `B2142F6E838D1CBBFF2413DC248DE664FFF50ED5E1687B39E70325C3452D8BC9`

Status: `READY_FOR_FINAL_PRODUCT_ACCEPTANCE_TEST`. This is an installable
debug-signed candidate. No store-distribution signing identity is asserted by
this manifest.

## Validated for release

- A locally recorded Camera2 session preserves its raw media, camera metadata,
  optional audio/sensor evidence, finalized manifest, and artifact hashes.
- Submit admits only an integrity-verified finalized raw session and refuses a
  changed or malformed session before analysis.
- The production route indexes actual MP4 presentation timestamps and retains
  clock domains separately; it does not substitute nominal FPS as physical
  time.
- Results/refusals are persisted locally only after verification, restored
  after force-stop/reopen, and fail closed rather than falling back to an older
  session.
- Long captures above the established on-device budget receive a persisted
  resource refusal without visual subsampling being presented as coverage.

Evidence: P5 focused product tests (12/12); current focused release regression
(26/26); and the prior Nokia C300 ordinary product smoke, including Submit and
close/reopen restoration. These are application-functionality tests, not
physical accuracy validation.

## Validated refusal behavior

The only production route available to an ordinary raw capture reaches genuine
raw indexing and bounded nonnumeric event consideration, then refuses Gate 5
through Gate 8 without admitted contact, metric kinematics, global, and
calibration evidence. Its `CanonicalScientificPipelineRun` carries no Gate 8
product, so the product controller cannot persist or display a numerical
scientific bundle from this route.

Accordingly, the app may report an understandable, persisted value-free
analysis refusal or resource refusal. It does not turn visual overlap into a
contact, audio energy into mechanical energy, a nominal frame rate into timing
truth, or an optimizer result into physical evidence.

## Withheld pending independent physical validation

No user-visible quantitative claim is released for: object trajectory/metric
geometry, velocity, angular velocity, impulse, restitution, friction, event
time, audio-event association, modal frequency/damping, camera calibration or
covariance, mass ratio, absolute mass, density, stiffness, material identity,
force, or mechanical energy. A valid refusal remains the expected outcome for
ordinary uncalibrated recordings.

Physical V1 targets T01--T13 remain `WITHHELD_PENDING_EXTERNAL_PHYSICAL_VALIDATION`;
T14 (absolute mass/material) is `OUT_OF_SCOPE_BY_DESIGN`; T15 remains
`VALIDATED_REFUSAL_BEHAVIOR` only (`NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE`). The Nokia candidate envelope records device capability, not independent physical truth, so it does not change these states.

## Regression binding

The 2026-09-30 D:-resident, one-worker, 1,536 MiB constrained JVM run used a
workspace SHA-256-matched to the repository for all execution-relevant product
and regression sources. It executed 26 tests with zero failures, errors, or
skips: `ProductSubmitControllerTest` (12), raw-evidence adapter (1), production
world-event reachability (1), Gate 4 contract identity (2), absolute mechanical
energy withholding (7), absolute-mass invariant (1), and result-coordinator
tests (2).
