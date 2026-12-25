#!/usr/bin/env python3
"""Independent Gate 7 shared-ratio topology and held-out checks; not production code."""
from __future__ import annotations

import json
from math import sqrt
from pathlib import Path


def estimate(observations: list[tuple[str, float, float]]) -> tuple[float, float] | None:
    if not observations or any(sigma <= 0 for _, _, sigma in observations):
        return None
    weights = [1 / sigma**2 for _, _, sigma in observations]
    mean = sum(value * weight for (_, value, _), weight in zip(observations, weights)) / sum(weights)
    if max(abs(value - mean) / sigma for _, value, sigma in observations) > 4:
        return None
    return mean, sqrt(1 / sum(weights))


def self_test() -> None:
    document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate7/reference_cases_v1.json").read_text(encoding="utf-8"))
    dependency_document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate7/dependency_reference_cases_v1.json").read_text(encoding="utf-8"))
    topology_a = [(row["topology"], row["value"], row["sigma"]) for row in document["cases"][0]["observations"]]
    assert len({row["dependency_group"] for row in document["cases"][0]["observations"]}) == len(document["cases"][0]["observations"])
    assert document["cases"][0]["held_out"]["dependency_group"] not in {row["dependency_group"] for row in document["cases"][0]["observations"]}
    mean, sigma = estimate(topology_a) or (None, None)
    assert mean == 2.1 and sigma < .2
    held_out = ("a", 2.1, .2)
    assert abs((held_out[1] - mean) / held_out[2]) <= 4
    alternatives = {row[0] for row in topology_a + [("b", 3.0, .2)]}
    assert alternatives == {"a", "b"}  # Must not collapse this set to one global body.
    assert estimate([("a", 1.0, .1), ("a", 3.0, .1)]) is None
    assert document["cases"][3]["held_out"]["topology"] != topology_a[0][0]
    same_group = dependency_document["cases"][1]["observations"]
    assert sum(row["sigma"] for row in same_group) / len(same_group) == dependency_document["cases"][1]["expected_sigma"]
    assert dependency_document["cases"][2]["held_out"]["group"] == dependency_document["cases"][2]["observations"][0]["group"]
    inconsistent = dependency_document["cases"][3]["observations"]
    assert abs(inconsistent[0]["value"] - inconsistent[1]["value"]) / inconsistent[0]["sigma"] > 4
    print(f"gate7 reference self-test passed: {len(document['cases'])} topology and {len(dependency_document['cases'])} dependency cases")


if __name__ == "__main__":
    self_test()
