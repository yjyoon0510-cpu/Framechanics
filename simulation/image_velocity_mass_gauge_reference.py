"""Structural absolute-mass gauge with one unknown image-to-metric scale."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction

from simulation.shared_mass_contact_linear_reference import (
    CalibratedContactEvent,
    _exact_finite,
    audit_shared_mass_contact_rank,
)


@dataclass(frozen=True)
class ImageVelocityContactEvent:
    event_id: str
    contact_edges: Sequence[tuple[str, str, str | None]]
    delta_velocity_pxps: Mapping[str, float]
    known_external_impulse_Ns: Mapping[str, float]
    unilateral_contact_ids: Sequence[str] = ()


def audit_unknown_metric_velocity_scale_mass_gauge(
    body_ids: Sequence[str], events: Sequence[ImageVelocityContactEvent],
    common_metric_scale_supported: bool,
    metric_scale_interval_m_per_px: tuple[float, float] | None = None,
    independent_scale_calibration_declared: bool = False,
    joint_q_scale_support_complete_declared: bool = False,
) -> dict:
    """Audit q=s*m, then withhold absolute m under the free scale gauge."""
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
            raise ValueError("scale independence cannot be declared without calibration")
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
        if not isinstance(event, ImageVelocityContactEvent):
            raise ValueError("events must use ImageVelocityContactEvent records")
        converted.append(CalibratedContactEvent(
            event.event_id, event.contact_edges, event.delta_velocity_pxps,
            event.known_external_impulse_Ns, event.unilateral_contact_ids,
        ))
    # The shared linear algebra is unit-agnostic; its mass variables here
    # represent q=s*m in kg*m/pixel, never the physical mass in kg.
    effective = audit_shared_mass_contact_rank(body_ids, converted)
    bodies = effective["body_order"]
    if common_metric_scale_supported:
        effective_status = effective["mass_status"]
        effective_ratio_status = effective["mass_ratio_status"]
        effective_ratio_by_pair = effective["mass_ratio_by_pair_id"]
        effective_bounds = {
            body: {key.replace("exact_kg", "exact_kg_m_per_px"): value
                   for key, value in bounds.items()}
            for body, bounds in effective["mass_bounds_exact"].items()
        }
        absolute_status = {
            body: ("NOT_IDENTIFIABLE_UNKNOWN_METRIC_VELOCITY_SCALE"
                   if status in ("IDENTIFIABLE_CONDITIONAL_EXACT_MODEL",
                                 "NOT_IDENTIFIABLE_SHARED_MASS_CONTACT_GAUGE")
                   else status)
            for body, status in effective_status.items()
        }
        model_status = effective["exact_linear_system_status"]
    else:
        effective_status = {body: "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE" for body in bodies}
        effective_ratio_status = {pair: "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"
                                  for pair in effective["mass_ratio_status"]}
        effective_ratio_by_pair = {
            pair_id: {**record, "status": "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"}
            for pair_id, record in effective["mass_ratio_by_pair_id"].items()}
        effective_bounds = {body: {"status": "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"}
                            for body in bodies}
        absolute_status = {body: "NOT_IDENTIFIABLE_NONUNIFORM_IMAGE_SCALE"
                           for body in bodies}
        model_status = "MODEL_INADEQUATE_COMMON_SCALE_UNSUPPORTED"
    if not common_metric_scale_supported:
        absolute_bounds = {body: {"status": "WITHHELD_COMMON_SCALE_MODEL_INADEQUATE"}
                           for body in bodies}
    elif scale_interval is None:
        absolute_bounds = {body: {"status": "WITHHELD_UNKNOWN_METRIC_SCALE"}
                           for body in bodies}
    else:
        scale_lower, scale_upper = scale_interval
        point_scale = scale_lower == scale_upper
        complete_projection = (independent_scale_calibration_declared
                               and (point_scale or joint_q_scale_support_complete_declared))
        absolute_bounds = {}
        for body, q_bounds in effective_bounds.items():
            if "lower_exact_kg_m_per_px" not in q_bounds:
                absolute_bounds[body] = {"status": q_bounds["status"]}
                continue
            q_lower = q_bounds["lower_exact_kg_m_per_px"]
            q_upper = q_bounds["upper_exact_kg_m_per_px"]
            mass_lower = Fraction(q_lower) / scale_upper if q_lower is not None else None
            mass_upper = Fraction(q_upper) / scale_lower if q_upper is not None else None
            singleton = (mass_lower is not None and mass_upper is not None
                         and mass_lower == mass_upper
                         and not q_bounds["lower_open"] and not q_bounds["upper_open"])
            absolute_bounds[body] = {
                "status": ("SINGLETON_CONDITIONAL_SCALE_MODEL"
                           if singleton and complete_projection
                           else "INTERVAL_CONDITIONAL_COMPLETE_JOINT_SCALE_SUPPORT"
                           if complete_projection
                           else "OUTER_BOUND_DEPENDENCE_UNMODELED"),
                "lower_exact_kg": str(mass_lower) if mass_lower is not None else None,
                "lower_open": q_bounds["lower_open"] if mass_lower is not None else None,
                "upper_exact_kg": str(mass_upper) if mass_upper is not None else None,
                "upper_open": q_bounds["upper_open"] if mass_upper is not None else None,
            }
            if absolute_status[body] == "NOT_IDENTIFIABLE_UNKNOWN_METRIC_VELOCITY_SCALE":
                absolute_status[body] = (
                    "IDENTIFIABLE_CONDITIONAL_CALIBRATED_SCALE_MODEL"
                    if singleton and complete_projection
                    else "OUTER_BOUND_ONLY_DEPENDENCE_UNRESOLVED"
                    if not complete_projection
                    else "BOUNDED_CONDITIONAL_CALIBRATED_SCALE_MODEL" if mass_upper is not None
                    else "NOT_IDENTIFIABLE_UNBOUNDED_EFFECTIVE_INERTIA"
                )
    return {
        "method": "UNKNOWN_METRIC_VELOCITY_SCALE_SHARED_MASS_GAUGE_REFERENCE",
        "body_order": bodies,
        "event_order": effective["event_order"],
        "model_status": model_status,
        "effective_inertia_q_status": effective_status,
        "effective_inertia_q_bounds_exact": effective_bounds,
        "mass_ratio_status": effective_ratio_status,
        "mass_ratio_by_pair_id": effective_ratio_by_pair,
        "legacy_mass_ratio_key_collisions": effective[
            "legacy_mass_ratio_key_collisions"],
        "absolute_mass_status": absolute_status,
        "absolute_mass_bounds_exact": absolute_bounds,
        "metric_scale_interval_exact_m_per_px": (
            [str(value) for value in scale_interval] if scale_interval is not None else None
        ),
        "scale_dependency_status": (
            "COMMON_SCALE_MODEL_UNSUPPORTED" if not common_metric_scale_supported
            else "NO_METRIC_SCALE_CALIBRATION" if scale_interval is None
            else "INDEPENDENT_POINT_SCALE_CALIBRATION_DEPENDENCE_IRRELEVANT"
            if independent_scale_calibration_declared
            and scale_interval[0] == scale_interval[1]
            else "COMPLETE_JOINT_Q_SCALE_SUPPORT_DECLARED"
            if joint_q_scale_support_complete_declared
            else "INDEPENDENT_SCALE_CALIBRATION_JOINT_SUPPORT_UNRESOLVED"
            if independent_scale_calibration_declared
            else "DEPENDENCE_UNMODELED_OUTER_BOUND"
        ),
        "independent_scale_calibration_declared": independent_scale_calibration_declared,
        "joint_q_scale_support_complete_declared": joint_q_scale_support_complete_declared,
        "common_scale_gauge": (
            "s_to_lambda_s_and_m_to_m_over_lambda_FOR_ANY_POSITIVE_LAMBDA"
            if common_metric_scale_supported else "COMMON_SCALE_MODEL_UNSUPPORTED"
        ),
        "metric_scale_m_per_px": None,
        "absolute_mass_values_kg": None,
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "ONE_POSITIVE_METRIC_M_PER_PIXEL_SCALE_IF_SUPPORTED",
                        "IMAGE_VELOCITY_CHANGES_PX_PER_SECOND_NOT_METRIC",
                        "EXACT_KNOWN_EXTERNAL_IMPULSES_AND_DECLARED_UNILATERAL_SIGNS"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
