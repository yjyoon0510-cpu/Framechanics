"""Continuous contact-time support from four bounded affine positions."""

from __future__ import annotations

from collections.abc import Sequence
from fractions import Fraction

from simulation.continuous_event_velocity_interval_reference import (
    MetricPositionIntervalSample,
)
from simulation.planar_group_interval_reference import _interval
from simulation.shared_mass_contact_linear_reference import _exact_finite


def _affine_sum(
    first: tuple[Fraction, Fraction], first_value: Fraction,
    second: tuple[Fraction, Fraction], second_value: Fraction,
) -> tuple[Fraction, Fraction]:
    return (first[0] * first_value + second[0] * second_value,
            first[1] * first_value + second[1] * second_value)


def _clip_nonnegative(
    interval: tuple[Fraction, Fraction],
    coefficients: tuple[Fraction, Fraction],
) -> tuple[Fraction, Fraction] | None:
    lower, upper = interval
    constant, slope = coefficients
    if slope == 0:
        return interval if constant >= 0 else None
    boundary = -constant / slope
    if slope > 0:
        lower = max(lower, boundary)
    else:
        upper = min(upper, boundary)
    return (lower, upper) if lower <= upper else None


def audit_bounded_affine_event_time(
    body_id: str,
    pre_samples: Sequence[MetricPositionIntervalSample],
    post_samples: Sequence[MetricPositionIntervalSample],
    search_interval_seconds: tuple[float, float],
    metric_position_support_declared: bool,
    exact_timestamps_declared: bool,
    joint_rectangular_position_support_declared: bool = False,
) -> dict:
    """Project continuous time by exact affine extrapolation overlap."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    for name, declaration in (
        ("metric position support", metric_position_support_declared),
        ("exact timestamps", exact_timestamps_declared),
        ("joint rectangular position support",
         joint_rectangular_position_support_declared),
    ):
        if not isinstance(declaration, bool):
            raise ValueError(f"{name} declaration must be boolean")
    if (not isinstance(search_interval_seconds, (tuple, list))
            or len(search_interval_seconds) != 2):
        raise ValueError("search interval requires two finite endpoints")
    window = tuple(_exact_finite(value, "search time seconds")
                   for value in search_interval_seconds)
    if window[0] >= window[1]:
        raise ValueError("search interval must have positive width")
    if any(not isinstance(side, (tuple, list))
           for side in (pre_samples, post_samples)):
        raise ValueError("pre/post samples must be sequences")
    observed = {}
    side_order = {}
    for side, samples in (("pre", pre_samples), ("post", post_samples)):
        names = []
        for sample in samples:
            if not isinstance(sample, MetricPositionIntervalSample):
                raise ValueError("samples must use MetricPositionIntervalSample")
            if (not isinstance(sample.sample_id, str) or not sample.sample_id
                    or sample.sample_id in observed):
                raise ValueError("sample IDs must be unique nonempty strings")
            time = _exact_finite(sample.time_seconds, "sample time seconds")
            if (side == "pre" and time >= window[0]
                    or side == "post" and time <= window[1]):
                raise ValueError("samples must lie strictly outside the search interval")
            if (not isinstance(sample.position_interval_m, (tuple, list))
                    or len(sample.position_interval_m) != 2):
                raise ValueError("sample requires metric x/y position intervals")
            intervals = []
            for component in sample.position_interval_m:
                lower, upper = _interval(component, "metric position interval")
                if lower is None or upper is None:
                    raise ValueError("metric position intervals require finite endpoints")
                intervals.append((lower, upper))
            observed[sample.sample_id] = (side, time, tuple(intervals))
            names.append(sample.sample_id)
        side_order[side] = sorted(names, key=lambda name: (observed[name][1], name))
    result = {
        "method": "BOUNDED_CONTINUOUS_AFFINE_EVENT_TIME_REFERENCE",
        "body_id": body_id,
        "search_interval_exact_seconds": [str(value) for value in window],
        "pre_sample_order": side_order["pre"],
        "post_sample_order": side_order["post"],
        "declared_samples_exact": {
            name: {"side": observed[name][0],
                   "time_seconds": str(observed[name][1]),
                   "position_interval_m": [[str(value) for value in pair]
                                           for pair in observed[name][2]]}
            for name in sorted(observed)},
        "metric_position_support_declared": metric_position_support_declared,
        "exact_timestamps_declared": exact_timestamps_declared,
        "joint_rectangular_position_support_declared":
            joint_rectangular_position_support_declared,
        "status": None,
        "event_time_support_exact_seconds": None,
        "event_time_identified_exact_seconds": None,
        "axis_time_support_exact_seconds": None,
        "marginal_velocity_bounds_exact_mps": None,
        "overlap_constraint_provenance": [],
        "assumptions": ["TWO_DISTINCT_PRE_AND_TWO_DISTINCT_POST_SAMPLES",
                        "AFFINE_MOTION_ON_EACH_SIDE",
                        "CONTINUOUS_POSITION_AT_EVENT",
                        "EXACT_SAMPLE_TIMESTAMPS_AND_DECLARED_METRIC_SUPPORT",
                        "NO_PHYSICAL_CONTACT_DETECTION_CLAIM"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
    if not metric_position_support_declared:
        result["status"] = "WITHHELD_METRIC_POSITION_SUPPORT_UNDECLARED"
        return result
    if not exact_timestamps_declared:
        result["status"] = "WITHHELD_EXACT_TIMESTAMPS_UNDECLARED"
        return result
    if (any(len(side_order[side]) != 2 for side in ("pre", "post"))
            or any(observed[side_order[side][0]][1]
                   == observed[side_order[side][1]][1]
                   for side in ("pre", "post"))):
        result["status"] = "INSUFFICIENT_OR_UNSUPPORTED_FOUR_SAMPLE_DESIGN"
        return result

    def extrapolated_bounds(side: str, axis: int) -> tuple[
        tuple[Fraction, Fraction], tuple[Fraction, Fraction]]:
        first, second = side_order[side]
        t0, t1 = observed[first][1], observed[second][1]
        intervals0 = observed[first][2][axis]
        intervals1 = observed[second][2][axis]
        coefficient0 = (t1 / (t1 - t0), -Fraction(1) / (t1 - t0))
        coefficient1 = (-t0 / (t1 - t0), Fraction(1) / (t1 - t0))
        if side == "pre":  # Extrapolation to times after both samples.
            lower = _affine_sum(coefficient0, intervals0[1],
                                coefficient1, intervals1[0])
            upper = _affine_sum(coefficient0, intervals0[0],
                                coefficient1, intervals1[1])
        else:  # Extrapolation to times before both samples.
            lower = _affine_sum(coefficient0, intervals0[0],
                                coefficient1, intervals1[1])
            upper = _affine_sum(coefficient0, intervals0[1],
                                coefficient1, intervals1[0])
        return lower, upper

    support = window
    axis_support = {}
    constraints = []
    velocity_bounds = {}
    for axis_index, axis in enumerate("xy"):
        slopes = {}
        for side in ("pre", "post"):
            first, second = side_order[side]
            t0, t1 = observed[first][1], observed[second][1]
            first_interval = observed[first][2][axis_index]
            second_interval = observed[second][2][axis_index]
            dt = t1 - t0
            slopes[side] = ((second_interval[0] - first_interval[1]) / dt,
                            (second_interval[1] - first_interval[0]) / dt)
        jump = (slopes["post"][0] - slopes["pre"][1],
                slopes["post"][1] - slopes["pre"][0])
        velocity_bounds[axis] = {
            "pre_outer_interval_exact_mps": [str(value) for value in slopes["pre"]],
            "post_outer_interval_exact_mps": [str(value) for value in slopes["post"]],
            "jump_outer_interval_exact_mps": [str(value) for value in jump],
            "source_sample_ids": [*side_order["pre"], *side_order["post"]],
        }
        pre_lower, pre_upper = extrapolated_bounds("pre", axis_index)
        post_lower, post_upper = extrapolated_bounds("post", axis_index)
        inequalities = (
            ("pre_upper_ge_post_lower",
             (pre_upper[0] - post_lower[0], pre_upper[1] - post_lower[1])),
            ("post_upper_ge_pre_lower",
             (post_upper[0] - pre_lower[0], post_upper[1] - pre_lower[1])),
        )
        per_axis = window
        for label, coefficients in inequalities:
            constraints.append({"axis": axis, "constraint": label,
                                "constant_exact_m": str(coefficients[0]),
                                "time_coefficient_exact_mps": str(coefficients[1]),
                                "source_sample_ids": [*side_order["pre"],
                                                      *side_order["post"]]})
            if per_axis is not None:
                per_axis = _clip_nonnegative(per_axis, coefficients)
            if support is not None:
                support = _clip_nonnegative(support, coefficients)
        axis_support[axis] = ([str(value) for value in per_axis]
                              if per_axis is not None else None)
    result["overlap_constraint_provenance"] = constraints
    result["axis_time_support_exact_seconds"] = axis_support
    if support is None:
        result["status"] = "MODEL_CONFLICT_CONTINUOUS_AFFINE_CONTACT_WINDOW"
        return result
    result["event_time_support_exact_seconds"] = [str(value) for value in support]
    result["marginal_velocity_bounds_exact_mps"] = velocity_bounds
    if not joint_rectangular_position_support_declared:
        result["status"] = "OUTER_TIME_SUPPORT_POSITION_DEPENDENCE_UNRESOLVED"
    elif support[0] == support[1]:
        result["status"] = "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_TIME"
        result["event_time_identified_exact_seconds"] = str(support[0])
    else:
        result["status"] = "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_TIME"
    return result
