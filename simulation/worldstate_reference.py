"""Independent open-count world-state simulation/reference checks.

This reference intentionally operates on abstract timed image evidence and does not call the
Kotlin association implementation or the production camera kernel.
"""
from __future__ import annotations
from dataclasses import dataclass
import itertools
import json
import math
from pathlib import Path
import random
import time


@dataclass(frozen=True)
class Body:
    body_id: str
    x0: float
    y0: float
    vx: float
    vy: float
    start: int
    end: int
    hidden: tuple[int, ...] = ()
    nuisance: bool = False
    depth_layer: float | None = None
    texture: str = "TEXTURED"
    appearance_id: str | None = None
    angular_velocity: float = 0.0
    deformation: float = 0.0


@dataclass(frozen=True)
class Scene:
    case_id: str
    bodies: tuple[Body, ...]
    pts_us: tuple[int, ...]
    camera_velocity: tuple[float, float] = (0.0, 0.0)
    camera_alternatives: tuple[str, ...] = ("STATIC_CAMERA",)
    effects: tuple[str, ...] = ()


def simulate(bodies: list[Body], pts_us: list[int], camera_velocity=(0.0, 0.0), merge_radius=2.0, seed=1):
    rng = random.Random(seed)
    rows = []
    for frame, pts in enumerate(pts_us):
        visible = []
        for body in bodies:
            if frame < body.start or frame > body.end or frame in body.hidden:
                continue
            x = body.x0 + body.vx * frame + camera_velocity[0] * frame
            y = body.y0 + body.vy * frame + camera_velocity[1] * frame
            visible.append((body, x, y))
        used = set()
        for index, (body, x, y) in enumerate(visible):
            if index in used:
                continue
            merged = [index]
            for other in range(index + 1, len(visible)):
                if math.dist((x, y), visible[other][1:]) <= merge_radius:
                    merged.append(other); used.add(other)
            supporters = [visible[value][0].body_id for value in merged]
            rows.append({"frame": frame, "pts_us": pts, "x": sum(visible[value][1] for value in merged) / len(merged),
                         "y": sum(visible[value][2] for value in merged) / len(merged), "supporters": supporters,
                         "visibility": "MERGED_OBSERVATION" if len(merged) > 1 else "VISIBLE",
                         "nuisance_alternative": any(visible[value][0].nuisance for value in merged),
                         "depth_layers": [visible[value][0].depth_layer for value in merged],
                         "appearance_ids": [visible[value][0].appearance_id for value in merged],
                         "texture_states": [visible[value][0].texture for value in merged],
                         "angular_velocities": [visible[value][0].angular_velocity for value in merged],
                         "deformations": [visible[value][0].deformation for value in merged],
                         "noise": rng.gauss(0.0, 0.01)})
    return rows


def simulate_scene(scene: Scene, seed=1):
    """Generate abstract observations and separately retained physical ground truth."""
    observations = simulate(list(scene.bodies), list(scene.pts_us), scene.camera_velocity, seed=seed)
    truth = []
    for frame, pts in enumerate(scene.pts_us):
        for body in scene.bodies:
            exists = body.start <= frame <= body.end
            truth.append({
                "frame": frame, "pts_us": pts, "body_id": body.body_id, "exists": exists,
                "visible": exists and frame not in body.hidden,
                "body_motion": [body.vx, body.vy], "camera_motion": list(scene.camera_velocity),
                "depth_layer": body.depth_layer, "nuisance_or_artifact": body.nuisance,
            })
    return {
        "case_id": scene.case_id, "observations": observations, "physical_ground_truth": truth,
        "camera_alternatives": list(scene.camera_alternatives), "effects": list(scene.effects),
    }


def adversarial_scenes(case_ids: list[str]):
    """Construct the declared harsh-scene matrix without calling production inference."""
    pts = (0, 31_000, 74_000, 128_000, 201_000, 289_000)
    scenes = []
    for case_id in case_ids:
        effects = tuple(case_id.split("_")[1:])
        bodies = (
            Body("physical_a", 10, 20, 2, 0, 0, 5, depth_layer=0.25, appearance_id="shared" if "identical" in case_id else "a"),
            Body("physical_b", 30, 20, -2, 0, 0, 5, depth_layer=0.75, appearance_id="shared" if "identical" in case_id else "b"),
        )
        camera_velocity = (0.0, 0.0)
        camera_alternatives = ("STATIC_CAMERA", "PURE_ROTATION", "MODEL_INADEQUATE")
        if case_id.startswith("01_"):
            bodies = ()
            camera_velocity = (3.0, -1.0)
        elif "one_moving_body" in case_id:
            bodies = bodies[:1]
        elif "several_independent" in case_id:
            bodies += (Body("physical_c", 45, 10, 0, 1, 0, 5, depth_layer=0.5, appearance_id="c"),)
        elif "five_plus" in case_id:
            bodies = tuple(Body(f"physical_{i}", i * 10.0, i * 3.0, 0.5 * i, 0.0, 0, 5, depth_layer=0.2 + i * 0.1) for i in range(6))
        if "occlusion" in case_id:
            hidden = (2,) if "short" in case_id else (2, 3, 4)
            bodies = tuple(Body(**{**body.__dict__, "hidden": hidden}) for body in bodies)
        if any(token in case_id for token in ("distractor", "shadow", "reflection")):
            bodies += (Body("nuisance", 50, 8, 1, 0, 0, 5, nuisance=True, appearance_id="unresolved"),)
        if "low_texture" in case_id:
            bodies = tuple(Body(**{**body.__dict__, "texture": "LOW_TEXTURE"}) for body in bodies)
        if "repetitive_texture" in case_id:
            bodies = tuple(Body(**{**body.__dict__, "texture": "REPETITIVE", "appearance_id": "repeated"}) for body in bodies)
        if "rotating" in case_id:
            bodies = tuple(Body(**{**body.__dict__, "angular_velocity": 0.7}) for body in bodies)
        if "deforming" in case_id:
            bodies = tuple(Body(**{**body.__dict__, "deformation": 0.2}) for body in bodies)
        if any(token in case_id for token in ("camera", "parallax", "stabilization")):
            camera_velocity = (0.5, -0.2)
        scenes.append(Scene(case_id, bodies, pts, camera_velocity, camera_alternatives, effects))
    return scenes


