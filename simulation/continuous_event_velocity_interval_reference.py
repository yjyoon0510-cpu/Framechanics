"""Continuous piecewise-linear velocity-jump support from metric positions."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from fractions import Fraction

from simulation.planar_group_interval_reference import _interval
from simulation.planar_mass_inertia_reference import _project_planar_coordinate
from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP, _contradictory_constant,
    _eliminate_last_variable, _exact_finite,
)


@dataclass(frozen=True)
class MetricPositionIntervalSample:
    sample_id: str
    time_seconds: float
    position_interval_m: tuple[tuple[float, float], tuple[float, float]]


def audit_continuous_event_velocity_jump(
    body_id: str, event_time_seconds: float,
    pre_samples: Sequence[MetricPositionIntervalSample],
    post_samples: Sequence[MetricPositionIntervalSample],
    metric_position_support_declared: bool,
    exact_event_time_declared: bool,
    joint_rectangular_position_support_declared: bool = False,
    event_samples: Sequence[MetricPositionIntervalSample] = (),
) -> dict:
    """Project pre/post velocity jump under a selected continuous event model."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    for name, value in (("metric position declaration", metric_position_support_declared),
                        ("exact event time declaration", exact_event_time_declared),
                        ("joint position rectangle declaration",
                         joint_rectangular_position_support_declared)):
        if not isinstance(value, bool):
            raise ValueError(f"{name} must be boolean")
    event_time = _exact_finite(event_time_seconds, "event time seconds")
    if any(not isinstance(samples, (tuple, list))
           for samples in (pre_samples, post_samples, event_samples)):
        raise ValueError("pre/post/event samples must be sequences")
    admitted = {}
    for side, samples in (("pre", pre_samples), ("post", post_samples),
                          ("event", event_samples)):
        for sample in samples:
            if not isinstance(sample, MetricPositionIntervalSample):
                raise ValueError("samples must use MetricPositionIntervalSample")
            if (not isinstance(sample.sample_id, str) or not sample.sample_id
                    or sample.sample_id in admitted):
                raise ValueError("sample IDs must be unique nonempty strings")
            time = _exact_finite(sample.time_seconds, "sample time seconds")
            if (side == "pre" and time >= event_time
                    or side == "post" and time <= event_time
                    or side == "event" and time != event_time):
                raise ValueError("sample time must match its declared event phase")
            intervals_input = sample.position_interval_m
            if not isinstance(intervals_input, (tuple, list)) or len(intervals_input) != 2:
                raise ValueError("metric position interval needs x/y components")
            intervals = []
            for component in intervals_input:
                lower, upper = _interval(component, "metric position interval")
                if lower is None or upper is None:
                    raise ValueError("metric position intervals require finite endpoints")
                intervals.append((lower, upper))
            admitted[sample.sample_id] = (side, time, tuple(intervals))
    order = sorted(admitted, key=lambda name: (admitted[name][1], name))
    pre_order = [name for name in order if admitted[name][0] == "pre"]
    post_order = [name for name in order if admitted[name][0] == "post"]
    event_order = [name for name in order if admitted[name][0] == "event"]
    distinct_pre = len({admitted[name][1] for name in pre_order})
    distinct_post = len({admitted[name][1] for name in post_order})
    insufficient = (distinct_pre == 0 or distinct_post == 0
                    or (distinct_pre < 2 and distinct_post < 2
                        and not event_order))
    if not metric_position_support_declared:
        status = "WITHHELD_METRIC_POSITION_SUPPORT_UNDECLARED"
    elif not exact_event_time_declared:
        status = "WITHHELD_EXACT_EVENT_TIME_UNDECLARED"
    elif insufficient:
        status = "INSUFFICIENT_CONTINUOUS_EVENT_DESIGN_RANK"
    else:
        status = None
    bounds = {}
    provenance = {}
    if status is None:
        for axis in range(2):
            halfspaces: dict[tuple[Fraction, ...], bool] = {}
            records = []
            for sample_id in order:
                side, time, intervals = admitted[sample_id]
                dt = time - event_time
                # Latents: continuous event position, pre velocity, jump.
                coefficients = [Fraction(1), dt,
                                dt if side == "post" else Fraction(0)]
                lower, upper = intervals[axis]
                for label, row in (("lower", [-lower, *coefficients]),
                                   ("upper", [upper, *(-value for value in coefficients)])):
                    key = tuple(row)
                    halfspaces[key] = False
                    records.append({
                        "source_id": f"{sample_id}:{'xy'[axis]}:{label}",
                        "coefficients_exact": [str(value) for value in key],
                    })
            reduced = halfspaces.copy()
            feasibility = "FEASIBLE"
            for column in range(3, 0, -1):
                outcome, reduced = _eliminate_last_variable(
                    reduced, column, _POSITIVE_FEASIBILITY_INEQUALITY_CAP)
                if outcome != "OK":
                    feasibility = outcome
                    break
            if (feasibility == "FEASIBLE" and any(
                    _contradictory_constant(row, strict)
                    for row, strict in reduced.items())):
                feasibility = "INFEASIBLE"
            if feasibility == "FEASIBLE":
                identity = [[Fraction(index == target) for index in range(3)]
                            for target in range(3)]
                bound = _project_planar_coordinate(
                    [Fraction(0)] * 3, identity, halfspaces, 2, "mps")
            else:
                bound = {"status": ("WITHHELD_RESOURCE_LIMIT"
                                    if feasibility == "UNRESOLVED_RESOURCE_LIMIT"
                                    else "WITHHELD_INFEASIBLE_SELECTED_TRAJECTORY")}
            bounds["xy"[axis]] = bound
            provenance["xy"[axis]] = records
        if any(bound["status"] == "WITHHELD_INFEASIBLE_SELECTED_TRAJECTORY"
               for bound in bounds.values()):
            status = "MODEL_CONFLICT_CONTINUOUS_PIECEWISE_LINEAR_TRAJECTORY"
        elif any(bound["status"] == "WITHHELD_RESOURCE_LIMIT"
                 for bound in bounds.values()):
            status = "UNRESOLVED_RESOURCE_LIMIT"
        elif any(bound["status"].startswith("WITHHELD_")
                 for bound in bounds.values()):
            status = "UNRESOLVED_TRAJECTORY_PROJECTION"
        elif not joint_rectangular_position_support_declared:
            status = "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED"
        elif all(bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET"
                 for bound in bounds.values()):
            status = "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_MODEL"
        else:
            status = "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_MODEL"
    else:
        bounds = {axis: {"status": status} for axis in "xy"}
        provenance = {axis: [] for axis in "xy"}
    jump_interval = None
    if all("lower_exact_mps" in bounds[axis]
           and bounds[axis]["lower_exact_mps"] is not None
           and bounds[axis]["upper_exact_mps"] is not None
           for axis in "xy"):
        jump_interval = {
            axis: [bounds[axis]["lower_exact_mps"],
                   bounds[axis]["upper_exact_mps"]] for axis in "xy"}
    return {
        "method": "CONTINUOUS_PIECEWISE_LINEAR_EVENT_VELOCITY_SUPPORT_REFERENCE",
        "body_id": body_id,
        "event_time_exact_seconds": str(event_time),
        "pre_sample_order": pre_order,
        "post_sample_order": post_order,
        "event_sample_order": event_order,
        "declared_samples_exact": {
            sample_id: {"side": admitted[sample_id][0],
                        "time_seconds": str(admitted[sample_id][1]),
                        "position_interval_m": [[str(value) for value in interval]
                                                for interval in admitted[sample_id][2]]}
            for sample_id in order},
        "metric_position_support_declared": metric_position_support_declared,
        "exact_event_time_declared": exact_event_time_declared,
        "joint_rectangular_position_support_declared":
            joint_rectangular_position_support_declared,
        "constraint_provenance_by_axis": provenance,
        "status": status,
        "delta_velocity_bounds_exact": bounds,
        "delta_velocity_interval_exact_mps": jump_interval,
        "assumptions": ["ONE_CONTINUOUS_EVENT_POSITION_PER_AXIS",
                        "CONSTANT_VELOCITY_WITHIN_EACH_SELECTED_PRE_POST_SEGMENT",
                        "EXACT_DECLARED_EVENT_AND_SAMPLE_TIMES",
                        "METRIC_POSITION_INTERVALS_SUPPLIED_EXTERNALLY",
                        "NO_EVENT_TIME_OR_CAMERA_MODEL_ALTERNATIVES"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_COVERAGE_CALIBRATION",
        "physical_validation_status": "UNVERIFIED",
    }
