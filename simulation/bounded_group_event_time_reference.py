"""Common continuous event-time support across anonymous body trajectories."""

from __future__ import annotations

from collections.abc import Mapping
from fractions import Fraction


_ADMITTED = {
    "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_TIME",
    "BOUNDED_CONDITIONAL_CONTINUOUS_EVENT_TIME",
    "OUTER_TIME_SUPPORT_POSITION_DEPENDENCE_UNRESOLVED",
    "OUTER_TIME_SUPPORT_PAIRWISE_NECESSARY_ONLY",
    "OUTER_CONTACT_TIME_SUPPORT_UNCERTAIN_TIMESTAMPS",
}
_SUPPORT_FIELD = {
    "BOUNDED_CONTINUOUS_AFFINE_EVENT_TIME_REFERENCE":
        "event_time_support_exact_seconds",
    "MULTISAMPLE_AFFINE_EVENT_TIME_OUTER_REFERENCE":
        "event_time_outer_support_exact_seconds",
    "UNCERTAIN_TIMESTAMP_AFFINE_EVENT_TIME_OUTER_REFERENCE":
        "outer_contact_time_hull_exact_seconds",
}
_OUTER = {"OUTER_TIME_SUPPORT_POSITION_DEPENDENCE_UNRESOLVED",
          "OUTER_TIME_SUPPORT_PAIRWISE_NECESSARY_ONLY",
          "OUTER_CONTACT_TIME_SUPPORT_UNCERTAIN_TIMESTAMPS"}


def audit_bounded_common_event_time(
    event_id: str,
    body_time_support_results: Mapping[str, dict],
    joint_cross_body_position_support_declared: bool = False,
) -> dict:
    """Intersect declared body supports without selecting one body time."""
    if not isinstance(event_id, str) or not event_id:
        raise ValueError("event ID must be a nonempty string")
    if not isinstance(joint_cross_body_position_support_declared, bool):
        raise ValueError("cross-body joint position declaration must be boolean")
    if not isinstance(body_time_support_results, Mapping) or not body_time_support_results:
        raise ValueError("at least one anonymous body time support is required")
    bodies = sorted(body_time_support_results)
    if any(not isinstance(body, str) or not body for body in bodies):
        raise ValueError("body IDs must be nonempty strings")
    first = body_time_support_results[bodies[0]]
    if not isinstance(first, dict) or first.get("method") not in _SUPPORT_FIELD:
        raise ValueError("body results must use continuous event-time support")
    window = first["search_interval_exact_seconds"]
    for body in bodies:
        result = body_time_support_results[body]
        if (not isinstance(result, dict) or result.get("method") not in _SUPPORT_FIELD
                or result.get("body_id") != body
                or result["search_interval_exact_seconds"] != window):
            raise ValueError("all bodies must share the same event-time search window")
    statuses = {body: body_time_support_results[body]["status"] for body in bodies}
    conflicting = [body for body in bodies if statuses[body].startswith("MODEL_CONFLICT_")]
    withheld = [body for body in bodies if statuses[body] not in _ADMITTED
                and body not in conflicting]
    support = None
    value = None
    if conflicting:
        status = "MODEL_CONFLICT_BODY_AFFINE_TIME_SUPPORT"
    elif withheld:
        status = "WITHHELD_BODY_AFFINE_TIME_SUPPORT"
    else:
        intervals = {
            body: tuple(Fraction(value) for value in
                        body_time_support_results[body][
                            _SUPPORT_FIELD[body_time_support_results[body]["method"]]])
            for body in bodies}
        lower = max(pair[0] for pair in intervals.values())
        upper = min(pair[1] for pair in intervals.values())
        if lower > upper:
            status = "MODEL_CONFLICT_COMMON_CONTINUOUS_EVENT_TIME"
        else:
            support = [str(lower), str(upper)]
            outer = (not joint_cross_body_position_support_declared
                     or any(statuses[body] in _OUTER for body in bodies))
            if outer:
                status = "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED"
            elif lower == upper:
                status = "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME"
                value = str(lower)
            else:
                status = "BOUNDED_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME"
    return {
        "method": "BOUNDED_COMMON_CONTINUOUS_EVENT_TIME_REFERENCE",
        "event_id": event_id,
        "body_order": bodies,
        "search_interval_exact_seconds": window,
        "body_time_support_results": {
            body: body_time_support_results[body] for body in bodies},
        "body_result_method": {
            body: body_time_support_results[body]["method"] for body in bodies},
        "body_status": statuses,
        "conflicting_body_ids": conflicting,
        "withheld_body_ids": withheld,
        "joint_cross_body_position_support_declared":
            joint_cross_body_position_support_declared,
        "status": status,
        "common_event_time_support_exact_seconds": support,
        "common_event_time_identified_exact_seconds": value,
        "assumptions": ["ONE_COMMON_CONTINUOUS_CONTACT_TIME",
                        "SAME_DECLARED_OBSERVATION_FREE_TIME_WINDOW",
                        "NO_BODY_PARTICIPATION_OR_CONTACT_PROOF",
                        "NO_BOUNDED_TIME_MASS_INFERENCE"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
