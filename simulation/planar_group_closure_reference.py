"""Exact whole-group planar momentum closure without contact points."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_contact_rank_reference import _exact_arm, _nullspace, _solve_exact_affine
from simulation.shared_mass_contact_linear_reference import (
    _exact_finite, _linear_inequality_feasibility,
)


@dataclass(frozen=True)
class PlanarGroupClosureEvent:
    event_id: str
    participant_body_ids: Sequence[str]
    delta_velocity_mps: Mapping[str, tuple[float, float]]
    known_external_net_linear_impulse_Ns: tuple[float, float]
    delta_angular_velocity_radps: Mapping[str, float] | None = None
    body_center_positions_m: Mapping[str, tuple[float, float]] | None = None
    known_external_net_angular_impulse_about_origin_Nms: float | None = None
    external_linear_bias_group_id: str | None = None
    external_angular_bias_group_id: str | None = None


def audit_planar_group_momentum_closure(
    body_ids: Sequence[str], events: Sequence[PlanarGroupClosureEvent],
    known_mass_anchors_kg: Mapping[str, float] | None = None,
    known_inertia_anchors_kg_m2: Mapping[str, float] | None = None,
) -> dict:
    """Audit shared positive mass/inertia from declared isolated groups."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    if not events:
        raise ValueError("at least one group event is required")
    bodies = sorted(body_ids)
    anchors = []
    for supplied, label in ((known_mass_anchors_kg, "mass"),
                            (known_inertia_anchors_kg_m2, "inertia")):
        values = {} if supplied is None else supplied
        if not isinstance(values, Mapping) or not set(values).issubset(bodies):
            raise ValueError(f"{label} anchors must name known bodies")
        exact = {body: _exact_finite(value, f"{label} anchor")
                 for body, value in values.items()}
        if any(value <= 0 for value in exact.values()):
            raise ValueError(f"{label} anchors must be positive")
        anchors.append(exact)
    mass_anchors, inertia_anchors = anchors
    admitted: dict[str, tuple] = {}
    for event in events:
        if not isinstance(event, PlanarGroupClosureEvent):
            raise ValueError("events must use PlanarGroupClosureEvent records")
        if (not isinstance(event.event_id, str) or not event.event_id
                or event.event_id in admitted):
            raise ValueError("event IDs must be unique nonempty strings")
        participants = event.participant_body_ids
        if (not participants or any(not isinstance(body, str) or body not in bodies
                                    for body in participants)
                or len(set(participants)) != len(participants)):
            raise ValueError("event participants must be unique known bodies")
        group = sorted(participants)
        if (not isinstance(event.delta_velocity_mps, Mapping)
                or set(event.delta_velocity_mps) != set(group)):
            raise ValueError("linear velocity change requires every participant")
        dv = {body: _exact_arm(value, "velocity change")
              for body, value in event.delta_velocity_mps.items()}
        external_linear = _exact_arm(event.known_external_net_linear_impulse_Ns,
                                     "external net linear impulse")
        dw_input = event.delta_angular_velocity_radps
        centers_input = event.body_center_positions_m
        if (dw_input is not None and
                (not isinstance(dw_input, Mapping) or not set(dw_input).issubset(group))):
            raise ValueError("angular changes must name only event participants")
        if (centers_input is not None and
                (not isinstance(centers_input, Mapping)
                 or not set(centers_input).issubset(group))):
            raise ValueError("centers must name only event participants")
        dw = ({body: _exact_finite(value, "angular velocity change")
               for body, value in dw_input.items()} if dw_input is not None else {})
        centers = ({body: _exact_arm(value, "body center position")
                    for body, value in centers_input.items()} if centers_input is not None else {})
        external_angular = (_exact_finite(
            event.known_external_net_angular_impulse_about_origin_Nms,
            "external angular impulse about origin")
            if event.known_external_net_angular_impulse_about_origin_Nms is not None else None)
        bias_group = event.external_linear_bias_group_id
        if bias_group is not None and (not isinstance(bias_group, str) or not bias_group):
            raise ValueError("external linear bias group ID must be a nonempty string")
        angular_bias_group = event.external_angular_bias_group_id
        if angular_bias_group is not None:
            if not isinstance(angular_bias_group, str) or not angular_bias_group:
                raise ValueError("external angular bias group ID must be a nonempty string")
            if (set(dw) != set(group) or set(centers) != set(group)
                    or external_angular is None):
                raise ValueError("angular bias group requires a complete admitted angular row")
        admitted[event.event_id] = (group, dv, external_linear, dw, centers,
                                    external_angular, bias_group, angular_bias_group)
    event_order = sorted(admitted)
    count = len(bodies)
    bias_groups = sorted({admitted[event_id][6] for event_id in event_order
                          if admitted[event_id][6] is not None})
    angular_bias_groups = sorted({admitted[event_id][7] for event_id in event_order
                                  if admitted[event_id][7] is not None})
    bias_index = {(group_id, axis): 2 * count + 2 * index + axis
                  for index, group_id in enumerate(bias_groups) for axis in range(2)}
    angular_bias_index = {group_id: 2 * count + 2 * len(bias_groups) + index
                          for index, group_id in enumerate(angular_bias_groups)}
    width = 2 * count + 2 * len(bias_groups) + len(angular_bias_groups)
    body_index = {body: index for index, body in enumerate(bodies)}
    rows: list[list[Fraction]] = []
    rhs: list[Fraction] = []
    equation_order: list[str] = []
    angular_status: dict[str, dict] = {}
    for event_id in event_order:
        group, dv, external_linear, dw, centers, external_angular, bias_group, angular_bias_group = admitted[event_id]
        for axis in range(2):
            row = [Fraction(0)] * width
            for body in group:
                row[body_index[body]] = dv[body][axis]
            if bias_group is not None:
                row[bias_index[bias_group, axis]] = Fraction(1)
            rows.append(row)
            rhs.append(external_linear[axis])
            equation_order.append(f"{event_id}:net_linear_impulse_{'xy'[axis]}_Ns")
        missing_rotation = sorted(set(group) - set(dw))
        missing_centers = sorted(set(group) - set(centers))
        if missing_rotation or missing_centers or external_angular is None:
            angular_status[event_id] = {
                "status": "WITHHELD_INCOMPLETE_ANGULAR_CLOSURE_INPUTS",
                "missing_rotation_body_ids": missing_rotation,
                "missing_center_body_ids": missing_centers,
                "missing_external_origin_torque": external_angular is None,
            }
            continue
        row = [Fraction(0)] * width
        for body in group:
            cx, cy = centers[body]
            vx, vy = dv[body]
            row[body_index[body]] = cx * vy - cy * vx
            row[count + body_index[body]] = dw[body]
        if angular_bias_group is not None:
            row[angular_bias_index[angular_bias_group]] = Fraction(1)
        rows.append(row)
        rhs.append(external_angular)
        equation_order.append(f"{event_id}:net_angular_impulse_origin_z_Nms")
        angular_status[event_id] = {
            "status": "ADMITTED_COMPLETE_ANGULAR_CLOSURE_INPUTS",
            "missing_rotation_body_ids": [],
            "missing_center_body_ids": [],
            "missing_external_origin_torque": False,
        }
    for anchor_kind, values, offset in (("mass", mass_anchors, 0),
                                        ("inertia", inertia_anchors, count)):
        for body in sorted(values):
            row = [Fraction(0)] * width
            row[offset + body_index[body]] = Fraction(1)
            rows.append(row)
            rhs.append(values[body])
            equation_order.append(f"{anchor_kind}_anchor:{body}")
    consistent, particular, directions = _solve_exact_affine(rows, rhs, width)
    transpose = [[row[column] for row in rows] for column in range(width)]
    _, left_directions = _nullspace(transpose, len(rows))
    relations = []
    for direction in left_directions:
        residual = sum((coefficient * value for coefficient, value
                        in zip(direction, rhs)), Fraction(0))
        relations.append({
            "equation_coefficients_exact": {
                name: str(coefficient) for name, coefficient
                in zip(equation_order, direction) if coefficient},
            "signed_residual_exact": str(residual),
            "status": ("MODEL_CONFLICT_EXACT_GROUP_CLOSURE" if residual
                       else "EXACT_RELATION_SATISFIED"),
        })
    if consistent == any(relation["signed_residual_exact"] != "0" for relation in relations):
        raise AssertionError("affine solve and left-null closure disagree")
    feasibility = ("INFEASIBLE_LINEAR_MODEL" if not consistent else
                   _linear_inequality_feasibility(particular, directions,
                                                  range(2 * count), ()))

    def coordinate_status(index: int) -> str:
        if not consistent:
            return "MODEL_CONFLICT_EXACT_GROUP_CLOSURE"
        if feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_NO_POSITIVE_MASS_INERTIA_VECTOR"
        if feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_POSITIVE_FEASIBILITY"
        return ("NOT_IDENTIFIABLE_GROUP_CLOSURE_GAUGE" if any(
            direction[index] != 0 for direction in directions)
            else "IDENTIFIABLE_CONDITIONAL_EXACT_GROUP_MODEL")

    def ratio(numerator: int, denominator: int) -> tuple[str, str | None]:
        if not consistent or feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_EXACT_CLOSURE_OR_POSITIVITY", None
        if feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_POSITIVE_FEASIBILITY", None
        top = [particular[numerator], *(direction[numerator] for direction in directions)]
        bottom = [particular[denominator], *(direction[denominator] for direction in directions)]
        if any(top[i] * bottom[j] != top[j] * bottom[i]
               for i in range(len(top)) for j in range(i)):
            return "NOT_IDENTIFIABLE_GROUP_CLOSURE_GAUGE", None
        pivot = next(index for index, value in enumerate(bottom) if value)
        return "IDENTIFIABLE_CONDITIONAL_EXACT_GROUP_MODEL", str(top[pivot] / bottom[pivot])

    pair_bodies = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            [left, right]
        for left, right in combinations(bodies, 2)}
    mass_ratios_by_pair = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            ratio(li, ri)
        for (li, left), (ri, right) in combinations(enumerate(bodies), 2)}
    legacy_counts: dict[str, int] = {}
    for left, right in pair_bodies.values():
        key = f"{left}/{right}"
        legacy_counts[key] = legacy_counts.get(key, 0) + 1
    mass_ratios = {f"{left}/{right}": mass_ratios_by_pair[pair_id]
                   for pair_id, (left, right) in pair_bodies.items()
                   if legacy_counts[f"{left}/{right}"] == 1}
    inertia_mass = {body: ratio(count + index, index)
                    for index, body in enumerate(bodies)}
    variable_order = [*(f"mass:{body}:kg" for body in bodies),
                      *(f"inertia:{body}:kg_m2" for body in bodies),
                      *(f"external_linear_bias:{group_id}:{axis}:Ns"
                        for group_id in bias_groups for axis in "xy"),
                      *(f"external_angular_bias:{group_id}:Nms"
                        for group_id in angular_bias_groups)]
    common_scale_gauge = (consistent and feasibility == "FEASIBLE"
                          and not mass_anchors and not inertia_anchors
                          and all(value == 0 for value in rhs))
    if common_scale_gauge and any(
            coordinate_status(index) != "NOT_IDENTIFIABLE_GROUP_CLOSURE_GAUGE"
            for index in range(2 * count)):
        raise AssertionError("homogeneous positive family has an identified body coordinate")
    parent = list(range(width))

    def root(index: int) -> int:
        while parent[index] != index:
            parent[index] = parent[parent[index]]
            index = parent[index]
        return index

    for row in rows:
        support = [index for index, coefficient in enumerate(row) if coefficient]
        for index in support[1:]:
            parent[root(index)] = root(support[0])
    components: dict[int, list[int]] = {}
    for index in range(width):
        components.setdefault(root(index), []).append(index)
    component_scale_gauges = []
    if consistent and feasibility == "FEASIBLE":
        for indices in sorted(components.values(), key=lambda component: component[0]):
            body_indices = [index for index in indices if index < 2 * count]
            touching_rows = [row_index for row_index, row in enumerate(rows)
                             if any(row[index] for index in indices)]
            if not body_indices or any(rhs[row_index] for row_index in touching_rows):
                continue
            if any(coordinate_status(index) != "NOT_IDENTIFIABLE_GROUP_CLOSURE_GAUGE"
                   for index in body_indices):
                raise AssertionError("homogeneous component has an identified body coordinate")
            component_scale_gauges.append({
                "variable_order": [variable_order[index] for index in indices],
                "body_latent_variable_order": [variable_order[index] for index in body_indices],
                "equation_order": [equation_order[index] for index in touching_rows],
                "positive_scale_parameter": "lambda > 0",
            })
    return {
        "method": "EXACT_PLANAR_WHOLE_GROUP_MOMENTUM_CLOSURE_REFERENCE",
        "body_order": bodies,
        "event_order": event_order,
        "external_linear_bias_group_order": bias_groups,
        "external_angular_bias_group_order": angular_bias_groups,
        "event_external_linear_bias_group_ids": {
            event_id: admitted[event_id][6] for event_id in event_order},
        "event_external_angular_bias_group_ids": {
            event_id: admitted[event_id][7] for event_id in event_order},
        "equation_order": equation_order,
        "variable_order": variable_order,
        "common_absolute_scale_gauge_status": (
            "CERTIFIED_HOMOGENEOUS_POSITIVE_SCALE_FAMILY" if common_scale_gauge
            else "NOT_CERTIFIED_BY_HOMOGENEOUS_THEOREM"),
        "common_absolute_scale_gauge_variable_order": (
            variable_order if common_scale_gauge else []),
        "independent_component_scale_gauge_status": (
            "CERTIFIED_POSITIVE_COMPONENT_SCALE_FAMILIES" if component_scale_gauges
            else "NO_COMPONENT_SCALE_FAMILY_CERTIFIED"),
        "independent_component_scale_gauges": component_scale_gauges,
        "sensitivity_rows_exact": [[str(value) for value in row] for row in rows],
        "right_hand_side_exact": [str(value) for value in rhs],
        "angular_closure_status_by_event": angular_status,
        "left_nullity": len(left_directions),
        "necessary_relations": relations,
        "exact_linear_system_status": "CONSISTENT" if consistent else "MODEL_CONFLICT",
        "positive_mass_inertia_feasibility_status": feasibility,
        "structural_rank": width - len(directions),
        "structural_nullity": len(directions),
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "mass_status": {body: coordinate_status(index)
                        for index, body in enumerate(bodies)},
        "mass_identified_exact_kg": {
            body: (str(particular[index]) if coordinate_status(index)
                   == "IDENTIFIABLE_CONDITIONAL_EXACT_GROUP_MODEL" else None)
            for index, body in enumerate(bodies)},
        "inertia_status": {body: coordinate_status(count + index)
                           for index, body in enumerate(bodies)},
        "inertia_identified_exact_kg_m2": {
            body: (str(particular[count + index])
                   if coordinate_status(count + index)
                   == "IDENTIFIABLE_CONDITIONAL_EXACT_GROUP_MODEL" else None)
            for index, body in enumerate(bodies)},
        "external_linear_bias_status": {
            f"{group_id}:{'xy'[axis]}": coordinate_status(bias_index[group_id, axis])
            for group_id in bias_groups for axis in range(2)},
        "external_angular_bias_status": {
            group_id: coordinate_status(angular_bias_index[group_id])
            for group_id in angular_bias_groups},
        "mass_ratio_status": {name: value[0] for name, value in mass_ratios.items()},
        "mass_ratio_exact": {name: value[1] for name, value in mass_ratios.items()},
        "mass_ratio_by_pair_id": {
            pair_id: {"body_ids": pair_bodies[pair_id],
                      "status": value[0], "exact": value[1]}
            for pair_id, value in mass_ratios_by_pair.items()},
        "legacy_mass_ratio_key_collisions": sorted(
            key for key, count in legacy_counts.items() if count > 1),
        "inertia_to_mass_ratio_status": {name: value[0]
                                         for name, value in inertia_mass.items()},
        "inertia_to_mass_ratio_exact_m2": {name: value[1]
                                            for name, value in inertia_mass.items()},
        "mass_values_kg": None,
        "inertia_values_kg_m2": None,
        "external_linear_bias_values_Ns": None,
        "external_angular_bias_values_Nms": None,
        "assumptions": ["COMPLETE_DECLARED_ISOLATED_GROUP_PER_EVENT",
                        "INSTANTANEOUS_INTERNAL_POINT_CONTACT_ACTION_REACTION",
                        "EXACT_METRIC_EVENT_TIME_CENTER_POSITIONS_IF_ANGULAR_ROW",
                        "EXACT_EXTERNAL_NET_LINEAR_AND_ORIGIN_ANGULAR_IMPULSES",
                        "OPTIONAL_NAMED_SHARED_ADDITIVE_EXTERNAL_LINEAR_BIAS",
                        "OPTIONAL_NAMED_SHARED_ADDITIVE_EXTERNAL_ANGULAR_BIAS",
                        "ONE_GLOBAL_POSITIVE_MASS_AND_INERTIA_PER_BODY",
                        "NO_CONTACT_POINT_OR_PAIRWISE_ORDER_ASSUMPTION"],
        "uncertainty_status": "NOT_MODELED_EXACT_INPUT_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
