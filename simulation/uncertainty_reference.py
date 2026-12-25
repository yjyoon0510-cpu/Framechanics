#!/usr/bin/env python3
"""Independent analytic/reference checks for the typed uncertainty fixtures."""

from __future__ import annotations

import argparse
import json
import math
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CASES = ROOT / "testdata" / "uncertainty" / "reference_cases_v1.json"


def quadratic_form(coefficients: list[float], covariance: list[list[float]]) -> float:
    return sum(
        coefficients[i] * covariance[i][j] * coefficients[j]
        for i in range(len(coefficients))
        for j in range(len(coefficients))
    )


def symmetric_eigenvalues_2x2(matrix: list[list[float]]) -> tuple[float, float]:
    a, b, d = matrix[0][0], matrix[0][1], matrix[1][1]
    center = 0.5 * (a + d)
    radius = math.hypot(0.5 * (a - d), b)
    return center + radius, center - radius


def validate(path: Path) -> list[dict[str, object]]:
    document = json.loads(path.read_text(encoding="utf-8"))
    assert document["schema_name"] == "org.framechanics.uncertainty.reference_cases"
    results: list[dict[str, object]] = []
    for case in document["cases"]:
        kind = case["kind"]
        if kind == "AFFINE_GAUSSIAN":
            mean = sum(c * x for c, x in zip(case["coefficients"], case["mean"]))
            variance = quadratic_form(case["coefficients"], case["covariance"])
            assert math.isclose(mean, case["expected_mean"], rel_tol=0.0, abs_tol=1e-12)
            assert math.isclose(variance, case["expected_variance"], rel_tol=0.0, abs_tol=1e-12)
            results.append({"case_id": case["case_id"], "mean": mean, "variance": variance})
        elif kind == "SCALAR_SQUARE_GAUSSIAN":
            mu = case["mean"][0]
            variance_x = case["covariance"][0][0]
            mean = mu * mu + variance_x
            variance = 4.0 * mu * mu * variance_x + 2.0 * variance_x * variance_x
            assert math.isclose(mean, case["expected_mean"], rel_tol=0.0, abs_tol=1e-12)
            assert math.isclose(variance, case["expected_variance"], rel_tol=0.0, abs_tol=1e-12)
            results.append({"case_id": case["case_id"], "mean": mean, "variance": variance})
        elif kind == "COVARIANCE_VALIDITY":
            eigenvalues = symmetric_eigenvalues_2x2(case["covariance"])
            valid = min(eigenvalues) >= -2.0 * math.ulp(1.0)
            assert valid is case["expected_valid"]
            results.append({"case_id": case["case_id"], "valid": valid})
        elif kind == "DOMAIN_BOUNDARY":
            sigma = math.sqrt(case["covariance"][0][0])
            crosses = case["mean"][0] - sigma <= 0.0
            assert crosses and case["expected_gaussian_propagation"] == "REFUSED"
            results.append({"case_id": case["case_id"], "boundary_crossed": crosses})
        else:
            raise AssertionError(f"unknown case kind: {kind}")
    return results


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--cases", type=Path, default=DEFAULT_CASES)
    args = parser.parse_args()
    print(json.dumps({"status": "PASS", "results": validate(args.cases)}, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
