"""Exact shared-mass rank under fixed one-axis contact-event hypotheses.

Declared velocity changes and external impulses are treated as exact
algebraic inputs, not as admissible physical measurements by this module.
"""

from __future__ import annotations

import math
import json
from itertools import combinations
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction

from simulation.simultaneous_contact_rank_reference import audit_simultaneous_contact_impulse_rank


_POSITIVE_FEASIBILITY_INEQUALITY_CAP = 10000


@dataclass(frozen=True)
class CalibratedContactEvent:
    event_id: str
    contact_edges: Sequence[tuple[str, str, str | None]]
    delta_velocity_mps: Mapping[str, float]
    known_external_impulse_Ns: Mapping[str, float]
    unilateral_contact_ids: Sequence[str] = ()


def _exact_finite(value: float, label: str) -> Fraction:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError(f"{label} must be a finite declared number")
    try:
        number = float(value)
    except OverflowError as error:
        raise ValueError(f"{label} must be a finite declared number") from error
    if not math.isfinite(number):
        raise ValueError(f"{label} must be a finite declared number")
    return Fraction.from_float(number)


def _sign_inequalities(
    particular: list[Fraction], directions: list[list[Fraction]],
    strict_indices: Sequence[int], weak_indices: Sequence[int],
    target_index: int | None = None,
) -> dict[tuple[Fraction, ...], bool]:
    inequalities: dict[tuple[Fraction, ...], bool] = {}
    for index, strict in [*((index, True) for index in strict_indices),
                          *((index, False) for index in weak_indices)]:
        target_coefficient = [Fraction(0)] if target_index is not None else []
        row = tuple([particular[index], *target_coefficient,
                     *(direction[index] for direction in directions)])
        inequalities[row] = inequalities.get(row, False) or strict
    if target_index is not None:
        target_row = tuple([-particular[target_index], Fraction(1),
                            *(-direction[target_index] for direction in directions)])
        opposite = tuple(-value for value in target_row)
        inequalities[target_row] = inequalities.get(target_row, False)
        inequalities[opposite] = inequalities.get(opposite, False)
    return inequalities


def _contradictory_constant(row: tuple[Fraction, ...], strict: bool) -> bool:
    return row[0] < 0 or (row[0] == 0 and strict)


def _eliminate_last_variable(
    inequalities: dict[tuple[Fraction, ...], bool], column: int, inequality_cap: int,
) -> tuple[str, dict[tuple[Fraction, ...], bool]]:
    positive = [(row, strict) for row, strict in inequalities.items() if row[column] > 0]
    negative = [(row, strict) for row, strict in inequalities.items() if row[column] < 0]
    zero = [(row[:-1], strict) for row, strict in inequalities.items() if row[column] == 0]
    if len(zero) + len(positive) * len(negative) > inequality_cap:
        return "UNRESOLVED_RESOURCE_LIMIT", {}
    projected: dict[tuple[Fraction, ...], bool] = {}
    for row, strict in zero:
        projected[row] = projected.get(row, False) or strict
    for lower, lower_strict in positive:
        for upper, upper_strict in negative:
            row = tuple(
                (-upper[column]) * lower[index] + lower[column] * upper[index]
                for index in range(column)
            )
            projected[row] = projected.get(row, False) or lower_strict or upper_strict
    if any(_contradictory_constant(row, strict) and all(value == 0 for value in row[1:])
           for row, strict in projected.items()):
        return "INFEASIBLE", {}
    projected = {row: strict for row, strict in projected.items()
                 if any(value != 0 for value in row[1:])}
    return "OK", projected


def _linear_inequality_feasibility(
    particular: list[Fraction], directions: list[list[Fraction]],
    strict_indices: Sequence[int], weak_indices: Sequence[int],
    inequality_cap: int = _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
) -> str:
    """Exact Fourier-Motzkin test for strict and weak affine signs."""
    inequalities = _sign_inequalities(particular, directions, strict_indices, weak_indices)
    for column in range(len(directions), 0, -1):
        status, inequalities = _eliminate_last_variable(inequalities, column, inequality_cap)
        if status != "OK":
            return status
    return "INFEASIBLE" if any(_contradictory_constant(row, strict)
                               for row, strict in inequalities.items()) else "FEASIBLE"


