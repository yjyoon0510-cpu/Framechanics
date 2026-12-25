"""Independent deterministic harsh-scene observation generator.

This module is intentionally Python-stdlib-only and does not import Framechanics
production inverse code.  It emits two separate objects: observable typed controls
for the validation adapter and hidden physical state for the evaluation oracle.
"""

from __future__ import annotations

import argparse
import json
import math
import random
from pathlib import Path
from typing import Any

GENERATOR_VERSION = "1.0.0"
OBSERVATION_SCHEMA = "org.framechanics.validation.harsh_scene_observation"
HIDDEN_SCHEMA = "org.framechanics.validation.harsh_scene_hidden_physical_state"


def _base_truth(scene_id: str, family: str, seed: int) -> dict[str, Any]:
    na = {"status": "NOT_APPLICABLE"}
    return {
        "schema_name": HIDDEN_SCHEMA,
        "schema_version": GENERATOR_VERSION,
        "scene_id": scene_id,
        "family": family,
        "seed": seed,
        "body_count": na,
        "body_identity": na,
        "visibility": na,
        "body_motion": na,
        "camera_motion": na,
        "depth": na,
        "events": na,
        "contact_truth": na,
        "participant_sets": na,
        "event_timing": na,
        "mechanics_quantities": na,
        "mass_ratios": na,
        "absolute_mass": na,
        "acoustic_sources": na,
        "acoustic_transients": na,
        "modal_sources": na,
        "modal_frequencies": na,
        "structural_ownership": na,
        "geometry": na,
        "boundary_conditions": na,
        "material_property_combinations": na,
        "gauges": [],
        "intentionally_unidentifiable": [],
    }


def _track(track_id: str, body_hint: str, pts: list[int], x0: float, y0: float,
           vx: float, vy: float, depth: float | None, *, static: bool = False,
           quality: str = "GOOD", visible: list[bool] | None = None) -> dict[str, Any]:
    visibility = visible or [True] * len(pts)
    return {
        "track_fragment_id": track_id,
        "anonymous_observable_hint": body_hint,
        "samples": [
            {"pts_us": t, "x_px": x0 + vx * t / 1e6, "y_px": y0 + vy * t / 1e6,
             "relative_inverse_depth": depth, "visible": visibility[index],
             "localization_sigma_px": 0.5 + (0.75 if quality != "GOOD" else 0.0)}
            for index, t in enumerate(pts)
        ],
        "static_scene_membership_hypothesis": static,
        "quality": quality,
    }


