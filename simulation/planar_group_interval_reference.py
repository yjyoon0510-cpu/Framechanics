"""Exact positive feasibility under bounded whole-group external impulses."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_group_closure_reference import (
    PlanarGroupClosureEvent, audit_planar_group_momentum_closure,
)
from simulation.planar_mass_inertia_reference import (
    _project_planar_coordinate, _project_planar_ratio,
)
from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP, _contradictory_constant,
    _eliminate_last_variable, _exact_finite,
)


@dataclass(frozen=True)
class PlanarGroupIntervalEvent:
    event_id: str
    participant_body_ids: Sequence[str]
    delta_velocity_mps: Mapping[str, tuple[float, float]]
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]]
    delta_angular_velocity_radps: Mapping[str, float] | None = None
    body_center_positions_m: Mapping[str, tuple[float, float]] | None = None
    external_angular_impulse_interval_Nms: tuple[float | None, float | None] | None = None
    external_linear_bias_group_id: str | None = None
    external_angular_bias_group_id: str | None = None


@dataclass(frozen=True)
class PlanarGroupExternalJointLinearBound:
    constraint_id: str
    equation_coefficients: Mapping[str, float]
    interval: tuple[float | None, float | None]


def _interval(values: tuple[float | None, float | None], label: str) -> tuple[Fraction | None, Fraction | None]:
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} must have lower and upper endpoints")
    lower = None if values[0] is None else _exact_finite(values[0], label)
    upper = None if values[1] is None else _exact_finite(values[1], label)
    if lower is not None and upper is not None and lower > upper:
        raise ValueError(f"{label} lower endpoint exceeds upper endpoint")
    return lower, upper


def audit_planar_group_external_interval_feasibility(
    body_ids: Sequence[str], events: Sequence[PlanarGroupIntervalEvent],
    joint_rectangular_support_declared: bool = False,
    joint_linear_bounds: Sequence[PlanarGroupExternalJointLinearBound] = (),
    joint_polyhedral_support_declared: bool = False,
) -> dict:
    """Test exact selected-model polyhedral feasibility, without fitting masses."""
    if not isinstance(joint_rectangular_support_declared, bool):
        raise ValueError("joint rectangle declaration must be boolean")
    if not isinstance(joint_polyhedral_support_declared, bool):
        raise ValueError("joint polyhedron declaration must be boolean")
    if joint_linear_bounds is None or not isinstance(joint_linear_bounds, (tuple, list)):
        raise ValueError("joint linear bounds must be a sequence")
    if joint_rectangular_support_declared and joint_linear_bounds:
        raise ValueError("coupled bounds contradict a joint rectangle declaration")
    if joint_polyhedral_support_declared and not joint_linear_bounds:
        raise ValueError("declared joint polyhedron requires a joint linear bound")
    if joint_rectangular_support_declared and joint_polyhedral_support_declared:
        raise ValueError("choose one complete joint support declaration")
    if not events:
        raise ValueError("at least one bounded group event is required")
    intervals: dict[str, dict[str, tuple[Fraction | None, Fraction | None]]] = {}
    source_events: list[PlanarGroupClosureEvent] = []
    for event in events:
        if not isinstance(event, PlanarGroupIntervalEvent):
            raise ValueError("events must use PlanarGroupIntervalEvent records")
        if (not isinstance(event.external_linear_impulse_interval_Ns, (tuple, list))
                or len(event.external_linear_impulse_interval_Ns) != 2):
            raise ValueError("linear impulse intervals require x/y pairs")
        x_interval = _interval(event.external_linear_impulse_interval_Ns[0], "external x impulse")
        y_interval = _interval(event.external_linear_impulse_interval_Ns[1], "external y impulse")
        angular_interval = (_interval(event.external_angular_impulse_interval_Nms,
                                      "external origin angular impulse")
                            if event.external_angular_impulse_interval_Nms is not None else None)
        intervals[event.event_id] = {"x": x_interval, "y": y_interval}
        if angular_interval is not None:
            intervals[event.event_id]["angular"] = angular_interval
        source_events.append(PlanarGroupClosureEvent(
            event.event_id, event.participant_body_ids, event.delta_velocity_mps,
            (0, 0), event.delta_angular_velocity_radps,
            event.body_center_positions_m,
            0 if angular_interval is not None else None,
            event.external_linear_bias_group_id,
            event.external_angular_bias_group_id))
    source = audit_planar_group_momentum_closure(body_ids, source_events)
    for event_id in source["event_order"]:
        if ("angular" in intervals[event_id]
                and source["angular_closure_status_by_event"][event_id]["status"]
                != "ADMITTED_COMPLETE_ANGULAR_CLOSURE_INPUTS"):
            raise ValueError("angular impulse interval requires complete angular closure inputs")
    width = len(source["variable_order"])
    inequalities: dict[tuple[Fraction, ...], bool] = {}
    provenance: list[dict] = []

    def add(source_id: str, coefficients: tuple[Fraction, ...], strict: bool) -> None:
        inequalities[coefficients] = inequalities.get(coefficients, False) or strict
        provenance.append({"source_id": source_id,
                           "coefficients_exact": [str(value) for value in coefficients],
                           "strict": strict})

    body_latent_count = 2 * len(source["body_order"])
    for index, name in enumerate(source["variable_order"][:body_latent_count]):
        row = [Fraction(0)] * (width + 1)
        row[index + 1] = Fraction(1)
        add(f"positive:{name}", tuple(row), True)
    bounded_count = 0
    sensitivity_by_name = {name: tuple(Fraction(value) for value in sensitivity)
                           for name, sensitivity in zip(
                               source["equation_order"], source["sensitivity_rows_exact"])}
    def external_interval(name: str) -> tuple[Fraction | None, Fraction | None]:
        event_id, component = name.rsplit(":", 1)
        key = "angular" if component.startswith("net_angular") else (
            "x" if component.startswith("net_linear_impulse_x") else "y")
        return intervals[event_id][key]

    for name, sensitivity in zip(source["equation_order"], source["sensitivity_rows_exact"]):
        lower, upper = external_interval(name)
        coefficients = tuple(Fraction(value) for value in sensitivity)
        if lower is not None:
            add(f"{name}:lower", tuple([-lower, *coefficients]), False)
            bounded_count += 1
        if upper is not None:
            add(f"{name}:upper", tuple([upper, *(-value for value in coefficients)]), False)
            bounded_count += 1
    if any(not isinstance(bound, PlanarGroupExternalJointLinearBound)
           or not isinstance(bound.constraint_id, str) for bound in joint_linear_bounds):
        raise ValueError("joint bounds must use valid PlanarGroupExternalJointLinearBound IDs")
    joint_bound_order = []
    joint_bound_units = {}
    for bound in sorted(joint_linear_bounds, key=lambda candidate: candidate.constraint_id):
        if not isinstance(bound, PlanarGroupExternalJointLinearBound):
            raise ValueError("joint bounds must use PlanarGroupExternalJointLinearBound")
        if (not isinstance(bound.constraint_id, str) or not bound.constraint_id
                or bound.constraint_id in joint_bound_order):
            raise ValueError("joint bound IDs must be unique nonempty strings")
        if (not isinstance(bound.equation_coefficients, Mapping)
                or not bound.equation_coefficients
                or not set(bound.equation_coefficients).issubset(sensitivity_by_name)):
            raise ValueError("joint bound coefficients must name admitted external rows")
        coefficients_exact = {name: _exact_finite(value, "joint bound coefficient")
                              for name, value in bound.equation_coefficients.items()}
        if not any(coefficients_exact.values()):
            raise ValueError("joint bound requires a nonzero coefficient")
        kinds = {"angular" if name.endswith(":net_angular_impulse_origin_z_Nms")
                 else "linear" for name, value in coefficients_exact.items() if value}
        if len(kinds) != 1:
            raise ValueError("joint bound cannot add linear and angular impulse units")
        joint_bound_units[bound.constraint_id] = "Nms" if "angular" in kinds else "Ns"
        lower, upper = _interval(bound.interval, "joint external impulse bound")
        if lower is None and upper is None:
            raise ValueError("joint bound requires a finite endpoint")
        joint_bound_order.append(bound.constraint_id)
        combined = tuple(sum((coefficient * sensitivity_by_name[name][index]
                              for name, coefficient in coefficients_exact.items()), Fraction(0))
                         for index in range(width))
        if lower is not None:
            add(f"joint:{bound.constraint_id}:lower",
                tuple([-lower, *combined]), False)
            bounded_count += 1
        if upper is not None:
            add(f"joint:{bound.constraint_id}:upper",
                tuple([upper, *(-value for value in combined)]), False)
            bounded_count += 1
    necessary_relation_hulls = []
    for relation in source["necessary_relations"]:
        hull_lower: Fraction | None = Fraction(0)
        hull_upper: Fraction | None = Fraction(0)
        for name, coefficient_text in relation["equation_coefficients_exact"].items():
            coefficient = Fraction(coefficient_text)
            lower, upper = external_interval(name)
            contribution_lower = (lower if coefficient > 0 else upper)
            contribution_upper = (upper if coefficient > 0 else lower)
            if hull_lower is not None:
                hull_lower = (None if contribution_lower is None else
                              hull_lower + coefficient * contribution_lower)
            if hull_upper is not None:
                hull_upper = (None if contribution_upper is None else
                              hull_upper + coefficient * contribution_upper)
        zero_excluded = ((hull_lower is not None and hull_lower > 0)
                         or (hull_upper is not None and hull_upper < 0))
        necessary_relation_hulls.append({
            "equation_coefficients_exact": relation["equation_coefficients_exact"],
            "marginal_hull_lower_exact": (str(hull_lower) if hull_lower is not None else None),
            "marginal_hull_upper_exact": (str(hull_upper) if hull_upper is not None else None),
            "status": ("ZERO_EXCLUDED_NECESSARY_RELATION_CONFLICT" if zero_excluded
                       else "ZERO_NOT_EXCLUDED_IN_MARGINAL_HULL_INCONCLUSIVE"),
        })
    inequalities_input = inequalities.copy()
    feasibility = "FEASIBLE"
    for column in range(width, 0, -1):
        outcome, inequalities = _eliminate_last_variable(
            inequalities, column, _POSITIVE_FEASIBILITY_INEQUALITY_CAP)
        if outcome != "OK":
            feasibility = outcome
            break
    if (feasibility == "FEASIBLE"
            and any(_contradictory_constant(row, strict)
                    for row, strict in inequalities.items())):
        feasibility = "INFEASIBLE"
    homogeneous_outer_set = (feasibility == "FEASIBLE"
                             and all(row[0] == 0 for row in inequalities_input))
    homogeneous_scale_gauge = (homogeneous_outer_set
                               and (joint_rectangular_support_declared
                                    or joint_polyhedral_support_declared))
    status = ("UNRESOLVED_RESOURCE_LIMIT" if feasibility == "UNRESOLVED_RESOURCE_LIMIT"
              else "MODEL_CONFLICT_BOUNDED_EXTERNAL_IMPULSE" if feasibility == "INFEASIBLE"
              else "INSUFFICIENT_BOUNDED_EXTERNAL_IMPULSE_DATA" if bounded_count == 0
              else "FEASIBLE_DECLARED_JOINT_POLYHEDRON"
              if joint_polyhedral_support_declared
              else "FEASIBLE_DECLARED_JOINT_RECTANGLE"
              if joint_rectangular_support_declared
              else "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED")
    bodies = source["body_order"]
    count = len(bodies)
    variable_index = {name: index for index, name in enumerate(source["variable_order"])}
    linear_bias_indices = {
        f"{group_id}:{axis}": variable_index[f"external_linear_bias:{group_id}:{axis}:Ns"]
        for group_id in source["external_linear_bias_group_order"] for axis in "xy"}
    angular_bias_indices = {
        group_id: variable_index[f"external_angular_bias:{group_id}:Nms"]
        for group_id in source["external_angular_bias_group_order"]}
    projection_ready = status in ("FEASIBLE_DECLARED_JOINT_RECTANGLE",
                                  "FEASIBLE_DECLARED_JOINT_POLYHEDRON",
                                  "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED")
    interpretation = ("CONDITIONAL_DECLARED_JOINT_POLYHEDRON"
                      if joint_polyhedral_support_declared else
                      "CONDITIONAL_DECLARED_JOINT_RECTANGLE"
                      if joint_rectangular_support_declared else
                      "OUTER_BOUND_ONLY_UNDECLARED_JOINT_SUPPORT")
    if projection_ready:
        particular = [Fraction(0)] * width
        directions = [[Fraction(index == axis) for index in range(width)]
                      for axis in range(width)]

        def interpreted_bound(bound: dict) -> dict:
            if interpretation == "OUTER_BOUND_ONLY_UNDECLARED_JOINT_SUPPORT":
                if bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET":
                    bound["status"] = "SINGLETON_OUTER_BOUND"
                elif bound["status"] == "INTERVAL_CONDITIONAL_EXACT_SET":
                    bound["status"] = "INTERVAL_OUTER_BOUND"
            return {**bound, "support_interpretation": interpretation}

        def coordinate_bound(index: int, unit: str) -> dict:
            return interpreted_bound(_project_planar_coordinate(
                particular, directions, inequalities_input, index, unit))

        def ratio_bound(numerator: int, denominator: int, unit: str) -> dict:
            return interpreted_bound(_project_planar_ratio(
                particular, directions, inequalities_input,
                numerator, denominator, unit))

        mass_bounds = {body: coordinate_bound(index, "kg")
                       for index, body in enumerate(bodies)}
        inertia_bounds = {body: coordinate_bound(count + index, "kg_m2")
                          for index, body in enumerate(bodies)}
        mass_ratio_bounds_by_pair = {
            json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
                ratio_bound(li, ri, "dimensionless")
            for (li, left), (ri, right)
            in combinations(enumerate(bodies), 2)}
        inertia_mass_bounds = {body: ratio_bound(count + index, index, "m2")
                               for index, body in enumerate(bodies)}
        linear_bias_bounds = {name: coordinate_bound(index, "Ns")
                              for name, index in linear_bias_indices.items()}
        angular_bias_bounds = {name: coordinate_bound(index, "Nms")
                               for name, index in angular_bias_indices.items()}
    else:
        reason = ("WITHHELD_RESOURCE_LIMIT" if status == "UNRESOLVED_RESOURCE_LIMIT"
                  else "WITHHELD_INSUFFICIENT_BOUNDED_DATA"
                  if status == "INSUFFICIENT_BOUNDED_EXTERNAL_IMPULSE_DATA"
                  else "WITHHELD_INFEASIBLE_BRANCH")
        mass_bounds = {body: {"status": reason} for body in bodies}
        inertia_bounds = {body: {"status": reason} for body in bodies}
        mass_ratio_bounds_by_pair = {
            json.dumps([left, right], ensure_ascii=False, separators=(",", ":")):
                {"status": reason}
            for left, right in combinations(bodies, 2)}
        inertia_mass_bounds = {body: {"status": reason} for body in bodies}
        linear_bias_bounds = {name: {"status": reason} for name in linear_bias_indices}
        angular_bias_bounds = {name: {"status": reason} for name in angular_bias_indices}

    def projected_status(bound: dict) -> str:
        if bound["status"].startswith("WITHHELD_"):
            return bound["status"]
        if not (joint_rectangular_support_declared or joint_polyhedral_support_declared):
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
    mass_ratio_bounds = {
        f"{left}/{right}": mass_ratio_bounds_by_pair[pair_id]
        for pair_id, (left, right) in pair_bodies.items()
        if legacy_counts[f"{left}/{right}"] == 1}
    legacy_collisions = sorted(name for name, count in legacy_counts.items()
                               if count > 1)
    if homogeneous_scale_gauge and any(
            bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET"
            for bound in (*mass_bounds.values(), *inertia_bounds.values())):
        raise AssertionError("homogeneous positive support has an absolute body singleton")
    parent = list(range(width))

    def root(index: int) -> int:
        while parent[index] != index:
            parent[index] = parent[parent[index]]
            index = parent[index]
        return index

    for row in inequalities_input:
        support = [index for index, coefficient in enumerate(row[1:]) if coefficient]
        for index in support[1:]:
            parent[root(index)] = root(support[0])
    components: dict[int, list[int]] = {}
    for index in range(width):
        components.setdefault(root(index), []).append(index)
    component_scale_gauges = []
    if feasibility == "FEASIBLE" and (joint_rectangular_support_declared
                                      or joint_polyhedral_support_declared):
        for indices in sorted(components.values(), key=lambda component: component[0]):
            body_indices = [index for index in indices if index < body_latent_count]
            touching = [row for row in inequalities_input
                        if any(row[index + 1] for index in indices)]
            if not body_indices or any(row[0] for row in touching):
                continue
            for index in body_indices:
                body = bodies[index % count]
                bound = (mass_bounds if index < count else inertia_bounds)[body]
                if bound["status"] == "SINGLETON_CONDITIONAL_EXACT_SET":
                    raise AssertionError("homogeneous component has a body singleton")
            source_ids = [record["source_id"] for record in provenance
                          if any(Fraction(record["coefficients_exact"][index + 1])
                                 for index in indices)]
            component_scale_gauges.append({
                "variable_order": [source["variable_order"][index] for index in indices],
                "body_latent_variable_order": [source["variable_order"][index]
                                               for index in body_indices],
                "constraint_source_ids": source_ids,
                "positive_scale_parameter": "lambda > 0",
            })
    return {
        "method": "EXACT_PLANAR_GROUP_BOUNDED_EXTERNAL_IMPULSE_FEASIBILITY_REFERENCE",
        "body_order": source["body_order"],
        "event_order": source["event_order"],
        "variable_order": source["variable_order"],
        "equation_order": source["equation_order"],
        "angular_closure_status_by_event": source["angular_closure_status_by_event"],
        "external_linear_bias_group_order": source["external_linear_bias_group_order"],
        "external_angular_bias_group_order": source["external_angular_bias_group_order"],
        "event_external_linear_bias_group_ids": source["event_external_linear_bias_group_ids"],
        "event_external_angular_bias_group_ids": source["event_external_angular_bias_group_ids"],
        "joint_rectangular_support_declared": joint_rectangular_support_declared,
        "joint_polyhedral_support_declared": joint_polyhedral_support_declared,
        "joint_bound_order": joint_bound_order,
        "joint_bound_units": joint_bound_units,
        "homogeneous_support_scale_gauge_status": (
            "CERTIFIED_DECLARED_JOINT_HOMOGENEOUS_SCALE_FAMILY"
            if homogeneous_scale_gauge else
            "OUTER_SET_SYMMETRY_ONLY_JOINT_SUPPORT_UNDECLARED"
            if homogeneous_outer_set else
            "NOT_CERTIFIED_HOMOGENEOUS_SUPPORT"),
        "homogeneous_support_scale_gauge_variable_order": (
            source["variable_order"] if homogeneous_scale_gauge else []),
        "independent_component_scale_gauge_status": (
            "CERTIFIED_DECLARED_JOINT_COMPONENT_SCALE_FAMILIES"
            if component_scale_gauges else "NO_COMPONENT_SCALE_FAMILY_CERTIFIED"),
        "independent_component_scale_gauges": component_scale_gauges,
        "constraint_provenance": provenance,
        "necessary_relation_marginal_hulls": necessary_relation_hulls,
        "bounded_external_endpoint_count": bounded_count,
        "status": status,
        "mass_bounds_exact": mass_bounds,
        "mass_status": {body: projected_status(bound)
                        for body, bound in mass_bounds.items()},
        "inertia_bounds_exact": inertia_bounds,
        "inertia_status": {body: projected_status(bound)
                           for body, bound in inertia_bounds.items()},
        "mass_ratio_bounds_exact": mass_ratio_bounds,
        "mass_ratio_status": {name: projected_status(bound)
                              for name, bound in mass_ratio_bounds.items()},
        "mass_ratio_bounds_by_pair_id": {
            pair_id: {"body_ids": pair_bodies[pair_id], "bound": bound}
            for pair_id, bound in mass_ratio_bounds_by_pair.items()},
        "mass_ratio_status_by_pair_id": {
            pair_id: projected_status(bound)
            for pair_id, bound in mass_ratio_bounds_by_pair.items()},
        "legacy_mass_ratio_key_collisions": legacy_collisions,
        "inertia_to_mass_ratio_bounds_exact_m2": inertia_mass_bounds,
        "inertia_to_mass_ratio_status": {body: projected_status(bound)
                                         for body, bound in inertia_mass_bounds.items()},
        "external_linear_bias_bounds_exact": linear_bias_bounds,
        "external_linear_bias_status": {name: projected_status(bound)
                                        for name, bound in linear_bias_bounds.items()},
        "external_angular_bias_bounds_exact": angular_bias_bounds,
        "external_angular_bias_status": {name: projected_status(bound)
                                         for name, bound in angular_bias_bounds.items()},
        "mass_values_kg": None,
        "inertia_values_kg_m2": None,
        "assumptions": ["FIXED_COMPLETE_ISOLATED_PLANAR_GROUP_PER_EVENT",
                        "EXACT_METRIC_MOTION_AND_OPTIONAL_CENTERS",
                        "STRICT_POSITIVE_SHARED_MASS_AND_INERTIA",
                        "OPTIONAL_SHARED_SIGNED_EXTERNAL_IMPULSE_BIAS_GROUPS",
                        "MARGINAL_AND_COUPLED_BOUNDS_ARE_OUTER_SUPPORT_UNLESS_JOINT_SET_DECLARED"],
        "uncertainty_status": "SUPPORT_SET_ONLY_NO_COVERAGE_CALIBRATION",
        "physical_validation_status": "UNVERIFIED",
    }
