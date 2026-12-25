#!/usr/bin/env python3
"""Independent analytic camera/image-formation reference for fixed fixtures."""

from __future__ import annotations

import json
import math
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "testdata" / "camera" / "reference_cases_v1.json"


def mat_vec(matrix, vector):
    return [sum(matrix[r][c] * vector[c] for c in range(3)) for r in range(3)]


def rotation_from_vector(vector):
    angle = math.sqrt(sum(value * value for value in vector))
    if angle == 0.0:
        return [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]]
    x, y, z = [value / angle for value in vector]
    c, s, q = math.cos(angle), math.sin(angle), 1.0 - math.cos(angle)
    return [
        [c + x*x*q, x*y*q - z*s, x*z*q + y*s],
        [y*x*q + z*s, c + y*y*q, y*z*q - x*s],
        [z*x*q - y*s, z*y*q + x*s, c + z*z*q],
    ]


def project(point, time, camera_velocity, angular_velocity, intrinsics):
    centered = [point[i] - time * camera_velocity[i] for i in range(3)]
    camera = mat_vec(rotation_from_vector([time * value for value in angular_velocity]), centered)
    assert camera[2] > 0.0
    return [intrinsics["fx_px"] * camera[0] / camera[2] + intrinsics["cx_px"], intrinsics["fy_px"] * camera[1] / camera[2] + intrinsics["cy_px"]]


def close_vector(actual, expected, tolerance=1e-10):
    assert len(actual) == len(expected)
    assert all(math.isclose(a, e, rel_tol=0.0, abs_tol=tolerance) for a, e in zip(actual, expected)), (actual, expected)


def main():
    data = json.loads(FIXTURE.read_text(encoding="utf-8"))
    results = []
    for case in data["projection_cases"]:
        pixel = project(case["world_point"], case["time_seconds"], case["camera_velocity"], case["angular_velocity"], data["intrinsics"])
        close_vector(pixel, case["expected_pixel"])
        results.append({"case_id": case["case_id"], "pixel": pixel})
    rolling = data["rolling_shutter_case"]
    row_start = rolling["exposure_start_us"] + rolling["row"] / (rolling["active_rows"] - 1) * rolling["rolling_shutter_skew_us"]
    interval = [row_start / 1e6, (row_start + rolling["exposure_duration_us"]) / 1e6]
    close_vector(interval, rolling["expected_interval_seconds"], 1e-12)
    exposure = data["finite_exposure_case"]
    start_pixel = project(exposure["world_point"], exposure["interval_seconds"][0], exposure["camera_velocity"], [0.0, 0.0, 0.0], data["intrinsics"])
    end_pixel = project(exposure["world_point"], exposure["interval_seconds"][1], exposure["camera_velocity"], [0.0, 0.0, 0.0], data["intrinsics"])
    centroid = [(start_pixel[i] + end_pixel[i]) / 2.0 for i in range(2)]
    extent = math.hypot(end_pixel[0] - start_pixel[0], end_pixel[1] - start_pixel[1])
    close_vector(centroid, exposure["expected_centroid_pixel"])
    assert math.isclose(extent, exposure["expected_blur_extent_px"], rel_tol=0.0, abs_tol=1e-10)
    print(json.dumps({"status": "PASS", "projection_cases": results, "rolling_interval": interval, "exposure_centroid": centroid, "blur_extent": extent}, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
