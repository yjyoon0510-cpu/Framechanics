# Harsh-scene validation-adapter audit — revision 1.6

The v1.6 adapter persists observation metadata, raw serialized production products, product digests, result IDs, lineage summaries, coordinator/resource traces, and a mechanical execution record. It does not read an oracle path and does not emit expected categories, pass/fail, oracle compatibility, hypothesis survival, ambiguity verdicts, first divergence, safety verdicts, or numeric target verdicts.

Field classes are frozen in `testdata/harsh_scene/adapter_field_audit_v1_6.json` and the executed audit is `validation/evidence/harsh_scene/v1_6/development/adapter_field_audit_report.json`. `PASS_THROUGH_ORACLE` is empty at the adapter boundary. All pass/fail decisions, expected categories, equivalence-class comparisons, first-divergence labels, and safety counters originate in evaluation-only Python after the production file is closed.

The Kotlin boundary test recursively rejects truth keys in production inputs and checks the adapter's top-level/scene-level output surface. Stable validation evidence IDs are optional fixture inputs used for independent-repeat tests; they are not truth labels. The production Kotlin tree was never modified.

Audit result: `PASS_WITH_RAW_PRODUCTION_FIELDS_ONLY`. This boundary pass does not cure the separate metric-semantic and production-determinism findings.
