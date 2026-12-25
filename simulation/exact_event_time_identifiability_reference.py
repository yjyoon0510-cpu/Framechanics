"""Exact selected-model contact-time identifiability from two affine tracks."""

from __future__ import annotations

from collections.abc import Sequence
from fractions import Fraction

from simulation.continuous_event_velocity_interval_reference import (
    MetricPositionIntervalSample,
)
from simulation.planar_group_interval_reference import _interval
from simulation.shared_mass_contact_linear_reference import _exact_finite


def audit_exact_affine_contact_time(
    body_id: str,
    samples: Sequence[MetricPositionIntervalSample],
    search_interval_seconds: tuple[float, float],
    metric_position_and_time_exact_declared: bool,
) -> dict:
    """Solve a common x/y line intersection in an observation-free time gap."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    if not isinstance(metric_position_and_time_exact_declared, bool):
        raise ValueError("exact metric observation declaration must be boolean")
    if (not isinstance(search_interval_seconds, (tuple, list))
            or len(search_interval_seconds) != 2):
        raise ValueError("search interval requires two finite times")
    window = tuple(_exact_finite(value, "search interval time seconds")
                   for value in search_interval_seconds)
    if window[0] >= window[1]:
        raise ValueError("search interval must have positive width")
    if not isinstance(samples, (tuple, list)) or not samples:
        raise ValueError("at least one position sample is required")
    observed = {}
    bounded = False
    for sample in samples:
        if not isinstance(sample, MetricPositionIntervalSample):
            raise ValueError("samples must use MetricPositionIntervalSample")
        if (not isinstance(sample.sample_id, str) or not sample.sample_id
                or sample.sample_id in observed):
            raise ValueError("sample IDs must be unique nonempty strings")
        time = _exact_finite(sample.time_seconds, "sample time seconds")
        if (not isinstance(sample.position_interval_m, (tuple, list))
                or len(sample.position_interval_m) != 2):
            raise ValueError("sample needs metric x/y position intervals")
        coordinates = []
        for component in sample.position_interval_m:
            lower, upper = _interval(component, "metric position interval")
            if lower is None or upper is None:
                raise ValueError("metric position interval needs finite endpoints")
            bounded |= lower != upper
            coordinates.append((lower, upper))
        observed[sample.sample_id] = (time, tuple(coordinates))
    order = sorted(observed, key=lambda name: (observed[name][0], name))
    pre = [name for name in order if observed[name][0] < window[0]]
    post = [name for name in order if observed[name][0] > window[1]]
    inside = [name for name in order if name not in pre and name not in post]
    result = {
        "method": "EXACT_CONTINUOUS_AFFINE_CONTACT_TIME_REFERENCE",
        "body_id": body_id,
        "search_interval_exact_seconds": [str(value) for value in window],
        "sample_order": order,
        "pre_sample_order": pre,
        "post_sample_order": post,
        "sample_ids_in_search_interval": inside,
        "declared_samples_exact": {
            name: {"time_seconds": str(observed[name][0]),
                   "position_interval_m": [[str(value) for value in pair]
                                           for pair in observed[name][1]]}
            for name in order},
        "metric_position_and_time_exact_declared":
            metric_position_and_time_exact_declared,
        "status": None,
        "fitted_line_coefficients_exact": None,
        "event_time_exact_seconds": None,
        "velocity_jump_exact_mps": None,
        "assumptions": ["ONE_CONTINUOUS_POSITION_AT_CONTACT",
                        "AFFINE_PRE_AND_POST_TRAJECTORIES_PER_AXIS",
                        "EXACT_METRIC_POSITION_AND_TIMESTAMP_INPUTS",
                        "OBSERVATION_FREE_DECLARED_TIME_WINDOW",
                        "LINE_INTERSECTION_IS_NOT_CONTACT_DETECTION"],
        "uncertainty_status": "EXACT_SELECTED_MODEL_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
    if not metric_position_and_time_exact_declared:
        result["status"] = "WITHHELD_EXACT_METRIC_OBSERVATIONS_UNDECLARED"
        return result
    if bounded:
        result["status"] = "WITHHELD_BOUNDED_POSITION_SUPPORT"
        return result
    if inside:
        result["status"] = "WITHHELD_SAMPLE_IN_EVENT_TIME_SEARCH_WINDOW"
        return result
    if (len({observed[name][0] for name in pre}) < 2
            or len({observed[name][0] for name in post}) < 2):
        result["status"] = "INSUFFICIENT_PRE_POST_AFFINE_BASELINE"
        return result

    lines: dict[str, dict[str, tuple[Fraction, Fraction]]] = {}
    for axis_index, axis in enumerate("xy"):
        lines[axis] = {}
        for side, names in (("pre", pre), ("post", post)):
            first = names[0]
            second = next(name for name in names
                          if observed[name][0] != observed[first][0])
            t0, t1 = observed[first][0], observed[second][0]
            p0 = observed[first][1][axis_index][0]
            p1 = observed[second][1][axis_index][0]
            slope = (p1 - p0) / (t1 - t0)
            intercept = p0 - slope * t0
            lines[axis][side] = (intercept, slope)
            if any(observed[name][1][axis_index][0]
                   != intercept + slope * observed[name][0] for name in names):
                result["status"] = "MODEL_CONFLICT_NONAFFINE_SEGMENT"
                return result
    result["fitted_line_coefficients_exact"] = {
        axis: {side: {"intercept_m": str(lines[axis][side][0]),
                      "slope_mps": str(lines[axis][side][1])}
               for side in ("pre", "post")}
        for axis in "xy"}
    intersections = []
    jumps = {}
    for axis in "xy":
        before, after = lines[axis]["pre"], lines[axis]["post"]
        jumps[axis] = after[1] - before[1]
        if jumps[axis] == 0:
            if before[0] != after[0]:
                result["status"] = "MODEL_CONFLICT_PARALLEL_DISJOINT_SEGMENTS"
                return result
        else:
            intersections.append((after[0] - before[0]) / (before[1] - after[1]))
    if len(set(intersections)) > 1:
        result["status"] = "MODEL_CONFLICT_CROSS_AXIS_EVENT_TIME"
        return result
    if intersections and not window[0] <= intersections[0] <= window[1]:
        result["status"] = "MODEL_CONFLICT_EVENT_TIME_OUTSIDE_DECLARED_WINDOW"
        return result
    result["velocity_jump_exact_mps"] = {axis: str(jumps[axis]) for axis in "xy"}
    if intersections:
        result["status"] = "IDENTIFIABLE_CONDITIONAL_EXACT_AFFINE_INTERSECTION"
        result["event_time_exact_seconds"] = str(intersections[0])
    else:
        result["status"] = "NOT_IDENTIFIABLE_COINCIDENT_PRE_POST_TRAJECTORIES"
    return result
