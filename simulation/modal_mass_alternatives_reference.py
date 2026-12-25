"""Finite modal ownership and calibration alternatives over common frequencies."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass

from simulation.modal_mass_support_reference import (
    CalibratedModalMassObservation, audit_calibrated_modal_mass_support,
)


@dataclass(frozen=True)
class ModalMassBranch:
    branch_id: str
    modes: Sequence[CalibratedModalMassObservation]
    fixed_mode_family_declared: bool
    joint_rectangular_support_declared: bool = False


def audit_modal_mass_alternatives(
    body_id: str, branches: Sequence[ModalMassBranch],
) -> dict:
    """Keep alternative source/model assignments without averaging masses."""
    if not branches:
        raise ValueError("at least one modal branch is required")
    results = {}
    signature: tuple | None = None
    for branch in branches:
        if not isinstance(branch, ModalMassBranch):
            raise ValueError("modal branches must use ModalMassBranch")
        if (not isinstance(branch.branch_id, str) or not branch.branch_id
                or branch.branch_id in results):
            raise ValueError("modal branch IDs must be unique nonempty strings")
        result = audit_calibrated_modal_mass_support(
            body_id, branch.modes, branch.fixed_mode_family_declared,
            branch.joint_rectangular_support_declared)
        observed = tuple((mode_id, tuple(result["mode_supports"][mode_id]
                                         ["angular_frequency_squared_interval_exact_rad2_s2"]))
                         for mode_id in result["mode_order"])
        if signature is None:
            signature = observed
        elif observed != signature:
            raise ValueError("modal branches must share frequency observations")
        results[branch.branch_id] = result
    order = sorted(results)
    constrained_statuses = (
        "IDENTIFIABLE_CONDITIONAL_CALIBRATED_MODAL_FAMILY",
        "BOUNDED_CONDITIONAL_CALIBRATED_MODAL_FAMILY",
        "OUTER_BOUND_ONLY_MODAL_DEPENDENCE_UNRESOLVED",
    )
    constrained = [name for name in order
                   if results[name]["mass_status"] in constrained_statuses]
    unconstrained = [name for name in order if results[name]["mass_status"] in (
        "WITHHELD_FIXED_MODE_FAMILY_UNDECLARED",
        "NOT_IDENTIFIABLE_MISSING_ADMISSIBLE_BODY_MODAL_CONSTRAINT")]
    conflicting = [name for name in order if name not in constrained
                   and name not in unconstrained]
    value = None
    if unconstrained:
        status = "NOT_IDENTIFIABLE_IN_UNCONSTRAINED_MODAL_BRANCH"
    elif not constrained:
        status = "MODEL_CONFLICT_ALL_DECLARED_MODAL_BRANCHES"
    elif any(results[name]["mass_status"]
             == "OUTER_BOUND_ONLY_MODAL_DEPENDENCE_UNRESOLVED"
             for name in constrained):
        status = "OUTER_SUPPORT_IN_MODAL_BRANCH"
    elif any(results[name]["mass_status"]
             == "BOUNDED_CONDITIONAL_CALIBRATED_MODAL_FAMILY"
             for name in constrained):
        status = "NOT_IDENTIFIABLE_IN_FEASIBLE_MODAL_BRANCH"
    else:
        values = {results[name]["mass_support_exact"]["lower_exact_kg"]
                  for name in constrained}
        if len(values) == 1:
            status = "INVARIANT_EXACT_VALUE_ACROSS_FEASIBLE_DECLARED_MODAL_BRANCHES"
            value = next(iter(values))
        else:
            status = "MODEL_DEPENDENT_MODAL_BRANCH_VALUE"
    return {
        "method": "FINITE_MODAL_BODY_ATTRIBUTION_AND_CALIBRATION_ALTERNATIVES_REFERENCE",
        "body_id": body_id,
        "frequency_observation_order": list(signature or ()),
        "branch_order": order,
        "branch_results": {name: results[name] for name in order},
        "constrained_branch_ids": constrained,
        "unconstrained_branch_ids": unconstrained,
        "conflicting_branch_ids": conflicting,
        "body_mass_status_across_branches": status,
        "body_mass_identified_exact_kg_across_branches": value,
        "branch_probabilities": None,
        "assumptions": ["SAME_FREQUENCY_OBSERVATIONS_ACROSS_DECLARED_BRANCHES",
                        "FINITE_UNWEIGHTED_MODE_OWNERSHIP_AND_CALIBRATION_ALTERNATIVES",
                        "SELECTED_MODAL_FAMILIES_ONLY"],
        "uncertainty_status": "SUPPORT_SET_AND_UNWEIGHTED_MODEL_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
