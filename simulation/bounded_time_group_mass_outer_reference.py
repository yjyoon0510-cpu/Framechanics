"""Conservative four-sample velocity jumps into whole-group mass support."""

from __future__ import annotations

from simulation.planar_group_interval_reference import _interval
from simulation.planar_group_velocity_interval_reference import (
    PlanarGroupVelocityIntervalEvent, audit_planar_group_velocity_interval_support,
)


_TIME_ADMITTED = {
    "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "BOUNDED_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED",
}
_JUMP_METHODS = {
    "BOUNDED_CONTINUOUS_AFFINE_EVENT_TIME_REFERENCE",
    "UNCERTAIN_TIMESTAMP_AFFINE_EVENT_TIME_OUTER_REFERENCE",
}


def audit_bounded_time_group_mass_outer(
    common_time_result: dict,
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]],
    complete_isolated_group_declared: bool = False,
) -> dict:
    """Retain only outer mass support after discarding jump/time dependence."""
    if (not isinstance(common_time_result, dict) or common_time_result.get("method")
            != "BOUNDED_COMMON_CONTINUOUS_EVENT_TIME_REFERENCE"):
        raise ValueError("common time must use the bounded group timing reference")
    if not isinstance(complete_isolated_group_declared, bool):
        raise ValueError("complete isolated group declaration must be boolean")
    external = external_linear_impulse_interval_Ns
    if not isinstance(external, (tuple, list)) or len(external) != 2:
        raise ValueError("external impulse requires x/y intervals")
    for component in external:
        _interval(component, "external linear impulse N s")
    event_id = common_time_result["event_id"]
    bodies = common_time_result["body_order"]
    sources = common_time_result["body_time_support_results"]
    dynamic = None
    if not complete_isolated_group_declared:
        status = "WITHHELD_COMPLETE_ISOLATED_GROUP_UNDECLARED"
    elif common_time_result["status"] not in _TIME_ADMITTED:
        status = ("MODEL_CONFLICT_COMMON_TIME_INPUT"
                  if common_time_result["status"].startswith("MODEL_CONFLICT_")
                  else "WITHHELD_COMMON_TIME_INPUT")
    elif any(sources[body]["method"] not in _JUMP_METHODS for body in bodies):
        status = "WITHHELD_NON_FOUR_SAMPLE_VELOCITY_SUPPORT_UNAVAILABLE"
    elif any(sources[body]["marginal_velocity_bounds_exact_mps"] is None
             for body in bodies):
        status = "WITHHELD_BODY_VELOCITY_SUPPORT_UNAVAILABLE"
    else:
        velocity = {}
        for body in bodies:
            bounds = sources[body]["marginal_velocity_bounds_exact_mps"]
            velocity[body] = (tuple(bounds["x"]["jump_outer_interval_exact_mps"]),
                              tuple(bounds["y"]["jump_outer_interval_exact_mps"]))
        event = PlanarGroupVelocityIntervalEvent(
            event_id, bodies, velocity, external)
        dynamic = audit_planar_group_velocity_interval_support(
            bodies, [event], False)
        status = dynamic["status"]
    return {
        "method": "BOUNDED_TIME_PLANAR_GROUP_MASS_OUTER_REFERENCE",
        "event_id": event_id,
        "body_order": bodies,
        "source_common_time_result": common_time_result,
        "status": status,
        "dynamic_group_result": dynamic,
        "complete_isolated_group_declared": complete_isolated_group_declared,
        "joint_time_velocity_force_support_declared": False,
        "assumptions": ["FOUR_POSITION_SAMPLES_PER_BODY",
                        "MARGINAL_SLOPE_AND_JUMP_INTERVALS_ONLY",
                        "ONE_COMMON_CONTINUOUS_EVENT_TIME_SUPPORT",
                        "COMPLETE_DECLARED_ISOLATED_PLANAR_GROUP",
                        "NO_INDEPENDENT_JOINT_TIME_VELOCITY_SUPPORT_CLAIM"],
        "uncertainty_status": "OUTER_SUPPORT_ONLY_NO_POSTERIOR_OR_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
