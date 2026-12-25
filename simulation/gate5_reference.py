#!/usr/bin/env python3
"""Independent analytic checks for Gate 5 isolated-impulse scale symmetry."""
import json
from math import hypot, isclose
from pathlib import Path

def mass_ratio(delta_a: float, delta_b: float) -> float | None:
    if delta_a == 0 or delta_b == 0 or delta_a * delta_b >= 0:
        return None
    return -delta_b / delta_a

def self_test() -> None:
    document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate5/reference_cases_v1.json").read_text(encoding="utf-8"))
    vector_document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate5/vector_reference_cases_v1.json").read_text(encoding="utf-8"))
    assert document["units"] == {"velocity": "m/s", "time": "s", "impulse_per_mass": "m/s"}
    isolated = document["cases"][0]
    deltas = [row["after"] - row["before"] for row in isolated["changes"]]
    assert isclose(mass_ratio(*deltas) or float("nan"), isolated["expected_ratio"])
    assert document["cases"][1]["external"] and document["cases"][1]["expected_ratio"] is None
    assert document["cases"][3]["simultaneous"]
    assert not document["cases"][4]["metric_scale"]
    assert isclose(mass_ratio(-2.0, 1.0), 0.5)
    assert mass_ratio(1.0, 1.0) is None
    independent = document["cases"][5]
    assert isclose(independent["expected_ratio_sigma"], hypot((hypot(.02, .02)) / 2.0, 1.0 * hypot(.02, .02) / 4.0))
    correlated = document["cases"][6]
    assert correlated["changes"][0]["before_group"] == correlated["changes"][0]["after_group"]
    assert correlated["expected_ratio_sigma"] is None
    for case in vector_document["cases"]:
        changes = [[after - before for before, after in zip(row["before"], row["after"])] for row in case["changes"]]
        first, second = changes
        denominator = sum(value * value for value in first)
        ratio = None if denominator == 0 else -sum(left * right for left, right in zip(second, first)) / denominator
        residual = None if ratio is None else sum((right + ratio * left) ** 2 for left, right in zip(first, second)) ** .5
        if ratio is None or ratio <= 0 or residual > 1e-9 * max(1.0, sum(value * value for value in first) ** .5 + sum(value * value for value in second) ** .5): ratio = None
        assert ratio == case["expected_ratio"], case["case_id"]
        if case.get("expected_restitution") is not None:
            approach = -case["contact_point_relative_normal_before_m_per_s"]
            separation = case["contact_point_relative_normal_after_m_per_s"]
            assert isclose(separation / approach, case["expected_restitution"])
    # m -> c*m and J -> c*J leaves Delta-v invariant: absolute scale is absent.
    print(f"gate5 reference self-test passed: {len(document['cases'])} scalar and {len(vector_document['cases'])} vector SI cases")

if __name__ == "__main__": self_test()
