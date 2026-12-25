# Production raw-like development campaign v1

`production_raw_like_v1` is a DEVELOPMENT-only preregistration for raw-session integration. Its authoritative machine-readable contract is [`validation/production_raw_like/production_raw_like_v1.json`](../validation/production_raw_like/production_raw_like_v1.json). It is frozen before any case enters production.

The sole execution route, when a later checkpoint authorizes it, is the already-verified Android raw-media route: finalized raw session → admission/integrity → Android `MediaExtractor`/decode → Gate 2 → Gate 3 → typed artifacts → camera/world handoffs. A fixture generator may write only raw artifacts and a finalized session manifest. It may not inject an index, decoded frame, body, event, camera product, mechanics/acoustic/mass product, or final result.

The campaign does not score pipeline depth. A supported result, scoped scientific refusal, or admission fail-closed result is a pass when its construction and contract oracle both hold. All cases record the full stage sequence in the manifest and the deepest legitimate stage reached with its stop reason.

Fixture strategy B is frozen. The source digest binds the raw-only Android-test fixture generator; structural observable properties, including independently read MediaExtractor PTS where timing matters, are frozen instead of an encoded MP4 byte digest because MediaCodec output can be platform dependent. The generator has not been executed during preregistration.

The current raw audio boundary is Gate 2 PCM/timing retention. The current coordinator records Gate 6 as `NOT_APPLICABLE` with `RAW_PCM_TRANSPORT_RETAINED` and no mechanics event boundary for acoustic association. The current raw IMU boundary is Gate 2 sidecar ingestion and explicit clock-relation retention; the production camera adapter records present IMU as retained and not fused without a video-IMU association. Neither channel supports a body-acceleration, acoustic impact, modal, material, or mass assertion in this campaign.

Case 11 deliberately creates more than eight cadence-equivalent association candidates. The existing authoritative cap is eight. If pruning makes coverage incomplete, resource limitation/incomplete coverage must be visible; otherwise the case identifies a `RESOURCE_SEMANTICS_DEFECT`. No additional cap is introduced.

The campaign preserves `NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE`. No pixel variance, interval-to-variance conversion, calibration covariance, candidate-spread covariance, or guessed cross-covariance is allowed.

No held-out fixture, output, oracle, or scene definition was read or used to create this campaign. Any later fixture/oracle defect stops execution and requires a new versioned manifest; this frozen manifest is never silently edited.
