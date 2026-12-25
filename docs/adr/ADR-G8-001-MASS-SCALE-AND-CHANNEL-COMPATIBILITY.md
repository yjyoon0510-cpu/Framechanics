# ADR-G8-001: Absolute-mass gauge testing before multimodal fusion

- Status: accepted for software/reference implementation; physical validation deferred
- Date: 2026-08-17

Gate 8 keeps dynamic ratios, calibrated anchors, geometry/density constraints, and acoustic/modal constraints as named evidence channels. It tests common mass scaling explicitly. Absolute mass is emitted only with a compatible independently calibrated anchor; otherwise `ABSOLUTE_MASS_NOT_IDENTIFIABLE` is the required result. Incompatible channels are not averaged. Material is represented as continuous constraints when present, never a mandatory semantic classifier.

## Retained channel-assessment extension â€” 2026-08-17

Each named channel now retains a standardized residual against the independently calibrated anchor and is labeled compatible, incompatible, invalid, or not comparable. The anchor remains the only reported absolute value; compatible channels are never averaged into it. Channels sharing an explicit dependency group are not treated as independent confirmations. Duplicate channel IDs are invalid rather than overwritten, and channels for another body remain retained but are not compared to the anchor. This is analytic/reference compatibility infrastructure only; P8 remains mandatory for physical mass/material claims.
