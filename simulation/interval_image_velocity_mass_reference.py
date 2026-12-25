"""Interval image-motion effective inertia with explicit metric-scale gauge."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction

from simulation.interval_mass_contact_reference import (
    IntervalContactEvent,
    audit_interval_shared_mass_contact,
)
from simulation.shared_mass_contact_linear_reference import _exact_finite


@dataclass(frozen=True)
class ImageIntervalContactEvent:
    event_id: str
    contact_edges: Sequence[tuple[str, str, str | None]]
    delta_velocity_interval_pxps: Mapping[str, tuple[float, float]]
    known_external_impulse_interval_Ns: Mapping[str, tuple[float, float]]
    unilateral_contact_ids: Sequence[str] = ()
    shared_force_bias_group_by_body: Mapping[str, str] | None = None


def audit_interval_image_velocity_mass_gauge(
    body_ids: Sequence[str], events: Sequence[ImageIntervalContactEvent],
    common_metric_scale_supported: bool,
    metric_scale_interval_m_per_px: tuple[float, float] | None = None,
    rectangular_joint_support_declared: bool = False,
    independent_scale_calibration_declared: bool = False,
    shared_force_bias_intervals_Ns: Mapping[str, tuple[float, float]] | None = None,
    inequality_cap: int = 10000,
    joint_q_scale_support_complete_declared: bool = False,
) -> dict:
    """Project q=s*m first; label kg bounds by calibration support."""
    if not isinstance(common_metric_scale_supported, bool):
        raise ValueError("common metric scale support must be explicit boolean")
    if not isinstance(independent_scale_calibration_declared, bool):
        raise ValueError("scale independence declaration must be boolean")
    if not isinstance(joint_q_scale_support_complete_declared, bool):
        raise ValueError("joint q/scale support declaration must be boolean")
    if joint_q_scale_support_complete_declared and not independent_scale_calibration_declared:
        raise ValueError("complete joint q/scale support requires independent scale calibration")
    if metric_scale_interval_m_per_px is None:
        if independent_scale_calibration_declared:
            raise ValueError("scale independence requires a supplied scale interval")
        scale_interval = None
    else:
        if not isinstance(metric_scale_interval_m_per_px, (tuple, list)) or len(metric_scale_interval_m_per_px) != 2:
            raise ValueError("metric scale interval requires two bounds")
        scale_interval = tuple(_exact_finite(value, "metric scale")
                               for value in metric_scale_interval_m_per_px)
        if scale_interval[0] <= 0 or scale_interval[0] > scale_interval[1]:
            raise ValueError("metric scale interval must be positive and ordered")
    converted = []
    for event in events:
        if not isinstance(event, ImageIntervalContactEvent):
            raise ValueError("events must use ImageIntervalContactEvent records")
        converted.append(IntervalContactEvent(
            event.event_id, event.contact_edges, event.delta_velocity_interval_pxps,
            event.known_external_impulse_interval_Ns, event.unilateral_contact_ids,
            event.shared_force_bias_group_by_body,
        ))
    # P142's algebra is unit-agnostic. Its mass coordinates here represent
    # q=s*m in kg*m/pixel, never kg, because velocities are px/s.
    effective = audit_interval_shared_mass_contact(
        body_ids, converted, rectangular_joint_support_declared,
        inequality_cap, shared_force_bias_intervals_Ns,
    )
    bodies = effective["body_order"]
    if common_metric_scale_supported:
        q_bounds = {
            body: {key.replace("exact_kg", "exact_kg_m_per_px"): value
                   for key, value in bound.items()}
            for body, bound in effective["mass_bounds_exact"].items()
        }
        q_status = effective["feasibility_status"]
    else:
        q_bounds = {body: {"status": "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"}
                    for body in bodies}
        q_status = "MODEL_INADEQUATE_COMMON_SCALE_UNSUPPORTED"
    joint_support = effective["support_interpretation"] in (
        "EXACT_RECTANGULAR_JOINT_SUPPORT_DECLARED",
        "EXPLICIT_SHARED_FORCE_BIAS_WITH_RECTANGULAR_RESIDUAL_SUPPORT",
    )
    calibrated_joint_projection = (
        independent_scale_calibration_declared and joint_support
        and scale_interval is not None
        and (scale_interval[0] == scale_interval[1]
             or joint_q_scale_support_complete_declared))
    if not common_metric_scale_supported:
        mass_bounds = {body: {"status": "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"}
                       for body in bodies}
        mass_status = {body: "MODEL_INADEQUATE_COMMON_SCALE_UNSUPPORTED" for body in bodies}
    elif scale_interval is None:
        if effective["feasibility_status"] == "INFEASIBLE":
            reason, status = ("WITHHELD_INFEASIBLE_BRANCH",
                              "MODEL_CONFLICT_INTERVAL_CONTACT_BRANCH")
        elif effective["feasibility_status"] == "UNRESOLVED_RESOURCE_LIMIT":
            reason, status = ("WITHHELD_RESOURCE_LIMIT", "UNRESOLVED_RESOURCE_LIMIT")
        else:
            reason, status = ("WITHHELD_UNKNOWN_METRIC_SCALE",
                              "NOT_IDENTIFIABLE_UNKNOWN_METRIC_VELOCITY_SCALE")
        mass_bounds = {body: {"status": reason} for body in bodies}
        mass_status = {body: status for body in bodies}
    else:
        scale_lower, scale_upper = scale_interval
        mass_bounds = {}
        mass_status = {}
        for body, bound in q_bounds.items():
            if "lower_exact_kg_m_per_px" not in bound:
                mass_bounds[body] = {"status": bound["status"]}
                mass_status[body] = ("MODEL_CONFLICT_INTERVAL_CONTACT_BRANCH"
                                     if effective["feasibility_status"] == "INFEASIBLE"
                                     else "UNRESOLVED_RESOURCE_LIMIT")
                continue
            q_lower = bound["lower_exact_kg_m_per_px"]
            q_upper = bound["upper_exact_kg_m_per_px"]
            lower = Fraction(q_lower) / scale_upper if q_lower is not None else None
            upper = Fraction(q_upper) / scale_lower if q_upper is not None else None
            singleton = (lower is not None and upper is not None and lower == upper
                         and not bound["lower_open"] and not bound["upper_open"])
            mass_bounds[body] = {
                "status": ("SINGLETON_CONDITIONAL_INTERVAL_SCALE_MODEL" if (
                    singleton and calibrated_joint_projection
                ) else "INTERVAL_CONDITIONAL_JOINT_SET_MODEL" if calibrated_joint_projection
                    else "OUTER_BOUND_DEPENDENCE_UNMODELED"),
                "lower_exact_kg": str(lower) if lower is not None else None,
                "lower_open": bound["lower_open"] if lower is not None else None,
                "upper_exact_kg": str(upper) if upper is not None else None,
                "upper_open": bound["upper_open"] if upper is not None else None,
            }
            mass_status[body] = (
                "OUTER_BOUND_ONLY_DEPENDENCE_UNRESOLVED" if not calibrated_joint_projection
                else "IDENTIFIABLE_CONDITIONAL_INTERVAL_SCALE_MODEL" if singleton
                else "BOUNDED_CONDITIONAL_INTERVAL_SCALE_MODEL" if upper is not None
                else "NOT_IDENTIFIABLE_UNBOUNDED_EFFECTIVE_INERTIA"
            )
    return {
        "method": "INTERVAL_IMAGE_VELOCITY_MASS_SCALE_GAUGE_REFERENCE",
        "body_order": bodies,
        "event_order": effective["event_order"],
        "effective_inertia_q_status": q_status,
        "effective_inertia_q_bounds_exact": q_bounds,
        "absolute_mass_status": mass_status,
        "absolute_mass_bounds_exact": mass_bounds,
        "metric_scale_interval_exact_m_per_px": (
            [str(value) for value in scale_interval] if scale_interval is not None else None
        ),
        "absolute_mass_support_interpretation": (
            "COMMON_SCALE_MODEL_UNSUPPORTED" if not common_metric_scale_supported
            else "MODEL_CONFLICT_NO_EFFECTIVE_INERTIA_SUPPORT"
            if effective["feasibility_status"] == "INFEASIBLE"
            else "WITHHELD_RESOURCE_LIMIT_EFFECTIVE_INERTIA"
            if effective["feasibility_status"] == "UNRESOLVED_RESOURCE_LIMIT"
            else "NO_METRIC_SCALE_CALIBRATION" if scale_interval is None
            else "CONDITIONAL_JOINT_SET_PROJECTION" if (
                calibrated_joint_projection
            ) else "OUTER_BOUND_DEPENDENCE_UNMODELED"
        ),
        "force_and_velocity_support_interpretation": effective["support_interpretation"],
        "independent_scale_calibration_declared": independent_scale_calibration_declared,
        "joint_q_scale_support_complete_declared": joint_q_scale_support_complete_declared,
        "shared_force_bias_group_order": effective["shared_force_bias_group_order"],
        "common_scale_gauge": (
            "FREE_POSITIVE_SCALE_IF_UNCALIBRATED" if common_metric_scale_supported
            else "COMMON_SCALE_MODEL_UNSUPPORTED"
        ),
        "metric_scale_value_m_per_px": None,
        "absolute_mass_values_kg": None,
        "assumptions": ["FIXED_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "ONE_COMMON_POSITIVE_METRIC_SCALE_IF_SUPPORTED",
                        "INTERVAL_IMAGE_VELOCITIES_PX_PER_SECOND",
                        "INTERVAL_EXTERNAL_IMPULSE_SUPPORT_N_S",
                        "EXISTENTIAL_INTERVAL_CONTACT_DYNAMICS"],
        "uncertainty_status": "SET_MEMBERSHIP_NO_PROBABILITY_OR_COVERAGE_CLAIM",
        "physical_validation_status": "UNVERIFIED",
    }
