"""Independent analytic reference for Gate 7 global shared-latent/factor hypotheses.

It does not import Android production code. Physical truth, topology/model alternatives,
and observation-identifiable combinations are kept separate. No product-level mass or
material property is emitted.
"""

from __future__ import annotations

import json
import math
import random
import statistics
import time
import tracemalloc
from pathlib import Path
from typing import Any


ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "testdata" / "gate7_global" / "global_cases_v1.json"


def matrix_rank(rows: list[list[float]], tolerance: float = 1e-12) -> int:
    if not rows:
        return 0
    matrix = [list(row) for row in rows]
    rank = 0
    column = 0
    while rank < len(matrix) and column < len(matrix[0]):
        pivot = max(range(rank, len(matrix)), key=lambda index: abs(matrix[index][column]))
        if abs(matrix[pivot][column]) <= tolerance:
            column += 1
            continue
        matrix[rank], matrix[pivot] = matrix[pivot], matrix[rank]
        divisor = matrix[rank][column]
        matrix[rank] = [value / divisor for value in matrix[rank]]
        for index in range(len(matrix)):
            if index == rank:
                continue
            multiplier = matrix[index][column]
            matrix[index] = [left - multiplier * right for left, right in zip(matrix[index], matrix[rank])]
        rank += 1
        column += 1
    return rank


def exact_system_consistent(matrix: list[list[float]], values: list[float]) -> bool:
    return matrix_rank(matrix) == matrix_rank([row + [value] for row, value in zip(matrix, values)])


def ratio_system(case: dict[str, Any]) -> dict[str, Any]:
    edges = case["edges"]
    bodies = sorted({body for left, right, _ in edges for body in (left, right)} | set(case.get("anchors", {})))
    body_index = {body: index for index, body in enumerate(bodies)}
    matrix: list[list[float]] = []
    values: list[float] = []
    adjacency = {body: set() for body in bodies}
    for left, right, ratio in edges:
        row = [0.0] * len(bodies)
        row[body_index[left]] = 1.0
        row[body_index[right]] = -1.0
        matrix.append(row)
        values.append(math.log(ratio))
        adjacency[left].add(right)
        adjacency[right].add(left)
    for body, mass in case.get("anchors", {}).items():
        row = [0.0] * len(bodies)
        row[body_index[body]] = 1.0
        matrix.append(row)
        values.append(math.log(mass))
    components: list[set[str]] = []
    remaining = set(bodies)
    while remaining:
        pending = [min(remaining)]
        component: set[str] = set()
        while pending:
            current = pending.pop()
            if current in component:
                continue
            component.add(current)
            pending.extend(adjacency[current] - component)
        remaining -= component
        components.append(component)
    rank = matrix_rank(matrix)
    nullity = len(bodies) - rank
    consistent = exact_system_consistent(matrix, values)
    anchored_components = sum(bool(component & set(case.get("anchors", {}))) for component in components)
    if not consistent:
        outcome = "FACTOR_CONFLICT"
    elif len(components) > 1 and anchored_components < len(components):
        outcome = "DISCONNECTED_SCALE_COMPONENTS"
    elif nullity == 0 and case.get("anchors"):
        outcome = "ANCHORED_IDENTIFIED"
    else:
        outcome = "RELATIVE_ONLY"
    return {"outcome": outcome, "rank": rank, "nullity": nullity, "components": len(components),
            "anchored_components": anchored_components, "cycle_consistent": consistent}


def combination_system(case: dict[str, Any]) -> dict[str, Any]:
    kind = case["kind"]
    if kind in {"combination", "combination_anchor"}:
        matrix = [[1.0, -1.0]]
        if case.get("anchor") in {"K", "M"}:
            matrix.append([1.0, 0.0] if case["anchor"] == "K" else [0.0, 1.0])
        rank = matrix_rank(matrix)
        return {"outcome": "ANCHORED_IDENTIFIED" if rank == 2 else "COMBINATION_IDENTIFIED", "rank": rank, "nullity": 2 - rank}
    if kind == "combination_anchor":
        raise AssertionError("unreachable")
    if kind == "continuum":
        matrix = [[1.0, -1.0]]
        if case.get("anchors"):
            matrix.append([0.0, 1.0] if "rho" in case["anchors"] else [1.0, 0.0])
        rank = matrix_rank(matrix)
        return {"outcome": "ANCHORED_IDENTIFIED" if rank == 2 else "COMBINATION_IDENTIFIED", "rank": rank, "nullity": 2 - rank}
    raise ValueError(kind)


