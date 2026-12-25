"""Finite whole-group calibration-topology alternatives without selection."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass

from simulation.planar_group_closure_reference import (
    PlanarGroupClosureEvent, audit_planar_group_momentum_closure,
)


@dataclass(frozen=True)
class PlanarGroupBiasBranch:
    branch_id: str
    events: Sequence[PlanarGroupClosureEvent]


def _observation_signature(event: PlanarGroupClosureEvent) -> tuple:
    return (event.event_id, tuple(sorted(event.participant_body_ids)),
            tuple(sorted((body, tuple(value)) for body, value
                         in event.delta_velocity_mps.items())),
            tuple(event.known_external_net_linear_impulse_Ns),
            None if event.delta_angular_velocity_radps is None else
            tuple(sorted(event.delta_angular_velocity_radps.items())),
            None if event.body_center_positions_m is None else
            tuple(sorted((body, tuple(value)) for body, value
                         in event.body_center_positions_m.items())),
            event.known_external_net_angular_impulse_about_origin_Nms)


def audit_planar_group_bias_alternatives(
    body_ids: Sequence[str], branches: Sequence[PlanarGroupBiasBranch],
    known_mass_anchors_kg: Mapping[str, float] | None = None,
    known_inertia_anchors_kg_m2: Mapping[str, float] | None = None,
) -> dict:
    """Compare exact feasible bias assignments over identical observations."""
    if not branches:
        raise ValueError("at least one calibration branch is required")
    results: dict[str, dict] = {}
    signature: tuple | None = None
    for branch in branches:
        if not isinstance(branch, PlanarGroupBiasBranch):
            raise ValueError("calibration branches must use PlanarGroupBiasBranch")
        if (not isinstance(branch.branch_id, str) or not branch.branch_id
                or branch.branch_id in results):
            raise ValueError("calibration branch IDs must be unique nonempty strings")
        result = audit_planar_group_momentum_closure(
            body_ids, branch.events, known_mass_anchors_kg, known_inertia_anchors_kg_m2)
        branch_signature = tuple(sorted(_observation_signature(event)
                                        for event in branch.events))
        if signature is None:
            signature = branch_signature
        elif branch_signature != signature:
            raise ValueError("calibration branches must share exact observation declarations")
        results[branch.branch_id] = result
    order = sorted(results)
    compatible = [branch_id for branch_id in order
                  if results[branch_id]["exact_linear_system_status"] == "CONSISTENT"
                  and results[branch_id]["positive_mass_inertia_feasibility_status"] == "FEASIBLE"]
    resource = [branch_id for branch_id in order
                if results[branch_id]["positive_mass_inertia_feasibility_status"]
                == "UNRESOLVED_RESOURCE_LIMIT"]
    conflicting = [branch_id for branch_id in order
                   if branch_id not in compatible and branch_id not in resource]
    first = results[order[0]]

    def value_consensus(status_field: str, value_field: str) -> tuple[dict, dict]:
        statuses: dict[str, str] = {}
        values: dict[str, str | None] = {}
        for name in first[status_field]:
            if resource:
                status = "INSUFFICIENT_RESOURCE_BIAS_BRANCH"
                value = None
            elif not compatible:
                status = "MODEL_CONFLICT_ALL_DECLARED_BIAS_BRANCHES"
                value = None
            elif any(results[branch_id][status_field][name]
                     != "IDENTIFIABLE_CONDITIONAL_EXACT_GROUP_MODEL"
                     for branch_id in compatible):
                status = "NOT_IDENTIFIABLE_IN_FEASIBLE_BIAS_BRANCH"
                value = None
            else:
                candidate_values = {results[branch_id][value_field][name]
                                    for branch_id in compatible}
                if None in candidate_values:
                    raise AssertionError("identified branch coordinate has no exact value")
                if len(candidate_values) != 1:
                    status = "MODEL_DEPENDENT_BIAS_BRANCH_VALUE"
                    value = None
                else:
                    status = "INVARIANT_EXACT_VALUE_ACROSS_FEASIBLE_DECLARED_BIAS_BRANCHES"
                    value = next(iter(candidate_values))
            statuses[name] = status
            values[name] = value
        return statuses, values

    mass_status, mass_values = value_consensus(
        "mass_status", "mass_identified_exact_kg")
    inertia_status, inertia_values = value_consensus(
        "inertia_status", "inertia_identified_exact_kg_m2")
    mass_ratio_status, mass_ratio_values = value_consensus(
        "mass_ratio_status", "mass_ratio_exact")
    inertia_mass_status, inertia_mass_values = value_consensus(
        "inertia_to_mass_ratio_status", "inertia_to_mass_ratio_exact_m2")
    return {
        "method": "FINITE_PLANAR_GROUP_BIAS_TOPOLOGY_ALTERNATIVES_REFERENCE",
        "body_order": first["body_order"],
        "branch_order": order,
        "branch_results": {branch_id: results[branch_id] for branch_id in order},
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": conflicting,
        "resource_unresolved_branch_ids": resource,
        "mass_status_across_branches": mass_status,
        "mass_identified_exact_kg_across_branches": mass_values,
        "inertia_status_across_branches": inertia_status,
        "inertia_identified_exact_kg_m2_across_branches": inertia_values,
        "mass_ratio_status_across_branches": mass_ratio_status,
        "mass_ratio_exact_across_branches": mass_ratio_values,
        "inertia_to_mass_ratio_status_across_branches": inertia_mass_status,
        "inertia_to_mass_ratio_exact_m2_across_branches": inertia_mass_values,
        "branch_probabilities": None,
        "assumptions": ["SAME_DECLARED_OBSERVATIONS_IN_EVERY_BIAS_BRANCH",
                        "FINITE_UNWEIGHTED_BIAS_TOPOLOGY_ALTERNATIVES",
                        "EXACT_SELECTED_WHOLE_GROUP_CLOSURE_INPUTS"],
        "uncertainty_status": "UNWEIGHTED_MODEL_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
