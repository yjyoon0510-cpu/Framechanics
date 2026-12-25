#!/usr/bin/env python3
"""Deterministic Gate 3 fixtures and a small independent identity reference.

This is local validation tooling, not production code and not a service.  It intentionally works
on anonymous point/visibility observations so the identity layer can be tested independently of a
particular raster feature detector.  ``--render-dir`` additionally creates simple PGM rasters for
visual tracker tests without adding an image dependency.
"""

from __future__ import annotations

import argparse
import json
import math
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Iterable


@dataclass(frozen=True)
class Body:
    body_id: str
    x0: float
    y0: float
    vx: float
    vy: float
    start: int = 0
    end: int = 11
    hidden: tuple[int, ...] = ()
    appearance: str = "anonymous"
    role: str = "BODY_CANDIDATE"
    radius: int = 5


@dataclass(frozen=True)
class Scene:
    case_id: str
    title: str
    bodies: tuple[Body, ...]
    frame_count: int = 12
    interval_us: tuple[int, ...] = (33_333,) * 11
    camera_dx: float = 0.0
    camera_dy: float = 0.0
    merge_frames: tuple[int, ...] = ()
    fragment_frames: tuple[int, ...] = ()
    expected: dict[str, object] = field(default_factory=dict)


def catalogue() -> tuple[Scene, ...]:
    identical_left = Body("body_001", 30, 48, 5, 0, hidden=(5, 6), appearance="same")
    identical_right = Body("body_002", 100, 48, -5, 0, hidden=(5, 6), appearance="same")
    return (
        Scene("case_01", "one body no occlusion", (Body("body_001", 25, 55, 3, 0),),
              expected={"body_count": 1, "identity": "IDENTIFIABLE"}),
        Scene("case_02", "two separated bodies", (
            Body("body_001", 20, 35, 2, 0, appearance="a"),
            Body("body_002", 130, 80, -2, 0, appearance="b"),
        ), expected={"body_count": 2, "identity": "IDENTIFIABLE"}),
        Scene("case_03", "distinguishable crossing without contact", (
            Body("body_001", 25, 45, 7, 0, appearance="a"),
            Body("body_002", 135, 55, -7, 0, appearance="b"),
        ), expected={"body_count": 2, "identity": "IDENTIFIABLE", "event_count": 0}),
        Scene("case_04", "indistinguishable crossing", (identical_left, identical_right),
              expected={"body_count": 2, "identity": "NOT_IDENTIFIABLE", "minimum_top_k": 2}),
        Scene("case_05", "short uniquely recoverable occlusion", (
            Body("body_001", 20, 65, 4, 0, hidden=(4, 5), appearance="unique_a"),
        ), expected={"body_count": 1, "identity": "WEAKLY_IDENTIFIABLE", "uncertainty_non_decreasing": True}),
        Scene("case_06", "symmetric ambiguous occlusion", (identical_left, identical_right),
              merge_frames=(5, 6),
              expected={"body_count": 2, "identity": "NOT_IDENTIFIABLE", "minimum_top_k": 2}),
        Scene("case_07", "entry and exit", (
            Body("body_001", -8, 35, 5, 0, start=0, end=8),
            Body("body_002", 145, 75, 4, 0, start=2, end=11),
        ), expected={"birth": "ENTERED_FRAME", "termination": "LEFT_FRAME"}),
        Scene("case_08", "camera pan", (), camera_dx=4,
              expected={"body_count": 0, "global_motion": "TRANSLATION", "false_body_maximum": 1}),
        Scene("case_09", "parallax", (
            Body("depth_layer_near", 30, 30, 5, 0, role="BACKGROUND_CANDIDATE"),
            Body("depth_layer_far", 90, 75, 1, 0, role="BACKGROUND_CANDIDATE"),
        ), camera_dx=2, expected={"global_motion_quality": "POOR"}),
        Scene("case_10", "distractor motion", (
            Body("nuisance_001", 20, 70, 4, 0, role="NUISANCE_MOTION", radius=10),
        ), expected={"persistent_experimental_body_required": False}),
        Scene("case_11", "temporary fragmentation", (Body("body_001", 30, 55, 3, 0),),
              fragment_frames=(4, 5), expected={"maximum_permanent_bodies": 1}),
        Scene("case_12", "temporary merge", (
            Body("body_001", 30, 48, 5, 0, appearance="same"),
            Body("body_002", 100, 48, -5, 0, appearance="same"),
        ), merge_frames=(5, 6),
              expected={"visibility_state": "MERGED_OBSERVATION", "identity": "NOT_IDENTIFIABLE"}),
    )


def presentation_times(scene: Scene) -> list[int]:
    result = [0]
    for interval in scene.interval_us:
        result.append(result[-1] + interval)
    if len(result) < scene.frame_count:
        result.extend(result[-1] + 33_333 * (i + 1) for i in range(scene.frame_count - len(result)))
    return result[: scene.frame_count]


