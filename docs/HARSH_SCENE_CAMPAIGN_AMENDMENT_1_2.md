# Harsh-scene campaign infrastructure amendment 1.2

Date: 2026-08-22  
Status: frozen before any complete production scene result  
Supersedes for execution: campaign amendment `1.1.0`

## First attempted execution and defect classification

The frozen `1.1.0` adapter converted every adjacent pair of samples from one continuous observable track into a different production track-fragment ID. Family F02 therefore expanded a small declared track set into dozens of artificial fragments and entered combinatorial identity-topology construction. The first Gradle campaign process was manually interrupted after sustained CPU use. It had not completed the test method, written `production_actual.json`, scored a scene, or inspected a held-out artifact.

Classification: `CAMPAIGN_INFRASTRUCTURE_DEFECT`. Earliest divergence: validation-only typed adapter, observable-track to contiguous-fragment translation. Production source was unchanged and no production scientific defect was inferred.

## Bounded correction

Adapter `1.0.1` now assigns one fragment ID to each contiguous visible run and begins a new fragment only across an actual visibility gap. Observation IDs remain unique. Generator `1.0.0`, oracle `1.0.0`, metrics `1.0.0`, all seeds, all families, all truth/expectation definitions, all thresholds, all invariants, and all resource tiers remain unchanged.

The compact `1.2.0` execution manifest inherits the complete immutable scientific content of `campaign_v1_1.json` by its recorded SHA-256 and overrides only revision/status plus adapter/runner versions. The resolver refuses a base-digest mismatch. All `1.1.0` artifacts and the interrupted-attempt record remain preserved. Development restarts from seed 41001 after a new Phase A freeze.
