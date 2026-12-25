#!/usr/bin/env python3
"""Independent algebraic reference for linearized continuous identifiability fixtures."""
import json
import sys
from pathlib import Path


def rank(matrix: list[list[float]]) -> int:
    if not matrix:
        return 0
    work = [row[:] for row in matrix]
    rows, columns = len(work), len(work[0])
    scale = max((abs(value) for row in work for value in row), default=0.0)
    tolerance = max(rows, columns) * sys.float_info.epsilon * scale
    pivot_row = 0
    for column in range(columns):
        pivot = max(range(pivot_row, rows), key=lambda row: abs(work[row][column]), default=pivot_row)
        if pivot_row >= rows or abs(work[pivot][column]) <= tolerance:
            continue
        work[pivot_row], work[pivot] = work[pivot], work[pivot_row]
        divisor = work[pivot_row][column]
        work[pivot_row] = [value / divisor for value in work[pivot_row]]
        for row in range(rows):
            if row == pivot_row:
                continue
            multiplier = work[row][column]
            work[row] = [left - multiplier * right for left, right in zip(work[row], work[pivot_row])]
        pivot_row += 1
        if pivot_row == rows:
            break
    return pivot_row


def structurally_identifiable(sensitivity: list[list[float]], target: list[float]) -> bool:
    return rank(sensitivity + [target]) == rank(sensitivity)


def main() -> None:
    fixture = Path(__file__).resolve().parents[1] / "testdata/identifiability/reference_cases_v1.json"
    document = json.loads(fixture.read_text(encoding="utf-8"))
    assert document["schema_version"] == "1.0.0"
    for case in document["cases"]:
        scaled = [
            [derivative * parameter_scale / sigma for derivative, parameter_scale in zip(row, case["parameter_scales"])]
            for row, sigma in zip(case["sensitivity"], case["observation_sigmas"])
        ]
        observed_rank = rank(scaled)
        assert observed_rank == case["expected_rank"], case["case_id"]
        assert len(case["parameter_ids"]) - observed_rank == case["expected_nullity"], case["case_id"]
        for gauge in case.get("gauges", []):
            residual = [sum(value * direction for value, direction in zip(row, gauge["components"])) for row in scaled]
            assert max(map(abs, residual), default=0.0) <= 1e-12, (case["case_id"], gauge["gauge_id"])
        for target in case["targets"]:
            gradient = [coefficient * scale / target["target_scale"] for coefficient, scale in zip(target["coefficients"], case["parameter_scales"])]
            structural = structurally_identifiable(scaled, gradient)
            expected = target["expected_status"]
            assert structural == (expected != "NOT_IDENTIFIABLE"), (case["case_id"], target["target_id"])
    print(f"identifiability reference self-test passed: {len(document['cases'])} analytic cases")


if __name__ == "__main__":
    main()
