#!/usr/bin/env python3
"""Independent structural audit for anonymous compound-motion continuation.

This local reference works on declared support/compatibility relations rather
than pixels or production Kotlin.  It answers a narrow question: do the
admitted image components contain enough *exclusive* support to distinguish an
anonymous target continuation from an actuator/object compound explanation?
"""

from __future__ import annotations

import argparse
import itertools
import json
from dataclasses import asdict, dataclass
from pathlib import Path


@dataclass(frozen=True)
class Component:
    component_id: str
    phase: str  # PRE or POST
    compatible_latents: tuple[str, ...]
    target_exclusive: bool


@dataclass(frozen=True)
class Case:
    case_id: str
    components: tuple[Component, ...]
    admissible_edges: tuple[tuple[str, str], ...]
    expected_status: str
    expected_reason: str
    expected_matching_count: int


def catalogue() -> tuple[Case, ...]:
    return (
        Case(
            "compound_only",
            (
                Component("compound_pre", "PRE", ("target", "actuator"), False),
                Component("compound_post", "POST", ("target", "actuator"), False),
            ),
            (("compound_pre", "compound_post"),),
            "NOT_IDENTIFIABLE",
            "NO_TARGET_EXCLUSIVE_SUPPORT",
            0,
        ),
        Case(
            "symmetric_exchange",
            (
                Component("pre_left", "PRE", ("target",), True),
                Component("pre_right", "PRE", ("target",), True),
                Component("post_left", "POST", ("target",), True),
                Component("post_right", "POST", ("target",), True),
            ),
            (
                ("pre_left", "post_left"), ("pre_left", "post_right"),
                ("pre_right", "post_left"), ("pre_right", "post_right"),
            ),
            "NOT_IDENTIFIABLE",
            "MULTIPLE_ADMISSIBLE_CONTINUATIONS",
            2,
        ),
        Case(
            "unique_anchored_continuation",
            (
                Component("anchor_pre", "PRE", ("target",), True),
                Component("actuator_pre", "PRE", ("actuator",), False),
                Component("anchor_post", "POST", ("target",), True),
                Component("actuator_post", "POST", ("actuator",), False),
            ),
            (("anchor_pre", "anchor_post"), ("actuator_pre", "actuator_post")),
            "WEAKLY_IDENTIFIABLE",
            "UNIQUE_TARGET_EXCLUSIVE_CONTINUATION",
            1,
        ),
        Case(
            "missing_post_support",
            (Component("target_pre", "PRE", ("target",), True),),
            (),
            "INSUFFICIENT_DATA",
            "MISSING_PRE_OR_POST_SUPPORT",
            0,
        ),
        Case(
            "nonexclusive_bridge_with_anchor",
            (
                Component("anchor_pre", "PRE", ("target",), True),
                Component("compound_post", "POST", ("target", "actuator"), False),
            ),
            (("anchor_pre", "compound_post"),),
            "NOT_IDENTIFIABLE",
            "NO_TARGET_EXCLUSIVE_SUPPORT",
            0,
        ),
        Case(
            "disconnected_exclusive_support",
            (
                Component("target_pre", "PRE", ("target",), True),
                Component("target_post", "POST", ("target",), True),
            ),
            (),
            "INSUFFICIENT_DATA",
            "NO_ADMISSIBLE_COMPLETE_CONTINUATION",
            0,
        ),
    )


def _matchings(pre: list[Component], post: list[Component], edges: set[tuple[str, str]]) -> list[tuple[tuple[str, str], ...]]:
    if len(pre) != len(post) or not pre:
        return []
    result: list[tuple[tuple[str, str], ...]] = []
    for permutation in itertools.permutations(post):
        pairs = tuple((left.component_id, right.component_id) for left, right in zip(pre, permutation))
        if all(pair in edges for pair in pairs):
            result.append(pairs)
    return result


def evaluate(case: Case) -> dict[str, object]:
    pre = sorted((component for component in case.components if component.phase == "PRE"), key=lambda value: value.component_id)
    post = sorted((component for component in case.components if component.phase == "POST"), key=lambda value: value.component_id)
    if not pre or not post:
        return {
            "case_id": case.case_id,
            "status": "INSUFFICIENT_DATA",
            "reason": "MISSING_PRE_OR_POST_SUPPORT",
            "admissible_matchings": [],
            "target_exclusive_edges": [],
        }
    components = {component.component_id: component for component in case.components}
    edges = set(case.admissible_edges)
    target_pre = [
        component for component in pre
        if component.target_exclusive and "target" in component.compatible_latents
    ]
    target_post = [
        component for component in post
        if component.target_exclusive and "target" in component.compatible_latents
    ]
    exclusive_edges = sorted(
        edge for edge in edges
        if components[edge[0]].target_exclusive and components[edge[1]].target_exclusive
        and "target" in components[edge[0]].compatible_latents
        and "target" in components[edge[1]].compatible_latents
    )
    matchings = _matchings(target_pre, target_post, set(exclusive_edges))
    if not target_pre or not target_post:
        status, reason = "NOT_IDENTIFIABLE", "NO_TARGET_EXCLUSIVE_SUPPORT"
    elif not exclusive_edges:
        status, reason = "INSUFFICIENT_DATA", "NO_ADMISSIBLE_COMPLETE_CONTINUATION"
    elif not matchings:
        status, reason = "INSUFFICIENT_DATA", "NO_ADMISSIBLE_COMPLETE_CONTINUATION"
    elif len(matchings) > 1:
        status, reason = "NOT_IDENTIFIABLE", "MULTIPLE_ADMISSIBLE_CONTINUATIONS"
    else:
        status, reason = "WEAKLY_IDENTIFIABLE", "UNIQUE_TARGET_EXCLUSIVE_CONTINUATION"
    return {
        "case_id": case.case_id,
        "status": status,
        "reason": reason,
        "admissible_matchings": [list(matching) for matching in matchings],
        "target_exclusive_edges": [list(edge) for edge in exclusive_edges],
    }


def document() -> dict[str, object]:
    cases = []
    for case in catalogue():
        result = evaluate(case)
        cases.append({
            "definition": {
                "case_id": case.case_id,
                "components": [asdict(component) for component in case.components],
                "admissible_edges": [list(edge) for edge in case.admissible_edges],
            },
            "result": result,
            "expected": {
                "status": case.expected_status,
                "reason": case.expected_reason,
                "matching_count": case.expected_matching_count,
            },
        })
    return {
        "schema_name": "org.framechanics.gate3.compound_motion_identifiability_reference",
        "schema_version": "1.0.0",
        "scope": "structural support-graph audit; not a calibrated image likelihood or physical validation",
        "cases": cases,
    }


def self_test() -> None:
    for case in catalogue():
        result = evaluate(case)
        assert result["status"] == case.expected_status, case.case_id
        assert result["reason"] == case.expected_reason, case.case_id
        assert len(result["admissible_matchings"]) == case.expected_matching_count, case.case_id
    compound = evaluate(next(case for case in catalogue() if case.case_id == "compound_only"))
    assert compound["status"] == "NOT_IDENTIFIABLE"
    assert compound["target_exclusive_edges"] == []


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    payload = document()
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    elif not args.self_test:
        print(json.dumps(payload, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
