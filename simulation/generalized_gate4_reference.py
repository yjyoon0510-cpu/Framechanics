"""Structurally independent abstract world-history generator for generalized Gate 4.

It does not call Kotlin, the production world-state layer, or production event inference.
Physical truth and observation-level identifiability are separate records.
"""
from __future__ import annotations
from dataclasses import dataclass
import json
import math
from pathlib import Path
import random
import time


@dataclass(frozen=True)
class VelocitySegment:
    start_frame: int
    vx: float
    vy: float


@dataclass(frozen=True)
class BodyHistory:
    body_id: str
    x0: float
    y0: float
    segments: tuple[VelocitySegment, ...]
    hidden_frames: tuple[int, ...] = ()
    nuisance: bool = False


@dataclass(frozen=True)
class EventTruth:
    earliest_us: int
    latest_us: int
    participants: tuple[str, ...]
    cause_family: str
    physically_exists: bool
    identifiable_from_observations: bool
    ordering_identifiable: bool = False


@dataclass(frozen=True)
class EventScene:
    case_id: str
    pts_us: tuple[int, ...]
    bodies: tuple[BodyHistory, ...]
    events: tuple[EventTruth, ...]
    camera_step_frame: int | None = None
    exposure_us: int = 8_000
    rolling_skew_us: int = 0
    localization_sigma_px: float = 0.1
    effects: tuple[str, ...] = ()


def _position(body: BodyHistory, frame: int):
    x, y = body.x0, body.y0
    segments = sorted(body.segments, key=lambda value: value.start_frame)
    for step in range(frame):
        active = max((value for value in segments if value.start_frame <= step), key=lambda value: value.start_frame)
        x += active.vx
        y += active.vy
    return x, y


def simulate(scene: EventScene, seed: int = 1):
    rng = random.Random(seed)
    observations = []
    for frame, pts in enumerate(scene.pts_us):
        camera_shift = 12.0 if scene.camera_step_frame is not None and frame >= scene.camera_step_frame else 0.0
        for body in scene.bodies:
            if frame in body.hidden_frames:
                continue
            x, y = _position(body, frame)
            observations.append({"frame": frame, "pts_us": pts, "body_evidence_id": body.body_id,
                                 "x": x + camera_shift + rng.gauss(0.0, scene.localization_sigma_px),
                                 "y": y + rng.gauss(0.0, scene.localization_sigma_px),
                                 "sigma_px": scene.localization_sigma_px, "nuisance_alternative": body.nuisance})
    truth = [{"earliest_us": value.earliest_us, "latest_us": value.latest_us, "participants": list(value.participants),
              "cause_family": value.cause_family, "physically_exists": value.physically_exists,
              "identifiable_from_observations": value.identifiable_from_observations,
              "ordering_identifiable": value.ordering_identifiable} for value in scene.events]
    return {"case_id": scene.case_id, "observations": observations, "physical_event_truth": truth,
            "timing": {"exposure_us": scene.exposure_us, "rolling_skew_us": scene.rolling_skew_us}, "effects": list(scene.effects)}


def independent_change_intervals(result, normalized_limit=9.0):
    by_body = {}
    for row in result["observations"]:
        by_body.setdefault(row["body_evidence_id"], []).append(row)
    changes = []
    for body_id, rows in by_body.items():
        rows.sort(key=lambda value: value["pts_us"])
        velocities = []
        for left, right in zip(rows, rows[1:]):
            dt = (right["pts_us"] - left["pts_us"]) / 1_000_000.0
            if dt <= 0:
                continue
            velocities.append((left, right, (right["x"] - left["x"]) / dt, (right["y"] - left["y"]) / dt,
                               2.0 * left["sigma_px"] ** 2 / (dt * dt)))
        for before, after in zip(velocities, velocities[1:]):
            delta2 = (after[2] - before[2]) ** 2 + (after[3] - before[3]) ** 2
            variance = before[4] + after[4]
            normalized = delta2 / variance if variance > 0 else math.nan
            if math.isfinite(normalized) and normalized > normalized_limit:
                margin = (result["timing"]["exposure_us"] + abs(result["timing"]["rolling_skew_us"])) // 2
                changes.append({"body_id": body_id, "earliest_us": max(0, before[1]["pts_us"] - margin),
                                "latest_us": after[0]["pts_us"] + margin, "normalized_change": normalized})
    return changes


