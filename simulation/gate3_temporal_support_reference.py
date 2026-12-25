#!/usr/bin/env python3
"""Structural reference for evaluator-only annotation/frame time association."""

from __future__ import annotations

import argparse
import json
from dataclasses import asdict, dataclass
from pathlib import Path


@dataclass(frozen=True)
class TimedSupport:
    support_id: str
    start_presentation_time_us: int
    end_presentation_time_us: int

    def __post_init__(self) -> None:
        if self.start_presentation_time_us > self.end_presentation_time_us:
            raise ValueError("support start must not exceed support end")


@dataclass(frozen=True)
class AnnotationTime:
    annotation_id: str
    presentation_time_us: int
    timing_radius_us: int

    def __post_init__(self) -> None:
        if self.timing_radius_us < 0:
            raise ValueError("timing radius must be non-negative")

    @property
    def start_presentation_time_us(self) -> int:
        return self.presentation_time_us - self.timing_radius_us

    @property
    def end_presentation_time_us(self) -> int:
        return self.presentation_time_us + self.timing_radius_us


def intervals_overlap(left_start: int, left_end: int, right_start: int, right_end: int) -> bool:
    """Conservative closed-interval overlap; a shared endpoint stays ambiguous."""
    return left_start <= right_end and right_start <= left_end


def associate(annotation: AnnotationTime, decoded_supports: tuple[TimedSupport, ...]) -> dict[str, object]:
    matches = sorted(
        support.support_id
        for support in decoded_supports
        if intervals_overlap(
            annotation.start_presentation_time_us,
            annotation.end_presentation_time_us,
            support.start_presentation_time_us,
            support.end_presentation_time_us,
        )
    )
    if not matches:
        status, reason = "INSUFFICIENT_DATA", "NO_TEMPORAL_SUPPORT_OVERLAP"
    elif len(matches) == 1:
        status, reason = "WEAKLY_IDENTIFIABLE", "UNIQUE_TEMPORAL_SUPPORT_OVERLAP"
    else:
        status, reason = "NOT_IDENTIFIABLE", "MULTIPLE_TEMPORAL_SUPPORT_OVERLAPS"
    return {
        "annotation_id": annotation.annotation_id,
        "annotation_support_interval_us": [annotation.start_presentation_time_us, annotation.end_presentation_time_us],
        "matched_decoded_support_ids": matches,
        "status": status,
        "reason": reason,
    }


def catalogue() -> tuple[tuple[AnnotationTime, tuple[TimedSupport, ...], str, str], ...]:
    return (
        (
            AnnotationTime("unique", 1_000, 10),
            (TimedSupport("frame_01", 990, 1_010),),
            "WEAKLY_IDENTIFIABLE",
            "UNIQUE_TEMPORAL_SUPPORT_OVERLAP",
        ),
        (
            AnnotationTime("boundary", 1_000, 0),
            (TimedSupport("frame_a", 990, 1_000), TimedSupport("frame_b", 1_000, 1_010)),
            "NOT_IDENTIFIABLE",
            "MULTIPLE_TEMPORAL_SUPPORT_OVERLAPS",
        ),
        (
            AnnotationTime("unmatched", 1_000, 5),
            (TimedSupport("frame_far", 1_020, 1_040),),
            "INSUFFICIENT_DATA",
            "NO_TEMPORAL_SUPPORT_OVERLAP",
        ),
    )


def document() -> dict[str, object]:
    cases = []
    for annotation, supports, expected_status, expected_reason in catalogue():
        cases.append({
            "annotation": asdict(annotation),
            "decoded_supports": [asdict(support) for support in supports],
            "result": associate(annotation, supports),
            "expected": {"status": expected_status, "reason": expected_reason},
        })
    return {
        "schema_name": "org.framechanics.gate3.temporal_support_reference",
        "schema_version": "1.0.0",
        "scope": "closed-interval structural timing association; not clock calibration or visual identity",
        "cases": cases,
    }


def self_test() -> None:
    for annotation, supports, expected_status, expected_reason in catalogue():
        result = associate(annotation, supports)
        assert result["status"] == expected_status, annotation.annotation_id
        assert result["reason"] == expected_reason, annotation.annotation_id


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--output", type=Path)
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
