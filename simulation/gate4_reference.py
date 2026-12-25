#!/usr/bin/env python3
"""Independent deterministic Gate 4 event-graph reference checks.

This local validation tool deliberately operates on anonymous image-space state sequences.  It
does not infer mechanics or declare contact, and it is not a production dependency.
"""
from __future__ import annotations

import json
from pathlib import Path


def event_causes(case: dict) -> set[str]:
    kind = case["kind"]
    if kind == "smooth_near_pass":
        return {"NO_PHYSICAL_CONTACT_SUPPORTED"}
    if kind == "occlusion":
        return {"OCCLUSION_OR_TRACKING_ARTIFACT", "NO_PHYSICAL_CONTACT_SUPPORTED"}
    if kind == "single_discontinuity":
        return {"BODY_ENVIRONMENT_CONTACT_CANDIDATE", "EXTERNAL_OR_COMMON_CAUSE"}
    if kind == "joint_change":
        return {"JOINT_MULTIBODY_CONTACT_CANDIDATE", "EXTERNAL_OR_COMMON_CAUSE", "UNRESOLVED"}
    if kind == "two_body_discontinuity":
        return {"BODY_BODY_CONTACT_CANDIDATE", "EXTERNAL_OR_COMMON_CAUSE", "OCCLUSION_OR_TRACKING_ARTIFACT"}
    raise ValueError(kind)


def load() -> dict:
    root = Path(__file__).resolve().parents[1]
    return json.loads((root / "testdata/gate4/reference_cases_v1.json").read_text(encoding="utf-8"))


def self_test() -> None:
    document = load()
    assert document["score_semantics"] == "RELATIVE_SCORE_NOT_PROBABILITY"
    for case in document["cases"]:
        actual = event_causes(case)
        assert actual == set(case["expected_causes"]), (case["case_id"], actual)
        assert not case["physical_contact_established"]
        if "reference_time_us" in case:
            assert case["reference_time_us"] >= 0
            assert 0 < len(case["top2_participants"]) <= 3
    print(f"gate4 reference self-test passed: {len(document['cases'])} cases")


if __name__ == "__main__":
    self_test()