def _project_coordinate_bound(
    particular: list[Fraction], directions: list[list[Fraction]],
    mass_count: int, unilateral_indices: Sequence[int], target_index: int,
    unit: str,
    inequality_cap: int = _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
) -> dict:
    inequalities = _sign_inequalities(
        particular, directions, range(mass_count), unilateral_indices, target_index
    )
    for column in range(len(directions) + 1, 1, -1):
        status, inequalities = _eliminate_last_variable(inequalities, column, inequality_cap)
        if status != "OK":
            return {"status": ("WITHHELD_RESOURCE_LIMIT" if status == "UNRESOLVED_RESOURCE_LIMIT"
                               else "WITHHELD_INFEASIBLE")}
    lower: Fraction | None = None
    upper: Fraction | None = None
    lower_open = False
    upper_open = False
    for row, strict in inequalities.items():
        constant, coefficient = row
        if coefficient > 0:
            candidate = -constant / coefficient
            if lower is None or candidate > lower:
                lower, lower_open = candidate, strict
            elif candidate == lower:
                lower_open = lower_open or strict
        elif coefficient < 0:
            candidate = -constant / coefficient
            if upper is None or candidate < upper:
                upper, upper_open = candidate, strict
            elif candidate == upper:
                upper_open = upper_open or strict
        elif _contradictory_constant(row, strict):
            return {"status": "WITHHELD_INFEASIBLE"}
    if (lower is not None and upper is not None
            and (lower > upper or (lower == upper and (lower_open or upper_open)))):
        return {"status": "WITHHELD_INFEASIBLE"}
    return {
        "status": ("SINGLETON_CONDITIONAL_SIGN_MODEL" if lower == upper and lower is not None
                   else "INTERVAL_CONDITIONAL_SIGN_MODEL"),
        f"lower_exact_{unit}": str(lower) if lower is not None else None,
        "lower_open": lower_open if lower is not None else None,
        f"upper_exact_{unit}": str(upper) if upper is not None else None,
        "upper_open": upper_open if upper is not None else None,
    }


def _strict_positive_mass_feasibility(
    particular: list[Fraction], directions: list[list[Fraction]], mass_count: int,
    inequality_cap: int = _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
) -> str:
    outcome = _linear_inequality_feasibility(
        particular, directions, range(mass_count), (), inequality_cap
    )
    return {"FEASIBLE": "FEASIBLE_STRICTLY_POSITIVE_MASSES",
            "INFEASIBLE": "INFEASIBLE_STRICTLY_POSITIVE_MASSES",
            "UNRESOLVED_RESOURCE_LIMIT": "UNRESOLVED_RESOURCE_LIMIT"}[outcome]