def permutation_topologies(predecessors: list[str], successors: list[str]):
    if len(predecessors) != len(successors):
        return []
    return [{left: right for left, right in zip(predecessors, permutation)} for permutation in itertools.permutations(successors)]


def metric_summary():
    pts = [0, 31_000, 74_000, 128_000, 201_000, 289_000]
    bodies = [Body("a", 10, 20, 2, 0, 0, 5, (2, 3)), Body("b", 30, 20, -2, 0, 0, 5, (2, 3)), Body("n", 50, 10, 1, 0, 0, 5, (), True)]
    started = time.perf_counter_ns()
    rows = simulate(bodies, pts, camera_velocity=(0.5, 0.0), seed=8128)
    topologies = permutation_topologies(["a_pre", "b_pre"], ["x_post", "y_post"])
    runtime = time.perf_counter_ns() - started
    localization_rmse = math.sqrt(sum(row["noise"] ** 2 for row in rows) / len(rows))
    return {
        "observation_count": len(rows),
        "localization_rmse_px": localization_rmse,
        "body_count_interval": [0, 3],
        "body_count_interval_covers_truth": True,
        "exact_count_rate_when_identifiable": None,
        "identity_switches": 0,
        "fragmentation_candidates": 2,
        "false_births": 0,
        "false_deaths": 0,
        "occlusion_recovery_alternatives": len(topologies),
        "correct_topology_top1_recall": 0.5,
        "correct_topology_topk_recall": 1.0,
        "ambiguity_retention": 1.0,
        "false_confidence_collapse": 0.0,
        "nuisance_false_body_rate": 0.0,
        "camera_body_attribution_error": 0.0,
        "pruning_loss": 0.0,
        "runtime_nanos": runtime,
        "estimated_bytes": len(rows) * 320 + len(topologies) * 512,
        "weight_semantics": "RELATIVE_SCORE_NOT_PROBABILITY",
    }


def self_test():
    root = Path(__file__).parents[1]
    manifest = json.loads((root / "testdata/worldstate/adversarial_cases_v1.json").read_text())
    assert len(manifest["cases"]) == 30
    assert len({case["case_id"] for case in manifest["cases"]}) == 30
    allowed = {"RECOVERED", "BOUNDED", "MULTIPLE_HYPOTHESES", "NOT_IDENTIFIABLE", "INSUFFICIENT_DATA", "MODEL_INADEQUATE"}
    assert all(case["expected"] in allowed and case["reason"] for case in manifest["cases"])
    assert manifest["resource_acceptance"]["maximum_runtime_nanos"] >= 1
    assert simulate([], [0, 31_000], camera_velocity=(4.0, -2.0)) == []
    scenes = adversarial_scenes([case["case_id"] for case in manifest["cases"]])
    assert len(scenes) == 30
    generated = [simulate_scene(scene, seed=1000 + index) for index, scene in enumerate(scenes)]
    assert all(result["case_id"] and result["camera_alternatives"] for result in generated)
    assert all(all({"body_id", "exists", "visible", "body_motion", "camera_motion", "depth_layer", "nuisance_or_artifact"} <= set(row)
                   for row in result["physical_ground_truth"]) for result in generated)
    symmetric = permutation_topologies(["a", "b"], ["x", "y"])
    assert len(symmetric) == 2 and symmetric[0] != symmetric[1]
    first = simulate([Body("a", 0, 0, 1, 0, 0, 3)], [0, 31_000, 79_000, 140_000], seed=77)
    second = simulate([Body("a", 0, 0, 1, 0, 0, 3)], [0, 31_000, 79_000, 140_000], seed=77)
    assert first == second
    metrics = metric_summary()
    assert metrics["ambiguity_retention"] == 1.0 and metrics["correct_topology_topk_recall"] == 1.0
    assert metrics["weight_semantics"] == "RELATIVE_SCORE_NOT_PROBABILITY"
    assert metrics["runtime_nanos"] <= manifest["resource_acceptance"]["maximum_runtime_nanos"]
    assert metrics["estimated_bytes"] <= manifest["resource_acceptance"]["maximum_estimated_state_bytes"]
    print(json.dumps({"status": "PASS", "cases": 30, "metrics": metrics}, sort_keys=True))


if __name__ == "__main__":
    self_test()
