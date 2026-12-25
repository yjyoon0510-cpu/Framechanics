"""Independent raw-like camera/scene generator for theory-only validation.

This module intentionally does not import, invoke, or transliterate the Kotlin production
CameraImageFormation implementation.  It uses an independently structured world-to-sample
path, deterministic standard-library RNG, exposure sampling, and corruption stages.  It is
not photorealistic and makes no experimental-validation claim.
"""

from __future__ import annotations

from dataclasses import dataclass, field
from hashlib import sha256
import json
import math
from pathlib import Path
import random
from typing import Iterable, Optional


@dataclass(frozen=True)
class ScenePoint:
    point_id: str
    xyz: tuple[float, float, float]
    layer_id: str
    object_velocity: tuple[float, float, float] = (0.0, 0.0, 0.0)
    visible_interval: tuple[float, float] = (-math.inf, math.inf)
    contrast: float = 1.0


@dataclass(frozen=True)
class CameraTrajectory:
    center0: tuple[float, float, float]
    velocity: tuple[float, float, float]
    acceleration: tuple[float, float, float]
    rotation_rate: tuple[float, float, float]
    shake_amplitude_rad: tuple[float, float, float] = (0.0, 0.0, 0.0)
    shake_hz: float = 0.0


@dataclass(frozen=True)
class ImageModel:
    width: int
    height: int
    fx: float
    fy: float
    cx: float
    cy: float
    distortion: tuple[float, float, float, float, float] = (0.0, 0.0, 0.0, 0.0, 0.0)
    crop: tuple[float, float, float, float] = (0.0, 0.0, 1.0, 1.0)
    orientation_degrees: int = 0
    readout_seconds: float = 0.0
    exposure_seconds: float = 0.0
    stabilization_warp: Optional[tuple[tuple[float, float, float], ...]] = None
    focal_rate_per_second: float = 0.0


@dataclass(frozen=True)
class CorruptionModel:
    localization_sigma_px: float = 0.0
    shared_frame_sigma_px: float = 0.0
    outlier_probability: float = 0.0
    mismatch_probability: float = 0.0
    quantization_step_px: float = 0.0
    compression_step_px: float = 0.0
    feature_loss_probability: float = 0.0
    minimum_contrast: float = 0.0


@dataclass(frozen=True)
class SimulatedObservation:
    point_id: str
    layer_id: str
    presentation_time_seconds: float
    sensor_row: float
    centroid_px: tuple[float, float]
    blur_extent_px: float
    is_mismatch: bool
    covariance_px2: tuple[tuple[float, float], tuple[float, float]]


def _add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def _scale(a, value):
    return tuple(x * value for x in a)


def _cross_matrix(v):
    x, y, z = v
    return ((0.0, -z, y), (z, 0.0, -x), (-y, x, 0.0))


