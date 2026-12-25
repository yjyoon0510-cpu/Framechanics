"""Dynamic mass support across finite modal source/model alternatives."""

from __future__ import annotations

from simulation.dynamic_modal_mass_fusion_reference import (
    _DYNAMIC_METHODS, _dynamic_model_conflict, _dynamic_support_complete,
    audit_dynamic_modal_mass_support,
)


_SET_STATUSES = {"SINGLETON_CONDITIONAL_EXACT_SET", "INTERVAL_CONDITIONAL_EXACT_SET",
                 "SINGLETON_OUTER_BOUND", "INTERVAL_OUTER_BOUND"}
_MODAL_SUPPORT_STATUSES = {
    "IDENTIFIABLE_CONDITIONAL_CALIBRATED_MODAL_FAMILY",
    "BOUNDED_CONDITIONAL_CALIBRATED_MODAL_FAMILY",
    "OUTER_BOUND_ONLY_MODAL_DEPENDENCE_UNRESOLVED",
}


def audit_dynamic_mass_across_modal_alternatives(
    body_id: str, dynamic_result: dict, modal_alternatives_result: dict,
    independent_evidence_lineage_declared: bool = False,
    channel_private_nuisance_given_mass_declared: bool = False,
) -> dict:
    """Keep dynamic-only and dynamic-plus-modal branches separate."""
    if not isinstance(independent_evidence_lineage_declared, bool):
        raise ValueError("cross-channel independence declaration must be boolean")
    if not isinstance(channel_private_nuisance_given_mass_declared, bool):
        raise ValueError("conditional nuisance separability declaration must be boolean")
    if (not isinstance(body_id, str) or not body_id
            or not isinstance(dynamic_result, dict)
            or dynamic_result.get("method") not in _DYNAMIC_METHODS
            or body_id not in dynamic_result.get("body_order", ())):
        raise ValueError("dynamic channel must contain the target body")
    if (not isinstance(modal_alternatives_result, dict)
            or modal_alternatives_result.get("method")
            != "FINITE_MODAL_BODY_ATTRIBUTION_AND_CALIBRATION_ALTERNATIVES_REFERENCE"
            or modal_alternatives_result.get("body_id") != body_id):
        raise ValueError("modal alternatives must target the same body")
    dynamic_bound = dynamic_result["mass_bounds_exact"][body_id]
    dynamic_complete = _dynamic_support_complete(dynamic_result)
    branch_results = {}
    for branch_id in modal_alternatives_result["branch_order"]:
        modal = modal_alternatives_result["branch_results"][branch_id]
        modal_status = modal["mass_status"]
        if _dynamic_model_conflict(dynamic_result):
            status = "MODEL_CONFLICT_DYNAMIC_CHANNEL"
            support = {"status": status}
            channel_use = "DYNAMIC_SELECTED_GROUP_CONFLICT"
        elif modal_status == "MODEL_CONFLICT_SELECTED_MODAL_FAMILY":
            status = "MODEL_CONFLICT_SELECTED_MODAL_BRANCH"
            support = {"status": status}
            channel_use = "MODAL_SELECTED_FAMILY_CONFLICT"
        elif modal_status in _MODAL_SUPPORT_STATUSES:
            fused = audit_dynamic_modal_mass_support(
                body_id, dynamic_result, modal,
                independent_evidence_lineage_declared,
                channel_private_nuisance_given_mass_declared)
            status = fused["joint_mass_status"]
            support = fused["joint_mass_support_exact"]
            channel_use = "DYNAMIC_AND_ADMITTED_BODY_MODAL"
        elif dynamic_bound["status"] not in _SET_STATUSES:
            status = "WITHHELD_DYNAMIC_SUPPORT_UNAVAILABLE"
            support = {"status": status}
            channel_use = "DYNAMIC_ONLY_MODAL_BODY_CONSTRAINT_ABSENT"
        else:
            singleton = dynamic_bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET"
            status = ("IDENTIFIABLE_CONDITIONAL_DYNAMIC_ONLY_BRANCH"
                      if dynamic_complete and singleton else
                      "BOUNDED_CONDITIONAL_DYNAMIC_ONLY_BRANCH"
                      if dynamic_complete else
                      "OUTER_BOUND_ONLY_DYNAMIC_ONLY_BRANCH")
            support = dynamic_bound
            channel_use = "DYNAMIC_ONLY_MODAL_BODY_CONSTRAINT_ABSENT"
        branch_results[branch_id] = {
            "modal_mass_status": modal_status,
            "channel_use": channel_use,
            "mass_status": status,
            "mass_support_exact": support,
        }
    order = modal_alternatives_result["branch_order"]
    conflicting = [name for name in order if branch_results[name]["mass_status"].startswith(
        "MODEL_CONFLICT_")]
    withheld = [name for name in order if branch_results[name]["mass_status"].startswith(
        "WITHHELD_")]
    compatible = [name for name in order if name not in conflicting and name not in withheld]
    value = None
    if withheld:
        status = "WITHHELD_UNRESOLVED_MULTIMODAL_BRANCH"
    elif not compatible:
        status = "MODEL_CONFLICT_ALL_DECLARED_MULTIMODAL_BRANCHES"
    elif any(branch_results[name]["mass_status"].startswith("OUTER_BOUND_ONLY_")
             for name in compatible):
        status = "OUTER_SUPPORT_IN_MULTIMODAL_BRANCH"
    elif any(not branch_results[name]["mass_status"].startswith("IDENTIFIABLE_")
             for name in compatible):
        status = "NOT_IDENTIFIABLE_IN_FEASIBLE_MULTIMODAL_BRANCH"
    else:
        values = set()
        for name in compatible:
            support = branch_results[name]["mass_support_exact"]
            lower = support["lower_exact_kg"]
            if lower is None or lower != support["upper_exact_kg"]:
                raise AssertionError("identified branch lacks an exact singleton")
            values.add(lower)
        if len(values) == 1:
            status = "INVARIANT_EXACT_MASS_ACROSS_DECLARED_MULTIMODAL_BRANCHES"
            value = next(iter(values))
        else:
            status = "MODEL_DEPENDENT_MULTIMODAL_BRANCH_MASS"
    return {
        "method": "DYNAMIC_MASS_ACROSS_MODAL_ATTRIBUTION_ALTERNATIVES_REFERENCE",
        "body_id": body_id,
        "dynamic_channel_result": dynamic_result,
        "modal_alternatives_result": modal_alternatives_result,
        "independent_evidence_lineage_declared": independent_evidence_lineage_declared,
        "channel_private_nuisance_given_mass_declared": (
            channel_private_nuisance_given_mass_declared),
        "branch_order": order,
        "branch_mass_results": branch_results,
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": conflicting,
        "withheld_branch_ids": withheld,
        "mass_status_across_branches": status,
        "mass_identified_exact_kg_across_branches": value,
        "branch_probabilities": None,
        "assumptions": ["SAME_ANONYMOUS_BODY_ACROSS_DYNAMIC_AND_MODAL_BRANCHES",
                        "UNATTRIBUTED_MODE_ADDS_NO_BODY_MASS_CONSTRAINT",
                        "FINITE_UNWEIGHTED_MODAL_ALTERNATIVES",
                        "EXPLICIT_CROSS_CHANNEL_DEPENDENCE_DECLARATION"],
        "uncertainty_status": "SUPPORT_SET_AND_UNWEIGHTED_MODEL_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