def audit_shared_mass_contact_rank(
    body_ids: Sequence[str], events: Sequence[CalibratedContactEvent],
    known_mass_anchors_kg: Mapping[str, float] | None = None,
) -> dict:
    """Project global masses through event-specific contact-impulse gauges."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    if not events:
        raise ValueError("at least one event is required")
    bodies = sorted(body_ids)
    anchors = {} if known_mass_anchors_kg is None else known_mass_anchors_kg
    if not isinstance(anchors, Mapping) or not set(anchors).issubset(bodies):
        raise ValueError("mass anchors must name known bodies")
    exact_anchors = {body: _exact_finite(value, "mass anchor") for body, value in anchors.items()}
    if any(value <= 0 for value in exact_anchors.values()):
        raise ValueError("mass anchors must be positive kg values")
    event_data: dict[str, tuple[dict, CalibratedContactEvent]] = {}
    for event in events:
        if not isinstance(event, CalibratedContactEvent):
            raise ValueError("events must use CalibratedContactEvent records")
        if (not isinstance(event.event_id, str) or not event.event_id
                or event.event_id in event_data):
            raise ValueError("event IDs must be unique nonempty strings")
        if (not isinstance(event.delta_velocity_mps, Mapping)
                or set(event.delta_velocity_mps) != set(bodies)
                or not isinstance(event.known_external_impulse_Ns, Mapping)
                or set(event.known_external_impulse_Ns) != set(bodies)):
            raise ValueError("each event requires complete body velocity and external impulse maps")
        graph = audit_simultaneous_contact_impulse_rank(bodies, event.contact_edges)
        unilateral = event.unilateral_contact_ids
        if (any(not isinstance(contact, str) for contact in unilateral)
                or len(set(unilateral)) != len(unilateral)
                or not set(unilateral).issubset(graph["contact_order"])):
            raise ValueError("unilateral contacts must be unique known event contact IDs")
        event_data[event.event_id] = (graph, event)
    event_order = sorted(event_data)
    contact_variables = [(event_id, contact_id)
                         for event_id in event_order
                         for contact_id in event_data[event_id][0]["contact_order"]]
    contact_pair_ids = {
        (event_id, contact_id): json.dumps(
            [event_id, contact_id], ensure_ascii=False, separators=(",", ":"))
        for event_id, contact_id in contact_variables}
    legacy_contact_counts: dict[str, int] = {}
    for event_id, contact_id in contact_variables:
        key = f"{event_id}:{contact_id}"
        legacy_contact_counts[key] = legacy_contact_counts.get(key, 0) + 1
    variable_order = [*(f"mass_{body}" for body in bodies),
                      *(f"contact_impulse_{event_id}_{contact_id}"
                        for event_id, contact_id in contact_variables)]
    contact_index = {key: len(bodies) + index for index, key in enumerate(contact_variables)}
    width = len(variable_order)
    matrix: list[list[Fraction]] = []
    right_hand_side: list[Fraction] = []
    equation_order: list[str] = []
    for event_id in event_order:
        graph, event = event_data[event_id]
        for body_index, body in enumerate(bodies):
            row = [Fraction(0)] * width
            row[body_index] = _exact_finite(event.delta_velocity_mps[body], "velocity change")
            right_hand_side.append(_exact_finite(
                event.known_external_impulse_Ns[body], "known external impulse"
            ))
            for column, contact_id in enumerate(graph["contact_order"]):
                row[contact_index[event_id, contact_id]] = Fraction(
                    -graph["body_by_contact_incidence"][body_index][column]
                )
            matrix.append(row)
            equation_order.append(f"{event_id}:{body}")
    for body in sorted(exact_anchors):
        row = [Fraction(0)] * width
        row[bodies.index(body)] = Fraction(1)
        matrix.append(row)
        right_hand_side.append(exact_anchors[body])
        equation_order.append(f"mass_anchor:{body}")

    reduced = [row + [right_hand_side[index]] for index, row in enumerate(matrix)]
    pivots: list[int] = []
    pivot_row = 0
    for column in range(width):
        candidate = next((row for row in range(pivot_row, len(reduced))
                          if reduced[row][column]), None)
        if candidate is None:
            continue
        reduced[pivot_row], reduced[candidate] = reduced[candidate], reduced[pivot_row]
        pivot = reduced[pivot_row][column]
        reduced[pivot_row] = [value / pivot for value in reduced[pivot_row]]
        for row in range(len(reduced)):
            if row != pivot_row and reduced[row][column]:
                multiple = reduced[row][column]
                reduced[row] = [value - multiple * basis
                                for value, basis in zip(reduced[row], reduced[pivot_row])]
        pivots.append(column)
        pivot_row += 1
    consistent = all(any(row[:width]) or row[width] == 0 for row in reduced)
    directions: list[list[Fraction]] = []
    for free in range(width):
        if free in pivots:
            continue
        direction = [Fraction(0)] * width
        direction[free] = Fraction(1)
        for row, pivot in enumerate(pivots):
            direction[pivot] = -reduced[row][free]
        directions.append(direction)
    particular = [Fraction(0)] * width
    if consistent:
        for row, pivot in enumerate(pivots):
            particular[pivot] = reduced[row][width]
    positive_feasibility = (
        "INFEASIBLE_LINEAR_MODEL" if not consistent
        else _strict_positive_mass_feasibility(particular, directions, len(bodies))
    )
    unilateral_contacts = sorted((event_id, contact_id)
                                 for event_id in event_order
                                 for contact_id in event_data[event_id][1].unilateral_contact_ids)
    if not unilateral_contacts:
        joint_feasibility = positive_feasibility
    elif not consistent:
        joint_feasibility = "INFEASIBLE_LINEAR_MODEL"
    else:
        joint_feasibility = {
            "FEASIBLE": "FEASIBLE_POSITIVE_MASS_AND_UNILATERAL_CONTACTS",
            "INFEASIBLE": "INFEASIBLE_POSITIVE_MASS_AND_UNILATERAL_CONTACTS",
            "UNRESOLVED_RESOURCE_LIMIT": "UNRESOLVED_RESOURCE_LIMIT",
        }[_linear_inequality_feasibility(
            particular, directions, range(len(bodies)),
            [contact_index[key] for key in unilateral_contacts],
        )]
    if joint_feasibility.startswith("FEASIBLE_"):
        unilateral_indices = [contact_index[key] for key in unilateral_contacts]
        mass_bounds = {
            body: _project_coordinate_bound(
                particular, directions, len(bodies), unilateral_indices, index, "kg",
            )
            for index, body in enumerate(bodies)
        }
        contact_bounds_by_pair = {
            contact_pair_ids[event_id, contact_id]: _project_coordinate_bound(
                particular, directions, len(bodies), unilateral_indices,
                contact_index[event_id, contact_id], "Ns",
            )
            for event_id, contact_id in contact_variables
        }
    else:
        reason = ("WITHHELD_RESOURCE_LIMIT" if joint_feasibility == "UNRESOLVED_RESOURCE_LIMIT"
                  else "WITHHELD_INFEASIBLE_BRANCH")
        mass_bounds = {body: {"status": reason} for body in bodies}
        contact_bounds_by_pair = {
            contact_pair_ids[event_id, contact_id]: {"status": reason}
            for event_id, contact_id in contact_variables}
    contact_bounds = {
        f"{event_id}:{contact_id}": contact_bounds_by_pair[
            contact_pair_ids[event_id, contact_id]]
        for event_id, contact_id in contact_variables
        if legacy_contact_counts[f"{event_id}:{contact_id}"] == 1}
    mass_status: dict[str, str] = {}
    for index, body in enumerate(bodies):
        if not consistent:
            status = "MODEL_CONFLICT_EXACT_LINEAR_BALANCE"
        elif any(direction[index] != 0 for direction in directions):
            status = "NOT_IDENTIFIABLE_SHARED_MASS_CONTACT_GAUGE"
        elif particular[index] <= 0:
            status = "MODEL_CONFLICT_NONPOSITIVE_MASS"
        else:
            status = "IDENTIFIABLE_CONDITIONAL_EXACT_MODEL"
        if (positive_feasibility == "INFEASIBLE_STRICTLY_POSITIVE_MASSES"
                and status != "MODEL_CONFLICT_NONPOSITIVE_MASS"):
            status = "MODEL_CONFLICT_NO_POSITIVE_MASS_VECTOR"
        if (positive_feasibility == "FEASIBLE_STRICTLY_POSITIVE_MASSES"
                and joint_feasibility == "INFEASIBLE_POSITIVE_MASS_AND_UNILATERAL_CONTACTS"):
            status = "MODEL_CONFLICT_UNILATERAL_CONTACT_SIGN"
        if positive_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            status = "INSUFFICIENT_RESOURCE_POSITIVE_MASS_FEASIBILITY"
        elif unilateral_contacts and joint_feasibility == "UNRESOLVED_RESOURCE_LIMIT":
            status = "INSUFFICIENT_RESOURCE_UNILATERAL_CONTACT_FEASIBILITY"
        mass_status[body] = status
    mass_ratio_by_pair: dict[str, dict] = {}
    for (left_index, left), (right_index, right) in combinations(enumerate(bodies), 2):
        left_row = [particular[left_index],
                    *(direction[left_index] for direction in directions)]
        right_row = [particular[right_index],
                     *(direction[right_index] for direction in directions)]
        proportional = all(left_row[i] * right_row[j] == left_row[j] * right_row[i]
                           for i in range(len(left_row)) for j in range(i))
        if not consistent or positive_feasibility == "INFEASIBLE_STRICTLY_POSITIVE_MASSES":
            ratio_status = "MODEL_CONFLICT_EXACT_LINEAR_BALANCE_OR_POSITIVITY"
        elif joint_feasibility == "INFEASIBLE_POSITIVE_MASS_AND_UNILATERAL_CONTACTS":
            ratio_status = "MODEL_CONFLICT_UNILATERAL_CONTACT_SIGN"
        elif (positive_feasibility == "UNRESOLVED_RESOURCE_LIMIT"
              or joint_feasibility == "UNRESOLVED_RESOURCE_LIMIT"):
            ratio_status = "INSUFFICIENT_RESOURCE_FEASIBILITY"
        elif proportional:
            ratio_status = "IDENTIFIABLE_CONDITIONAL_EXACT_MODEL"
        else:
            ratio_status = "NOT_IDENTIFIABLE_SHARED_MASS_CONTACT_GAUGE"
        pair_id = json.dumps([left, right], ensure_ascii=False,
                             separators=(",", ":"))
        mass_ratio_by_pair[pair_id] = {"body_ids": [left, right],
                                      "status": ratio_status}
    legacy_counts: dict[str, int] = {}
    for record in mass_ratio_by_pair.values():
        left, right = record["body_ids"]
        key = f"{left}/{right}"
        legacy_counts[key] = legacy_counts.get(key, 0) + 1
    mass_ratio_status = {
        f"{left}/{right}": record["status"]
        for record in mass_ratio_by_pair.values()
        for left, right in (record["body_ids"],)
        if legacy_counts[f"{left}/{right}"] == 1}
    return {
        "method": "EXACT_SHARED_MASS_SIMULTANEOUS_CONTACT_LINEAR_REFERENCE",
        "body_order": bodies,
        "event_order": event_order,
        "anchor_order": sorted(exact_anchors),
        "equation_order": equation_order,
        "variable_order": variable_order,
        "contact_impulse_variable_pair_id_order": [
            contact_pair_ids[event_id, contact_id]
            for event_id, contact_id in contact_variables],
        "sensitivity_rows_exact": [[str(value) for value in row] for row in matrix],
        "known_external_impulses_exact": [str(value) for value in right_hand_side],
        "structural_rank": len(pivots),
        "structural_nullity": width - len(pivots),
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "exact_linear_system_status": ("CONSISTENT" if consistent else "MODEL_CONFLICT"),
        "mass_status": mass_status,
        "mass_ratio_status": mass_ratio_status,
        "mass_ratio_by_pair_id": mass_ratio_by_pair,
        "legacy_mass_ratio_key_collisions": sorted(
            key for key, count in legacy_counts.items() if count > 1),
        "positive_mass_feasibility_status": positive_feasibility,
        "unilateral_contact_order": [f"{event_id}:{contact_id}"
                                      for event_id, contact_id in unilateral_contacts
                                      if legacy_contact_counts[f"{event_id}:{contact_id}"] == 1],
        "unilateral_contact_pair_id_order": [
            contact_pair_ids[event_id, contact_id]
            for event_id, contact_id in unilateral_contacts],
        "joint_mass_unilateral_feasibility_status": joint_feasibility,
        "mass_bounds_exact": mass_bounds,
        "contact_impulse_bounds_exact": contact_bounds,
        "contact_impulse_bounds_by_pair_id": {
            contact_pair_ids[event_id, contact_id]: {
                "event_id": event_id, "contact_id": contact_id,
                "bound": contact_bounds_by_pair[contact_pair_ids[event_id, contact_id]]}
            for event_id, contact_id in contact_variables},
        "legacy_contact_key_collisions": sorted(
            key for key, count in legacy_contact_counts.items() if count > 1),
        "positive_feasibility_inequality_cap": _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
        "mass_values_kg": None,
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "ONE_RESOLVED_SIGNED_VELOCITY_IMPULSE_AXIS",
                        "EXACT_COMPLETE_BODY_VELOCITY_CHANGES",
                        "EXACT_CALIBRATED_EXTERNAL_IMPULSES_INCLUDING_DECLARED_ZEROS",
                        "INDEPENDENT_EXACT_POSITIVE_MASS_ANCHORS_IF_SUPPLIED",
                        "NONNEGATIVE_CONTACT_IMPULSE_ONLY_FOR_DECLARED_ORIENTED_UNILATERAL_EDGES",
                        "ONE_GLOBAL_POSITIVE_MASS_PER_BODY"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
