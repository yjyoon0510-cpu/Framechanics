"""Mass gauge with image motion timed on an uncalibrated camera clock."""

from __future__ import annotations

from collections.abc import Sequence
from fractions import Fraction

from simulation.image_velocity_mass_gauge_reference import (
    ImageVelocityContactEvent,
    audit_unknown_metric_velocity_scale_mass_gauge,
)
from simulation.shared_mass_contact_linear_reference import _exact_finite


def _positive_interval(values: tuple[float, float] | None, label: str) -> tuple[Fraction, Fraction] | None:
    if values is None:
        return None
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} requires two finite bounds")
    lower, upper = (_exact_finite(value, label) for value in values)
    if lower <= 0 or lower > upper:
        raise ValueError(f"{label} must be positive and ordered")
    return lower, upper


def audit_spatiotemporal_image_mass_gauge(
    body_ids: Sequence[str], events: Sequence[ImageVelocityContactEvent],
    common_spatial_scale_supported: bool,
    spatial_scale_interval_m_per_px: tuple[float, float] | None = None,
    time_rate_interval_physical_s_per_camera_s: tuple[float, float] | None = None,
    independent_calibrations_declared: bool = False,
    joint_q_scale_rate_support_complete_declared: bool = False,
) -> dict:
    """Audit q=m*s/r, then propagate scale and rate support to kg."""
    if not isinstance(independent_calibrations_declared, bool):
        raise ValueError("calibration independence declaration must be boolean")
    if not isinstance(joint_q_scale_rate_support_complete_declared, bool):
        raise ValueError("joint q/scale/rate support declaration must be boolean")
    spatial = _positive_interval(spatial_scale_interval_m_per_px, "spatial scale")
    temporal = _positive_interval(time_rate_interval_physical_s_per_camera_s, "camera time rate")
    if independent_calibrations_declared and (spatial is None or temporal is None):
        raise ValueError("independence requires both spatial and temporal calibrations")
    if joint_q_scale_rate_support_complete_declared and (
            not independent_calibrations_declared or spatial is None or temporal is None):
        raise ValueError("complete joint support requires both independent calibrations")
    # The algebraic q audit is valid with u in px/camera-second because
    # q=m*s/r carries the unknown clock-rate conversion.
    effective = audit_unknown_metric_velocity_scale_mass_gauge(
        body_ids, events, common_spatial_scale_supported
    )
    bodies = effective["body_order"]
    if not common_spatial_scale_supported:
        reason = "WITHHELD_COMMON_SPATIOTEMPORAL_SCALE_MODEL_INADEQUATE"
        mass_bounds = {body: {"status": reason} for body in bodies}
        mass_status = {body: "MODEL_INADEQUATE_COMMON_SCALE_UNSUPPORTED" for body in bodies}
        support = "COMMON_SCALE_MODEL_UNSUPPORTED"
    elif effective["model_status"] == "MODEL_CONFLICT":
        mass_bounds = {body: {"status": "WITHHELD_INFEASIBLE_BRANCH"} for body in bodies}
        mass_status = {body: "MODEL_CONFLICT_EXACT_CONTACT_BRANCH" for body in bodies}
        support = "INFEASIBLE_CONTACT_BRANCH"
    elif spatial is None or temporal is None:
        reason = ("WITHHELD_UNKNOWN_SPATIAL_AND_CAMERA_TIME_SCALE" if spatial is None and temporal is None
                  else "WITHHELD_UNKNOWN_SPATIAL_SCALE" if spatial is None
                  else "WITHHELD_UNKNOWN_CAMERA_TIME_RATE")
        mass_bounds = {body: {"status": reason} for body in bodies}
        mass_status = {body: "NOT_IDENTIFIABLE_UNCALIBRATED_SPATIOTEMPORAL_SCALE"
                       for body in bodies}
        support = "MISSING_SPATIAL_OR_TEMPORAL_CALIBRATION"
    else:
        spatial_low, spatial_high = spatial
        time_low, time_high = temporal
        point_calibrations = (spatial_low == spatial_high
                              and time_low == time_high)
        mass_bounds = {}
        mass_status = {}
        for body, q_bound in effective["effective_inertia_q_bounds_exact"].items():
            if "lower_exact_kg_m_per_px" not in q_bound:
                mass_bounds[body] = {"status": q_bound["status"]}
                mass_status[body] = q_bound["status"]
                continue
            q_low = q_bound["lower_exact_kg_m_per_px"]
            q_high = q_bound["upper_exact_kg_m_per_px"]
            lower = Fraction(q_low) * time_low / spatial_high if q_low is not None else None
            upper = Fraction(q_high) * time_high / spatial_low if q_high is not None else None
            singleton = (lower is not None and upper is not None and lower == upper
                         and not q_bound["lower_open"] and not q_bound["upper_open"])
            justified = (independent_calibrations_declared
                         and (point_calibrations
                              or joint_q_scale_rate_support_complete_declared))
            mass_bounds[body] = {
                "status": ("SINGLETON_CONDITIONAL_SPATIOTEMPORAL_MODEL"
                           if singleton and justified
                           else "INTERVAL_CONDITIONAL_COMPLETE_JOINT_CALIBRATION_SUPPORT"
                           if justified else "OUTER_BOUND_DEPENDENCE_UNMODELED"),
                "lower_exact_kg": str(lower) if lower is not None else None,
                "lower_open": q_bound["lower_open"] if lower is not None else None,
                "upper_exact_kg": str(upper) if upper is not None else None,
                "upper_open": q_bound["upper_open"] if upper is not None else None,
            }
            mass_status[body] = (
                "IDENTIFIABLE_CONDITIONAL_SPATIOTEMPORAL_MODEL"
                if singleton and justified
                else "OUTER_BOUND_ONLY_DEPENDENCE_UNRESOLVED" if not justified
                else "BOUNDED_CONDITIONAL_SPATIOTEMPORAL_MODEL" if upper is not None
                else "NOT_IDENTIFIABLE_UNBOUNDED_EFFECTIVE_INERTIA"
            )
        support = ("INDEPENDENT_POINT_SPATIAL_AND_TIME_CALIBRATIONS_DEPENDENCE_IRRELEVANT"
                   if independent_calibrations_declared and point_calibrations else
                   "COMPLETE_JOINT_Q_SCALE_RATE_SUPPORT_DECLARED"
                   if joint_q_scale_rate_support_complete_declared else
                   "INDEPENDENT_CALIBRATIONS_JOINT_SUPPORT_UNRESOLVED"
                   if independent_calibrations_declared else
                   "DEPENDENCE_UNMODELED_OUTER_BOUND")
    return {
        "method": "SPATIOTEMPORAL_IMAGE_MASS_SCALE_GAUGE_REFERENCE",
        "body_order": bodies,
        "event_order": effective["event_order"],
        "effective_inertia_q_status": effective["effective_inertia_q_status"],
        "effective_inertia_q_bounds_exact": effective["effective_inertia_q_bounds_exact"],
        "mass_ratio_status": effective["mass_ratio_status"],
        "mass_ratio_by_pair_id": effective["mass_ratio_by_pair_id"],
        "legacy_mass_ratio_key_collisions": effective[
            "legacy_mass_ratio_key_collisions"],
        "absolute_mass_status": mass_status,
        "absolute_mass_bounds_exact": mass_bounds,
        "spatial_scale_interval_exact_m_per_px": (
            [str(value) for value in spatial] if spatial is not None else None
        ),
        "time_rate_interval_exact_physical_s_per_camera_s": (
            [str(value) for value in temporal] if temporal is not None else None
        ),
        "calibration_support_status": support,
        "independent_calibrations_declared": independent_calibrations_declared,
        "joint_q_scale_rate_support_complete_declared": (
            joint_q_scale_rate_support_complete_declared),
        "spatiotemporal_mass_gauge": "q=m*s/r; m_to_m_over_lambda_with_s_to_lambda_s_OR_r_to_r_over_lambda",
        "absolute_mass_values_kg": None,
        "assumptions": ["FIXED_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "ONE_COMMON_SPATIAL_M_PER_PIXEL_SCALE_IF_SUPPORTED",
                        "ONE_COMMON_POSITIVE_CAMERA_TO_PHYSICAL_TIME_RATE",
                        "IMAGE_VELOCITY_PX_PER_CAMERA_CLOCK_SECOND",
                        "EXACT_DECLARED_EXTERNAL_IMPULSES"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