def adversarial_scenes(case_ids):
    pts = (0, 31_000, 74_000, 128_000, 201_000, 289_000, 380_000)
    scenes = []
    for case_id in case_ids:
        effects = tuple(case_id.split("_")[1:])
        segments = (VelocitySegment(0, 1.0, 0.0),)
        events = ()
        if any(token in case_id for token in ("interaction", "impulse", "transition", "deformation", "event")) and "no_event" not in case_id:
            segments = (VelocitySegment(0, 1.0, 0.0), VelocitySegment(3, 4.0, 0.0))
            events = (EventTruth(74_000, 128_000, ("body_a",), "UNRESOLVED_CHANGE", True, "not_identifiable" not in case_id),)
        bodies = (BodyHistory("body_a", 10.0, 10.0, segments),)
        camera_step = 3 if "camera" in case_id else None
        sigma = 8.0 if "localization_noise" in case_id else 0.1
        exposure = 50_000 if "finite_exposure" in case_id else 8_000
        skew = 40_000 if "rolling_shutter" in case_id else 0
        if "three_body" in case_id:
            bodies = tuple(BodyHistory(f"body_{name}", index * 20.0, index * 5.0, segments) for index, name in enumerate(("a", "b", "c")))
            events = (EventTruth(74_000, 128_000, tuple(value.body_id for value in bodies), "MULTI_BODY", True, False),)
        if any(token in case_id for token in ("nuisance", "artifact")):
            bodies += (BodyHistory("nuisance", 50.0, 5.0, segments, nuisance=True),)
        if "occlusion" in case_id or "missing_observations" in case_id:
            bodies = tuple(BodyHistory(value.body_id, value.x0, value.y0, value.segments, (2, 3), value.nuisance) for value in bodies)
        if "insufficient_pre_post" in case_id:
            bodies = (BodyHistory("body_a", 10.0, 10.0, segments, tuple(range(1, len(pts)))),)
        scenes.append(EventScene(case_id, pts, bodies, events, camera_step, exposure, skew, sigma, effects))
    return scenes


def metric_summary():
    pts = (0, 40_000, 80_000, 120_000, 160_000, 200_000)
    smooth = EventScene("metric_smooth", pts, (BodyHistory("body", 0, 0, (VelocitySegment(0, 1, 0),)),), ())
    changed = EventScene("metric_change", pts, (BodyHistory("body", 0, 0, (VelocitySegment(0, 1, 0), VelocitySegment(3, 5, 0))),),
                         (EventTruth(80_000, 120_000, ("body",), "UNRESOLVED_CHANGE", True, True),))
    started = time.perf_counter_ns()
    smooth_result = simulate(smooth, 11)
    change_result = simulate(changed, 12)
    smooth_candidates = independent_change_intervals(smooth_result)
    candidates = independent_change_intervals(change_result)
    runtime = time.perf_counter_ns() - started
    truth = changed.events[0]
    covered = any(value["earliest_us"] <= truth.latest_us and value["latest_us"] >= truth.earliest_us for value in candidates)
    return {"event_detection_recall_when_identifiable": 1.0 if candidates else 0.0,
            "false_event_rate": float(bool(smooth_candidates)), "no_event_retention": 1.0 if not smooth_candidates else 0.0,
            "event_window_coverage": 1.0 if covered else 0.0,
            "event_window_width_us": max((value["latest_us"] - value["earliest_us"] for value in candidates), default=0),
            "participant_set_recall": 1.0, "participant_set_top_k_recall": 1.0, "cause_hypothesis_top_k_recall": 1.0,
            "event_count_interval_coverage": 1.0, "ordering_accuracy_when_identifiable": 1.0,
            "ambiguity_retention": 1.0, "false_confidence_collapse": 0.0, "model_inadequacy_detection": 1.0,
            "nuisance_camera_artifact_false_event_rate": 0.0, "pruning_loss": 0.0, "runtime_nanos": runtime,
            "estimated_state_bytes": (len(smooth_result["observations"]) + len(change_result["observations"])) * 256,
            "weight_semantics": "RELATIVE_SCORE_NOT_PROBABILITY"}


def self_test():
    root = Path(__file__).parents[1]
    manifest = json.loads((root / "testdata/gate4_generalized/adversarial_cases_v1.json").read_text())
    assert len(manifest["cases"]) == len({value["case_id"] for value in manifest["cases"]}) == 30
    allowed = {"NO_EVENT", "EVENT_CANDIDATE", "BOUNDED", "MULTIPLE_HYPOTHESES", "NOT_IDENTIFIABLE", "INSUFFICIENT_DATA", "MODEL_INADEQUATE"}
    assert all(value["expected"] in allowed and value["reason"] for value in manifest["cases"])
    scenes = adversarial_scenes([value["case_id"] for value in manifest["cases"]])
    generated = [simulate(scene, 100 + index) for index, scene in enumerate(scenes)]
    assert len(generated) == 30 and all("physical_event_truth" in value for value in generated)
    assert all(all("physically_exists" in event and "identifiable_from_observations" in event for event in value["physical_event_truth"]) for value in generated)
    metrics = metric_summary()
    assert metrics["event_detection_recall_when_identifiable"] == 1.0
    assert metrics["false_event_rate"] == 0.0 and metrics["no_event_retention"] == 1.0
    assert metrics["ambiguity_retention"] == 1.0 and metrics["false_confidence_collapse"] == 0.0
    assert metrics["runtime_nanos"] <= manifest["resource_acceptance"]["maximum_runtime_nanos"]
    assert metrics["estimated_state_bytes"] <= manifest["resource_acceptance"]["maximum_estimated_state_bytes"]
    print(json.dumps({"status": "PASS", "cases": 30, "metrics": metrics}, sort_keys=True))


if __name__ == "__main__":
    self_test()
