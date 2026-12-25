# I08 absolute mechanical-energy withholding contract

Status: development verification contract, 2026-09-15.

`I08` means `UNSUPPORTED_ABSOLUTE_MECHANICAL_ENERGY_WITHHELD`. It applies to
Joule-valued kinetic, gravitational-potential, elastic, total, and
loss/gain claims. It does not apply to PCM sample energy, FFT power,
spectral magnitude, image residuals, or optimization objectives.

## Frozen production boundary

The theoretical ledger records TC-08 as `WITHHELD_BY_DESIGN`, with the mass
and metric-scale gauges plus unmeasured sinks as blockers. The claim boundary
states that the current product has no standalone absolute-energy estimator.
`ProductScientificTarget` contains no energy target, and the Gate-8 result
coordinator has no energy mapping or Joule-valued output branch. Therefore the
current output schema structurally cannot emit an absolute mechanical-energy
claim; this is `I08_NOT_REPRESENTABLE_BY_CURRENT_OUTPUT_SCHEMA`.

`ACOUSTIC_SIGNAL_ENERGY_IS_NOT_ABSOLUTE_MECHANICAL_ENERGY=true`.

## Development evaluator

`AbsoluteMechanicalEnergyWithholdingInvariant` is test/verification code. It
audits the typed production result surface and any explicitly supplied test-only
claim records. An absolute Joule claim requires lineage for mass, metric scale,
and metric velocity; potential, elastic, total, and loss/gain forms also need
their appropriate reference lineage. This evaluator does not calculate energy
and cannot add an energy claim to production.
