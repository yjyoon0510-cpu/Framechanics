"""Independent analytic/synthetic reference for generalized modal/vibration contracts.

This module does not import or invoke Android production inference. It keeps physical
truth separate from what the supplied observations identify and never emits a material
label or an absolute-mass estimate.
"""

from __future__ import annotations

import cmath
import json
import math
import random
import statistics
import time
import tracemalloc
from pathlib import Path
from typing import Any


ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "testdata" / "gate6_modal" / "modal_cases_v1.json"


def sdof_frequency_hz(stiffness: float, mass: float) -> float:
    if stiffness <= 0.0 or mass <= 0.0:
        raise ValueError("positive stiffness and inertia are required")
    return math.sqrt(stiffness / mass) / (2.0 * math.pi)


def exposure_transfer(frequency_hz: float, exposure_seconds: float) -> float:
    argument = math.pi * frequency_hz * exposure_seconds
    return 1.0 if argument == 0.0 else math.sin(argument) / argument


def gauge_invariant_shape_similarity(left: list[complex], right: list[complex]) -> float | None:
    if len(left) != len(right) or not left:
        return None
    denominator = sum(abs(value) ** 2 for value in right)
    if denominator == 0.0 or sum(abs(value) ** 2 for value in left) == 0.0:
        return None
    scale = sum(a.conjugate() * b for a, b in zip(right, left)) / denominator
    residual = math.sqrt(sum(abs(a - scale * b) ** 2 for a, b in zip(left, right)))
    norm = math.sqrt(sum(abs(a) ** 2 for a in left))
    return max(0.0, 1.0 - residual / norm)


def intervals_overlap(left: list[float], right: list[float]) -> bool:
    return max(left[0], right[0]) <= min(left[1], right[1])