def observations(scene: Scene) -> list[dict[str, object]]:
    rows: list[dict[str, object]] = []
    times = presentation_times(scene)
    for frame in range(scene.frame_count):
        visible = [body for body in scene.bodies if body.start <= frame <= body.end and frame not in body.hidden]
        merged = frame in scene.merge_frames and len(visible) > 1
        if merged:
            x = sum(body.x0 + body.vx * frame for body in visible) / len(visible) + scene.camera_dx * frame
            y = sum(body.y0 + body.vy * frame for body in visible) / len(visible) + scene.camera_dy * frame
            rows.append({
                "frame": frame, "presentation_time_us": times[frame], "region_id": f"merged_{frame}",
                "supporting_body_ids": [body.body_id for body in visible], "x": x, "y": y,
                "visibility": "MERGED_OBSERVATION", "location_interval_radius_px": 8.0,
            })
            continue
        for body in visible:
            x = body.x0 + body.vx * frame + scene.camera_dx * frame
            y = body.y0 + body.vy * frame + scene.camera_dy * frame
            split = "post" if any(hidden < frame for hidden in body.hidden) else "pre"
            region_base = f"{body.body_id}_{split}"
            regions = (f"{region_base}_fragment_a", f"{region_base}_fragment_b") if frame in scene.fragment_frames else (region_base,)
            for part, region_id in enumerate(regions):
                rows.append({
                    "frame": frame, "presentation_time_us": times[frame], "region_id": region_id,
                    "supporting_body_ids": [body.body_id], "x": x + part * 2.0, "y": y + part * 2.0,
                    "visibility": "VISIBLE", "appearance": body.appearance, "role": body.role,
                    "location_interval_radius_px": 0.75,
                })
    return rows


def reference_identity(scene: Scene, rows: list[dict[str, object]]) -> dict[str, object]:
    fragments: dict[str, list[dict[str, object]]] = {}
    for row in rows:
        region_id = str(row["region_id"])
        if region_id.startswith("merged_") or "fragment" in region_id:
            continue
        fragments.setdefault(region_id, []).append(row)
    predecessors = {name: values for name, values in fragments.items() if name.endswith("_pre")}
    successors = {name: values for name, values in fragments.items() if name.endswith("_post")}
    candidates: list[dict[str, object]] = []
    for predecessor_id, before in predecessors.items():
        if len(before) < 2:
            continue
        a, b = before[-2], before[-1]
        dt = (int(b["presentation_time_us"]) - int(a["presentation_time_us"])) / 1_000_000.0
        vx = (float(b["x"]) - float(a["x"])) / dt
        vy = (float(b["y"]) - float(a["y"])) / dt
        for successor_id, after in successors.items():
            first = after[0]
            gap = (int(first["presentation_time_us"]) - int(b["presentation_time_us"])) / 1_000_000.0
            residual = math.hypot(float(first["x"]) - (float(b["x"]) + vx * gap),
                                  float(first["y"]) - (float(b["y"]) + vy * gap))
            appearance_penalty = 0.0 if b.get("appearance") == first.get("appearance") else 1.0
            candidates.append({
                "predecessor": predecessor_id, "successor": successor_id,
                "position_residual_px": residual,
                "relative_score": 1.0 / (1.0 + residual / 20.0 + appearance_penalty),
                "score_semantics": "RELATIVE_SCORE_NOT_PROBABILITY",
            })
    candidates.sort(key=lambda row: (-float(row["relative_score"]), str(row["predecessor"]), str(row["successor"])))
    ambiguous = len(candidates) >= 2 and abs(float(candidates[0]["relative_score"]) - float(candidates[1]["relative_score"])) <= 0.05
    return {
        "candidates": candidates,
        "top_k": candidates[:2],
        "identifiability": "NOT_IDENTIFIABLE" if ambiguous else ("WEAKLY_IDENTIFIABLE" if candidates else "INSUFFICIENT_DATA"),
    }


def fixture_document() -> dict[str, object]:
    cases = []
    for scene in catalogue():
        rows = observations(scene)
        cases.append({
            "case_id": scene.case_id,
            "title": scene.title,
            "frame_count": scene.frame_count,
            "ground_truth_bodies": [asdict(body) for body in scene.bodies],
            "camera_motion_px_per_frame": [scene.camera_dx, scene.camera_dy],
            "observations": rows,
            "reference_identity": reference_identity(scene, rows),
            "expected": scene.expected,
        })
    return {
        "schema": "org.framechanics.gate3.synthetic_reference",
        "version": "1.0.0",
        "deterministic": True,
        "score_semantics": "RELATIVE_SCORE_NOT_PROBABILITY",
        "cases": cases,
    }


def render_pgm(scene: Scene, rows: Iterable[dict[str, object]], root: Path) -> None:
    width, height = 160, 120
    by_frame: dict[int, list[dict[str, object]]] = {}
    for row in rows:
        by_frame.setdefault(int(row["frame"]), []).append(row)
    case_root = root / scene.case_id
    case_root.mkdir(parents=True, exist_ok=True)
    for frame in range(scene.frame_count):
        pixels = bytearray(width * height)
        for y in range(height):
            for x in range(width):
                pixels[y * width + x] = 35 + ((((x // 12) ^ (y // 10)) & 1) * 25)
        for row in by_frame.get(frame, []):
            cx, cy = round(float(row["x"])), round(float(row["y"]))
            for y in range(max(0, cy - 5), min(height, cy + 6)):
                for x in range(max(0, cx - 5), min(width, cx + 6)):
                    pixels[y * width + x] = 220 if ((x - cx) ^ (y - cy)) & 2 else 100
        (case_root / f"frame_{frame:03d}.pgm").write_bytes(f"P5\n{width} {height}\n255\n".encode() + pixels)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path)
    parser.add_argument("--render-dir", type=Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    document = fixture_document()
    if args.self_test:
        assert len(document["cases"]) == 12
        ambiguous = next(case for case in document["cases"] if case["case_id"] == "case_06")
        assert ambiguous["reference_identity"]["identifiability"] == "NOT_IDENTIFIABLE"
        assert len(ambiguous["reference_identity"]["top_k"]) >= 2
        assert all(case["expected"].get("event_count", 0) == 0 for case in document["cases"])
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(document, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    if args.render_dir:
        for scene in catalogue():
            render_pgm(scene, observations(scene), args.render_dir)
    if not args.output and not args.render_dir:
        print(json.dumps(document, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
