"""Exact shared planar mass/inertia/contact gauge under declared events."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_contact_rank_reference import (
    PlanarContact, _exact_arm, _solve_exact_affine,
    audit_planar_contact_impulse_rank,
)
from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP, _contradictory_constant,
    _eliminate_last_variable, _exact_finite, _linear_inequality_feasibility,
    _sign_inequalities,
)


@dataclass(frozen=True)
class PlanarMassInertiaEvent:
    event_id: str
    contacts: Sequence[PlanarContact]
    delta_velocity_mps: Mapping[str, tuple[float, float]]
    known_external_linear_impulse_Ns: Mapping[str, tuple[float, float]]
    delta_angular_velocity_radps: Mapping[str, float]
    known_external_angular_impulse_Nms: Mapping[str, float]
    unilateral_contact_normals_xy: Mapping[str, tuple[float, float]] = field(default_factory=dict)
    coulomb_mu_by_contact: Mapping[str, float] = field(default_factory=dict)
    body_center_positions_m: Mapping[str, tuple[float, float]] | None = None


def _project_planar_coordinate(
    particular: list[Fraction], directions: list[list[Fraction]],
    halfspaces: dict[tuple[Fraction, ...], bool], index: int, unit: str,
) -> dict:
    inequalities = {
        tuple([row[0], Fraction(0), *row[1:]]): strict
        for row, strict in halfspaces.items()
    }
    target = tuple([-particular[index], Fraction(1),
                    *(-direction[index] for direction in directions)])
    inequalities[target] = inequalities.get(target, False)
    opposite = tuple(-value for value in target)
    inequalities[opposite] = inequalities.get(opposite, False)
    for column in range(len(directions) + 1, 1, -1):
        outcome, inequalities = _eliminate_last_variable(
            inequalities, column, _POSITIVE_FEASIBILITY_INEQUALITY_CAP)
        if outcome != "OK":
            return {"status": ("WITHHELD_RESOURCE_LIMIT" if outcome == "UNRESOLVED_RESOURCE_LIMIT"
                               else "WITHHELD_INFEASIBLE")}
    lower: Fraction | None = None
    upper: Fraction | None = None
    lower_open = False
    upper_open = False
    for constant, coefficient in inequalities:
        strict = inequalities[constant, coefficient]
        if coefficient > 0:
            candidate = -constant / coefficient
            if lower is None or candidate > lower:
                lower, lower_open = candidate, strict
            elif candidate == lower:
                lower_open |= strict
        elif coefficient < 0:
            candidate = -constant / coefficient
            if upper is None or candidate < upper:
                upper, upper_open = candidate, strict
            elif candidate == upper:
                upper_open |= strict
        elif _contradictory_constant((constant, coefficient), strict):
            return {"status": "WITHHELD_INFEASIBLE"}
    if (lower is not None and upper is not None and
            (lower > upper or (lower == upper and (lower_open or upper_open)))):
        return {"status": "WITHHELD_INFEASIBLE"}
    return {"status": ("SINGLETON_CONDITIONAL_EXACT_SET" if lower == upper and lower is not None
                       else "INTERVAL_CONDITIONAL_EXACT_SET"),
            f"lower_exact_{unit}": str(lower) if lower is not None else None,
            "lower_open": lower_open if lower is not None else None,
            f"upper_exact_{unit}": str(upper) if upper is not None else None,
            "upper_open": upper_open if upper is not None else None}


def _project_planar_ratio(
    particular: list[Fraction], directions: list[list[Fraction]],
    halfspaces: dict[tuple[Fraction, ...], bool],
    numerator: int, denominator: int, unit: str,
) -> dict:
    """Exact linear-fractional projection using a positive reciprocal."""
    transformed: dict[tuple[Fraction, ...], bool] = {}
    for row, strict in halfspaces.items():
        transformed_row = tuple([Fraction(0), *row])
        transformed[transformed_row] = transformed.get(transformed_row, False) or strict
    reciprocal_positive = tuple([Fraction(0), Fraction(1),
                                 *([Fraction(0)] * len(directions))])
    transformed[reciprocal_positive] = True
    denominator_row = tuple([-Fraction(1), particular[denominator],
                             *(direction[denominator] for direction in directions)])
    transformed[denominator_row] = transformed.get(denominator_row, False)
    opposite = tuple(-value for value in denominator_row)
    transformed[opposite] = transformed.get(opposite, False)
    target_coefficients = [particular[numerator],
                           *(direction[numerator] for direction in directions)]
    return _project_planar_coordinate(
        [Fraction(0)], [[value] for value in target_coefficients],
        transformed, 0, unit)


def audit_shared_planar_mass_inertia_rank(
    body_ids: Sequence[str], events: Sequence[PlanarMassInertiaEvent],
    known_mass_anchors_kg: Mapping[str, float] | None = None,
    known_inertia_anchors_kg_m2: Mapping[str, float] | None = None,
) -> dict:
    """Project exact global mass/inertia and local impulse null directions."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    if not events:
        raise ValueError("at least one event is required")
    bodies = sorted(body_ids)
    mass_anchors = {} if known_mass_anchors_kg is None else known_mass_anchors_kg
    inertia_anchors = {} if known_inertia_anchors_kg_m2 is None else known_inertia_anchors_kg_m2
    if (not isinstance(mass_anchors, Mapping) or not set(mass_anchors).issubset(bodies)
            or not isinstance(inertia_anchors, Mapping)
            or not set(inertia_anchors).issubset(bodies)):
        raise ValueError("mass and inertia anchors must name known bodies")
    exact_mass_anchors = {body: _exact_finite(value, "mass anchor")
                          for body, value in mass_anchors.items()}
    exact_inertia_anchors = {body: _exact_finite(value, "inertia anchor")
                             for body, value in inertia_anchors.items()}
    if (any(value <= 0 for value in exact_mass_anchors.values())
            or any(value <= 0 for value in exact_inertia_anchors.values())):
        raise ValueError("mass and inertia anchors must be positive")
    admitted: dict[str, tuple[PlanarMassInertiaEvent, dict, dict, dict, dict, dict, dict, dict]] = {}
    for event in events:
        if not isinstance(event, PlanarMassInertiaEvent):
            raise ValueError("events must use PlanarMassInertiaEvent records")
        if (not isinstance(event.event_id, str) or not event.event_id
                or event.event_id in admitted):
            raise ValueError("event IDs must be unique nonempty strings")
        maps = (event.delta_velocity_mps, event.known_external_linear_impulse_Ns,
                event.delta_angular_velocity_radps, event.known_external_angular_impulse_Nms)
        if any(not isinstance(values, Mapping) for values in maps):
            raise ValueError("event motion and external impulses must be body-keyed maps")
        dv, force, dw, torque = maps
        if (set(dv) != set(force) or set(dw) != set(torque)
                or not set(dv).issubset(bodies) or not set(dw).issubset(bodies)):
            raise ValueError("observed motion and calibrated external maps must match")
        exact_dv = {body: _exact_arm(value, "velocity change") for body, value in dv.items()}
        exact_force = {body: _exact_arm(value, "external linear impulse")
                       for body, value in force.items()}
        exact_dw = {body: _exact_finite(value, "angular velocity change")
                    for body, value in dw.items()}
        exact_torque = {body: _exact_finite(value, "external angular impulse")
                        for body, value in torque.items()}
        graph = audit_planar_contact_impulse_rank(
            bodies, event.contacts, list(dv), list(dw), event.body_center_positions_m)
        normals = event.unilateral_contact_normals_xy
        if (not isinstance(normals, Mapping)
                or not set(normals).issubset(graph["contact_order"])):
            raise ValueError("unilateral normals must name known event contacts")
        exact_normals = {contact_id: _exact_arm(values, "unilateral normal")
                         for contact_id, values in normals.items()}
        if any(nx == 0 and ny == 0 for nx, ny in exact_normals.values()):
            raise ValueError("unilateral normal direction must be nonzero")
        friction = event.coulomb_mu_by_contact
        if not isinstance(friction, Mapping) or not set(friction).issubset(exact_normals):
            raise ValueError("Coulomb coefficients require declared contact normals")
        exact_friction = {contact_id: _exact_finite(value, "Coulomb coefficient")
                          for contact_id, value in friction.items()}
        if any(value < 0 for value in exact_friction.values()):
            raise ValueError("Coulomb coefficient must be nonnegative")
        admitted[event.event_id] = (event, graph, exact_dv, exact_force,
                                    exact_dw, exact_torque, exact_normals, exact_friction)
    event_order = sorted(admitted)
    contact_components = [(event_id, component)
                          for event_id in event_order
                          for component in admitted[event_id][1]["variable_order"]]
    variable_order = ([*(f"mass:{body}:kg" for body in bodies),
                       *(f"inertia:{body}:kg_m2" for body in bodies),
                       *(f"{event_id}:{component}" for event_id, component
                         in contact_components)])
    contact_index = {key: 2 * len(bodies) + index
                     for index, key in enumerate(contact_components)}
    body_index = {body: index for index, body in enumerate(bodies)}
    width = len(variable_order)
    matrix: list[list[Fraction]] = []
    rhs: list[Fraction] = []
    equation_order: list[str] = []
    for event_id in event_order:
        _, graph, exact_dv, exact_force, exact_dw, exact_torque, _, _ = admitted[event_id]
        for name, sensitivity in zip(graph["equation_order"], graph["sensitivity_rows_exact"]):
            body, component = name.rsplit(":", 1)
            row = [Fraction(0)] * width
            if component == "net_linear_impulse_x_Ns":
                row[body_index[body]] = exact_dv[body][0]
                right = exact_force[body][0]
            elif component == "net_linear_impulse_y_Ns":
                row[body_index[body]] = exact_dv[body][1]
                right = exact_force[body][1]
            else:
                row[len(bodies) + body_index[body]] = exact_dw[body]
                right = exact_torque[body]
            for contact_component, coefficient in zip(graph["variable_order"], sensitivity):
                row[contact_index[event_id, contact_component]] = -Fraction(coefficient)
            matrix.append(row)
            rhs.append(right)
            equation_order.append(f"{event_id}:{name}")
    for body in sorted(exact_mass_anchors):
        row = [Fraction(0)] * width
        row[body_index[body]] = Fraction(1)
        matrix.append(row)
        rhs.append(exact_mass_anchors[body])
        equation_order.append(f"mass_anchor:{body}")
    for body in sorted(exact_inertia_anchors):
        row = [Fraction(0)] * width
        row[len(bodies) + body_index[body]] = Fraction(1)
        matrix.append(row)
        rhs.append(exact_inertia_anchors[body])
        equation_order.append(f"inertia_anchor:{body}")
    algebra_consistent, particular, directions = _solve_exact_affine(matrix, rhs, width)
    geometry_conflict_events = [event_id for event_id in event_order
                                if admitted[event_id][1]["shared_contact_geometry_status"]
                                == "MODEL_CONFLICT_SHARED_CONTACT_POINT"]
    consistent = algebra_consistent and not geometry_conflict_events
    feasibility = ("INFEASIBLE_LINEAR_MODEL" if not consistent else
                   _linear_inequality_feasibility(particular, directions,
                                                  range(2 * len(bodies)), ()))
    declared_normals = [(event_id, contact_id, normal)
                        for event_id in event_order
                        for contact_id, normal in sorted(admitted[event_id][6].items())]
    declared_friction = [(event_id, contact_id, coefficient)
                         for event_id in event_order
                         for contact_id, coefficient in sorted(admitted[event_id][7].items())]

    def build_halfspaces(include_friction: bool) -> dict[tuple[Fraction, ...], bool]:
        inequalities = _sign_inequalities(
            particular, directions, range(2 * len(bodies)), ())

        def add_halfspace(x_index: int, y_index: int,
                          x_coefficient: Fraction, y_coefficient: Fraction) -> None:
            row = tuple([x_coefficient * particular[x_index]
                         + y_coefficient * particular[y_index],
                         *(x_coefficient * direction[x_index]
                           + y_coefficient * direction[y_index]
                           for direction in directions)])
            inequalities[row] = inequalities.get(row, False)

        for event_id, contact_id, (nx, ny) in declared_normals:
            x_index = contact_index[event_id, f"{contact_id}:Jx_Ns"]
            y_index = contact_index[event_id, f"{contact_id}:Jy_Ns"]
            add_halfspace(x_index, y_index, nx, ny)
        if include_friction:
            for event_id, contact_id, mu in declared_friction:
                nx, ny = admitted[event_id][6][contact_id]
                x_index = contact_index[event_id, f"{contact_id}:Jx_Ns"]
                y_index = contact_index[event_id, f"{contact_id}:Jy_Ns"]
                add_halfspace(x_index, y_index, mu * nx + ny, mu * ny - nx)
                add_halfspace(x_index, y_index, mu * nx - ny, mu * ny + nx)
        return inequalities

    def constrained_feasibility(include_friction: bool) -> str:
        if not consistent or not declared_normals:
            return feasibility
        inequalities = build_halfspaces(include_friction)
        for column in range(len(directions), 0, -1):
            outcome, inequalities = _eliminate_last_variable(
                inequalities, column, _POSITIVE_FEASIBILITY_INEQUALITY_CAP)
            if outcome != "OK":
                return outcome
        return ("INFEASIBLE" if any(_contradictory_constant(row, strict)
                                    for row, strict in inequalities.items())
                else "FEASIBLE")

    joint_feasibility = constrained_feasibility(False)
    cone_feasibility = (constrained_feasibility(True) if declared_friction
                        else joint_feasibility)
    if cone_feasibility == "FEASIBLE":
        halfspaces = build_halfspaces(True)
        coordinate_bounds = {
            name: _project_planar_coordinate(
                particular, directions, halfspaces, index,
                "kg" if index < len(bodies) else
                "kg_m2" if index < 2 * len(bodies) else "Ns")
            for index, name in enumerate(variable_order)
        }
    else:
        reason = ("WITHHELD_INFEASIBLE_GEOMETRY" if geometry_conflict_events else
                  "WITHHELD_RESOURCE_LIMIT" if cone_feasibility == "UNRESOLVED_RESOURCE_LIMIT"
                  else "WITHHELD_INFEASIBLE_BRANCH")
        coordinate_bounds = {name: {"status": reason} for name in variable_order}

    def status(index: int) -> str:
        if geometry_conflict_events:
            return "MODEL_CONFLICT_SHARED_CONTACT_POINT"
        if not consistent:
            return "MODEL_CONFLICT_EXACT_LINEAR_BALANCE"
        if feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_NO_POSITIVE_MASS_INERTIA_VECTOR"
        if feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_POSITIVE_FEASIBILITY"
        if joint_feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_UNILATERAL_NORMAL_SIGN"
        if joint_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_UNILATERAL_FEASIBILITY"
        if cone_feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_COULOMB_IMPULSE_CONE"
        if cone_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_FRICTION_FEASIBILITY"
        if any(direction[index] != 0 for direction in directions):
            if declared_normals:
                bound_status = coordinate_bounds[variable_order[index]]["status"]
                if bound_status == "SINGLETON_CONDITIONAL_EXACT_SET":
                    return "IDENTIFIABLE_CONDITIONAL_EXACT_SIGN_CONE_MODEL"
                if bound_status == "INTERVAL_CONDITIONAL_EXACT_SET":
                    return "NOT_IDENTIFIABLE_CONSTRAINED_FEASIBLE_SET"
                return "INSUFFICIENT_RESOURCE_CONSTRAINED_PROJECTION"
            return "NOT_IDENTIFIABLE_SHARED_PLANAR_GAUGE"
        return "IDENTIFIABLE_CONDITIONAL_EXACT_MODEL"

    def ratio(numerator: int, denominator: int, unit: str) -> tuple[str, str | None, dict]:
        if geometry_conflict_events:
            return "MODEL_CONFLICT_SHARED_CONTACT_POINT", None, {
                "status": "WITHHELD_INFEASIBLE_GEOMETRY"}
        if not consistent or feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_EXACT_BALANCE_OR_POSITIVITY", None, {
                "status": "WITHHELD_INFEASIBLE_BRANCH"}
        if feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_POSITIVE_FEASIBILITY", None, {
                "status": "WITHHELD_RESOURCE_LIMIT"}
        if joint_feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_UNILATERAL_NORMAL_SIGN", None, {
                "status": "WITHHELD_INFEASIBLE_BRANCH"}
        if joint_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_UNILATERAL_FEASIBILITY", None, {
                "status": "WITHHELD_RESOURCE_LIMIT"}
        if cone_feasibility == "INFEASIBLE":
            return "MODEL_CONFLICT_COULOMB_IMPULSE_CONE", None, {
                "status": "WITHHELD_INFEASIBLE_BRANCH"}
        if cone_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            return "INSUFFICIENT_RESOURCE_FRICTION_FEASIBILITY", None, {
                "status": "WITHHELD_RESOURCE_LIMIT"}
        top = [particular[numerator], *(direction[numerator] for direction in directions)]
        bottom = [particular[denominator], *(direction[denominator] for direction in directions)]
        proportional = all(top[i] * bottom[j] == top[j] * bottom[i]
                           for i in range(len(top)) for j in range(i))
        if proportional:
            pivot = next(index for index, coefficient in enumerate(bottom) if coefficient)
            value = str(top[pivot] / bottom[pivot])
            bound = {"status": "SINGLETON_CONDITIONAL_EXACT_SET",
                     f"lower_exact_{unit}": value, "lower_open": False,
                     f"upper_exact_{unit}": value, "upper_open": False}
            return "IDENTIFIABLE_CONDITIONAL_EXACT_MODEL", value, bound
        bound = _project_planar_ratio(
            particular, directions, halfspaces, numerator, denominator, unit)
        if bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET":
            return ("IDENTIFIABLE_CONDITIONAL_EXACT_SIGN_CONE_MODEL",
                    bound[f"lower_exact_{unit}"], bound)
        if bound["status"] == "INTERVAL_CONDITIONAL_EXACT_SET":
            status_name = ("NOT_IDENTIFIABLE_CONSTRAINED_FEASIBLE_SET" if declared_normals
                           else "NOT_IDENTIFIABLE_SHARED_PLANAR_GAUGE")
            return status_name, None, bound
        return "INSUFFICIENT_RESOURCE_CONSTRAINED_RATIO_PROJECTION", None, bound

    pair_bodies = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            [left, right]
        for left, right in combinations(bodies, 2)}
    mass_ratios_by_pair = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            ratio(left_index, right_index, "dimensionless")
        for (left_index, left), (right_index, right)
        in combinations(enumerate(bodies), 2)}
    inertia_ratios_by_pair = {
        json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
            ratio(len(bodies) + left_index,
                  len(bodies) + right_index, "dimensionless")
        for (left_index, left), (right_index, right)
        in combinations(enumerate(bodies), 2)}
    legacy_counts: dict[str, int] = {}
    for left, right in pair_bodies.values():
        key = f"{left}/{right}"
        legacy_counts[key] = legacy_counts.get(key, 0) + 1
    mass_ratios = {f"{left}/{right}": mass_ratios_by_pair[pair_id]
                   for pair_id, (left, right) in pair_bodies.items()
                   if legacy_counts[f"{left}/{right}"] == 1}
    inertia_ratios = {f"{left}/{right}": inertia_ratios_by_pair[pair_id]
                      for pair_id, (left, right) in pair_bodies.items()
                      if legacy_counts[f"{left}/{right}"] == 1}
    legacy_collisions = sorted(key for key, count in legacy_counts.items()
                               if count > 1)
    inertia_mass_ratios = {body: ratio(len(bodies) + index, index, "m2")
                           for index, body in enumerate(bodies)}

    def pair_id(left: str, right: str) -> str:
        return json.dumps([left, right], ensure_ascii=False,
                          separators=(",", ":"))

    def legacy_counts(pairs: list[tuple[str, str]]) -> dict[str, int]:
        counts: dict[str, int] = {}
        for left, right in pairs:
            key = f"{left}:{right}"
            counts[key] = counts.get(key, 0) + 1
        return counts

    component_counts = legacy_counts(contact_components)
    normal_pairs = [(event_id, contact_id)
                    for event_id, contact_id, _ in declared_normals]
    friction_pairs = [(event_id, contact_id)
                      for event_id, contact_id, _ in declared_friction]
    contact_counts = legacy_counts(normal_pairs + [
        pair for pair in friction_pairs if pair not in normal_pairs])

    return {
        "method": "EXACT_SHARED_PLANAR_MASS_INERTIA_CONTACT_REFERENCE",
        "body_order": bodies,
        "event_order": event_order,
        "event_shared_contact_geometry_status": {
            event_id: admitted[event_id][1]["shared_contact_geometry_status"]
            for event_id in event_order},
        "geometry_conflict_event_ids": geometry_conflict_events,
        "mass_anchor_order": sorted(exact_mass_anchors),
        "inertia_anchor_order": sorted(exact_inertia_anchors),
        "equation_order": equation_order,
        "variable_order": variable_order,
        "contact_component_pair_id_order": [pair_id(event_id, component)
                                            for event_id, component in contact_components],
        "sensitivity_rows_exact": [[str(value) for value in row] for row in matrix],
        "right_hand_side_exact": [str(value) for value in rhs],
        "structural_rank": width - len(directions),
        "structural_nullity": len(directions),
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "coordinate_bounds_exact": coordinate_bounds,
        "exact_linear_system_status": (
            "MODEL_CONFLICT_SHARED_CONTACT_POINT" if geometry_conflict_events
            else "CONSISTENT" if algebra_consistent else "MODEL_CONFLICT"),
        "positive_mass_inertia_feasibility_status": feasibility,
        "joint_positive_unilateral_feasibility_status": joint_feasibility,
        "joint_positive_coulomb_feasibility_status": cone_feasibility,
        "unilateral_normal_order": [f"{event_id}:{contact_id}"
                                    for event_id, contact_id, _ in declared_normals
                                    if contact_counts[f"{event_id}:{contact_id}"] == 1],
        "unilateral_normals_exact": {
            f"{event_id}:{contact_id}": [str(nx), str(ny)]
            for event_id, contact_id, (nx, ny) in declared_normals
            if contact_counts[f"{event_id}:{contact_id}"] == 1},
        "unilateral_normals_by_pair_id": {
            pair_id(event_id, contact_id): {
                "event_id": event_id, "contact_id": contact_id,
                "normal_xy_exact": [str(nx), str(ny)]}
            for event_id, contact_id, (nx, ny) in declared_normals},
        "coulomb_coefficient_order": [f"{event_id}:{contact_id}"
                                       for event_id, contact_id, _ in declared_friction
                                       if contact_counts[f"{event_id}:{contact_id}"] == 1],
        "coulomb_coefficients_exact": {
            f"{event_id}:{contact_id}": str(mu)
            for event_id, contact_id, mu in declared_friction
            if contact_counts[f"{event_id}:{contact_id}"] == 1},
        "coulomb_coefficients_by_pair_id": {
            pair_id(event_id, contact_id): {
                "event_id": event_id, "contact_id": contact_id,
                "coefficient_exact": str(mu)}
            for event_id, contact_id, mu in declared_friction},
        "legacy_contact_key_collisions": sorted(
            key for key, count in contact_counts.items() if count > 1),
        "mass_status": {body: status(index) for index, body in enumerate(bodies)},
        "inertia_status": {body: status(len(bodies) + index)
                           for index, body in enumerate(bodies)},
        "mass_ratio_status": {key: value[0] for key, value in mass_ratios.items()},
        "mass_ratio_exact": {key: value[1] for key, value in mass_ratios.items()},
        "mass_ratio_bounds_exact": {key: value[2] for key, value in mass_ratios.items()},
        "mass_ratio_by_pair_id": {
            pair_id: {"body_ids": pair_bodies[pair_id],
                      "status": value[0], "exact": value[1], "bound": value[2]}
            for pair_id, value in mass_ratios_by_pair.items()},
        "inertia_ratio_status": {key: value[0] for key, value in inertia_ratios.items()},
        "inertia_ratio_exact": {key: value[1] for key, value in inertia_ratios.items()},
        "inertia_ratio_bounds_exact": {key: value[2] for key, value in inertia_ratios.items()},
        "inertia_ratio_by_pair_id": {
            pair_id: {"body_ids": pair_bodies[pair_id],
                      "status": value[0], "exact": value[1], "bound": value[2]}
            for pair_id, value in inertia_ratios_by_pair.items()},
        "legacy_pair_ratio_key_collisions": legacy_collisions,
        "inertia_to_mass_ratio_status": {key: value[0]
                                         for key, value in inertia_mass_ratios.items()},
        "inertia_to_mass_ratio_exact_m2": {key: value[1]
                                            for key, value in inertia_mass_ratios.items()},
        "inertia_to_mass_ratio_bounds_exact_m2": {key: value[2]
                                                   for key, value in inertia_mass_ratios.items()},
        "contact_impulse_component_status": {
            f"{event_id}:{component}": status(contact_index[event_id, component])
            for event_id, component in contact_components
            if component_counts[f"{event_id}:{component}"] == 1},
        "contact_impulse_component_status_by_pair_id": {
            pair_id(event_id, component): {
                "event_id": event_id, "component_id": component,
                "status": status(contact_index[event_id, component])}
            for event_id, component in contact_components},
        "legacy_contact_component_key_collisions": sorted(
            key for key, count in component_counts.items() if count > 1),
        "mass_values_kg": None,
        "inertia_values_kg_m2": None,
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_PLANAR_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "METRIC_CENTER_OF_MASS_CONTACT_LEVER_ARMS",
                        "EXACT_ADMITTED_TRANSLATIONAL_AND_ANGULAR_VELOCITY_CHANGES",
                        "EXACT_CALIBRATED_EXTERNAL_LINEAR_AND_ANGULAR_IMPULSES",
                        "INDEPENDENT_EXACT_POSITIVE_MASS_AND_INERTIA_ANCHORS_IF_SUPPLIED",
                        "ONE_GLOBAL_POSITIVE_MASS_AND_INERTIA_PER_BODY",
                        "UNILATERAL_NORMAL_SIGN_ONLY_FOR_DECLARED_ORIENTED_CONTACTS",
                        "COULOMB_IMPULSE_CONE_ONLY_FOR_DECLARED_CONTACT_COEFFICIENTS",
                        "MISSING_ROTATION_SUPPLIES_NO_ZERO_ROW"],
        "uncertainty_status": "NOT_MODELED_EXACT_INPUT_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
