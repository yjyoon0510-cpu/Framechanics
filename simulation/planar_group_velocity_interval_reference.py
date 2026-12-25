"""Planar group linear closure with bounded velocity changes and impulses."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_group_interval_reference import _interval
from simulation.planar_mass_inertia_reference import (
    _project_planar_coordinate, _project_planar_ratio,
)
from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP, _contradictory_constant,
    _eliminate_last_variable, _exact_finite,
)


@dataclass(frozen=True)
class PlanarGroupVelocityIntervalEvent:
    event_id: str
    participant_body_ids: Sequence[str]
    delta_velocity_interval_mps: Mapping[
        str, tuple[tuple[float | str | Fraction, float | str | Fraction],
                   tuple[float | str | Fraction, float | str | Fraction]]]
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]]
    external_linear_bias_group_id: str | None = None


@dataclass(frozen=True)
class IndependentMassAnchorInterval:
    interval_kg: tuple[float, float]
    independent_calibration_declared: bool


def _velocity_interval(values: tuple, label: str) -> tuple[Fraction, Fraction]:
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} requires two finite endpoints")
    endpoints = []
    for value in values:
        if isinstance(value, Fraction):
            endpoints.append(value)
        elif isinstance(value, str):
            try:
                endpoints.append(Fraction(value))
            except (ValueError, ZeroDivisionError) as error:
                raise ValueError(f"{label} requires rational endpoints") from error
        else:
            endpoints.append(_exact_finite(value, label))
    lower, upper = endpoints
    if lower > upper:
        raise ValueError(f"{label} lower endpoint exceeds upper endpoint")
    return lower, upper


def audit_planar_group_velocity_interval_support(
    body_ids: Sequence[str], events: Sequence[PlanarGroupVelocityIntervalEvent],
    joint_rectangular_support_declared: bool = False,
    mass_anchor_intervals_kg: Mapping[str, IndependentMassAnchorInterval] | None = None,
) -> dict:
    """Project positive shared mass under selected linear group set support."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    if not events:
        raise ValueError("at least one group event is required")
    if not isinstance(joint_rectangular_support_declared, bool):
        raise ValueError("joint rectangle declaration must be boolean")
    bodies = sorted(body_ids)
    anchors_input = {} if mass_anchor_intervals_kg is None else mass_anchor_intervals_kg
    if not isinstance(anchors_input, Mapping) or not set(anchors_input).issubset(bodies):
        raise ValueError("mass anchors must name known bodies")
    anchors = {}
    for body in sorted(anchors_input):
        anchor = anchors_input[body]
        if not isinstance(anchor, IndependentMassAnchorInterval):
            raise ValueError("mass anchors must use IndependentMassAnchorInterval")
        if not isinstance(anchor.independent_calibration_declared, bool):
            raise ValueError("mass anchor independence declaration must be boolean")
        lower, upper = _velocity_interval(anchor.interval_kg, "mass anchor kg")
        if lower <= 0:
            raise ValueError("mass anchor interval must be strictly positive")
        anchors[body] = (lower, upper, anchor.independent_calibration_declared)
    admitted = {}
    for event in events:
        if not isinstance(event, PlanarGroupVelocityIntervalEvent):
            raise ValueError("events must use PlanarGroupVelocityIntervalEvent")
        if (not isinstance(event.event_id, str) or not event.event_id
                or event.event_id in admitted):
            raise ValueError("event IDs must be unique nonempty strings")
        participants = event.participant_body_ids
        if (not participants or any(not isinstance(body, str) or body not in bodies
                                    for body in participants)
                or len(set(participants)) != len(participants)):
            raise ValueError("event participants must be unique known bodies")
        group = sorted(participants)
        if (not isinstance(event.delta_velocity_interval_mps, Mapping)
                or set(event.delta_velocity_interval_mps) != set(group)):
            raise ValueError("velocity intervals require every event participant")
        velocity = {}
        for body in group:
            components = event.delta_velocity_interval_mps[body]
            if not isinstance(components, (tuple, list)) or len(components) != 2:
                raise ValueError("velocity intervals require x/y component pairs")
            velocity[body] = tuple(_velocity_interval(component, "velocity change m/s")
                                   for component in components)
        external_input = event.external_linear_impulse_interval_Ns
        if not isinstance(external_input, (tuple, list)) or len(external_input) != 2:
            raise ValueError("external impulse intervals require x/y component pairs")
        external = tuple(_interval(component, "external impulse N s")
                         for component in external_input)
        group_id = event.external_linear_bias_group_id
        if group_id is not None and (not isinstance(group_id, str) or not group_id):
            raise ValueError("external bias group ID must be a nonempty string")
        admitted[event.event_id] = (group, velocity, external, group_id)
    event_order = sorted(admitted)
    event_body_pairs = [(event_id, body)
                        for event_id in event_order for body in admitted[event_id][0]]
    pair_ids = {
        (event_id, body): json.dumps(
            [event_id, body], ensure_ascii=False, separators=(",", ":"))
        for event_id, body in event_body_pairs}
    legacy_velocity_counts: dict[str, int] = {}
    for event_id, body in event_body_pairs:
        key = f"{event_id}:{body}"
        legacy_velocity_counts[key] = legacy_velocity_counts.get(key, 0) + 1
    bias_groups = sorted({admitted[event_id][3] for event_id in event_order
                          if admitted[event_id][3] is not None})
    count = len(bodies)
    width = count + 2 * len(bias_groups)
    body_index = {body: index for index, body in enumerate(bodies)}
    bias_index = {(group_id, axis): count + 2 * index + axis
                  for index, group_id in enumerate(bias_groups) for axis in range(2)}
    variable_order = [*(f"mass:{body}:kg" for body in bodies),
                      *(f"external_linear_bias:{group_id}:{axis}:Ns"
                        for group_id in bias_groups for axis in "xy")]
    inequalities: dict[tuple[Fraction, ...], bool] = {}
    provenance = []

    def add(source_id: str, coefficients: list[Fraction], strict: bool) -> None:
        row = tuple(coefficients)
        inequalities[row] = inequalities.get(row, False) or strict
        provenance.append({"source_id": source_id,
                           "coefficients_exact": [str(value) for value in row],
                           "strict": strict})

    for body in bodies:
        row = [Fraction(0)] * (width + 1)
        row[body_index[body] + 1] = Fraction(1)
        add(f"positive:mass:{body}:kg", row, True)
    for body in sorted(anchors):
        lower, upper, independent = anchors[body]
        if not independent:
            continue
        lower_row = [Fraction(-lower)] + [Fraction(0)] * width
        lower_row[body_index[body] + 1] = Fraction(1)
        add(f"mass_anchor:{body}:lower", lower_row, False)
        upper_row = [Fraction(upper)] + [Fraction(0)] * width
        upper_row[body_index[body] + 1] = Fraction(-1)
        add(f"mass_anchor:{body}:upper", upper_row, False)
    bounded_count = 0
    for event_id in event_order:
        group, velocity, external, group_id = admitted[event_id]
        for axis in range(2):
            lower, upper = external[axis]
            if lower is not None:
                row = [Fraction(-lower)] + [Fraction(0)] * width
                for body in group:
                    row[1 + body_index[body]] = velocity[body][axis][1]
                if group_id is not None:
                    row[1 + bias_index[group_id, axis]] = Fraction(1)
                add(f"{event_id}:net_linear_impulse_{'xy'[axis]}_Ns:lower_overlap",
                    row, False)
                bounded_count += 1
            if upper is not None:
                row = [Fraction(upper)] + [Fraction(0)] * width
                for body in group:
                    row[1 + body_index[body]] = -velocity[body][axis][0]
                if group_id is not None:
                    row[1 + bias_index[group_id, axis]] = Fraction(-1)
                add(f"{event_id}:net_linear_impulse_{'xy'[axis]}_Ns:upper_overlap",
                    row, False)
                bounded_count += 1
    input_inequalities = inequalities.copy()
    feasibility = "FEASIBLE"
    for column in range(width, 0, -1):
        outcome, inequalities = _eliminate_last_variable(
            inequalities, column, _POSITIVE_FEASIBILITY_INEQUALITY_CAP)
        if outcome != "OK":
            feasibility = outcome
            break
    if (feasibility == "FEASIBLE" and any(
            _contradictory_constant(row, strict)
            for row, strict in inequalities.items())):
        feasibility = "INFEASIBLE"
    status = ("UNRESOLVED_RESOURCE_LIMIT" if feasibility == "UNRESOLVED_RESOURCE_LIMIT"
              else "MODEL_CONFLICT_BOUNDED_VELOCITY_AND_IMPULSE" if feasibility == "INFEASIBLE"
              else "INSUFFICIENT_BOUNDED_EXTERNAL_IMPULSE_DATA" if bounded_count == 0
              else "FEASIBLE_DECLARED_JOINT_VELOCITY_FORCE_RECTANGLE"
              if joint_rectangular_support_declared
              else "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED")
    projection_ready = status in (
        "FEASIBLE_DECLARED_JOINT_VELOCITY_FORCE_RECTANGLE",
        "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED")
    homogeneous_zero_external = all(
        component == (Fraction(0), Fraction(0))
        for event_id in event_order for component in admitted[event_id][2])
    independent_anchor_present = any(anchor[2] for anchor in anchors.values())
    scale_status = (
        "WITHHELD_NO_FEASIBLE_MASS_MODEL" if not projection_ready
        else "NOT_IDENTIFIABLE_GLOBAL_MASS_SCALE_HOMOGENEOUS_MODEL"
        if (homogeneous_zero_external and not independent_anchor_present
            and joint_rectangular_support_declared)
        else "OUTER_SET_HOMOGENEOUS_SCALE_SYMMETRY_ONLY"
        if homogeneous_zero_external and not independent_anchor_present
        else "NO_HOMOGENEOUS_SCALE_CERTIFICATE")
    parent = list(range(width))

    def root(index: int) -> int:
        while parent[index] != index:
            parent[index] = parent[parent[index]]
            index = parent[index]
        return index

    for row in input_inequalities:
        support = [index for index, coefficient in enumerate(row[1:])
                   if coefficient]
        for index in support[1:]:
            parent[root(index)] = root(support[0])
    components: dict[int, list[int]] = {}
    for index in range(width):
        components.setdefault(root(index), []).append(index)
    component_scale_symmetries = []
    if projection_ready:
        for indices in sorted(components.values(), key=lambda members: members[0]):
            body_indices = [index for index in indices if index < count]
            touching = [row for row in input_inequalities
                        if any(row[index + 1] for index in indices)]
            if not body_indices or any(row[0] for row in touching):
                continue
            source_ids = [record["source_id"] for record in provenance
                          if any(Fraction(record["coefficients_exact"][index + 1])
                                 for index in indices)]
            component_scale_symmetries.append({
                "variable_order": [variable_order[index] for index in indices],
                "body_mass_variable_order": [variable_order[index]
                                             for index in body_indices],
                "constraint_source_ids": source_ids,
                "positive_scale_parameter": "lambda > 0",
            })
    component_scale_status = (
        "WITHHELD_NO_FEASIBLE_MASS_MODEL" if not projection_ready
        else "CERTIFIED_DECLARED_JOINT_COMPONENT_SCALE_FAMILIES"
        if component_scale_symmetries and joint_rectangular_support_declared
        else "OUTER_SET_COMPONENT_SCALE_SYMMETRIES_ONLY"
        if component_scale_symmetries else "NO_COMPONENT_SCALE_FAMILY_DETECTED")
    interpretation = ("CONDITIONAL_DECLARED_JOINT_VELOCITY_FORCE_RECTANGLE"
                      if joint_rectangular_support_declared else
                      "OUTER_BOUND_ONLY_UNDECLARED_JOINT_SUPPORT")
    if projection_ready:
        particular = [Fraction(0)] * width
        directions = [[Fraction(index == axis) for index in range(width)]
                      for axis in range(width)]

        def interpreted_bound(bound: dict) -> dict:
            if not joint_rectangular_support_declared:
                if bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET":
                    bound["status"] = "SINGLETON_OUTER_BOUND"
                elif bound["status"] == "INTERVAL_CONDITIONAL_EXACT_SET":
                    bound["status"] = "INTERVAL_OUTER_BOUND"
            return {**bound, "support_interpretation": interpretation}

        def coordinate(index: int, unit: str) -> dict:
            return interpreted_bound(_project_planar_coordinate(
                particular, directions, input_inequalities, index, unit))

        def ratio(numerator: int, denominator: int) -> dict:
            return interpreted_bound(_project_planar_ratio(
                particular, directions, input_inequalities,
                numerator, denominator, "dimensionless"))

        mass_bounds = {body: coordinate(index, "kg")
                       for index, body in enumerate(bodies)}
        ratio_bounds_by_pair = {
            json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
                ratio(li, ri)
            for (li, left), (ri, right)
            in combinations(enumerate(bodies), 2)}
        bias_bounds = {f"{group_id}:{'xy'[axis]}":
                       coordinate(bias_index[group_id, axis], "Ns")
                       for group_id in bias_groups for axis in range(2)}
    else:
        reason = ("WITHHELD_RESOURCE_LIMIT" if status == "UNRESOLVED_RESOURCE_LIMIT"
                  else "WITHHELD_INSUFFICIENT_BOUNDED_DATA"
                  if status == "INSUFFICIENT_BOUNDED_EXTERNAL_IMPULSE_DATA"
                  else "WITHHELD_INFEASIBLE_BRANCH")
        mass_bounds = {body: {"status": reason} for body in bodies}
        ratio_bounds_by_pair = {
            json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
                {"status": reason}
            for left, right in combinations(bodies, 2)}
        bias_bounds = {f"{group_id}:{axis}": {"status": reason}
                       for group_id in bias_groups for axis in "xy"}
    for component in component_scale_symmetries:
        for variable in component["body_mass_variable_order"]:
            body = variable.removeprefix("mass:").removesuffix(":kg")
            if mass_bounds[body]["status"] in (
                    "SINGLETON_CONDITIONAL_EXACT_SET", "SINGLETON_OUTER_BOUND"):
                raise AssertionError("homogeneous mass component has an absolute singleton")

    def projected_status(bound: dict) -> str:
        if bound["status"].startswith("WITHHELD_"):
            return bound["status"]
        if not joint_rectangular_support_declared:
            return "OUTER_BOUND_ONLY_NO_IDENTIFIABILITY_CLAIM"
        return ("IDENTIFIABLE_CONDITIONAL_DECLARED_JOINT_SUPPORT"
                if bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET"
                else "NOT_IDENTIFIABLE_DECLARED_JOINT_SUPPORT")
    pair_bodies = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            [left, right]
        for left, right in combinations(bodies, 2)}
    legacy_counts: dict[str, int] = {}
    for left, right in pair_bodies.values():
        name = f"{left}/{right}"
        legacy_counts[name] = legacy_counts.get(name, 0) + 1
    ratio_bounds = {
        f"{left}/{right}": ratio_bounds_by_pair[pair_id]
        for pair_id, (left, right) in pair_bodies.items()
        if legacy_counts[f"{left}/{right}"] == 1}
    legacy_collisions = sorted(name for name, count in legacy_counts.items()
                               if count > 1)

    return {
        "method": "PLANAR_WHOLE_GROUP_BOUNDED_VELOCITY_FORCE_REFERENCE",
        "body_order": bodies,
        "event_order": event_order,
        "external_linear_bias_group_order": bias_groups,
        "event_external_linear_bias_group_ids": {
            event_id: admitted[event_id][3] for event_id in event_order},
        "variable_order": variable_order,
        "joint_rectangular_support_declared": joint_rectangular_support_declared,
        "declared_velocity_intervals_exact_mps": {
            f"{event_id}:{body}": [[str(value) for value in component]
                                   for component in admitted[event_id][1][body]]
            for event_id, body in event_body_pairs
            if legacy_velocity_counts[f"{event_id}:{body}"] == 1},
        "declared_velocity_intervals_by_pair_id": {
            pair_ids[event_id, body]: {
                "event_id": event_id, "body_id": body,
                "components_exact_mps": [
                    [str(value) for value in component]
                    for component in admitted[event_id][1][body]]}
            for event_id, body in event_body_pairs},
        "legacy_velocity_key_collisions": sorted(
            key for key, count in legacy_velocity_counts.items() if count > 1),
        "declared_external_impulse_intervals_exact_Ns": {
            event_id: [[str(value) if value is not None else None
                        for value in component] for component in admitted[event_id][2]]
            for event_id in event_order},
        "declared_mass_anchor_intervals_exact_kg": {
            body: [str(anchors[body][0]), str(anchors[body][1])]
            for body in sorted(anchors)},
        "mass_anchor_admission_by_body": {
            body: ("ADMITTED_INDEPENDENT_CALIBRATION"
                   if anchors[body][2] else
                   "WITHHELD_INDEPENDENCE_UNDECLARED")
            for body in sorted(anchors)},
        "constraint_provenance": provenance,
        "bounded_external_endpoint_count": bounded_count,
        "status": status,
        "absolute_mass_scale_structural_status": scale_status,
        "independent_component_scale_status": component_scale_status,
        "independent_component_scale_symmetries": component_scale_symmetries,
        "mass_bounds_exact": mass_bounds,
        "mass_status": {body: projected_status(bound)
                        for body, bound in mass_bounds.items()},
        "mass_ratio_bounds_exact": ratio_bounds,
        "mass_ratio_status": {name: projected_status(bound)
                              for name, bound in ratio_bounds.items()},
        "mass_ratio_bounds_by_pair_id": {
            pair_id: {"body_ids": pair_bodies[pair_id], "bound": bound}
            for pair_id, bound in ratio_bounds_by_pair.items()},
        "mass_ratio_status_by_pair_id": {
            pair_id: projected_status(bound)
            for pair_id, bound in ratio_bounds_by_pair.items()},
        "legacy_mass_ratio_key_collisions": legacy_collisions,
        "external_linear_bias_bounds_exact": bias_bounds,
        "external_linear_bias_status": {name: projected_status(bound)
                                        for name, bound in bias_bounds.items()},
        "mass_values_kg": None,
        "assumptions": ["COMPLETE_DECLARED_ISOLATED_PLANAR_GROUP_PER_EVENT",
                        "STRICT_POSITIVE_SHARED_BODY_MASSES",
                        "FINITE_RECTANGULAR_VELOCITY_CHANGE_SUPPORT_PER_BODY_AND_AXIS",
                        "OPTIONAL_NAMED_SHARED_SIGNED_EXTERNAL_LINEAR_BIAS",
                        "OPTIONAL_INDEPENDENT_POSITIVE_MASS_ANCHOR_INTERVALS",
                        "NO_ANGULAR_CLOSURE_OR_UNMODELED_CROSS_AXIS_COUPLING"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_COVERAGE_CALIBRATION",
        "physical_validation_status": "UNVERIFIED",
    }
