"""Shared exact affine contact time into anonymous planar group mass support."""

from __future__ import annotations

from collections.abc import Mapping
from fractions import Fraction

from simulation.planar_group_interval_reference import _interval
from simulation.planar_group_velocity_interval_reference import (
    PlanarGroupVelocityIntervalEvent, audit_planar_group_velocity_interval_support,
)


_ADMITTED = {
    "IDENTIFIABLE_CONDITIONAL_EXACT_AFFINE_INTERSECTION",
    "NOT_IDENTIFIABLE_COINCIDENT_PRE_POST_TRAJECTORIES",
}


def audit_exact_affine_group_mass(
    event_id: str,
    body_affine_time_results: Mapping[str, dict],
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]],
    joint_velocity_force_rectangle_declared: bool = False,
) -> dict:
    """Require common time, then close the selected planar group dynamics."""
    if not isinstance(event_id, str) or not event_id:
        raise ValueError("event ID must be a nonempty string")
    if not isinstance(joint_velocity_force_rectangle_declared, bool):
        raise ValueError("joint velocity/force declaration must be boolean")
    if not isinstance(body_affine_time_results, Mapping) or not body_affine_time_results:
        raise ValueError("at least one anonymous body trajectory is required")
    bodies = sorted(body_affine_time_results)
    if any(not isinstance(body, str) or not body for body in bodies):
        raise ValueError("body IDs must be nonempty strings")
    external = external_linear_impulse_interval_Ns
    if not isinstance(external, (tuple, list)) or len(external) != 2:
        raise ValueError("external impulse requires x/y intervals")
    for component in external:
        _interval(component, "external linear impulse N s")
    first = body_affine_time_results[bodies[0]]
    if (not isinstance(first, dict) or first.get("method")
            != "EXACT_CONTINUOUS_AFFINE_CONTACT_TIME_REFERENCE"):
        raise ValueError("bodies must provide exact affine contact-time results")
    window = first["search_interval_exact_seconds"]
    for body in bodies:
        result = body_affine_time_results[body]
        if (not isinstance(result, dict) or result.get("method")
                != "EXACT_CONTINUOUS_AFFINE_CONTACT_TIME_REFERENCE"
                or result.get("body_id") != body
                or result["search_interval_exact_seconds"] != window):
            raise ValueError("all bodies must share an exact contact-time search interval")
    statuses = {body: body_affine_time_results[body]["status"] for body in bodies}
    conflicting = [body for body in bodies if statuses[body].startswith("MODEL_CONFLICT_")]
    withheld = [body for body in bodies if statuses[body] not in _ADMITTED
                and body not in conflicting]
    dynamic = None
    common_time = None
    if conflicting:
        time_status = "MODEL_CONFLICT_BODY_AFFINE_TRAJECTORY"
    elif withheld:
        time_status = "WITHHELD_BODY_AFFINE_TRAJECTORY"
    else:
        times = {Fraction(body_affine_time_results[body]["event_time_exact_seconds"])
                 for body in bodies if statuses[body]
                 == "IDENTIFIABLE_CONDITIONAL_EXACT_AFFINE_INTERSECTION"}
        if len(times) > 1:
            time_status = "MODEL_CONFLICT_COMMON_EVENT_TIME"
        elif times:
            time_status = "IDENTIFIABLE_CONDITIONAL_COMMON_EVENT_TIME"
            common_time = str(next(iter(times)))
        else:
            time_status = "NOT_IDENTIFIABLE_COMMON_EVENT_TIME"
        if len(times) <= 1:
            velocity = {}
            for body in bodies:
                jumps = body_affine_time_results[body]["velocity_jump_exact_mps"]
                velocity[body] = ((jumps["x"], jumps["x"]),
                                  (jumps["y"], jumps["y"]))
            event = PlanarGroupVelocityIntervalEvent(
                event_id, bodies, velocity, external)
            dynamic = audit_planar_group_velocity_interval_support(
                bodies, [event], joint_velocity_force_rectangle_declared)
    return {
        "method": "EXACT_AFFINE_COMMON_TIME_PLANAR_GROUP_MASS_REFERENCE",
        "event_id": event_id,
        "body_order": bodies,
        "search_interval_exact_seconds": window,
        "body_affine_time_results": {
            body: body_affine_time_results[body] for body in bodies},
        "trajectory_status_by_body": statuses,
        "conflicting_trajectory_body_ids": conflicting,
        "withheld_trajectory_body_ids": withheld,
        "shared_event_time_status": time_status,
        "shared_event_time_exact_seconds": common_time,
        "status": dynamic["status"] if dynamic is not None else time_status,
        "dynamic_group_result": dynamic,
        "joint_velocity_force_rectangle_declared":
            joint_velocity_force_rectangle_declared,
        "assumptions": ["COMMON_EXACT_AFFINE_TRAJECTORY_TIME_WINDOW",
                        "COMPLETE_DECLARED_ISOLATED_PLANAR_GROUP",
                        "EXACT_METRIC_BODY_TRAJECTORIES_SUPPLIED_EXTERNALLY",
                        "COMMON_LINE_INTERSECTION_NOT_CONTACT_PROOF"],
        "uncertainty_status": "EXACT_SELECTED_MODEL_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