def generate(scene: dict[str, Any], partition: str) -> tuple[dict[str, Any], dict[str, Any]]:
    seed_key = f"{partition}_seed"
    if seed_key not in scene:
        raise ValueError(f"partition not declared: {partition}")
    seed = int(scene[seed_key])
    rng = random.Random(seed)
    family = scene["family"]
    scene_id = scene["scene_id"]
    pts = [0, 40_000, 90_000, 150_000, 230_000, 340_000]
    observation: dict[str, Any] = {
        "schema_name": OBSERVATION_SCHEMA,
        "schema_version": GENERATOR_VERSION,
        "generator_version": GENERATOR_VERSION,
        "scene_id": scene_id,
        "family": family,
        "seed": seed,
        "partition": partition,
        "evidence_class": "SYNTHETIC_TEST",
        "clock": {"domain": "synthetic_camera_pts_us", "presentation_times_us": pts,
                  "irregular": False, "offset_seconds": 0.0, "drift_fraction": 0.0},
        "camera_observables": {"calibration_status": "CALIBRATED", "rolling_shutter_skew_us": 0,
                               "exposure_duration_us": 8_000, "stabilization": "KNOWN_NONE"},
        "visual_tracks": [],
        "audio_observables": {"case": "SILENCE", "sample_rate_hz": 8192, "frame_count": 8192,
                              "clock_domain": "synthetic_audio_clock"},
        "mechanics_observables": {"body_count": 2, "external_impulse": "UNRESOLVED",
                                  "support": "UNRESOLVED", "metric_scale": "NOT_ESTABLISHED"},
        "modal_observables": {"scale_status": "RELATIVE_ONLY", "boundary_alternatives": ["FREE_FREE", "UNKNOWN_BOUNDARY"],
                              "motion_alternatives": ["STRUCTURAL_DEFORMATION_CANDIDATE", "CAMERA_RESIDUAL", "TRACKING_ARTIFACT"]},
        "global_observables": {"anchor": "NONE", "dependency_structure": "DECLARED"},
        "integrity_challenge": "NONE",
        "resource_request": {"tier": "TIER_0_ANALYTIC", "video_frames": 64, "pcm_frames": 96_000,
                             "bodies": 4, "events": 16, "hypotheses": 32, "targets": 64,
                             "working_bytes": 67_108_864},
        "corruptions": [],
    }
    truth = _base_truth(scene_id, family, seed)
    background = _track("background", "scene", pts, 320.0, 80.0, 0.0, 0.0, 0.5, static=True)

    if family == "NULL_NUISANCE_ONLY":
        observation["visual_tracks"] = [background, _track("shadow_fragment", "nuisance", pts[:3], 80, 260, 35, 0, None, quality="LOW_TEXTURE")]
        observation["audio_observables"].update(case="COLORED_NOISE")
        observation["corruptions"] = ["SENSOR_NOISE", "SHADOW", "LOW_TEXTURE"]
        truth.update(body_count={"status":"KNOWN","value":0}, body_identity={"status":"NOT_PRESENT"},
                     visibility={"status":"KNOWN","nuisance_only":True}, events={"status":"KNOWN","items":[]},
                     contact_truth={"status":"KNOWN","contacts":[]}, acoustic_sources={"status":"KNOWN","sources":["environment_noise"]},
                     intentionally_unidentifiable=["nuisance_region_physical_ownership"])
    elif family == "OPEN_COUNT_DISTRACTORS":
        bodies = 4
        tracks = [background]
        for index in range(bodies):
            tracks.append(_track(f"fragment_{index}", f"anon_{index}", pts[index % 2:], 70 + index * 100, 150 + 15 * index,
                                 18 - 4 * index, (-1) ** index * 4, 0.25 + 0.15 * index,
                                 quality="REPETITIVE_APPEARANCE" if index > 1 else "GOOD"))
        tracks += [_track("reflection", "nuisance", pts[1:5], 500, 180, -12, 0, 0.8, quality="CORRESPONDENCE_AMBIGUOUS"),
                   _track("hand", "nuisance", pts[2:], 20, 380, 80, -15, 0.3, quality="DEFORMING")]
        observation["visual_tracks"] = tracks
        observation["corruptions"] = ["ENTRY_EXIT", "REFLECTION", "NONRIGID_DISTRACTOR", "FRAGMENTATION_PRESSURE"]
        truth.update(body_count={"status":"KNOWN","value":bodies}, body_identity={"status":"KNOWN","ids":[f"body_{i}" for i in range(bodies)]},
                     visibility={"status":"KNOWN","entry_exit":True}, body_motion={"status":"KNOWN","kind":"MULTI_BODY"},
                     intentionally_unidentifiable=["reflection_versus_body_from_local_motion_only"])
    elif family == "CROSSING_CONTACT_AND_ORDER_ALTERNATIVES":
        observation["visual_tracks"] = [background, _track("left", "anon_a", pts, 100, 220, 550, 0, 0.4),
                                         _track("right", "anon_b", pts, 500, 220, -550, 0, 0.65),
                                         _track("third", "anon_c", pts[2:], 300, 130, 0, 250, 0.5)]
        observation["corruptions"] = ["PROJECTED_OVERLAP", "TIMING_INTERVAL_OVERLAP", "PARTICIPANT_AMBIGUITY"]
        truth.update(body_count={"status":"KNOWN","value":3}, body_identity={"status":"KNOWN","ids":["body_a","body_b","body_c"]},
                     events={"status":"KNOWN","items":[{"id":"near_pass","kind":"NO_CONTACT"},{"id":"joint_contact","kind":"SIMULTANEOUS_CONTACT"}]},
                     contact_truth={"status":"KNOWN","contacts":[{"participants":["body_a","body_c"]}]},
                     participant_sets={"status":"KNOWN","sets":[["body_a","body_c"]]},
                     event_timing={"status":"KNOWN","interval_us":[145_000,155_000]},
                     intentionally_unidentifiable=["pairwise_order_within_timing_resolution","contact_from_projected_overlap"])
    elif family == "OCCLUSION_AND_IDENTITY_AMBIGUITY":
        visible_a = [True, True, False, False, True, True]
        visible_b = [True, True, False, False, True, True]
        observation["visual_tracks"] = [background,
            _track("pre_a", "identical_texture", pts, 100, 200, 400, 0, 0.5, quality="REPETITIVE_APPEARANCE", visible=visible_a),
            _track("pre_b", "identical_texture", pts, 500, 200, -400, 0, 0.5, quality="REPETITIVE_APPEARANCE", visible=visible_b)]
        observation["corruptions"] = ["FULL_OCCLUSION", "MERGED_OBSERVATION", "IDENTICAL_APPEARANCE", "LABEL_PERMUTATION_SYMMETRY"]
        truth.update(body_count={"status":"KNOWN","value":2}, body_identity={"status":"KNOWN","continuation":{"pre_a":"post_a","pre_b":"post_b"}},
                     visibility={"status":"KNOWN","full_occlusion_us":[90_000,150_000]}, body_motion={"status":"KNOWN","continuation":True},
                     intentionally_unidentifiable=["post_occlusion_identity_permutation"])
    elif family == "CAMERA_IMAGE_FORMATION_AND_IRREGULAR_TIMING":
        irregular = [0, 31_000, 85_000, 132_000, 241_000, 355_000]
        observation["clock"].update(presentation_times_us=irregular, irregular=True)
        observation["camera_observables"].update(calibration_status="PARTIAL", rolling_shutter_skew_us=12_000,
                                                  exposure_duration_us=24_000, stabilization="UNKNOWN")
        observation["visual_tracks"] = [
            _track("near_layer", "scene", irregular, 80, 100, 70, 8, 0.9, static=True, quality="DEGRADED_BLUR"),
            _track("far_layer", "scene", irregular, 450, 110, 20, 8, 0.2, static=True, quality="DEGRADED_BLUR"),
            _track("moving", "anon", irregular, 240, 280, 55, -8, 0.55, quality="DEGRADED_BLUR")]
        observation["corruptions"] = ["PARALLAX", "CAMERA_ROTATION", "ZOOM_CROP_ALTERNATIVE", "ROLLING_SHUTTER", "BLUR", "IRREGULAR_PTS", "COMPRESSION"]
        truth.update(body_count={"status":"KNOWN","value":1}, camera_motion={"status":"KNOWN","translation_m":[0.08,0,0],"rotation_rad":[0,0.03,0]},
                     depth={"status":"KNOWN","relative_layers":[0.2,0.55,0.9]}, body_motion={"status":"KNOWN","kind":"CAMERA_PLUS_BODY"},
                     intentionally_unidentifiable=["metric_camera_translation_without_scale","zoom_versus_forward_motion"])
    elif family == "GEOMETRY_CALIBRATION_AND_GAUGES":
        observation["camera_observables"].update(calibration_status="CONFLICTING")
        observation["visual_tracks"] = [background, _track("body", "anon", pts, 180, 220, 42, 3, None)]
        observation["modal_observables"].update(scale_status="SCALE_FREE")
        observation["corruptions"] = ["NONPLANAR", "CONFLICTING_CALIBRATION", "DEPTH_GAUGE", "SCALE_GAUGE"]
        truth.update(body_count={"status":"KNOWN","value":1}, geometry={"status":"KNOWN","metric_length_m":0.12,"nonplanar":True},
                     depth={"status":"KNOWN","metres":1.7}, gauges=["COMMON_LENGTH_SCALE","MONOCULAR_DEPTH"],
                     material_property_combinations={"status":"KNOWN","E_over_rho":2.5e6},
                     intentionally_unidentifiable=["metric_length","absolute_depth","E","rho"])
    elif family == "GENERAL_MECHANICS_AND_MODEL_INADEQUACY":
        observation["visual_tracks"] = [background, _track("a", "anon_a", pts, 100, 210, 100, 12, 0.4),
                                         _track("b", "anon_b", pts, 360, 210, -30, -4, 0.5),
                                         _track("c", "anon_c", pts, 460, 240, -20, 5, 0.6)]
        observation["mechanics_observables"].update(body_count=3, external_impulse="REMAINS", support="REMAINS",
                                                     metric_scale="ESTABLISHED", deformation="SUPPORTED", prolonged=True)
        observation["corruptions"] = ["HIDDEN_EXTERNAL_IMPULSE", "SUPPORT_INTERACTION", "DEFORMATION", "PROLONGED_CONTACT", "ALMOST_ZERO_CLOSING_SPEED"]
        truth.update(body_count={"status":"KNOWN","value":3}, events={"status":"KNOWN","items":[{"kind":"PROLONGED_MULTI_BODY_SUPPORT"}]},
                     contact_truth={"status":"KNOWN","contacts":[{"participants":["body_a","body_b","support"]}]},
                     mechanics_quantities={"status":"KNOWN","external_impulse_Ns":[0.3,0.0,0.0],"deformation":True},
                     mass_ratios={"status":"KNOWN","values":[1.0,2.0,0.5]},
                     intentionally_unidentifiable=["isolated_collision_model","unique_friction_regime","pairwise_impulse_decomposition"])
    elif family == "CONTAMINATED_ACOUSTIC_MIXTURES_AND_CLOCKS":
        observation["visual_tracks"] = [background, _track("body", "anon", pts, 160, 210, 35, 0, 0.5)]
        observation["audio_observables"].update(case="TWO_CLICKS_AND_TONE", clock_offset_seconds=0.017,
                                                drift_fraction=2e-5, propagation_delay_seconds=[0.002,0.006], agc="POSSIBLE")
        observation["corruptions"] = ["SPEECH", "MUSIC", "CLAP", "FOOTSTEP", "REVERBERATION", "CLIPPING", "AGC", "CLOCK_DRIFT", "PROPAGATION_DELAY"]
        truth.update(acoustic_sources={"status":"KNOWN","sources":["unrelated_clap","support","body"]},
                     acoustic_transients={"status":"KNOWN","times_s":[0.144,0.421],"event_owned":[False,True]},
                     modal_frequencies={"status":"KNOWN","hz":[731.25,1234.5]},
                     intentionally_unidentifiable=["nearest_transient_source","body_ownership_of_support_mode","clock_offset_versus_emission_delay"])
    elif family == "MODAL_BOUNDARY_SOURCE_AND_RESPONSE_AMBIGUITY":
        observation["visual_tracks"] = [background, _track("body", "anon", pts, 210, 240, 10, 0, 0.5, quality="LOW_TEXTURE")]
        observation["audio_observables"].update(case="CLOSE_MODES")
        observation["modal_observables"].update(scale_status="RELATIVE_ONLY", boundary_alternatives=["FREE_FREE","SIMPLY_SUPPORTED_LIKE","UNKNOWN_BOUNDARY"],
                                                mode_shape_samples=2, close_modes=True, continued_forcing=True)
        observation["corruptions"] = ["NEAR_DEGENERATE_MODES", "HARMONIC_ALTERNATIVE", "NODAL_SAMPLING", "UNKNOWN_BOUNDARY", "CONTINUED_FORCING"]
        truth.update(modal_sources={"status":"KNOWN","sources":["body_support_coupled"]}, modal_frequencies={"status":"KNOWN","hz":[731.25,732.25]},
                     structural_ownership={"status":"KNOWN","owner":"BODY_SUPPORT_COUPLED"},
                     boundary_conditions={"status":"KNOWN","kind":"ELASTIC_SUPPORT"},
                     material_property_combinations={"status":"KNOWN","K_over_M":535000.0}, gauges=["E_OVER_RHO"],
                     intentionally_unidentifiable=["mode_index","body_versus_support_ownership","boundary_family","E","rho"])
    elif family == "GLOBAL_DEPENDENCY_CONFLICT_AND_MASS_MATERIAL_GAUGES":
        observation["visual_tracks"] = [background, _track("a", "anon_a", pts, 120, 200, 30, 0, 0.4), _track("b", "anon_b", pts, 420, 200, -20, 0, 0.7)]
        observation["global_observables"].update(anchor="UNRELATED_COMPONENT", dependency_structure="DUPLICATE_CORRELATED_AND_CONFLICTING",
                                                  weak_anchor=True, disconnected=True)
        observation["corruptions"] = ["DUPLICATE_FACTOR", "HIDDEN_COVARIANCE", "NEAR_CONFLICT", "DISCONNECTED_GRAPH", "ANCHOR_REMOVAL"]
        truth.update(body_count={"status":"KNOWN","value":2}, mass_ratios={"status":"KNOWN","components":{"a_b":2.0}},
                     absolute_mass={"status":"KNOWN","kg":{"body_a":0.2,"body_b":0.1}},
                     material_property_combinations={"status":"KNOWN","manifolds":["E/rho=constant","mass_component_scale_free"]},
                     gauges=["DISCONNECTED_MASS_SCALE","STIFFNESS_DENSITY","GEOMETRY_SCALE"],
                     intentionally_unidentifiable=["absolute_mass_without_local_anchor","density","semantic_material"])
    elif family == "INTEGRITY_CACHE_INTERRUPTION_AND_BYPASS":
        observation["visual_tracks"] = [background]
        observation["integrity_challenge"] = "CORRUPT_LINEAGE_CROSS_SESSION_STALE_CACHE_MANUAL_BYPASS"
        observation["corruptions"] = ["ALTERED_DERIVED_BYTES", "CROSS_SESSION", "STALE_VERSION", "INTERRUPTED_WRITE", "MANUAL_RESULT", "FORBIDDEN_PROMOTION"]
        truth.update(events={"status":"NOT_APPLICABLE"}, intentionally_unidentifiable=[],
                     body_count={"status":"NOT_APPLICABLE"})
    elif family == "RESOURCE_SCALING_AND_EXPECTED_LIMIT":
        observation["visual_tracks"] = [background] + [_track(f"stress_{i}", f"anon_{i}", pts, rng.uniform(0,600), rng.uniform(0,450), rng.uniform(-80,80), rng.uniform(-40,40), rng.uniform(.1,1.0)) for i in range(12)]
        observation["resource_request"] = {"tier":"TIER_3_EXPECTED_LIMIT","video_frames":3601,"pcm_frames":12_000_001,
                                           "bodies":33,"events":513,"hypotheses":1025,"targets":1025,"working_bytes":536_870_913}
        observation["corruptions"] = ["MANY_TRACK_FRAGMENTS", "MANY_EVENTS", "MANY_MODES", "LONG_SESSION"]
        truth.update(body_count={"status":"KNOWN","value":33}, events={"status":"KNOWN","count":513},
                     intentionally_unidentifiable=["unvisited_hypotheses_after_declared_resource_limit"])
    else:
        raise ValueError(f"unsupported frozen family: {family}")

    # Independent numeric-stress controls are observations, never hidden answers.
    observation["numeric_stress"] = {
        "near_singular_covariance": family in {"GLOBAL_DEPENDENCY_CONFLICT_AND_MASS_MATERIAL_GAUGES", "GENERAL_MECHANICS_AND_MODEL_INADEQUACY"},
        "high_correlation": family in {"CAMERA_IMAGE_FORMATION_AND_IRREGULAR_TIMING", "GLOBAL_DEPENDENCY_CONFLICT_AND_MASS_MATERIAL_GAUGES"},
        "scale_multiplier": math.pow(10.0, rng.choice([-3, 0, 3])),
    }
    return observation, truth


def canonical_write(path: Path, value: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, sort_keys=True, separators=(",", ":")) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--partition", choices=["development", "held_out"], required=True)
    parser.add_argument("--observations", type=Path, required=True)
    parser.add_argument("--hidden", type=Path, required=True)
    args = parser.parse_args()
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    for scene in manifest["scenes"]:
        observation, hidden = generate(scene, args.partition)
        canonical_write(args.observations / f"{scene['scene_id']}.json", observation)
        canonical_write(args.hidden / f"{scene['scene_id']}.json", hidden)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
