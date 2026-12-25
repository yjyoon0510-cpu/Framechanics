"""Finite bounded whole-group bias-topology alternatives without model selection."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass

from simulation.planar_group_interval_reference import (
    PlanarGroupExternalJointLinearBound, PlanarGroupIntervalEvent,
    audit_planar_group_external_interval_feasibility,
)


@dataclass(frozen=True)
class PlanarGroupIntervalBranch:
    branch_id: str
    events: Sequence[PlanarGroupIntervalEvent]


def _observation_signature(event: PlanarGroupIntervalEvent) -> tuple:
    return (event.event_id, tuple(sorted(event.participant_body_ids)),
            tuple(sorted((body, tuple(value)) for body, value
                         in event.delta_velocity_mps.items())),
            tuple(tuple(pair) for pair in event.external_linear_impulse_interval_Ns),
            None if event.delta_angular_velocity_radps is None else
            tuple(sorted(event.delta_angular_velocity_radps.items())),
            None if event.body_center_positions_m is None else
            tuple(sorted((body, tuple(value)) for body, value
                         in event.body_center_positions_m.items())),
            None if event.external_angular_impulse_interval_Nms is None else
            tuple(event.external_angular_impulse_interval_Nms))


def audit_planar_group_interval_alternatives(
    body_ids: Sequence[str], branches: Sequence[PlanarGroupIntervalBranch],
    joint_rectangular_support_declared: bool = False,
    joint_linear_bounds: Sequence[PlanarGroupExternalJointLinearBound] = (),
    joint_polyhedral_support_declared: bool = False,
) -> dict:
    """Compare bounded branches over the same external-impulse observations."""
    if not branches:
        raise ValueError("at least one bounded calibration branch is required")
    results: dict[str, dict] = {}
    signature: tuple | None = None
    for branch in branches:
        if not isinstance(branch, PlanarGroupIntervalBranch):
            raise ValueError("bounded branches must use PlanarGroupIntervalBranch")
        if (not isinstance(branch.branch_id, str) or not branch.branch_id
                or branch.branch_id in results):
            raise ValueError("bounded branch IDs must be unique nonempty strings")
        result = audit_planar_group_external_interval_feasibility(
            body_ids, branch.events, joint_rectangular_support_declared,
            joint_linear_bounds, joint_polyhedral_support_declared)
        branch_signature = tuple(sorted(_observation_signature(event)
                                        for event in branch.events))
        if signature is None:
            signature = branch_signature
        elif signature != branch_signature:
            raise ValueError("bounded branches must share observation declarations")
        results[branch.branch_id] = result
    order = sorted(results)
    compatible_statuses = ("FEASIBLE_DECLARED_JOINT_RECTANGLE",
                           "FEASIBLE_DECLARED_JOINT_POLYHEDRON",
                           "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED")
    compatible = [name for name in order if results[name]["status"] in compatible_statuses]
    resource = [name for name in order if results[name]["status"] == "UNRESOLVED_RESOURCE_LIMIT"]
    insufficient = [name for name in order if results[name]["status"]
                    == "INSUFFICIENT_BOUNDED_EXTERNAL_IMPULSE_DATA"]
    conflicting = [name for name in order if name not in compatible
                   and name not in resource and name not in insufficient]
    first = results[order[0]]

    def consensus(bounds_field: str, status_field: str, unit: str,
                  nested_bound: bool = False) -> tuple[dict, dict]:
        statuses: dict[str, str] = {}
        values: dict[str, str | None] = {}
        for name in first[bounds_field]:
            value = None
            if resource:
                status = "INSUFFICIENT_RESOURCE_BOUNDED_BIAS_BRANCH"
            elif insufficient:
                status = "INSUFFICIENT_BOUNDED_DATA_IN_BIAS_BRANCH"
            elif not compatible:
                status = "MODEL_CONFLICT_ALL_DECLARED_BOUNDED_BIAS_BRANCHES"
            elif any(results[branch_id][status_field][name]
                     == "WITHHELD_RESOURCE_LIMIT" for branch_id in compatible):
                status = "INSUFFICIENT_RESOURCE_BOUNDED_BIAS_PROJECTION"
            elif any(results[branch_id][status_field][name].startswith("WITHHELD_")
                     for branch_id in compatible):
                status = "UNRESOLVED_BOUNDED_BIAS_PROJECTION"
            elif any(results[branch_id]["status"]
                     == "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED"
                     for branch_id in compatible):
                status = "OUTER_SUPPORT_IN_FEASIBLE_BIAS_BRANCH"
            elif any(results[branch_id][status_field][name]
                     != "IDENTIFIABLE_CONDITIONAL_DECLARED_JOINT_SUPPORT"
                     for branch_id in compatible):
                status = "NOT_IDENTIFIABLE_IN_FEASIBLE_BOUNDED_BIAS_BRANCH"
            else:
                candidates = set()
                for branch_id in compatible:
                    bound = results[branch_id][bounds_field][name]
                    if nested_bound:
                        bound = bound["bound"]
                    lower = bound[f"lower_exact_{unit}"]
                    upper = bound[f"upper_exact_{unit}"]
                    if lower is None or lower != upper:
                        raise AssertionError("identified bounded coordinate lacks singleton")
                    candidates.add(lower)
                if len(candidates) == 1:
                    status = "INVARIANT_EXACT_VALUE_ACROSS_FEASIBLE_DECLARED_BOUNDED_BRANCHES"
                    value = next(iter(candidates))
                else:
                    status = "MODEL_DEPENDENT_BOUNDED_BIAS_BRANCH_VALUE"
            statuses[name] = status
            values[name] = value
        return statuses, values

    mass_status, mass_values = consensus("mass_bounds_exact", "mass_status", "kg")
    inertia_status, inertia_values = consensus(
        "inertia_bounds_exact", "inertia_status", "kg_m2")
    mass_ratio_status, mass_ratio_values = consensus(
        "mass_ratio_bounds_exact", "mass_ratio_status", "dimensionless")
    canonical_ratio_status, canonical_ratio_values = consensus(
        "mass_ratio_bounds_by_pair_id", "mass_ratio_status_by_pair_id",
        "dimensionless", True)
    inertia_mass_status, inertia_mass_values = consensus(
        "inertia_to_mass_ratio_bounds_exact_m2", "inertia_to_mass_ratio_status", "m2")
    return {
        "method": "FINITE_PLANAR_GROUP_BOUNDED_BIAS_TOPOLOGY_ALTERNATIVES_REFERENCE",
        "body_order": first["body_order"],
        "branch_order": order,
        "branch_results": {name: results[name] for name in order},
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": conflicting,
        "insufficient_branch_ids": insufficient,
        "resource_unresolved_branch_ids": resource,
        "mass_status_across_branches": mass_status,
        "mass_identified_exact_kg_across_branches": mass_values,
        "inertia_status_across_branches": inertia_status,
        "inertia_identified_exact_kg_m2_across_branches": inertia_values,
        "mass_ratio_status_across_branches": mass_ratio_status,
        "mass_ratio_identified_exact_across_branches": mass_ratio_values,
        "mass_ratio_status_by_pair_id_across_branches": canonical_ratio_status,
        "mass_ratio_identified_exact_by_pair_id_across_branches": (
            canonical_ratio_values),
        "mass_ratio_body_pairs_by_pair_id": {
            pair_id: record["body_ids"]
            for pair_id, record in first["mass_ratio_bounds_by_pair_id"].items()},
        "legacy_mass_ratio_key_collisions": first[
            "legacy_mass_ratio_key_collisions"],
        "inertia_to_mass_ratio_status_across_branches": inertia_mass_status,
        "inertia_to_mass_ratio_identified_exact_m2_across_branches": inertia_mass_values,
        "branch_probabilities": None,
        "assumptions": ["SAME_DECLARED_BOUNDED_OBSERVATIONS_IN_EVERY_BRANCH",
                        "COMMON_JOINT_SUPPORT_DECLARATION_AND_BOUNDS",
                        "FINITE_UNWEIGHTED_BIAS_TOPOLOGY_ALTERNATIVES"],
        "uncertainty_status": "SUPPORT_SET_AND_UNWEIGHTED_MODEL_ALTERNATIVES_NO_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
