"""Multi-body event-time trajectory branches into planar group mass support."""

from __future__ import annotations

from collections.abc import Mapping
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_group_interval_reference import _interval
from simulation.planar_group_velocity_interval_reference import (
    IndependentMassAnchorInterval, PlanarGroupVelocityIntervalEvent,
    _velocity_interval, audit_planar_group_velocity_interval_support,
)


_TRAJECTORY_COMPATIBLE = {
    "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_MODEL",
    "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_MODEL",
    "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED",
}
_DYNAMIC_COMPATIBLE = {
    "FEASIBLE_DECLARED_JOINT_VELOCITY_FORCE_RECTANGLE",
    "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED",
}


def audit_group_mass_across_event_times(
    event_id: str, body_trajectory_alternatives: Mapping[str, dict],
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]],
    joint_velocity_force_rectangle_declared: bool = False,
    mass_anchor_intervals_kg: Mapping[str, IndependentMassAnchorInterval] | None = None,
) -> dict:
    """Compare group mass constraints across common candidate contact times."""
    if not isinstance(event_id, str) or not event_id:
        raise ValueError("event ID must be a nonempty string")
    if not isinstance(joint_velocity_force_rectangle_declared, bool):
        raise ValueError("joint velocity/force declaration must be boolean")
    if (not isinstance(body_trajectory_alternatives, Mapping)
            or not body_trajectory_alternatives):
        raise ValueError("at least one anonymous body trajectory is required")
    external = external_linear_impulse_interval_Ns
    if not isinstance(external, (tuple, list)) or len(external) != 2:
        raise ValueError("external impulse requires x/y intervals")
    for component in external:
        _interval(component, "external linear impulse N s")
    bodies = sorted(body_trajectory_alternatives)
    if any(not isinstance(body, str) or not body for body in bodies):
        raise ValueError("body IDs must be nonempty strings")
    anchors = {} if mass_anchor_intervals_kg is None else mass_anchor_intervals_kg
    if not isinstance(anchors, Mapping) or not set(anchors).issubset(bodies):
        raise ValueError("mass anchors must name known body trajectories")
    anchor_intervals = {}
    for body in sorted(anchors):
        anchor = anchors[body]
        if (not isinstance(anchor, IndependentMassAnchorInterval)
                or not isinstance(anchor.independent_calibration_declared, bool)):
            raise ValueError("mass anchors require typed independence declarations")
        lower, upper = _velocity_interval(anchor.interval_kg, "mass anchor kg")
        if lower <= 0:
            raise ValueError("mass anchors must be strictly positive")
        anchor_intervals[body] = (lower, upper)
    first = body_trajectory_alternatives[bodies[0]]
    if (not isinstance(first, dict) or first.get("method")
            != "FINITE_CONTINUOUS_EVENT_TIME_VELOCITY_ALTERNATIVES_REFERENCE"):
        raise ValueError("body trajectories must be finite event-time results")
    order = first["branch_order"]
    candidate_times = first["candidate_event_times_exact_seconds"]
    for body in bodies:
        result = body_trajectory_alternatives[body]
        if (not isinstance(result, dict) or result.get("method")
                != "FINITE_CONTINUOUS_EVENT_TIME_VELOCITY_ALTERNATIVES_REFERENCE"
                or result.get("body_id") != body
                or result["branch_order"] != order
                or result["candidate_event_times_exact_seconds"] != candidate_times):
            raise ValueError("all bodies must share the same candidate event times")
    branch_results = {}
    for branch_id in order:
        statuses = {body: body_trajectory_alternatives[body]["branch_results"]
                    [branch_id]["status"] for body in bodies}
        conflict_bodies = [body for body in bodies if statuses[body]
                           == "MODEL_CONFLICT_CONTINUOUS_PIECEWISE_LINEAR_TRAJECTORY"]
        withheld_bodies = [body for body in bodies if statuses[body]
                           not in _TRAJECTORY_COMPATIBLE and body not in conflict_bodies]
        if conflict_bodies:
            status = "MODEL_CONFLICT_TRAJECTORY_TIME_BRANCH"
            dynamic = None
        elif withheld_bodies:
            status = "WITHHELD_TRAJECTORY_TIME_BRANCH"
            dynamic = None
        else:
            velocity = {}
            for body in bodies:
                jump = (body_trajectory_alternatives[body]["branch_results"]
                        [branch_id]["delta_velocity_interval_exact_mps"])
                if jump is None:
                    withheld_bodies.append(body)
                else:
                    velocity[body] = (tuple(jump["x"]), tuple(jump["y"]))
            if withheld_bodies:
                status = "WITHHELD_TRAJECTORY_TIME_BRANCH"
                dynamic = None
            else:
                exact_joint = (joint_velocity_force_rectangle_declared
                               and all(statuses[body]
                                       != "OUTER_BOUND_ONLY_POSITION_DEPENDENCE_UNRESOLVED"
                                       for body in bodies))
                event = PlanarGroupVelocityIntervalEvent(
                    event_id, bodies, velocity, external)
                dynamic = audit_planar_group_velocity_interval_support(
                    bodies, [event], exact_joint, anchors)
                status = dynamic["status"]
        branch_results[branch_id] = {
            "trajectory_status_by_body": statuses,
            "conflicting_trajectory_body_ids": conflict_bodies,
            "withheld_trajectory_body_ids": withheld_bodies,
            "status": status,
            "dynamic_group_result": dynamic,
        }
    compatible = [name for name in order if branch_results[name]["status"]
                  in _DYNAMIC_COMPATIBLE]
    conflicting = [name for name in order if branch_results[name]["status"].startswith(
        "MODEL_CONFLICT_")]
    withheld = [name for name in order if name not in compatible and name not in conflicting]

    def consensus(bounds_field: str, status_field: str, unit: str,
                  names: list[str], nested_bound: bool = False) -> tuple[dict, dict]:
        statuses = {}
        values = {}
        for name in names:
            value = None
            if withheld:
                status = "WITHHELD_UNRESOLVED_EVENT_TIME_BRANCH"
            elif not compatible:
                status = "MODEL_CONFLICT_ALL_DECLARED_EVENT_TIME_BRANCHES"
            elif any(branch_results[branch_id]["dynamic_group_result"][status_field][name]
                     == "WITHHELD_RESOURCE_LIMIT" for branch_id in compatible):
                status = "INSUFFICIENT_RESOURCE_EVENT_TIME_PROJECTION"
            elif any(branch_results[branch_id]["status"]
                     == "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED"
                     for branch_id in compatible):
                status = "OUTER_SUPPORT_IN_EVENT_TIME_BRANCH"
            elif any(branch_results[branch_id]["dynamic_group_result"][status_field][name]
                     != "IDENTIFIABLE_CONDITIONAL_DECLARED_JOINT_SUPPORT"
                     for branch_id in compatible):
                status = "NOT_IDENTIFIABLE_IN_FEASIBLE_EVENT_TIME_BRANCH"
            else:
                candidates = set()
                for branch_id in compatible:
                    bound = (branch_results[branch_id]["dynamic_group_result"]
                             [bounds_field][name])
                    if nested_bound:
                        bound = bound["bound"]
                    lower = bound[f"lower_exact_{unit}"]
                    if lower is None or lower != bound[f"upper_exact_{unit}"]:
                        raise AssertionError("identified group branch lacks singleton")
                    candidates.add(lower)
                if len(candidates) == 1:
                    status = "INVARIANT_EXACT_VALUE_ACROSS_DECLARED_EVENT_TIMES"
                    value = next(iter(candidates))
                else:
                    status = "MODEL_DEPENDENT_EVENT_TIME_VALUE"
            statuses[name] = status
            values[name] = value
        return statuses, values

    mass_names = bodies
    pair_bodies = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            [left, right]
        for left, right in combinations(bodies, 2)}
    legacy_counts: dict[str, int] = {}
    for left, right in pair_bodies.values():
        key = f"{left}/{right}"
        legacy_counts[key] = legacy_counts.get(key, 0) + 1
    ratio_names = [key for key, count in legacy_counts.items() if count == 1]
    canonical_ratio_names = list(pair_bodies)
    mass_status, mass_values = consensus(
        "mass_bounds_exact", "mass_status", "kg", mass_names)
    ratio_status, ratio_values = consensus(
        "mass_ratio_bounds_exact", "mass_ratio_status", "dimensionless", ratio_names)
    canonical_ratio_status, canonical_ratio_values = consensus(
        "mass_ratio_bounds_by_pair_id", "mass_ratio_status_by_pair_id",
        "dimensionless", canonical_ratio_names, True)

    def support_hulls(bounds_field: str, unit: str, names: list[str],
                      nested_bound: bool = False) -> dict:
        hulls = {}
        for name in names:
            result = {f"lower_exact_{unit}": None, "lower_open": None,
                      f"upper_exact_{unit}": None, "upper_open": None,
                      "source_branch_ids": list(compatible)}
            if withheld:
                result["status"] = "WITHHELD_UNRESOLVED_EVENT_TIME_BRANCH"
            elif not compatible:
                result["status"] = "MODEL_CONFLICT_ALL_DECLARED_EVENT_TIME_BRANCHES"
            else:
                bounds = [branch_results[branch_id]["dynamic_group_result"]
                          [bounds_field][name] for branch_id in compatible]
                if nested_bound:
                    bounds = [bound["bound"] for bound in bounds]
                if any(bound["status"].startswith("WITHHELD_") for bound in bounds):
                    result["status"] = "WITHHELD_BRANCH_PROJECTION"
                else:
                    lower_key = f"lower_exact_{unit}"
                    upper_key = f"upper_exact_{unit}"
                    lowers = [None if bound[lower_key] is None
                              else Fraction(bound[lower_key]) for bound in bounds]
                    uppers = [None if bound[upper_key] is None
                              else Fraction(bound[upper_key]) for bound in bounds]
                    if all(value is not None for value in lowers):
                        lower = min(lowers)
                        result[lower_key] = str(lower)
                        result["lower_open"] = all(
                            bound["lower_open"] for bound, value in zip(bounds, lowers)
                            if value == lower)
                    if all(value is not None for value in uppers):
                        upper = max(uppers)
                        result[upper_key] = str(upper)
                        result["upper_open"] = all(
                            bound["upper_open"] for bound, value in zip(bounds, uppers)
                            if value == upper)
                    result["status"] = (
                        "OUTER_HULL_OF_DECLARED_EVENT_TIME_BRANCHES"
                        if any(branch_results[branch_id]["status"]
                               == "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED"
                               for branch_id in compatible)
                        else "CONDITIONAL_HULL_OF_DECLARED_EVENT_TIME_BRANCHES")
            hulls[name] = result
        return hulls

    mass_hulls = support_hulls("mass_bounds_exact", "kg", mass_names)
    ratio_hulls = support_hulls(
        "mass_ratio_bounds_exact", "dimensionless", ratio_names)
    canonical_ratio_hulls = support_hulls(
        "mass_ratio_bounds_by_pair_id", "dimensionless",
        canonical_ratio_names, True)
    return {
        "method": "PLANAR_GROUP_MASS_ACROSS_FINITE_EVENT_TIMES_REFERENCE",
        "event_id": event_id,
        "body_order": bodies,
        "candidate_event_times_exact_seconds": candidate_times,
        "branch_order": order,
        "body_trajectory_alternatives": {
            body: body_trajectory_alternatives[body] for body in bodies},
        "branch_results": branch_results,
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": conflicting,
        "withheld_branch_ids": withheld,
        "joint_velocity_force_rectangle_declared":
            joint_velocity_force_rectangle_declared,
        "declared_mass_anchor_intervals_exact_kg": {
            body: [str(value) for value in anchor_intervals[body]]
            for body in sorted(anchor_intervals)},
        "mass_anchor_admission_by_body": {
            body: ("ADMITTED_INDEPENDENT_CALIBRATION"
                   if anchors[body].independent_calibration_declared else
                   "WITHHELD_INDEPENDENCE_UNDECLARED")
            for body in sorted(anchors)},
        "mass_status_across_branches": mass_status,
        "mass_identified_exact_kg_across_branches": mass_values,
        "mass_support_hull_across_branches_exact_kg": mass_hulls,
        "mass_ratio_status_across_branches": ratio_status,
        "mass_ratio_identified_exact_across_branches": ratio_values,
        "mass_ratio_support_hull_across_branches_exact": ratio_hulls,
        "mass_ratio_body_pairs_by_pair_id": pair_bodies,
        "mass_ratio_status_by_pair_id_across_branches": canonical_ratio_status,
        "mass_ratio_identified_exact_by_pair_id_across_branches": (
            canonical_ratio_values),
        "mass_ratio_support_hull_by_pair_id_across_branches_exact": (
            canonical_ratio_hulls),
        "legacy_mass_ratio_key_collisions": sorted(
            key for key, count in legacy_counts.items() if count > 1),
        "branch_probabilities": None,
        "assumptions": ["COMMON_FINITE_EVENT_TIME_SET_ACROSS_BODIES",
                        "DECLARED_COMPLETE_ISOLATED_PLANAR_GROUP",
                        "METRIC_TRAJECTORY_JUMPS_PER_BRANCH",
                        "NO_EXPERIMENTAL_TIMING_OR_POSITION_COVERAGE_CLAIM"],
        "uncertainty_status": "SUPPORT_SET_AND_UNWEIGHTED_EVENT_TIME_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
