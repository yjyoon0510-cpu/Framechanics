"""Conditional whole-body mass support from fully calibrated modal factors."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from fractions import Fraction

from simulation.shared_mass_contact_linear_reference import _exact_finite


@dataclass(frozen=True)
class CalibratedModalMassObservation:
    mode_id: str
    angular_frequency_squared_rad2_s2_interval: tuple[float, float]
    stiffness_Npm_interval: tuple[float, float] | None = None
    participation_interval: tuple[float, float] | None = None
    independent_stiffness_calibration_declared: bool = False
    independent_participation_calibration_declared: bool = False
    body_mode_attribution_declared: bool = False


def _positive_interval(values: tuple[float, float], label: str) -> tuple[Fraction, Fraction]:
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} requires lower and upper endpoints")
    lower, upper = (_exact_finite(value, label) for value in values)
    if lower <= 0 or lower > upper:
        raise ValueError(f"{label} must be positive and ordered")
    return lower, upper


def audit_calibrated_modal_mass_support(
    body_id: str, modes: Sequence[CalibratedModalMassObservation],
    fixed_mode_family_declared: bool,
    joint_rectangular_support_declared: bool = False,
) -> dict:
    """Intersect selected-model modal mass supports without acoustic attribution."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    if not modes:
        raise ValueError("at least one modal observation is required")
    if not isinstance(fixed_mode_family_declared, bool):
        raise ValueError("fixed mode family declaration must be boolean")
    if not isinstance(joint_rectangular_support_declared, bool):
        raise ValueError("joint support declaration must be boolean")
    observed = {}
    for mode in modes:
        if not isinstance(mode, CalibratedModalMassObservation):
            raise ValueError("modes must use CalibratedModalMassObservation")
        if (not isinstance(mode.mode_id, str) or not mode.mode_id
                or mode.mode_id in observed):
            raise ValueError("mode IDs must be unique nonempty strings")
        frequency_squared = _positive_interval(
            mode.angular_frequency_squared_rad2_s2_interval,
            "angular frequency squared")
        stiffness = (_positive_interval(mode.stiffness_Npm_interval, "modal stiffness")
                     if mode.stiffness_Npm_interval is not None else None)
        participation = (_positive_interval(mode.participation_interval,
                                             "modal participation factor")
                         if mode.participation_interval is not None else None)
        stiffness_independent = mode.independent_stiffness_calibration_declared
        participation_independent = mode.independent_participation_calibration_declared
        body_attributed = mode.body_mode_attribution_declared
        if (not isinstance(stiffness_independent, bool)
                or not isinstance(participation_independent, bool)
                or not isinstance(body_attributed, bool)):
            raise ValueError("modal admission declarations must be boolean")
        if (stiffness_independent and stiffness is None
                or participation_independent and participation is None):
            raise ValueError("independence declaration requires its calibration interval")
        observed[mode.mode_id] = (frequency_squared, stiffness, participation,
                                  stiffness_independent, participation_independent,
                                  body_attributed)
    mode_results = {}
    admitted: list[tuple[Fraction, Fraction]] = []
    for mode_id in sorted(observed):
        (omega2, stiffness, participation, stiffness_independent,
         participation_independent, body_attributed) = observed[mode_id]
        record = {
            "angular_frequency_squared_interval_exact_rad2_s2":
                [str(value) for value in omega2],
            "stiffness_interval_exact_Npm": (
                [str(value) for value in stiffness] if stiffness is not None else None),
            "participation_interval_exact": (
                [str(value) for value in participation]
                if participation is not None else None),
            "independent_stiffness_calibration_declared": stiffness_independent,
            "independent_participation_calibration_declared": participation_independent,
            "body_mode_attribution_declared": body_attributed,
        }
        if not fixed_mode_family_declared:
            record["status"] = "WITHHELD_FIXED_MODE_FAMILY_UNDECLARED"
        elif stiffness is None or participation is None:
            record["status"] = (
                "WITHHELD_MISSING_STIFFNESS_AND_PARTICIPATION"
                if stiffness is None and participation is None else
                "WITHHELD_MISSING_STIFFNESS_CALIBRATION"
                if stiffness is None else
                "WITHHELD_MISSING_PARTICIPATION_CALIBRATION")
        elif not body_attributed:
            record["status"] = "WITHHELD_BODY_MODE_ATTRIBUTION_UNDECLARED"
        elif not stiffness_independent or not participation_independent:
            record["status"] = (
                "WITHHELD_BOTH_CALIBRATION_INDEPENDENCE_DECLARATIONS"
                if not stiffness_independent and not participation_independent else
                "WITHHELD_STIFFNESS_INDEPENDENCE_UNDECLARED"
                if not stiffness_independent else
                "WITHHELD_PARTICIPATION_INDEPENDENCE_UNDECLARED")
        else:
            lower = stiffness[0] / (participation[1] * omega2[1])
            upper = stiffness[1] / (participation[0] * omega2[0])
            admitted.append((lower, upper))
            record.update({
                "status": "ADMITTED_CONDITIONAL_MODAL_MASS_SUPPORT",
                "mass_lower_exact_kg": str(lower),
                "mass_upper_exact_kg": str(upper),
            })
        mode_results[mode_id] = record
    if not fixed_mode_family_declared:
        status = "WITHHELD_FIXED_MODE_FAMILY_UNDECLARED"
        support = {"status": status}
    elif not admitted:
        status = "NOT_IDENTIFIABLE_MISSING_ADMISSIBLE_BODY_MODAL_CONSTRAINT"
        support = {"status": status}
    else:
        lower = max(pair[0] for pair in admitted)
        upper = min(pair[1] for pair in admitted)
        if lower > upper:
            status = "MODEL_CONFLICT_SELECTED_MODAL_FAMILY"
            support = {"status": status}
        else:
            status = (
                "IDENTIFIABLE_CONDITIONAL_CALIBRATED_MODAL_FAMILY"
                if joint_rectangular_support_declared and lower == upper else
                "BOUNDED_CONDITIONAL_CALIBRATED_MODAL_FAMILY"
                if joint_rectangular_support_declared else
                "OUTER_BOUND_ONLY_MODAL_DEPENDENCE_UNRESOLVED")
            support = {
                "status": ("SINGLETON_CONDITIONAL_EXACT_SET"
                           if joint_rectangular_support_declared and lower == upper else
                           "INTERVAL_CONDITIONAL_EXACT_SET"
                           if joint_rectangular_support_declared else
                           "SINGLETON_OUTER_BOUND" if lower == upper else
                           "INTERVAL_OUTER_BOUND"),
                "lower_exact_kg": str(lower),
                "upper_exact_kg": str(upper),
                "support_interpretation": (
                    "CONDITIONAL_DECLARED_JOINT_RECTANGLE"
                    if joint_rectangular_support_declared else
                    "OUTER_BOUND_ONLY_UNDECLARED_JOINT_SUPPORT"),
            }
    return {
        "method": "CONDITIONAL_CALIBRATED_MODAL_BODY_MASS_SUPPORT_REFERENCE",
        "body_id": body_id,
        "mode_order": sorted(observed),
        "mode_supports": mode_results,
        "fixed_mode_family_declared": fixed_mode_family_declared,
        "joint_rectangular_support_declared": joint_rectangular_support_declared,
        "mass_status": status,
        "mass_support_exact": support,
        "absolute_mass_value_kg": None,
        "assumptions": ["SMALL_VIBRATION_ONE_MODE_RELATION_PER_ADMITTED_MODE",
                        "ONE_GLOBAL_POSITIVE_WHOLE_BODY_MASS",
                        "FIXED_MODAL_COORDINATE_AND_PARTICIPATION_CONVENTION",
                        "STIFFNESS_AND_PARTICIPATION_INDEPENDENCE_EXPLICITLY_DECLARED_IF_ADMITTED",
                        "BODY_MODE_ATTRIBUTION_EXPLICITLY_DECLARED_IF_ADMITTED",
                        "ANGULAR_FREQUENCY_SQUARED_SUPPORT_SUPPLIED_WITHOUT_PI_APPROXIMATION",
                        "MARGINAL_SUPPORT_OUTER_UNLESS_JOINT_RECTANGLE_DECLARED"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_COVERAGE_CALIBRATION",
        "physical_validation_status": "UNVERIFIED",
    }
