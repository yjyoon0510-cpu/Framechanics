"""Set-based dynamic/modal mass triangulation under explicit dependencies."""

from __future__ import annotations

from fractions import Fraction


_SET_STATUSES = {"SINGLETON_CONDITIONAL_EXACT_SET", "INTERVAL_CONDITIONAL_EXACT_SET",
                 "SINGLETON_OUTER_BOUND", "INTERVAL_OUTER_BOUND"}
_DYNAMIC_METHODS = {
    "EXACT_PLANAR_GROUP_BOUNDED_EXTERNAL_IMPULSE_FEASIBILITY_REFERENCE",
    "PLANAR_WHOLE_GROUP_BOUNDED_VELOCITY_FORCE_REFERENCE",
}


def _dynamic_support_complete(result: dict) -> bool:
    return (result["joint_rectangular_support_declared"]
            or result.get("joint_polyhedral_support_declared", False))


def _dynamic_model_conflict(result: dict) -> bool:
    return result["status"].startswith("MODEL_CONFLICT_")


def _endpoint(value: str | None) -> Fraction | None:
    return Fraction(value) if value is not None else None


def _lower(left: tuple[Fraction | None, bool],
           right: tuple[Fraction | None, bool]) -> tuple[Fraction | None, bool]:
    if left[0] is None:
        return right
    if right[0] is None:
        return left
    if left[0] > right[0]:
        return left
    if right[0] > left[0]:
        return right
    return left[0], left[1] or right[1]


def _upper(left: tuple[Fraction | None, bool],
           right: tuple[Fraction | None, bool]) -> tuple[Fraction | None, bool]:
    if left[0] is None:
        return right
    if right[0] is None:
        return left
    if left[0] < right[0]:
        return left
    if right[0] < left[0]:
        return right
    return left[0], left[1] or right[1]


