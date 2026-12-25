# Harsh-scene campaign infrastructure amendment 1.4

Date: 2026-08-22  
Status: frozen after preserving the complete untouched revision-1.3 production baseline

Revision `1.3.0` completed the 12-scene production execution and persisted `production_actual.json`. Its frozen metric evaluator reports 12/12 scene expectations satisfied. The Gradle task nevertheless failed afterward in the separate oracle-leakage test because that test searched its own Kotlin source for the literal oracle module name, which necessarily appeared inside the assertion itself.

Classification: `CAMPAIGN_INFRASTRUCTURE_DEFECT`. Earliest divergence: validation-test implementation after all production scene outputs. It is not a generator, oracle, metric, or production-inference defect. The full v1.3 output, evaluation, and Gradle log are preserved.

Adapter/test version `1.0.3` replaces the self-referential source-string check with a reflection check that the adapter has no oracle-typed field plus a scan proving generated production inputs have none of the forbidden truth keys. Runner `1.0.3` writes revision `1.4.0` evidence. No generator, oracle, metrics, scientific expectation, seed, threshold, production source, or resource limit changes. The complete development partition is rerun under a new freeze so determinism, metamorphic checks, and the final checkpoint can complete honestly.
