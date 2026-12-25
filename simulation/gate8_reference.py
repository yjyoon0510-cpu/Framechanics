#!/usr/bin/env python3
"""Independent Gate 8 absolute-mass anchor and channel-compatibility checks."""
import json
from math import hypot
from pathlib import Path

def compatible(anchor: float, anchor_sigma: float, channel: float, channel_sigma: float) -> bool:
    return abs(anchor - channel) / hypot(anchor_sigma, channel_sigma) <= 4.0

def self_test() -> None:
    document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate8/reference_cases_v1.json").read_text(encoding="utf-8"))
    compatible_case = document["cases"][1]
    anchor, channel = compatible_case["anchor"], compatible_case["channels"][0]
    assert compatible_case["ratio"]["dependency_group"] != anchor["dependency_group"]
    assert compatible(anchor["kg"], anchor["sigma"], channel["kg"], channel["sigma"])
    expected_sigma = compatible_case["expected_mass_standard_deviations"]["b"]
    assert abs(expected_sigma - hypot(anchor["sigma"] / compatible_case["ratio"]["value"], anchor["kg"] * compatible_case["ratio"]["sigma"] / compatible_case["ratio"]["value"] ** 2)) < 1e-12
    assert document["cases"][2]["expected_status"] == "CHANNELS_INCOMPATIBLE"
    assert set(document["cases"][3]["blockers"]) == {"METRIC_SCALE_UNKNOWN", "UNKNOWN_EXTERNAL_IMPULSE"}
    material = document["cases"][4]["material_constraints"][0]
    assert material["parameter_id"] == "youngs_modulus" and material["unit"] == "Pa"
    assert material["status"] == "MODEL_DEPENDENT" and material["value"] > 0.0
    assert compatible(1.0, .1, 1.05, .1)
    assert not compatible(1.0, .01, 2.0, .01)
    print(f"gate8 reference self-test passed: {len(document['cases'])} channel/anchor cases")

if __name__ == "__main__": self_test()
