"""Independent Gate 8 abstract target reference; no production code or recording input."""

from __future__ import annotations

import json
import math
import random
import statistics
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CASES = ROOT / "testdata" / "gate8_generalized" / "cases_v1.json"


def reference_outcome(template: str) -> str:
    # This decision table is intentionally independent of the Kotlin target evaluator.
    relative = {"unanchored_ratio", "unanchored_chain", "weak_ratio", "missing_cross_covariance", "redundant_ratio"}
    absolute = {"anchored_chain", "correlated_anchors", "exact_anchor", "cross_property_anchor"}
    property_identified = {
        "density_identified", "density_correlated", "property_identified", "density_identified_from_e",
        "weak_property", "effective_loss", "effective_property",
    }
    not_identifiable = {
        "nonmeasurement_only", "positivity_only", "density_missing_metric_volume", "density_scale_gauge",
        "loss_not_intrinsic", "anisotropy_unidentified",
    }
    if template in relative:
        return "RELATIVE_ONLY"
    if template in absolute:
        return "ABSOLUTE_IDENTIFIED"
    if template in property_identified:
        return "PROPERTY_IDENTIFIED"
    if template in not_identifiable:
        return "NOT_IDENTIFIABLE"
    return {
        "disconnected_anchor": "DISCONNECTED",
        "conflict": "FACTOR_CONFLICT",
        "multiple_topologies": "MULTIPLE_HYPOTHESES",
        "multiple_shape_families": "MULTIPLE_HYPOTHESES",
        "modal_inertia": "REFUSED",
        "inadequate": "MODEL_INADEQUATE",
        "property_manifold": "PROPERTY_MANIFOLD",
        "boundary_conditional": "BOUNDARY_CONDITIONAL",
        "mode_conditional": "MODE_INDEX_CONDITIONAL",
        "semantic_refusal": "REFUSED",
    }[template]


def seeded_uncertainty_study(seed: int) -> dict[str, float]:
    """Finite synthetic diagnostic for log-ratio + uncertain-anchor propagation."""
    rng = random.Random(seed)
    true_anchor = 0.5
    true_ratio = 2.0
    sigma_anchor_log = 0.02
    sigma_ratio_log = 0.05
    estimates: list[float] = []
    covered = 0
    expected = true_anchor * true_ratio
    sigma_joint = math.sqrt(sigma_anchor_log**2 + sigma_ratio_log**2)
    for _ in range(2000):
        log_anchor = math.log(true_anchor) + rng.gauss(0.0, sigma_anchor_log)
        log_ratio = math.log(true_ratio) + rng.gauss(0.0, sigma_ratio_log)
        estimate = math.exp(log_anchor + log_ratio)
        estimates.append(estimate)
        lo = math.exp(log_anchor + log_ratio - 1.96 * sigma_joint)
        hi = math.exp(log_anchor + log_ratio + 1.96 * sigma_joint)
        covered += int(lo <= expected <= hi)
    return {
        "relative_bias": (statistics.mean(estimates) - expected) / expected,
        "empirical_coverage": covered / len(estimates),
        "sample_count": float(len(estimates)),
    }


def run() -> dict[str, object]:
    registry = json.loads(CASES.read_text(encoding="utf-8"))
    assert registry["schema_version"] == "1.0.0"
    cases = registry["cases"]
    assert len(cases) >= 40
    mismatches = [case["id"] for case in cases if reference_outcome(case["template"]) != case["expected"]]
    study = seeded_uncertainty_study(int(registry["seed"]))
    assert not mismatches
    assert abs(study["relative_bias"]) < 0.01
    assert 0.93 <= study["empirical_coverage"] <= 0.97
    return {"case_count": len(cases), "mismatches": mismatches, "uncertainty_study": study,
            "validation_status": "SYNTHETIC_DIAGNOSTIC_NOT_POPULATION_CALIBRATION"}


if __name__ == "__main__":
    print(json.dumps(run(), sort_keys=True))
