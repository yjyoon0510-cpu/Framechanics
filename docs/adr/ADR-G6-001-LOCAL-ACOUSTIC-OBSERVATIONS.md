# ADR-G6-001: Local acoustic components before material inference

- Status: accepted for software/reference implementation; physical validation deferred
- Date: 2026-08-17

Gate 6 uses PCM-window energy/transient candidates, spectral modal candidates, damping diagnostics, and audiovisual/source-mixture alternatives. A peak is not a collision; source association remains relative and alternatives include body/event, support/room, and unrelated environment. Unknown microphone gain prevents amplitude-based physical claims. No cloud, ML classifier, or material/mass regressor is introduced.

## Repeated-window extension â€” 2026-08-17

The software/reference layer may group local spectral candidates across distinct explicitly named windows when their frequencies agree within the actual DFT-bin resolution. It emits only an unassigned repeated acoustic component with its supporting window IDs and uncalibrated damping/amplitude semantics. A one-off component is not promoted to a repeated mode. A declared contamination flag is protocol evidence, not a source classifier: it is preserved as `DECLARED_CONTAMINATION_SOURCE_UNRESOLVED`, and no component is associated with a visual event, body, support, room, material, or contact. P6 remains mandatory for physical acoustic validation.