def _mat_mul(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def _mat_vec(a, v):
    return tuple(sum(a[i][j] * v[j] for j in range(3)) for i in range(3))


def _rotation(rotation_vector):
    angle = math.sqrt(sum(value * value for value in rotation_vector))
    identity = ((1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, 1.0))
    if angle == 0.0:
        return identity
    axis = tuple(value / angle for value in rotation_vector)
    k = _cross_matrix(axis)
    kk = _mat_mul(k, k)
    return tuple(tuple(identity[i][j] + math.sin(angle) * k[i][j] + (1.0 - math.cos(angle)) * kk[i][j] for j in range(3)) for i in range(3))


def _camera_state(trajectory: CameraTrajectory, time_seconds: float):
    center = _add(trajectory.center0, _add(_scale(trajectory.velocity, time_seconds), _scale(trajectory.acceleration, 0.5 * time_seconds * time_seconds)))
    shake = tuple(amplitude * math.sin(2.0 * math.pi * trajectory.shake_hz * time_seconds + index) for index, amplitude in enumerate(trajectory.shake_amplitude_rad))
    rotation_vector = _add(_scale(trajectory.rotation_rate, time_seconds), shake)
    return center, _rotation(rotation_vector)


def _distort(x: float, y: float, coefficients):
    k1, k2, p1, p2, k3 = coefficients
    radius2 = x * x + y * y
    radial = 1.0 + k1 * radius2 + k2 * radius2**2 + k3 * radius2**3
    return (
        x * radial + 2.0 * p1 * x * y + p2 * (radius2 + 2.0 * x * x),
        y * radial + p1 * (radius2 + 2.0 * y * y) + 2.0 * p2 * x * y,
    )


def _warp(pixel, homography):
    if homography is None:
        return pixel
    x, y = pixel
    q = _mat_vec(homography, (x, y, 1.0))
    if q[2] == 0.0:
        return None
    return q[0] / q[2], q[1] / q[2]


def _project(point: ScenePoint, trajectory: CameraTrajectory, image: ImageModel, time_seconds: float):
    if not (point.visible_interval[0] <= time_seconds <= point.visible_interval[1]):
        return None
    world = _add(point.xyz, _scale(point.object_velocity, time_seconds))
    center, rotation = _camera_state(trajectory, time_seconds)
    relative = tuple(world[index] - center[index] for index in range(3))
    camera = _mat_vec(rotation, relative)
    if camera[2] <= 0.0:
        return None
    normalized = camera[0] / camera[2], camera[1] / camera[2]
    distorted = _distort(*normalized, image.distortion)
    focal_multiplier = 1.0 + image.focal_rate_per_second * time_seconds
    sensor = image.fx * focal_multiplier * distorted[0] + image.cx, image.fy * focal_multiplier * distorted[1] + image.cy
    left, top, width_fraction, height_fraction = image.crop
    cropped = ((sensor[0] / image.width - left) / width_fraction * image.width, (sensor[1] / image.height - top) / height_fraction * image.height)
    stabilized = _warp(cropped, image.stabilization_warp)
    if stabilized is None:
        return None
    x, y = stabilized
    oriented = {
        0: (x, y),
        90: (image.height - 1.0 - y, x),
        180: (image.width - 1.0 - x, image.height - 1.0 - y),
        270: (y, image.width - 1.0 - x),
    }[image.orientation_degrees]
    return oriented


def simulate(
    scene: Iterable[ScenePoint], trajectory: CameraTrajectory, image: ImageModel,
    presentation_times_seconds: Iterable[float], corruption: CorruptionModel, seed: int,
) -> list[SimulatedObservation]:
    rng = random.Random(seed)
    points = list(scene)
    observations: list[SimulatedObservation] = []
    for presentation_time in presentation_times_seconds:
        shared_noise = (rng.gauss(0.0, corruption.shared_frame_sigma_px), rng.gauss(0.0, corruption.shared_frame_sigma_px))
        for point in points:
            if point.contrast < corruption.minimum_contrast or rng.random() < corruption.feature_loss_probability:
                continue
            preliminary = _project(point, trajectory, image, presentation_time)
            if preliminary is None:
                continue
            row_fraction = min(1.0, max(0.0, preliminary[1] / max(1.0, image.height - 1.0)))
            row_time = presentation_time + row_fraction * image.readout_seconds
            sample_count = 9 if image.exposure_seconds > 0.0 else 1
            sample_times = [row_time + image.exposure_seconds * (index + 0.5) / sample_count for index in range(sample_count)]
            samples = [value for value in (_project(point, trajectory, image, sample_time) for sample_time in sample_times) if value is not None]
            if not samples:
                continue
            centroid = (sum(value[0] for value in samples) / len(samples), sum(value[1] for value in samples) / len(samples))
            blur = max(math.dist(centroid, value) for value in samples) * 2.0
            mismatch = rng.random() < corruption.mismatch_probability
            if mismatch and len(points) > 1:
                replacement = points[(points.index(point) + 1) % len(points)]
                replacement_pixel = _project(replacement, trajectory, image, row_time)
                if replacement_pixel is not None:
                    centroid = replacement_pixel
            if rng.random() < corruption.outlier_probability:
                centroid = (centroid[0] + rng.uniform(-0.25, 0.25) * image.width, centroid[1] + rng.uniform(-0.25, 0.25) * image.height)
            noisy = (centroid[0] + shared_noise[0] + rng.gauss(0.0, corruption.localization_sigma_px), centroid[1] + shared_noise[1] + rng.gauss(0.0, corruption.localization_sigma_px))
            for step in (corruption.quantization_step_px, corruption.compression_step_px):
                if step > 0.0:
                    noisy = tuple(round(value / step) * step for value in noisy)
            variance = corruption.localization_sigma_px**2 + corruption.shared_frame_sigma_px**2
            observations.append(SimulatedObservation(point.point_id, point.layer_id, presentation_time, preliminary[1], noisy, blur, mismatch, ((variance, 0.0), (0.0, variance))))
    return observations


def default_nonplanar_scene() -> list[ScenePoint]:
    return [ScenePoint(f"p{index}", ((index % 4 - 1.5) * 0.6, (index // 4 - 1.0) * 0.5, 3.0 + (index % 3) * 2.0), f"depth_{index % 3}") for index in range(12)]


def deterministic_digest(observations: Iterable[SimulatedObservation]) -> str:
    payload = json.dumps([observation.__dict__ for observation in observations], sort_keys=True, separators=(",", ":"), allow_nan=False)
    return sha256(payload.encode()).hexdigest()


def seeded_translation_coverage(trials: int = 200, seed: int = 73013) -> dict[str, float]:
    """A scalar known-depth linear check; it is not calibration of the full inverse."""
    rng = random.Random(seed)
    truth = 0.4
    inverse_depths = [0.2, 0.35, 0.5, 0.8, 1.0]
    sigma = 0.02
    covered = 0
    errors = []
    predicted_sigma = sigma / math.sqrt(sum(value * value for value in inverse_depths))
    for _ in range(trials):
        observations = [-truth * depth + rng.gauss(0.0, sigma) for depth in inverse_depths]
        estimate = -sum(depth * value for depth, value in zip(inverse_depths, observations)) / sum(depth * depth for depth in inverse_depths)
        errors.append(estimate - truth)
        if abs(estimate - truth) <= 1.959963984540054 * predicted_sigma:
            covered += 1
    return {
        "trials": float(trials),
        "bias": sum(errors) / trials,
        "empirical_rmse": math.sqrt(sum(value * value for value in errors) / trials),
        "predicted_sigma": predicted_sigma,
        "normal_95_percent_coverage": covered / trials,
    }


def seeded_camera_uncertainty_suite(trials: int = 400, seed: int = 104729) -> dict[str, dict[str, float]]:
    """Bounded synthetic checks, not a claim of full camera-posterior calibration."""
    rng = random.Random(seed)

    def correlated_case(depths, independent_sigma, common_sigma, outlier_probability=0.0):
        truth = 0.35
        denominator = sum(value * value for value in depths)
        predicted_variance = independent_sigma**2 / denominator + common_sigma**2 * sum(depths) ** 2 / denominator**2
        predicted_sigma = math.sqrt(predicted_variance)
        errors = []
        covered = 0
        contaminated = 0
        for _ in range(trials):
            common = rng.gauss(0.0, common_sigma)
            samples = []
            for depth in depths:
                value = -truth * depth + common + rng.gauss(0.0, independent_sigma)
                if rng.random() < outlier_probability:
                    value += rng.choice((-1.0, 1.0)) * 12.0 * independent_sigma
                    contaminated += 1
                samples.append(value)
            estimate = -sum(depth * value for depth, value in zip(depths, samples)) / denominator
            error = estimate - truth
            errors.append(error)
            if abs(error) <= 1.959963984540054 * predicted_sigma:
                covered += 1
        return {
            "trials": float(trials), "bias": sum(errors) / trials,
            "empirical_rmse": math.sqrt(sum(value * value for value in errors) / trials),
            "predicted_sigma": predicted_sigma, "normal_95_percent_coverage": covered / trials,
            "contaminated_samples": float(contaminated),
        }

    linear = correlated_case([0.2, 0.35, 0.5, 0.8, 1.0], 0.02, 0.0)
    correlated = correlated_case([0.2, 0.35, 0.5, 0.8, 1.0], 0.015, 0.012)
    weak = correlated_case([0.02, 0.021, 0.019, 0.0205, 0.0195], 0.02, 0.0)
    outliers = correlated_case([0.2, 0.35, 0.5, 0.8, 1.0], 0.02, 0.0, 0.08)

    # Nonlinear ratio t/z with uncertain numerator and depth. First-order covariance is
    # intentionally audited against Monte Carlo and expected to degrade as depth approaches 0.
    ratio_truth = 0.4 / 2.0
    ratio_errors = []
    ratio_covered = 0
    numerator_sigma = 0.025
    depth_sigma = 0.08
    predicted_ratio_sigma = math.sqrt((numerator_sigma / 2.0) ** 2 + (0.4 * depth_sigma / 4.0) ** 2)
    for _ in range(trials):
        numerator = 0.4 + rng.gauss(0.0, numerator_sigma)
        depth = 2.0 + rng.gauss(0.0, depth_sigma)
        ratio = numerator / depth
        ratio_errors.append(ratio - ratio_truth)
        if abs(ratio - ratio_truth) <= 1.959963984540054 * predicted_ratio_sigma:
            ratio_covered += 1
    nonlinear = {
        "trials": float(trials), "bias": sum(ratio_errors) / trials,
        "empirical_rmse": math.sqrt(sum(value * value for value in ratio_errors) / trials),
        "predicted_sigma": predicted_ratio_sigma, "normal_95_percent_coverage": ratio_covered / trials,
    }
    return {
        "linear": linear,
        "correlated": correlated,
        "nonlinear_ratio": nonlinear,
        "outlier_contaminated_unrobust_control": outliers,
        "weak_geometry": weak,
        "metric_scale_gauge": {"abstention_rate": 1.0, "coverage_not_computed": 1.0},
        "discrete_alternative_case": {"alternatives_retained": 2.0, "continuous_coverage_not_computed": 1.0},
        "limitations": {"full_calibration_claim": 0.0, "trials_per_numeric_regime": float(trials)},
    }


def self_test() -> None:
    image = ImageModel(640, 480, 520.0, 515.0, 319.0, 241.0, (-0.08, 0.01, 0.001, -0.001, 0.0), (0.03, 0.02, 0.94, 0.95), 0, 0.018, 0.012,
                       ((1.0, 0.002, 1.5), (-0.001, 1.0, -0.8), (0.0, 0.0, 1.0)))
    camera = CameraTrajectory((0.0, 0.0, 0.0), (0.25, -0.04, 0.02), (0.03, 0.0, 0.0), (0.01, -0.03, 0.02), (0.002, 0.001, 0.001), 7.0)
    corruption = CorruptionModel(0.15, 0.08, 0.04, 0.03, 0.125, 0.25, 0.05, 0.2)
    pts = [0.0, 0.031, 0.074, 0.122, 0.201]  # deliberately irregular/dropped cadence
    first = simulate(default_nonplanar_scene(), camera, image, pts, corruption, 918273)
    second = simulate(default_nonplanar_scene(), camera, image, pts, corruption, 918273)
    assert first and deterministic_digest(first) == deterministic_digest(second)
    assert any(observation.blur_extent_px > 0.0 for observation in first)
    assert len({observation.layer_id for observation in first}) >= 3
    manifest = json.loads((Path(__file__).parents[1] / "testdata" / "camera" / "inverse_adversarial_cases_v2.json").read_text())
    assert manifest["schema_version"] == "2.0.0"
    assert len(manifest["cases"]) == 30
    assert len({case["case_id"] for case in manifest["cases"]}) == 30
    allowed = {"RECOVERED_IDENTIFIABLE_PARAMETERS", "RECOVERED_IDENTIFIABLE_COMBINATION_ONLY", "BOUNDED_RESULT", "MULTIPLE_HYPOTHESES", "NOT_IDENTIFIABLE", "INSUFFICIENT_DATA", "MODEL_INADEQUATE"}
    assert all(case["expected_outcome"] in allowed and case["scientific_reason"] for case in manifest["cases"])
    coverage = seeded_translation_coverage()
    # Broad deterministic smoke bounds only; 200 trials do not establish full calibration.
    assert abs(coverage["bias"]) < 0.01
    assert 0.88 <= coverage["normal_95_percent_coverage"] <= 0.99
    suite = seeded_camera_uncertainty_suite()
    assert 0.88 <= suite["linear"]["normal_95_percent_coverage"] <= 0.99
    assert 0.86 <= suite["correlated"]["normal_95_percent_coverage"] <= 0.99
    assert suite["weak_geometry"]["predicted_sigma"] > suite["linear"]["predicted_sigma"]
    assert suite["outlier_contaminated_unrobust_control"]["normal_95_percent_coverage"] < suite["linear"]["normal_95_percent_coverage"]
    print(json.dumps({"status": "PASS", "observations": len(first), "digest": deterministic_digest(first), "coverage": coverage, "uncertainty_suite": suite}, sort_keys=True))


if __name__ == "__main__":
    self_test()
