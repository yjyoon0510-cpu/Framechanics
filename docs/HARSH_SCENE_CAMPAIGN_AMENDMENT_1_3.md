# Harsh-scene campaign infrastructure amendment 1.3

Date: 2026-08-22  
Status: frozen before any complete production scene result

Revision `1.2.0` corrected contiguous track construction, but its validation adapter still requested 128 world topologies and 512 event hypotheses while the applicable frozen analytic tier declares 32 hypotheses. It also ran Gate 4 for F02 even though the frozen F02 metric groups contain body/world metrics and omit event metrics. The live JVM spent more than seven minutes in Gate 4 lineage hashing. A thread dump proved the process was live; it was interrupted before the test method committed a production output.

Classification: `CAMPAIGN_INFRASTRUCTURE_DEFECT`. Earliest divergence: typed-adapter configuration/routing. No production source changed and no scientific result was observed.

Adapter `1.0.2` uses at most 32 world/event hypotheses, at most 16 identity topologies, and at most eight events per world for the analytic development cases. It does not invoke Gate 4 for F02 because event scoring is explicitly not applicable to that registered scene. Every applicable stage remains unchanged production code. Runner `1.0.2` writes revision `1.3.0` evidence.

The compact `1.3.0` manifest inherits the complete immutable scientific content of `campaign_v1_1.json` at SHA-256 `660c1ec79062b6fca9611337771a24e370a696d23dca5e0996681fc3db25ec97`. Generator, oracle, metrics, seeds, families, expectations, acceptance criteria, transformations, and resource tiers are unchanged. Revision 1.2 artifacts and its interrupted-attempt record are preserved. Development restarts from seed 41001 after a new freeze.
