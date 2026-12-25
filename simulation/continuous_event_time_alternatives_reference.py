"""Finite contact-time alternatives over one common set of metric positions."""

from __future__ import annotations

from collections.abc import Sequence
from fractions import Fraction

from simulation.continuous_event_velocity_interval_reference import (
    MetricPositionIntervalSample, audit_continuous_event_velocity_jump,
)
from simulation.planar_group_interval_reference import _interval
from simulation.shared_mass_contact_linear_reference import _exact_finite


def audit_continuous_event_time_alternatives(
    body_id: str, samples: Sequence[MetricPositionIntervalSample],
    candidate_event_times_seconds: Sequence[float],
    metric_position_support_declared: bool,
    joint_rectangular_position_support_declared: bool = False,
) -> dict:
    """Retain per-time trajectory supports and finite-set jump consensus."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    if not isinstance(metric_position_support_declared, bool):
        raise ValueError("metric position declaration must be boolean")
    if not isinstance(joint_rectangular_position_support_declared, bool):
        raise ValueError("joint position declaration must be boolean")
    if not isinstance(samples, (tuple, list)) or not samples:
        raise ValueError("at least one metric position sample is required")
    observed = {}
    for sample in samples:
        if not isinstance(sample, MetricPositionIntervalSample):
            raise ValueError("samples must use MetricPositionIntervalSample")
        if (not isinstance(sample.sample_id, str) or not sample.sample_id
                or sample.sample_id in observed):
            raise ValueError("sample IDs must be unique nonempty strings")
        time = _exact_finite(sample.time_seconds, "sample time seconds")
        positions = sample.position_interval_m
        if not isinstance(positions, (tuple, list)) or len(positions) != 2:
            raise ValueError("sample needs metric x/y position intervals")
        intervals = []
        for component in positions:
            lower, upper = _interval(component, "metric position interval")
            if lower is None or upper is None:
                raise ValueError("metric position intervals require finite endpoints")
            intervals.append((lower, upper))
        observed[sample.sample_id] = (time, tuple(intervals), sample)
    if (not isinstance(candidate_event_times_seconds, (tuple, list))
            or not candidate_event_times_seconds):
        raise ValueError("at least one candidate event time is required")
    candidates = [_exact_finite(value, "candidate event time")
                  for value in candidate_event_times_seconds]
    if len(set(candidates)) != len(candidates):
        raise ValueError("candidate event times must be unique")
    sample_order = sorted(observed, key=lambda name: (observed[name][0], name))
    branch_results = {}
    order = []
    for candidate in sorted(candidates):
        branch_id = f"event_time:{candidate}:s"
        order.append(branch_id)
        coincident = [name for name in sample_order if observed[name][0] == candidate]
        pre = [observed[name][2] for name in sample_order
               if observed[name][0] < candidate]
        post = [observed[name][2] for name in sample_order
                if observed[name][0] > candidate]
        at_event = [observed[name][2] for name in coincident]
        result = audit_continuous_event_velocity_jump(
            body_id, float(candidate), pre, post,
            metric_position_support_declared, True,
            joint_rectangular_position_support_declared, at_event)
        result["coincident_sample_ids"] = coincident
        branch_results[branch_id] = result
    compatible_statuses = (
        "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_MODEL",
        "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_MODEL",
        "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED",
    )
    compatible = [name for name in order
                  if branch_results[name]["status"] in compatible_statuses]
    conflicting = [name for name in order if branch_results[name]["status"]
                   == "MODEL_CONFLICT_CONTINUOUS_PIECEWISE_LINEAR_TRAJECTORY"]
    withheld = [name for name in order if name not in compatible and name not in conflicting]
    value = None
    if withheld:
        status = "WITHHELD_UNRESOLVED_EVENT_TIME_BRANCH"
    elif not compatible:
        status = "MODEL_CONFLICT_ALL_DECLARED_EVENT_TIME_BRANCHES"
    elif any(branch_results[name]["status"]
             == "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED"
             for name in compatible):
        status = "OUTER_SUPPORT_IN_EVENT_TIME_BRANCH"
    elif any(branch_results[name]["status"]
             == "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_MODEL"
             for name in compatible):
        status = "NOT_IDENTIFIABLE_IN_FEASIBLE_EVENT_TIME_BRANCH"
    else:
        values = {tuple(tuple(branch_results[name]["delta_velocity_interval_exact_mps"][axis])
                        for axis in "xy") for name in compatible}
        if len(values) == 1:
            status = "INVARIANT_EXACT_JUMP_ACROSS_DECLARED_EVENT_TIMES"
            pair = next(iter(values))
            value = {axis: pair[index][0] for index, axis in enumerate("xy")}
        else:
            status = "MODEL_DEPENDENT_EVENT_TIME_VELOCITY_JUMP"
    axis_hulls = {}
    axis_status = {}
    axis_values = {}
    for axis in "xy":
        hull = {"lower_exact_mps": None, "lower_open": None,
                "upper_exact_mps": None, "upper_open": None,
                "source_branch_ids": list(compatible)}
        exact_value = None
        if withheld:
            axis_result = "WITHHELD_UNRESOLVED_EVENT_TIME_BRANCH"
        elif not compatible:
            axis_result = "MODEL_CONFLICT_ALL_DECLARED_EVENT_TIME_BRANCHES"
        else:
            bounds = [branch_results[name]["delta_velocity_bounds_exact"][axis]
                      for name in compatible]
            if any(bound["status"].startswith("WITHHELD_") for bound in bounds):
                axis_result = "WITHHELD_BRANCH_PROJECTION"
            else:
                lowers = [None if bound["lower_exact_mps"] is None
                          else Fraction(bound["lower_exact_mps"]) for bound in bounds]
                uppers = [None if bound["upper_exact_mps"] is None
                          else Fraction(bound["upper_exact_mps"]) for bound in bounds]
                if all(endpoint is not None for endpoint in lowers):
                    lower = min(lowers)
                    hull["lower_exact_mps"] = str(lower)
                    hull["lower_open"] = all(
                        bound["lower_open"] for bound, endpoint in zip(bounds, lowers)
                        if endpoint == lower)
                if all(endpoint is not None for endpoint in uppers):
                    upper = max(uppers)
                    hull["upper_exact_mps"] = str(upper)
                    hull["upper_open"] = all(
                        bound["upper_open"] for bound, endpoint in zip(bounds, uppers)
                        if endpoint == upper)
                outer = any(branch_results[name]["status"]
                            == "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED"
                            for name in compatible)
                hull["status"] = ("OUTER_HULL_OF_DECLARED_EVENT_TIME_BRANCHES"
                                  if outer else
                                  "CONDITIONAL_HULL_OF_DECLARED_EVENT_TIME_BRANCHES")
                if outer:
                    axis_result = "OUTER_SUPPORT_IN_EVENT_TIME_BRANCH"
                elif all(bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET"
                         for bound in bounds):
                    candidates = {bound["lower_exact_mps"] for bound in bounds}
                    if len(candidates) == 1:
                        axis_result = "INVARIANT_EXACT_JUMP_ACROSS_DECLARED_EVENT_TIMES"
                        exact_value = next(iter(candidates))
                    else:
                        axis_result = "MODEL_DEPENDENT_EVENT_TIME_VELOCITY_JUMP"
                else:
                    axis_result = "NOT_IDENTIFIABLE_IN_FEASIBLE_EVENT_TIME_BRANCH"
        hull.setdefault("status", axis_result)
        axis_hulls[axis] = hull
        axis_status[axis] = axis_result
        axis_values[axis] = exact_value
    return {
        "method": "FINITE_CONTINUOUS_EVENT_TIME_VELOCITY_ALTERNATIVES_REFERENCE",
        "body_id": body_id,
        "sample_order": sample_order,
        "declared_samples_exact": {
            name: {"time_seconds": str(observed[name][0]),
                   "position_interval_m": [[str(value) for value in interval]
                                           for interval in observed[name][1]]}
            for name in sample_order},
        "candidate_event_times_exact_seconds": [str(value) for value in sorted(candidates)],
        "branch_order": order,
        "branch_results": branch_results,
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": conflicting,
        "withheld_branch_ids": withheld,
        "velocity_jump_status_across_branches": status,
        "velocity_jump_identified_exact_mps_across_branches": value,
        "velocity_jump_status_by_axis_across_branches": axis_status,
        "velocity_jump_identified_exact_mps_by_axis_across_branches": axis_values,
        "velocity_jump_support_hull_by_axis_exact_mps": axis_hulls,
        "branch_probabilities": None,
        "assumptions": ["SAME_METRIC_POSITION_OBSERVATIONS_ALL_BRANCHES",
                        "FINITE_UNWEIGHTED_CONTACT_TIME_ALTERNATIVES",
                        "CONTINUOUS_PIECEWISE_LINEAR_MOTION_PER_BRANCH"],
        "uncertainty_status": "SUPPORT_SET_AND_UNWEIGHTED_TIME_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