def audit_dynamic_modal_mass_support(
    body_id: str, dynamic_result: dict, modal_result: dict,
    independent_evidence_lineage_declared: bool = False,
    channel_private_nuisance_given_mass_declared: bool = False,
) -> dict:
    """Intersect two selected-model mass supports without probabilistic fusion."""
    if not isinstance(independent_evidence_lineage_declared, bool):
        raise ValueError("cross-channel independence declaration must be boolean")
    if not isinstance(channel_private_nuisance_given_mass_declared, bool):
        raise ValueError("conditional nuisance separability declaration must be boolean")
    if (not isinstance(body_id, str) or not body_id
            or not isinstance(dynamic_result, dict)
            or dynamic_result.get("method") not in _DYNAMIC_METHODS
            or body_id not in dynamic_result.get("body_order", ())):
        raise ValueError("dynamic channel must be a whole-group result for the body")
    if (not isinstance(modal_result, dict)
            or modal_result.get("method")
            != "CONDITIONAL_CALIBRATED_MODAL_BODY_MASS_SUPPORT_REFERENCE"
            or modal_result.get("body_id") != body_id):
        raise ValueError("modal channel must target the same body")
    dynamic_bound = dynamic_result["mass_bounds_exact"][body_id]
    modal_bound = modal_result["mass_support_exact"]
    dynamic_conflict = _dynamic_model_conflict(dynamic_result)
    modal_conflict = modal_result["mass_status"] == "MODEL_CONFLICT_SELECTED_MODAL_FAMILY"
    if dynamic_conflict or modal_conflict:
        status = ("MODEL_CONFLICT_BOTH_SELECTED_CHANNELS" if dynamic_conflict and modal_conflict
                  else "MODEL_CONFLICT_DYNAMIC_CHANNEL" if dynamic_conflict
                  else "MODEL_CONFLICT_MODAL_CHANNEL")
        support = {"status": status}
    elif dynamic_bound["status"] not in _SET_STATUSES or modal_bound["status"] not in _SET_STATUSES:
        status = "WITHHELD_CHANNEL_SUPPORT_UNAVAILABLE"
        support = {"status": status}
    else:
        dynamic_lower = (_endpoint(dynamic_bound["lower_exact_kg"]),
                         bool(dynamic_bound["lower_open"]))
        dynamic_upper = (_endpoint(dynamic_bound["upper_exact_kg"]),
                         bool(dynamic_bound["upper_open"]))
        modal_lower = (_endpoint(modal_bound["lower_exact_kg"]), False)
        modal_upper = (_endpoint(modal_bound["upper_exact_kg"]), False)
        lower, lower_open = _lower(dynamic_lower, modal_lower)
        upper, upper_open = _upper(dynamic_upper, modal_upper)
        conflict = (lower is not None and upper is not None and
                    (lower > upper or lower == upper and (lower_open or upper_open)))
        if conflict:
            status = "MODEL_CONFLICT_INCOMPATIBLE_DYNAMIC_MODAL_SUPPORTS"
            support = {"status": status}
        else:
            complete_dynamic = _dynamic_support_complete(dynamic_result)
            complete_modal = modal_result["joint_rectangular_support_declared"]
            exact_joint = (complete_dynamic and complete_modal
                           and independent_evidence_lineage_declared
                           and channel_private_nuisance_given_mass_declared)
            singleton = lower is not None and lower == upper
            status = ("IDENTIFIABLE_CONDITIONAL_INDEPENDENT_DYNAMIC_MODAL_MODELS"
                      if exact_joint and singleton else
                      "BOUNDED_CONDITIONAL_INDEPENDENT_DYNAMIC_MODAL_MODELS"
                      if exact_joint else
                      "OUTER_BOUND_ONLY_CHANNEL_DEPENDENCE_UNRESOLVED")
            support = {
                "status": ("SINGLETON_CONDITIONAL_EXACT_SET" if singleton and exact_joint
                           else "INTERVAL_CONDITIONAL_EXACT_SET" if exact_joint
                           else "SINGLETON_OUTER_BOUND" if singleton
                           else "INTERVAL_OUTER_BOUND"),
                "lower_exact_kg": str(lower) if lower is not None else None,
                "lower_open": lower_open if lower is not None else None,
                "upper_exact_kg": str(upper) if upper is not None else None,
                "upper_open": upper_open if upper is not None else None,
                "support_interpretation": (
                    "CONDITIONAL_INDEPENDENT_COMPLETE_CHANNEL_SUPPORTS" if exact_joint
                    else "OUTER_BOUND_ONLY_DEPENDENCE_OR_COMPLETENESS_UNRESOLVED"),
            }
    return {
        "method": "DYNAMIC_MODAL_MASS_SET_TRIANGULATION_REFERENCE",
        "body_id": body_id,
        "dynamic_channel_result": dynamic_result,
        "modal_channel_result": modal_result,
        "dynamic_channel_mass_status": dynamic_result["mass_status"][body_id],
        "modal_channel_mass_status": modal_result["mass_status"],
        "independent_evidence_lineage_declared": independent_evidence_lineage_declared,
        "channel_private_nuisance_given_mass_declared": (
            channel_private_nuisance_given_mass_declared),
        "joint_mass_status": status,
        "joint_mass_support_exact": support,
        "absolute_mass_value_kg": None,
        "assumptions": ["SAME_ANONYMOUS_BODY_ACROSS_CHANNELS",
                        "SELECTED_DYNAMIC_AND_MODAL_FORWARD_MODELS",
                        "COMPLETE_SUPPORTS_INDEPENDENT_LINEAGE_AND_CONDITIONALLY_PRIVATE_NUISANCE_REQUIRED_FOR_EXACT_INTERSECTION",
                        "NO_AVERAGING_OF_INCOMPATIBLE_EVIDENCE"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_POSTERIOR_OR_COVERAGE_CALIBRATION",
        "physical_validation_status": "UNVERIFIED",
    }
