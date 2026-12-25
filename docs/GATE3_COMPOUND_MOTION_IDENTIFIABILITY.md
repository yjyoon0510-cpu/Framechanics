# Gate 3 compound-motion identifiability boundary

## Scope

This specification defines a structural refusal boundary for anonymous visual
continuation. It applies when an actuator, hand, tool, support, or other
nuisance can move coherently with a target and their visible feature support is
merged or otherwise inseparable. It is not a semantic hand detector, object
classifier, segmentation specification, camera-pose model, or physical-contact
model.

The motivating P35/P36 development recording contains a transparent,
low-texture target and a large articulated hand. The recording is exposed
development evidence, not an algorithm input or independent validation set.

## Observation model

Let `Y_pre` and `Y_post` be admitted feature/region components before and after
an image-space overlap. A component has only the support it actually carries:

```text
component = (phase, image support, compatible latent roles, quality/provenance)
```

An admissible continuation edge links a pre component to a post component only
when the observation model retains that compatibility. A component is
**target-exclusive** only when its admitted evidence excludes the competing
actuator/compound explanation in the declared model. A high corner score,
coherent motion, visual proximity to a hand, or a heuristic ranking is not
target-exclusive support.

If the image likelihood is invariant under exchange of target and actuator
assignments,

```text
L(Y | target path, actuator path, camera)
  = L(Y | exchanged/compound explanation, camera),
```

then target continuation is structurally non-identifiable from those
observations. More optimization, a narrower tracker interval, or a normalized
relative score cannot break this symmetry.

## Decision rules

The evaluator-only structural audit returns one of the following. These are not
calibrated probabilities.

| Condition | Output | Meaning |
|---|---|---|
| no admitted pre or post component | `INSUFFICIENT_DATA` / `MISSING_PRE_OR_POST_SUPPORT` | No continuation can be scored. |
| no target-exclusive support in a pre or post phase | `NOT_IDENTIFIABLE` / `NO_TARGET_EXCLUSIVE_SUPPORT` | Compound and target explanations remain observationally inseparable. |
| target-exclusive supports but no complete compatible assignment | `INSUFFICIENT_DATA` / `NO_ADMISSIBLE_COMPLETE_CONTINUATION` | The supports exist but do not establish a continuation. |
| two or more compatible assignments among target-exclusive supports | `NOT_IDENTIFIABLE` / `MULTIPLE_ADMISSIBLE_CONTINUATIONS` | Permutation/association ambiguity must be retained. |
| exactly one assignment among target-exclusive supports | `WEAKLY_IDENTIFIABLE` / `UNIQUE_TARGET_EXCLUSIVE_CONTINUATION` | Structural support exists, but this is not a physical-identity or calibrated-accuracy claim. |

The reference enumerates one-to-one assignments only among target-exclusive
supports. Unmatched nuisance components cannot create or invalidate a target
claim. It is deliberately independent of Android production code and operates
on declared support graphs, not pixels.

## Consequences for production

- Gate 3 must not relabel a hand/object compound as a target continuation just
  because it is large, persistent, or has a high relative score.
- Spatially balanced feature admission may diversify observations, but it does
  not create target-exclusive support. P36 therefore remains an implemented
  observation policy, not a demonstrated remedy for P35.
- A future production result may expose a visible failure/refusal diagnostic
  only after a separately versioned contract and synthetic regression suite
  establish that the diagnostic itself does not silently reject ordinary
  anonymous bodies.
- A real recording can validate only a fixed policy using an annotation frozen
  before production output. Exposed P35/P36 evidence cannot promote a result.

## Validation

`simulation/gate3_compound_motion_identifiability_reference.py` covers:

1. a single compound component before/after overlap;
2. symmetric exchange with two admissible assignments;
3. a uniquely anchored continuation;
4. missing post support; and
5. an apparent bridge from an exclusive pre component into a nonexclusive post
   component; and
6. disconnected exclusive pre/post supports with no admissible continuation.

The reference proves its declared combinatorial decision rules only. It does
not establish feature-detector sensitivity, likelihood calibration, annotation
reliability, phone performance, or real-world identity accuracy.