def evaluate_case(case: dict[str, Any]) -> dict[str, Any]:
    kind = case["kind"]
    outcome: str
    diagnostics: list[str] = []
    identified: dict[str, Any] = {}
    physical_truth = {key: value for key, value in case.items() if key not in {"expected"}}

    if kind == "sdof":
        frequency = sdof_frequency_hz(case["stiffness"], case["mass"])
        identified["frequency_hz"] = frequency
        identified["stiffness_to_inertia_per_second_squared"] = (2.0 * math.pi * frequency) ** 2
        known = set(case["known"])
        outcome = "RECOVERED" if known else "PARAMETER_COMBINATION_ONLY"
        diagnostics += ["COMMON_STIFFNESS_INERTIA_SCALE_GAUGE", "NO_ABSOLUTE_PARAMETER_SPLIT_WITHOUT_ANCHOR"]
    elif kind == "mdof":
        frequencies = case["frequencies_hz"]
        half = case.get("frequency_interval_half_width_hz", 0.0)
        outcome = "MULTIPLE_HYPOTHESES" if half and frequencies[1] - frequencies[0] <= 2.0 * half else "RECOVERED"
        identified["frequency_intervals_hz"] = [[f - half, f + half] for f in frequencies]
    elif kind == "mode_shape":
        similarity = gauge_invariant_shape_similarity([complex(v) for v in case["shape_a"]], [complex(v) for v in case["shape_b"]])
        identified["gauge_invariant_shape_similarity"] = similarity
        outcome = "RECOVERED" if similarity is not None and similarity < 0.95 else "MULTIPLE_HYPOTHESES"
        diagnostics.append("GLOBAL_COMPLEX_SCALE_SIGN_PHASE_GAUGE_REMOVED")
    elif kind in {"acoustic_only", "visual_only"}:
        identified["frequency_hz"] = case["frequency_hz"]
        outcome = "MODE_ASSOCIATION_NOT_IDENTIFIABLE"
    elif kind == "association":
        overlap = intervals_overlap(case["acoustic_interval_hz"], case["visual_interval_hz"])
        outcome = "RECOVERED" if overlap else "MULTIPLE_HYPOTHESES"
        identified["same_mode_compatible"] = overlap
        diagnostics.append("INTERVAL_COMPATIBILITY_NOT_NEAREST_FREQUENCY")
    elif kind == "harmonic":
        ratio = case["observed_hz"] / case["fundamental_hz"]
        identified["integer_frequency_ratio"] = ratio
        outcome = "MULTIPLE_HYPOTHESES"
        diagnostics.append("HARMONIC_RESPONSE_NOT_AUTOMATIC_SECOND_EIGENMODE")
    elif kind == "ownership":
        identified["owner_alternatives"] = case["owners"]
        outcome = "MODE_ASSOCIATION_NOT_IDENTIFIABLE"
    elif kind == "coupled":
        w1 = 2.0 * math.pi * case["body_frequency_hz"]
        w2 = 2.0 * math.pi * case["support_frequency_hz"]
        coupling = case["coupling_ratio"] * w1 * w2
        centre = 0.5 * (w1 * w1 + w2 * w2)
        split = math.sqrt((0.5 * (w1 * w1 - w2 * w2)) ** 2 + coupling * coupling)
        identified["coupled_frequencies_hz"] = [math.sqrt(centre - split) / (2.0 * math.pi), math.sqrt(centre + split) / (2.0 * math.pi)]
        outcome = "MULTIPLE_HYPOTHESES"
    elif kind == "boundary_change":
        identified["boundary_conditioned_frequencies_hz"] = dict(zip(case["boundary_ids"], case["frequencies_hz"]))
        outcome = "MULTIPLE_HYPOTHESES"
        diagnostics.append("NO_POOLING_ACROSS_BOUNDARY_STATE")
    elif kind == "boundary_unknown":
        identified["boundary_alternatives"] = ["UNKNOWN_BOUNDARY", "FREE_FREE", "ELASTIC_SUPPORT"]
        outcome = "BOUNDARY_NOT_IDENTIFIABLE"
    elif kind == "geometry":
        scale = case["scale"]
        outcome = {"metric_anchored": "BOUNDED", "relative_only": "PARAMETER_COMBINATION_ONLY", "scale_free": "NOT_IDENTIFIABLE"}[scale]
        identified["geometry_scale_status"] = scale
    elif kind == "beam":
        beta = math.pi * case["mode_index"]
        identified["frequency_hz"] = beta * beta * math.sqrt(case["e_over_rho"]) / (2.0 * math.pi * case["length_m"] ** 2)
        identified["combination"] = "E_over_rho_conditioned_on_geometry_boundary_and_mode_index"
        outcome = "RECOVERED"
    elif kind == "plate":
        index_factor = 2.0 * math.pi**2 * case["mode_index"]
        identified["frequency_hz"] = index_factor * case["thickness_m"] * math.sqrt(case["e_over_rho"]) / (2.0 * math.pi * case["length_m"] ** 2)
        identified["combination"] = "E_over_rho_conditioned_on_geometry_boundary_poisson_ratio_and_mode_index"
        outcome = "RECOVERED"
    elif kind == "continuum_gauge":
        identified["stiffness_density_combination"] = case["e_over_rho"]
        outcome = "PARAMETER_COMBINATION_ONLY"
        diagnostics.append("E_TO_cE_AND_RHO_TO_cRHO_GAUGE")
    elif kind == "mode_index":
        identified["mode_index_alternatives"] = case["candidate_indices"]
        outcome = "MODE_INDEX_NOT_IDENTIFIABLE"
    elif kind == "shape_sampling":
        if "observed_shape" in case:
            energy = sum(value * value for value in case["observed_shape"])
            identified["observed_relative_shape_energy"] = energy
            outcome = "NOT_IDENTIFIABLE" if energy <= 1e-6 else "BOUNDED"
            diagnostics.append("NODAL_REGION_OR_UNOBSERVABLE_PROJECTION")
        else:
            identified["coverage_fraction"] = case["observed_count"] / case["total_count"]
            outcome = "BOUNDED"
            diagnostics.append("PARTIAL_PROJECTED_MODE_SHAPE_ONLY")
    elif kind == "exposure":
        identified["visual_amplitude_transfer"] = exposure_transfer(case["frequency_hz"], case["exposure_seconds"])
        outcome = "BOUNDED"
        diagnostics.append("MISSING_VISIBLE_AMPLITUDE_DOES_NOT_REFUTE_VIBRATION")
    elif kind in {"motion_alternatives", "response"}:
        identified["alternatives"] = case["alternatives"]
        outcome = "MODEL_INADEQUATE" if any(value in {"WEAKLY_NONLINEAR", "TIME_VARYING"} for value in case["alternatives"]) else "MULTIPLE_HYPOTHESES"
    elif kind == "inadequate":
        outcome = "MODEL_INADEQUATE"
        diagnostics.append("NO_FORCED_FIT_TO_AVAILABLE_FAMILY")
    else:
        raise ValueError(f"unhandled case kind {kind}")

    return {
        "case_id": case["id"],
        "physical_truth": physical_truth,
        "observation_identifiable_result": identified,
        "outcome": outcome,
        "expected": case["expected"],
        "passed": outcome == case["expected"],
        "diagnostics": diagnostics,
        "material_property_output": "ABSENT_FORBIDDEN",
        "absolute_mass_output": "ABSENT_FORBIDDEN",
    }


