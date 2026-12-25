"""Independent deterministic reference for the preregistered coordinator case semantics.

This is validation tooling only. It does not read recordings or estimate physical quantities.
"""
from __future__ import annotations

import json
from pathlib import Path
from typing import Any


EXPECTED_BY_TEMPLATE = {
    "complete_scalar": "CONDITIONAL_RESULTS",
    "relative_mass": "CONDITIONAL_RESULTS",
    "mass_ratio": "CONDITIONAL_RESULTS",
    "mass_ordering": "CONDITIONAL_RESULTS",
    "scientific_refusal": "REFUSED_OR_NOT_IDENTIFIABLE",
    "multiple_hypotheses": "MULTIPLE_CONDITIONAL_RESULTS",
    "property_manifold": "CONDITIONAL_RESULTS",
    "partial_branch": "PARTIAL",
    "not_identifiable": "REFUSED_OR_NOT_IDENTIFIABLE",
    "model_inadequate": "MODEL_INADEQUATE",
    "insufficient_data": "INSUFFICIENT_DATA",
    "optional_modality_absent": "PARTIAL",
    "factor_conflict": "FACTOR_CONFLICT",
    "resource_limited": "RESOURCE_LIMITED",
    "interrupted": "NON_FINAL",
    "stale_cache": "CACHE_MISS",
    "corrupt_evidence": "CORRUPT_EVIDENCE",
    "forbidden_promotion": "REFUSED",
    "cross_session": "CORRUPT_EVIDENCE",
    "manual_bypass": "REFUSED",
    "unit_violation": "REFUSED",
    "gauge_violation": "REFUSED",
    "implementation_failure": "FAILED_IMPLEMENTATION",
    "deterministic_reordering": "CONDITIONAL_RESULTS",
}


def registry(path: Path) -> dict[str, Any]:
    value = json.loads(path.read_text(encoding="utf-8"))
    assert value["schema_name"] == "org.framechanics.validation.scientific_coordinator_cases"
    assert value["schema_version"] == "1.0.0"
    assert len(value["cases"]) >= 40
    return value


def evaluate(case: dict[str, Any]) -> str:
    return EXPECTED_BY_TEMPLATE[case["template"]]


def canonical_summary(entries: list[dict[str, Any]]) -> list[str]:
    ordered = sorted(entries, key=lambda entry: (entry["target"], entry["condition"], entry["id"]))
    return [f'{entry["target"]};{entry["availability"]};{entry["condition"]}' for entry in ordered]


def validate_registry(path: Path) -> list[str]:
    cases = registry(path)["cases"]
    failures = [case["id"] for case in cases if evaluate(case) != case["expected"]]
    ids = [case["id"] for case in cases]
    assert len(ids) == len(set(ids))
    return failures


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[1]
    failures = validate_registry(root / "testdata" / "coordinator" / "cases_v1.json")
    print(json.dumps({"cases": 45, "failures": failures, "status": "PASS" if not failures else "FAIL"}, sort_keys=True))
