"""Exact outer set membership for interval 1D mass/contact dynamics."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
import json

from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
    _contradictory_constant,
    _eliminate_last_variable,
    _exact_finite,
)
from simulation.simultaneous_contact_rank_reference import audit_simultaneous_contact_impulse_rank


@dataclass(frozen=True)
class IntervalContactEvent:
    event_id: str
    contact_edges: Sequence[tuple[str, str, str | None]]
    delta_velocity_interval_mps: Mapping[str, tuple[float, float]]
    known_external_impulse_interval_Ns: Mapping[str, tuple[float, float]]
    unilateral_contact_ids: Sequence[str] = ()
    shared_force_bias_group_by_body: Mapping[str, str] | None = None


def _interval(values: tuple[float, float], label: str) -> tuple[Fraction, Fraction]:
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} must have two finite ordered bounds")
    lower = _exact_finite(values[0], label)
    upper = _exact_finite(values[1], label)
    if lower > upper:
        raise ValueError(f"{label} bounds must be ordered")
    return lower, upper


def _add_inequality(
    inequalities: dict[tuple[Fraction, ...], bool], row: Sequence[Fraction], strict: bool,
) -> None:
    key = tuple(row)
    inequalities[key] = inequalities.get(key, False) or strict


def _project_mass_interval(
    base: dict[tuple[Fraction, ...], bool], target_index: int, variable_count: int,
    cap: int,
) -> dict:
    inequalities = {(row[0], Fraction(0), *row[1:]): strict
                    for row, strict in base.items()}
    target = [Fraction(0)] * (variable_count + 2)
    target[1] = Fraction(1)
    target[2 + target_index] = Fraction(-1)
    _add_inequality(inequalities, target, False)
    _add_inequality(inequalities, [-value for value in target], False)
    for column in range(variable_count + 1, 1, -1):
        status, inequalities = _eliminate_last_variable(inequalities, column, cap)
        if status != "OK":
            return {"status": "WITHHELD_RESOURCE_LIMIT" if status == "UNRESOLVED_RESOURCE_LIMIT"
                    else "WITHHELD_INFEASIBLE"}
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
        "status": ("SINGLETON_CONDITIONAL_INTERVAL_MODEL" if lower == upper and lower is not None
                   else "INTERVAL_CONDITIONAL_INTERVAL_MODEL"),
        "lower_exact_kg": str(lower) if lower is not None else None,
        "lower_open": lower_open if lower is not None else None,
        "upper_exact_kg": str(upper) if upper is not None else None,
        "upper_open": upper_open if upper is not None else None,
    }


def audit_interval_shared_mass_contact(
    body_ids: Sequence[str], events: Sequence[IntervalContactEvent],
    rectangular_joint_support_declared: bool = False,
    inequality_cap: int = _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
    shared_force_bias_intervals_Ns: Mapping[str, tuple[float, float]] | None = None,
    known_mass_anchor_intervals_kg: Mapping[str, tuple[float, float]] | None = None,
) -> dict:
    """Find existential mass bounds over a declared interval rectangle."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    if not events:
        raise ValueError("at least one interval event is required")
    if not isinstance(rectangular_joint_support_declared, bool):
        raise ValueError("rectangular support declaration must be boolean")
    if isinstance(inequality_cap, bool) or not isinstance(inequality_cap, int) or inequality_cap < 0:
        raise ValueError("inequality cap must be nonnegative integer")
    declared_biases = {} if shared_force_bias_intervals_Ns is None else shared_force_bias_intervals_Ns
    if not isinstance(declared_biases, Mapping) or any(
        not isinstance(group, str) or not group for group in declared_biases
    ):
        raise ValueError("shared force bias groups must have nonempty string IDs")
    bias_intervals = {group: _interval(bounds, "shared force bias interval N s")
                      for group, bounds in declared_biases.items()}
    bodies = sorted(body_ids)
    anchors = {} if known_mass_anchor_intervals_kg is None else known_mass_anchor_intervals_kg
    if not isinstance(anchors, Mapping) or not set(anchors).issubset(bodies):
        raise ValueError("mass anchor intervals must name known bodies")
    anchor_intervals = {body: _interval(bounds, "mass anchor interval kg")
                        for body, bounds in anchors.items()}
    if any(lower <= 0 for lower, _ in anchor_intervals.values()):
        raise ValueError("mass anchor interval bounds must be strictly positive")
    event_data: dict[str, tuple[dict, IntervalContactEvent]] = {}
    velocity_intervals: dict[tuple[str, str], tuple[Fraction, Fraction]] = {}
    force_intervals: dict[tuple[str, str], tuple[Fraction, Fraction]] = {}
    bias_assignments: dict[tuple[str, str], str] = {}
    for event in events:
        if not isinstance(event, IntervalContactEvent):
            raise ValueError("events must use IntervalContactEvent records")
        if (not isinstance(event.event_id, str) or not event.event_id
                or event.event_id in event_data):
            raise ValueError("event IDs must be unique nonempty strings")
        if (not isinstance(event.delta_velocity_interval_mps, Mapping)
                or set(event.delta_velocity_interval_mps) != set(bodies)
                or not isinstance(event.known_external_impulse_interval_Ns, Mapping)
                or set(event.known_external_impulse_interval_Ns) != set(bodies)):
            raise ValueError("each event requires complete interval maps for all bodies")
        graph = audit_simultaneous_contact_impulse_rank(bodies, event.contact_edges)
        unilateral = event.unilateral_contact_ids
        if (any(not isinstance(contact, str) for contact in unilateral)
                or len(set(unilateral)) != len(unilateral)
                or not set(unilateral).issubset(graph["contact_order"])):
            raise ValueError("unilateral contacts must be unique known event contact IDs")
        event_data[event.event_id] = (graph, event)
        assignments = {} if event.shared_force_bias_group_by_body is None else event.shared_force_bias_group_by_body
        if (not isinstance(assignments, Mapping) or not set(assignments).issubset(bodies)
                or any(not isinstance(group, str) or group not in bias_intervals
                       for group in assignments.values())):
            raise ValueError("force bias assignments must map known bodies to declared groups")
        bias_assignments.update({(event.event_id, body): group
                                 for body, group in assignments.items()})
        for body in bodies:
            velocity_intervals[event.event_id, body] = _interval(
                event.delta_velocity_interval_mps[body], "velocity interval m/s"
            )
            force_intervals[event.event_id, body] = _interval(
                event.known_external_impulse_interval_Ns[body], "force interval N s"
            )
    if set(bias_intervals) != set(bias_assignments.values()):
        raise ValueError("every declared force bias group must be used")
    event_order = sorted(event_data)
    event_body_pairs = [(event_id, body)
                        for event_id in event_order for body in bodies]
    pair_ids = {pair: json.dumps(list(pair), ensure_ascii=False,
                                separators=(",", ":"))
                for pair in event_body_pairs}
    legacy_pair_counts: dict[str, int] = {}
    for event_id, body in event_body_pairs:
        key = f"{event_id}:{body}"
        legacy_pair_counts[key] = legacy_pair_counts.get(key, 0) + 1
    contact_variables = [(event_id, contact_id)
                         for event_id in event_order
                         for contact_id in event_data[event_id][0]["contact_order"]]
    bias_order = sorted(bias_intervals)
    width = len(bodies) + len(contact_variables) + len(bias_order)
    contact_index = {key: len(bodies) + index for index, key in enumerate(contact_variables)}
    bias_index = {group: len(bodies) + len(contact_variables) + index
                  for index, group in enumerate(bias_order)}
    inequalities: dict[tuple[Fraction, ...], bool] = {}
    constraint_rows: list[dict] = []

    def record_constraint(source_id: str, row: Sequence[Fraction], strict: bool,
                          expression_unit: str,
                          source_identity: Sequence[str]) -> None:
        constraint_rows.append({
            "source_id": source_id,
            "source_id_canonical": json.dumps(
                list(source_identity), ensure_ascii=False, separators=(",", ":")),
            "coefficients_exact": [str(value) for value in row],
            "strict": strict,
            "expression_unit": expression_unit,
        })
        _add_inequality(inequalities, row, strict)

    equation_order: list[str] = []
    for event_id in event_order:
        graph, _ = event_data[event_id]
        for body_index, body in enumerate(bodies):
            velocity_low, velocity_high = velocity_intervals[event_id, body]
            force_low, force_high = force_intervals[event_id, body]
            lower_overlap = [Fraction(0)] * (width + 1)
            upper_overlap = [Fraction(0)] * (width + 1)
            lower_overlap[0] = force_high
            lower_overlap[1 + body_index] = -velocity_low
            upper_overlap[0] = -force_low
            upper_overlap[1 + body_index] = velocity_high
            for column, contact_id in enumerate(graph["contact_order"]):
                incidence = Fraction(graph["body_by_contact_incidence"][body_index][column])
                index = 1 + contact_index[event_id, contact_id]
                lower_overlap[index] = incidence
                upper_overlap[index] = -incidence
            if (event_id, body) in bias_assignments:
                index = 1 + bias_index[bias_assignments[event_id, body]]
                lower_overlap[index] = Fraction(1)
                upper_overlap[index] = Fraction(-1)
            record_constraint(f"{event_id}:{body}:lower_overlap", lower_overlap, False, "N s",
                              ("event_body_overlap", event_id, body, "lower"))
            record_constraint(f"{event_id}:{body}:upper_overlap", upper_overlap, False, "N s",
                              ("event_body_overlap", event_id, body, "upper"))
            equation_order.extend([f"{event_id}:{body}:lower_overlap",
                                   f"{event_id}:{body}:upper_overlap"])
    for index, body in enumerate(bodies):
        row = [Fraction(0)] * (width + 1)
        row[1 + index] = Fraction(1)
        record_constraint(f"positive_mass:{body}", row, True, "kg",
                          ("positive_mass", body))
    for body in sorted(anchor_intervals):
        lower, upper = anchor_intervals[body]
        index = 1 + bodies.index(body)
        lower_row = [Fraction(0)] * (width + 1)
        upper_row = [Fraction(0)] * (width + 1)
        lower_row[0] = -lower
        lower_row[index] = Fraction(1)
        upper_row[0] = upper
        upper_row[index] = Fraction(-1)
        record_constraint(f"mass_anchor:{body}:lower", lower_row, False, "kg",
                          ("mass_anchor", body, "lower"))
        record_constraint(f"mass_anchor:{body}:upper", upper_row, False, "kg",
                          ("mass_anchor", body, "upper"))
    unilateral_contacts = sorted((event_id, contact_id)
                                 for event_id in event_order
                                 for contact_id in event_data[event_id][1].unilateral_contact_ids)
    for key in unilateral_contacts:
        row = [Fraction(0)] * (width + 1)
        row[1 + contact_index[key]] = Fraction(1)
        record_constraint(f"unilateral:{key[0]}:{key[1]}", row, False, "N s",
                          ("unilateral_contact", key[0], key[1]))
    for group in bias_order:
        lower, upper = bias_intervals[group]
        lower_row = [Fraction(0)] * (width + 1)
        upper_row = [Fraction(0)] * (width + 1)
        lower_row[0] = -lower
        lower_row[1 + bias_index[group]] = Fraction(1)
        upper_row[0] = upper
        upper_row[1 + bias_index[group]] = Fraction(-1)
        record_constraint(f"force_bias:{group}:lower", lower_row, False, "N s",
                          ("force_bias", group, "lower"))
        record_constraint(f"force_bias:{group}:upper", upper_row, False, "N s",
                          ("force_bias", group, "upper"))
    remaining = inequalities.copy()
    feasibility = "FEASIBLE"
    for column in range(width, 0, -1):
        status, remaining = _eliminate_last_variable(remaining, column, inequality_cap)
        if status != "OK":
            feasibility = status
            break
    if feasibility == "FEASIBLE" and any(_contradictory_constant(row, strict)
                                          for row, strict in remaining.items()):
        feasibility = "INFEASIBLE"
    if feasibility == "FEASIBLE":
        mass_bounds = {body: _project_mass_interval(inequalities, index, width, inequality_cap)
                       for index, body in enumerate(bodies)}
    else:
        reason = ("WITHHELD_RESOURCE_LIMIT" if feasibility == "UNRESOLVED_RESOURCE_LIMIT"
                  else "WITHHELD_INFEASIBLE_BRANCH")
        mass_bounds = {body: {"status": reason} for body in bodies}
    return {
        "method": "INTERVAL_SHARED_MASS_CONTACT_SET_MEMBERSHIP_REFERENCE",
        "body_order": bodies,
        "event_order": event_order,
        "contact_order": [f"{event_id}:{contact_id}"
                          for event_id, contact_id in contact_variables],
        "contact_pair_id_order": [json.dumps(
            [event_id, contact_id], ensure_ascii=False, separators=(",", ":"))
            for event_id, contact_id in contact_variables],
        "variable_order": [*(f"mass_{body}" for body in bodies),
                           *(f"contact_impulse_{event_id}_{contact_id}"
                             for event_id, contact_id in contact_variables),
                           *(f"shared_force_bias_{group}" for group in bias_order)],
        "unilateral_contact_order": [f"{event_id}:{contact_id}"
                                      for event_id, contact_id in unilateral_contacts],
        "unilateral_contact_pair_id_order": [json.dumps(
            [event_id, contact_id], ensure_ascii=False, separators=(",", ":"))
            for event_id, contact_id in unilateral_contacts],
        "shared_force_bias_group_order": bias_order,
        "mass_anchor_order": sorted(anchor_intervals),
        "mass_anchor_intervals_exact_kg": {
            body: [str(value) for value in anchor_intervals[body]]
            for body in sorted(anchor_intervals)
        },
        "shared_force_bias_assignments": {
            f"{event_id}:{body}": bias_assignments[event_id, body]
            for event_id, body in event_body_pairs
            if (event_id, body) in bias_assignments
            and legacy_pair_counts[f"{event_id}:{body}"] == 1},
        "shared_force_bias_assignments_by_pair_id": {
            pair_ids[event_id, body]: {
                "event_id": event_id, "body_id": body,
                "group_id": bias_assignments[event_id, body]}
            for event_id, body in event_body_pairs
            if (event_id, body) in bias_assignments},
        "inequality_order": equation_order,
        "inequality_order_canonical": [
            record["source_id_canonical"]
            for record in constraint_rows[:len(equation_order)]],
        "constraint_rows_exact": constraint_rows,
        "declared_velocity_intervals_exact_mps": {
            f"{event_id}:{body}": [str(value) for value in velocity_intervals[event_id, body]]
            for event_id, body in event_body_pairs
            if legacy_pair_counts[f"{event_id}:{body}"] == 1
        },
        "declared_velocity_intervals_by_pair_id": {
            pair_ids[event_id, body]: {
                "event_id": event_id, "body_id": body,
                "interval_exact_mps": [str(value)
                                       for value in velocity_intervals[event_id, body]]}
            for event_id, body in event_body_pairs},
        "declared_force_intervals_exact_Ns": {
            f"{event_id}:{body}": [str(value) for value in force_intervals[event_id, body]]
            for event_id, body in event_body_pairs
            if legacy_pair_counts[f"{event_id}:{body}"] == 1
        },
        "declared_force_intervals_by_pair_id": {
            pair_ids[event_id, body]: {
                "event_id": event_id, "body_id": body,
                "interval_exact_Ns": [str(value)
                                      for value in force_intervals[event_id, body]]}
            for event_id, body in event_body_pairs},
        "legacy_event_body_key_collisions": sorted(
            key for key, count in legacy_pair_counts.items() if count > 1),
        "shared_force_bias_intervals_exact_Ns": {
            group: [str(value) for value in bias_intervals[group]] for group in bias_order
        },
        "feasibility_status": (
            "FEASIBLE_DECLARED_JOINT_LATENT_SET"
            if bias_order and rectangular_joint_support_declared
            else "POSSIBLE_UNDER_PARTIAL_JOINT_OUTER_SET" if bias_order
            else "FEASIBLE_DECLARED_RECTANGLE" if rectangular_joint_support_declared
            else "POSSIBLE_UNDER_RECTANGULAR_OUTER_SET"
        ) if feasibility == "FEASIBLE" else feasibility,
        "mass_bounds_exact": mass_bounds,
        "support_interpretation": (
            "EXPLICIT_SHARED_FORCE_BIAS_WITH_RECTANGULAR_RESIDUAL_SUPPORT"
            if bias_order and rectangular_joint_support_declared
            else "OUTER_ENVELOPE_WITH_EXPLICIT_SHARED_FORCE_BIAS_AND_UNMODELED_REMAINDER"
            if bias_order else "EXACT_RECTANGULAR_JOINT_SUPPORT_DECLARED"
            if rectangular_joint_support_declared else
            "OUTER_ENVELOPE_MARGINAL_INTERVALS_DEPENDENCE_UNMODELED"
        ),
        "inequality_cap": inequality_cap,
        "mass_values_kg": None,
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_EVENT_CONTACT_AND_PARTICIPANT_TOPOLOGY",
                        "ONE_RESOLVED_SIGNED_AXIS", "FINITE_INTERVAL_VELOCITY_AND_FORCE_SUPPORT",
                        "ONE_GLOBAL_STRICTLY_POSITIVE_MASS_PER_BODY",
                        "UNILATERAL_SIGN_ONLY_WHEN_EXPLICITLY_DECLARED",
                        "NAMED_ADDITIVE_FORCE_BIAS_SHARED_ONLY_WHEN_EXPLICITLY_DECLARED",
                        "INDEPENDENT_POSITIVE_MASS_ANCHOR_INTERVALS_IF_SUPPLIED",
                        "EXISTENTIAL_INTERVAL_OVERLAP_NOT_UNIVERSAL_ROBUSTNESS"],
        "uncertainty_status": "SET_MEMBERSHIP_NO_PROBABILITY_OR_COVERAGE_CLAIM",
        "physical_validation_status": "UNVERIFIED",
    }