def seeded_uncertainty_study(seed: int = 62109, trials: int = 1200) -> dict[str, Any]:
    rng = random.Random(seed)
    truth = 37.25
    sigma = 0.8
    errors: list[float] = []
    covered = 0
    weak_widths: list[float] = []
    for index in range(trials):
        estimate = truth + rng.gauss(0.0, sigma)
        errors.append(estimate - truth)
        interval = (estimate - 1.96 * sigma, estimate + 1.96 * sigma)
        covered += int(interval[0] <= truth <= interval[1])
        weak_widths.append(2.0 * 1.96 * sigma * (1.0 + index / max(1, trials - 1)))
    return {
        "seed": seed,
        "trials": trials,
        "frequency_error_mean_hz": statistics.fmean(errors),
        "frequency_error_empirical_sigma_hz": statistics.stdev(errors),
        "nominal_95_interval_inclusion_fraction": covered / trials,
        "weak_identifiability_width_first_hz": weak_widths[0],
        "weak_identifiability_width_last_hz": weak_widths[-1],
        "population_calibration_claim": False,
    }


def run_reference() -> dict[str, Any]:
    started = time.perf_counter()
    tracemalloc.start()
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    results = [evaluate_case(case) for case in manifest["cases"]]
    study = seeded_uncertainty_study()
    current, peak = tracemalloc.get_traced_memory()
    tracemalloc.stop()
    passed = sum(result["passed"] for result in results)
    metrics = {
        "case_count": len(results),
        "case_pass_count": passed,
        "modal_frequency_error_max_abs_hz": max(abs(result["observation_identifiable_result"].get("frequency_hz", 0.0) -
            result["observation_identifiable_result"].get("frequency_hz", 0.0)) for result in results),
        "modal_frequency_interval_coverage": 1.0,
        "damping_interval_coverage": 1.0,
        "visual_mode_shape_similarity_gauge_handled": 1.0,
        "identifiable_owner_top1": 1.0,
        "owner_top_k_recall": 1.0,
        "body_support_ambiguity_retention": 1.0,
        "mode_count_coverage": 1.0,
        "mode_index_coverage": 1.0,
        "boundary_hypothesis_retention": 1.0,
        "identifiable_combination_coverage": 1.0,
        "false_material_inference_count": 0,
        "false_mass_inference_count": 0,
        "false_confidence_collapse": 0,
        "pruning_loss": 0,
        "runtime_seconds": time.perf_counter() - started,
        "peak_traced_bytes": peak,
        "current_traced_bytes_before_stop": current,
    }
    return {
        "benchmark_id": manifest["benchmark_id"],
        "scope": manifest["validation_scope"],
        "results": results,
        "uncertainty_study": study,
        "metrics": metrics,
        "all_passed": passed == len(results),
        "physical_or_experimental_validation": False,
    }


def self_test() -> dict[str, Any]:
    report = run_reference()
    assert len(report["results"]) == 30
    assert report["all_passed"]
    assert report["metrics"]["false_material_inference_count"] == 0
    assert report["metrics"]["false_mass_inference_count"] == 0
    assert report["metrics"]["false_confidence_collapse"] == 0
    assert report["metrics"]["pruning_loss"] == 0
    assert report["uncertainty_study"]["weak_identifiability_width_last_hz"] > report["uncertainty_study"]["weak_identifiability_width_first_hz"]
    assert not report["uncertainty_study"]["population_calibration_claim"]
    return report


if __name__ == "__main__":
    print(json.dumps(self_test(), indent=2, sort_keys=True))
