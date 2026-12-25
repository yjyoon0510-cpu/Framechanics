"""Exact monocular ambiguity between static parallax and object motion.

For a translating pinhole camera, a planar textured foreground at depth Zf
can be static, or can sit at another depth Zb and move with the camera by
C(t) * (1 - Zb/Zf). Scaling its physical dimensions by Zb/Zf preserves the
same projected silhouette and texture. Both worlds yield identical images
and timestamps, even if C(t) is known, until independent depth/size/dynamic
evidence constrains the gauge. This is an analytic reference, not an app model.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np


@dataclass(frozen=True)
class AmbiguityCase:
    focal_length_px: float
    near_depth_m: float
    far_depth_m: float
    camera_positions_m: tuple[float, ...]
    foreground_world_x_m: tuple[float, ...]
    background_world_x_m: tuple[float, ...]


def project(x_world_m: np.ndarray, camera_x_m: float, depth_m: float,
            focal_length_px: float) -> np.ndarray:
    if depth_m <= 0 or focal_length_px <= 0:
        raise ValueError("Positive depth and focal length are required")
    return focal_length_px * (x_world_m - camera_x_m) / depth_m


def equivalent_worlds(case: AmbiguityCase) -> dict:
    if not (0 < case.near_depth_m < case.far_depth_m):
        raise ValueError("Expected distinct positive foreground and background depths")
    if not case.camera_positions_m or not case.foreground_world_x_m:
        raise ValueError("Observed camera times and foreground points are required")
    near_points = np.asarray(case.foreground_world_x_m, dtype=float)
    far_background = np.asarray(case.background_world_x_m, dtype=float)
    depth_ratio = case.far_depth_m / case.near_depth_m
    alternative_initial_points = near_points * depth_ratio
    static_near_pixels = []
    moving_far_pixels = []
    background_pixels = []
    alternative_object_translation_m = []
    for camera_x in case.camera_positions_m:
        translation = camera_x * (1.0 - depth_ratio)
        static_near_pixels.append(project(near_points, camera_x,
                                          case.near_depth_m, case.focal_length_px))
        moving_far_pixels.append(project(alternative_initial_points + translation,
                                          camera_x, case.far_depth_m, case.focal_length_px))
        background_pixels.append(project(far_background, camera_x,
                                          case.far_depth_m, case.focal_length_px))
        alternative_object_translation_m.append(translation)
    return {
        "static_near_foreground_pixels": np.asarray(static_near_pixels),
        "moving_far_foreground_pixels": np.asarray(moving_far_pixels),
        "shared_background_pixels": np.asarray(background_pixels),
        "moving_far_object_translation_m": np.asarray(alternative_object_translation_m),
        "physical_foreground_size_ratio_far_to_near": depth_ratio,
        "identifiability": "STATIC_PARALLAX_VERSUS_MOVING_FAR_OBJECT_NOT_IDENTIFIABLE",
    }