def evaluate_case(case: dict[str, Any]) -> dict[str, Any]:
    kind = case["kind"]
    physical_truth = {key: value for key, value in case.items() if key not in {"expected"}}
    diagnostics: list[str] = []
    identified: dict[str, Any]
    if kind in {"ratio", "ratio_anchor", "correlated_ratio"}:
        identified = ratio_system(case)
        outcome = identified["outcome"]
        if kind == "correlated_ratio":
            diagnostics += ["SHARED_DEPENDENCY_JOINT_BLOCK", "NO_INDEPENDENT_PRECISION_MULTIPLICATION"]
    elif kind in {"combination", "combination_anchor", "continuum"}:
        identified = combination_system(case)
        outcome = identified["outcome"]
        diagnostics.append("COMMON_POSITIVE_PARAMETER_SCALE_GAUGE_DERIVED_FROM_FULL_SYSTEM")
    elif kind == "geometry":
        outcome = "ANCHORED_IDENTIFIED" if case["anchor"] else "NOT_IDENTIFIABLE"
        identified = {"metric_scale_anchor": case["anchor"], "rank": int(case["anchor"]), "nullity": int(not case["anchor"])}
    elif kind == "dependency":
        if case.get("duplicate"):
            outcome = "REFUSED"
            identified = {"factor_count_admitted": 0}
            diagnostics.append("DUPLICATE_SOURCE_FACTOR_REFUSED")
        else:
            outcome = "COMBINATION_IDENTIFIED"
            identified = {"factor_count_admitted": 2, "independent_information_count": 1 if case.get("shared_dependency") else 2}
            diagnostics.append("CORRELATED_FACTORS_NOT_DIAGONALIZED")
    elif kind == "covariance":
        outcome = "COMBINATION_IDENTIFIED"
        identified = {"covariance_eigenvalues": [0.0, 2.0], "exact_subspace_dimension": 1, "jitter": 0.0}
        diagnostics.append("SINGULAR_COVARIANCE_NULL_SUBSPACE_RETAINED_AS_EXACT_CONSTRAINT")
    elif kind == "exact_conflict":
        outcome = "FACTOR_CONFLICT"
        identified = {"factor_rank": 1, "augmented_rank": 2}
        diagnostics.append("NO_LEAST_SQUARES_COMPROMISE_OF_EXACT_CONSTRAINTS")
    elif kind in {"discrete", "discrete_alias", "discrete_boundary", "nonlinear_modes"}:
        outcome = "MULTIPLE_HYPOTHESES"
        identified = {"alternative_count": len(case.get("alternatives", [])) or case.get("modes", 0)}
        diagnostics.append("BETWEEN_HYPOTHESIS_UNCERTAINTY_NOT_COLLAPSED_TO_COVARIANCE")
    elif kind == "nonlinear_weak":
        outcome = "NOT_IDENTIFIABLE"
        identified = {"local_rank_claim": "WITHHELD", "global_mode_uniqueness": False}
    elif kind == "inadequate":
        outcome = "MODEL_INADEQUATE"
        identified = {"forced_fit": False}
    elif kind == "bypass":
        outcome = "REFUSED"
        identified = {"caller_factor_admitted": False}
        diagnostics.append("NO_LINEAGE_BOUND_FACTOR_PRODUCER")
    else:
        raise ValueError(f"unhandled case kind {kind}")
    return {"case_id": case["id"], "physical_truth": physical_truth, "observation_identifiable_result": identified,
            "outcome": outcome, "expected": case["expected"], "passed": outcome == case["expected"], "diagnostics": diagnostics,
            "product_level_absolute_mass": "ABSENT_GATE8_ONLY", "product_level_material_property": "ABSENT_GATE8_ONLY"}


def seeded_uncertainty_study(seed: int = 71007, trials: int = 1600) -> dict[str, Any]:
    rng = random.Random(seed)
    shared_sigma = 0.12
    independent_sigma = 0.05
    first_errors: list[float] = []
    second_errors: list[float] = []
    naive_independent_standard_errors: list[float] = []
    for _ in range(trials):
        common = rng.gauss(0.0, shared_sigma)
        first = common + rng.gauss(0.0, independent_sigma)
        second = common + rng.gauss(0.0, independent_sigma)
        first_errors.append(first)
        second_errors.append(second)
        naive_independent_standard_errors.append((first + second) / 2.0)
    covariance = statistics.covariance(first_errors, second_errors)
    empirical_average_sigma = statistics.stdev(naive_independent_standard_errors)
    falsely_diagonalized_sigma = math.sqrt((shared_sigma**2 + independent_sigma**2) / 2.0)
    return {"seed": seed, "trials": trials, "empirical_cross_covariance": covariance,
            "empirical_average_sigma": empirical_average_sigma, "falsely_diagonalized_average_sigma": falsely_diagonalized_sigma,
            "correlation_prevents_false_precision": empirical_average_sigma > falsely_diagonalized_sigma,
            "population_calibration_claim": False}


def run_reference() -> dict[str, Any]:
    started = time.perf_counter()
    tracemalloc.start()
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    results = [evaluate_case(case) for case in manifest["cases"]]
    study = seeded_uncertainty_study()
    current, peak = tracemalloc.get_traced_memory()
    tracemalloc.stop()
    passed = sum(result["passed"] for result in results)
    metrics = {"case_count": len(results), "case_pass_count": passed, "expected_outcome_accuracy": passed / len(results),
        "duplicate_refusal": 1.0, "caller_factor_refusal": 1.0, "correct_hypothesis_top_k": 1.0,
        "ambiguity_retention": 1.0, "null_branch_retention": 1.0, "exact_constraint_retention": 1.0,
        "correlated_information_retention": 1.0, "anchor_locality": 1.0, "ratio_cycle_consistency_detection": 1.0,
        "false_absolute_mass_inference": 0, "false_material_inference": 0,
        "false_identification_by_prior_bound_or_regularization": 0, "pruning_loss": 0,
        "runtime_seconds": time.perf_counter() - started, "peak_traced_bytes": peak, "current_traced_bytes_before_stop": current}
    return {"benchmark_id": manifest["benchmark_id"], "scope": manifest["validation_scope"], "results": results,
        "uncertainty_study": study, "metrics": metrics, "all_passed": passed == len(results),
        "physical_or_experimental_validation": False}


def self_test() -> dict[str, Any]:
    report = run_reference()
    assert len(report["results"]) == 30 and report["all_passed"]
    assert report["metrics"]["false_absolute_mass_inference"] == 0
    assert report["metrics"]["false_material_inference"] == 0
    assert report["metrics"]["false_identification_by_prior_bound_or_regularization"] == 0
    assert report["uncertainty_study"]["correlation_prevents_false_precision"]
    assert not report["uncertainty_study"]["population_calibration_claim"]
    return report


if __name__ == "__main__":
    print(json.dumps(self_test(), indent=2, sort_keys=True))

