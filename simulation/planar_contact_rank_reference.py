"""Exact planar translation/rotation incidence rank for fixed contacts."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
import math

from simulation.shared_mass_contact_linear_reference import _exact_finite
from simulation.simultaneous_contact_rank_reference import _validated_impulse_covariance


@dataclass(frozen=True)
class PlanarContact:
    contact_id: str
    left_body: str
    right_body: str | None
    left_lever_arm_m: tuple[float, float]
    right_lever_arm_m: tuple[float, float] | None = None


@dataclass(frozen=True)
class PlanarGeometryBranch:
    branch_id: str
    contacts: Sequence[PlanarContact]


def _exact_arm(values: tuple[float, float] | None, label: str) -> tuple[Fraction, Fraction]:
    if not isinstance(values, (tuple, list)) or len(values) != 2:
        raise ValueError(f"{label} must have two metric coordinates")
    return (_exact_finite(values[0], label), _exact_finite(values[1], label))


def _subset(ids: Sequence[str], known: set[str], label: str) -> set[str]:
    if (any(not isinstance(body, str) or body not in known for body in ids)
            or len(set(ids)) != len(ids)):
        raise ValueError(f"{label} must contain unique known bodies")
    return set(ids)


def _nullspace(rows: list[list[Fraction]], width: int) -> tuple[int, list[list[Fraction]]]:
    matrix = [row.copy() for row in rows]
    pivots: list[int] = []
    pivot_row = 0
    for column in range(width):
        candidate = next((row for row in range(pivot_row, len(matrix))
                          if matrix[row][column]), None)
        if candidate is None:
            continue
        matrix[pivot_row], matrix[candidate] = matrix[candidate], matrix[pivot_row]
        pivot = matrix[pivot_row][column]
        matrix[pivot_row] = [value / pivot for value in matrix[pivot_row]]
        for row in range(len(matrix)):
            if row != pivot_row and matrix[row][column]:
                multiple = matrix[row][column]
                matrix[row] = [value - multiple * basis
                               for value, basis in zip(matrix[row], matrix[pivot_row])]
        pivots.append(column)
        pivot_row += 1
    directions: list[list[Fraction]] = []
    for free in range(width):
        if free in pivots:
            continue
        direction = [Fraction(0)] * width
        direction[free] = Fraction(1)
        for row, pivot in enumerate(pivots):
            direction[pivot] = -matrix[row][free]
        directions.append(direction)
    return len(pivots), directions


def audit_planar_contact_impulse_rank(
    body_ids: Sequence[str], contacts: Sequence[PlanarContact],
    linear_net_impulse_known_body_ids: Sequence[str],
    angular_net_impulse_known_body_ids: Sequence[str],
    body_center_positions_m: Mapping[str, tuple[float, float]] | None = None,
) -> dict:
    """Project 2D contact impulses from only declared net-impulse rows."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    bodies = sorted(body_ids)
    linear = _subset(linear_net_impulse_known_body_ids, set(bodies), "linear impulse IDs")
    angular = _subset(angular_net_impulse_known_body_ids, set(bodies), "angular impulse IDs")
    admitted: dict[str, tuple[str, str | None, tuple[Fraction, Fraction],
                              tuple[Fraction, Fraction] | None]] = {}
    for contact in contacts:
        if not isinstance(contact, PlanarContact):
            raise ValueError("contacts must use PlanarContact records")
        if (not isinstance(contact.contact_id, str) or not contact.contact_id
                or contact.contact_id in admitted):
            raise ValueError("contact IDs must be unique nonempty strings")
        if (contact.left_body not in bodies or
                (contact.right_body is not None and
                 (contact.right_body not in bodies or contact.right_body == contact.left_body))):
            raise ValueError("contacts must name distinct known bodies or environment")
        left_arm = _exact_arm(contact.left_lever_arm_m, "left lever arm")
        if contact.right_body is None:
            if contact.right_lever_arm_m is not None:
                raise ValueError("environment contact has no right-body lever arm")
            right_arm = None
        else:
            right_arm = _exact_arm(contact.right_lever_arm_m, "right lever arm")
        admitted[contact.contact_id] = (contact.left_body, contact.right_body,
                                        left_arm, right_arm)
    contact_order = sorted(admitted)
    if body_center_positions_m is not None:
        if (not isinstance(body_center_positions_m, Mapping)
                or not set(body_center_positions_m).issubset(bodies)):
            raise ValueError("body centers must name known bodies")
        centers = {body: _exact_arm(value, "body center position")
                   for body, value in body_center_positions_m.items()}
    else:
        centers = None
    two_body_contacts = [contact_id for contact_id in contact_order
                         if admitted[contact_id][1] is not None]
    if centers is not None and any(
        admitted[contact_id][0] not in centers or admitted[contact_id][1] not in centers
        for contact_id in two_body_contacts
    ):
        raise ValueError("supplied centers must cover both bodies of each two-body contact")
    geometry_checks: dict[str, dict] = {}
    for contact_id in two_body_contacts:
        left, right, left_arm, right_arm = admitted[contact_id]
        assert right is not None and right_arm is not None
        if centers is None:
            geometry_checks[contact_id] = {"status": "UNVERIFIED_NO_CENTER_POSITIONS",
                                           "world_point_mismatch_exact_m": None}
        else:
            mismatch = tuple(centers[left][axis] + left_arm[axis]
                             - centers[right][axis] - right_arm[axis]
                             for axis in range(2))
            geometry_checks[contact_id] = {
                "status": ("EXACT_SHARED_POINT_CONSISTENT" if mismatch == (0, 0)
                           else "MODEL_CONFLICT_SHARED_CONTACT_POINT"),
                "world_point_mismatch_exact_m": [str(value) for value in mismatch],
            }
    geometry_status = (
        "NOT_APPLICABLE_NO_TWO_BODY_CONTACT" if not two_body_contacts
        else "MODEL_CONFLICT_SHARED_CONTACT_POINT" if any(
            check["status"] == "MODEL_CONFLICT_SHARED_CONTACT_POINT"
            for check in geometry_checks.values())
        else "UNVERIFIED_NO_CENTER_POSITIONS" if centers is None
        else "EXACT_SHARED_POINT_CONSISTENT")
    variables = [coordinate for contact_id in contact_order
                 for coordinate in (f"{contact_id}:Jx_Ns", f"{contact_id}:Jy_Ns")]
    width = len(variables)
    rows: list[list[Fraction]] = []
    equation_order: list[str] = []
    for body in bodies:
        x_row = [Fraction(0)] * width
        y_row = [Fraction(0)] * width
        torque_row = [Fraction(0)] * width
        for index, contact_id in enumerate(contact_order):
            left, right, left_arm, right_arm = admitted[contact_id]
            if body == left:
                sign = Fraction(1) if right is None else Fraction(-1)
                arm = left_arm
            elif body == right:
                sign = Fraction(1)
                arm = right_arm
            else:
                continue
            assert arm is not None
            x_row[2 * index] = sign
            y_row[2 * index + 1] = sign
            torque_row[2 * index] = -sign * arm[1]
            torque_row[2 * index + 1] = sign * arm[0]
        if body in linear:
            rows.extend([x_row, y_row])
            equation_order.extend([f"{body}:net_linear_impulse_x_Ns",
                                   f"{body}:net_linear_impulse_y_Ns"])
        if body in angular:
            rows.append(torque_row)
            equation_order.append(f"{body}:net_angular_impulse_z_Nms")
    rank, directions = _nullspace(rows, width)
    component_status = {
        variable: ("MODEL_CONFLICT_SHARED_CONTACT_POINT" if
                   geometry_status == "MODEL_CONFLICT_SHARED_CONTACT_POINT" else
                   "IDENTIFIABLE_GIVEN_EXACT_NET_BODY_IMPULSES"
                   if all(direction[index] == 0 for direction in directions)
                   else "NOT_IDENTIFIABLE_PLANAR_CONTACT_GAUGE")
        for index, variable in enumerate(variables)
    }
    return {
        "method": "EXACT_PLANAR_TRANSLATIONAL_ROTATIONAL_CONTACT_RANK_REFERENCE",
        "body_order": bodies,
        "contact_order": contact_order,
        "variable_order": variables,
        "equation_order": equation_order,
        "sensitivity_rows_exact": [[str(value) for value in row] for row in rows],
        "structural_rank": rank,
        "structural_nullity": width - rank,
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "contact_impulse_component_status": component_status,
        "contact_impulse_vector_status": {
            contact_id: ("MODEL_CONFLICT_SHARED_CONTACT_POINT" if
                         geometry_status == "MODEL_CONFLICT_SHARED_CONTACT_POINT" else
                         "IDENTIFIABLE_GIVEN_EXACT_NET_BODY_IMPULSES" if all(
                component_status[variable] == "IDENTIFIABLE_GIVEN_EXACT_NET_BODY_IMPULSES"
                for variable in (f"{contact_id}:Jx_Ns", f"{contact_id}:Jy_Ns")
            ) else "NOT_IDENTIFIABLE_PLANAR_CONTACT_GAUGE")
            for contact_id in contact_order
        },
        "linear_net_impulse_known_body_ids": sorted(linear),
        "angular_net_impulse_known_body_ids": sorted(angular),
        "shared_contact_geometry_status": geometry_status,
        "two_body_contact_geometry_checks": geometry_checks,
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_PLANAR_CONTACT_PARTICIPANTS_AND_LEVER_ARMS",
                        "EXACT_METRIC_CENTER_OF_MASS_LEVER_ARMS",
                        "SHARED_WORLD_CONTACT_POINT_CHECKED_ONLY_IF_CENTERS_SUPPLIED",
                        "ONLY_DECLARED_LINEAR_AND_ANGULAR_NET_IMPULSE_ROWS",
                        "KNOWN_NONCONTACT_IMPULSES_SUBTRACTED_OR_ABSENT",
                        "NO_UNOBSERVED_ROTATION_ZERO_ASSUMPTION"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def audit_planar_contact_impulse_compatibility(
    body_ids: Sequence[str], contacts: Sequence[PlanarContact],
    linear_net_contact_impulse_Ns: Mapping[str, tuple[float, float]],
    angular_net_contact_impulse_Nms: Mapping[str, float],
) -> dict:
    """Evaluate exact necessary contact-graph relations, without fitting impulses."""
    if (not isinstance(linear_net_contact_impulse_Ns, Mapping)
            or not isinstance(angular_net_contact_impulse_Nms, Mapping)):
        raise ValueError("net contact impulse inputs must be body-keyed mappings")
    linear: dict[str, tuple[Fraction, Fraction]] = {}
    for body, components in linear_net_contact_impulse_Ns.items():
        linear[body] = _exact_arm(components, "linear net contact impulse")
    angular = {body: _exact_finite(value, "angular net contact impulse")
               for body, value in angular_net_contact_impulse_Nms.items()}
    rank_result = audit_planar_contact_impulse_rank(
        body_ids, contacts, list(linear), list(angular))
    order = rank_result["equation_order"]
    right_hand_side: list[Fraction] = []
    for equation in order:
        body, component = equation.rsplit(":", 1)
        if component == "net_linear_impulse_x_Ns":
            right_hand_side.append(linear[body][0])
        elif component == "net_linear_impulse_y_Ns":
            right_hand_side.append(linear[body][1])
        else:
            right_hand_side.append(angular[body])
    rows = [[Fraction(value) for value in row]
            for row in rank_result["sensitivity_rows_exact"]]
    left_null_rows = [[row[column] for row in rows]
                      for column in range(len(rank_result["variable_order"]))]
    _, left_directions = _nullspace(left_null_rows, len(order))
    constraints = []
    conflict = False
    for direction in left_directions:
        residual = sum((coefficient * value for coefficient, value
                        in zip(direction, right_hand_side)), Fraction(0))
        conflict |= residual != 0
        constraints.append({
            "coefficients_exact": {equation: str(coefficient)
                                   for equation, coefficient in zip(order, direction)
                                   if coefficient},
            "signed_residual_exact": str(residual),
            "status": "MODEL_CONFLICT_EXACT_PLANAR_CONTACT_BALANCE"
                      if residual else "EXACT_RELATION_SATISFIED",
        })
    return {
        **rank_result,
        "method": "EXACT_PLANAR_CONTACT_COMPATIBILITY_REFERENCE",
        "declared_net_contact_impulses_exact": {
            equation: str(value) for equation, value in zip(order, right_hand_side)},
        "left_nullity": len(left_directions),
        "necessary_relations": constraints,
        "exact_contact_model_status": (
            "MODEL_CONFLICT_EXACT_PLANAR_CONTACT_BALANCE" if conflict
            else "CONSISTENT_EXACT_DECLARED_INPUTS"),
        "contact_impulse_component_status": (
            {name: "MODEL_CONFLICT_EXACT_PLANAR_CONTACT_BALANCE"
             for name in rank_result["variable_order"]} if conflict
            else rank_result["contact_impulse_component_status"]),
        "contact_impulse_vector_status": (
            {name: "MODEL_CONFLICT_EXACT_PLANAR_CONTACT_BALANCE"
             for name in rank_result["contact_order"]} if conflict
            else rank_result["contact_impulse_vector_status"]),
    }


def audit_correlated_planar_contact_constraints(
    body_ids: Sequence[str], contacts: Sequence[PlanarContact],
    linear_net_contact_impulse_Ns: Mapping[str, tuple[float, float]],
    angular_net_contact_impulse_Nms: Mapping[str, float],
    covariance_equation_order: Sequence[str],
    joint_net_contact_impulse_covariance: Sequence[Sequence[float | None]] | None,
) -> dict:
    """Conditional per-relation diagnostics from joint planar impulse covariance."""
    exact = audit_planar_contact_impulse_compatibility(
        body_ids, contacts, linear_net_contact_impulse_Ns, angular_net_contact_impulse_Nms)
    expected = exact["equation_order"]
    if (len(covariance_equation_order) != len(expected)
            or any(not isinstance(item, str) for item in covariance_equation_order)
            or len(set(covariance_equation_order)) != len(covariance_equation_order)
            or set(covariance_equation_order) != set(expected)):
        raise ValueError("covariance order must exactly name admitted planar equations")
    covariance_order = list(covariance_equation_order)
    if joint_net_contact_impulse_covariance is not None:
        if (len(joint_net_contact_impulse_covariance) != len(expected)
                or any(len(row) != len(expected)
                       for row in joint_net_contact_impulse_covariance)):
            raise ValueError("planar net impulse covariance dimensions do not match order")
    index = {equation: position for position, equation in enumerate(covariance_order)}
    checks: list[dict] = []
    for relation in exact["necessary_relations"]:
        coefficients = {name: Fraction(value) for name, value
                        in relation["coefficients_exact"].items()}
        support = [name for name in expected if name in coefficients]
        exact_residual = Fraction(relation["signed_residual_exact"])
        try:
            residual = float(exact_residual)
        except OverflowError as error:
            raise ValueError("planar relation residual exceeds numeric range") from error
        if not math.isfinite(residual):
            raise ValueError("planar relation residual exceeds numeric range")
        base = {"constraint_coefficients_exact": relation["coefficients_exact"],
                "support_equation_ids": support,
                "signed_residual_exact": str(exact_residual),
                "numeric_residual_in_relation_units": residual}
        if joint_net_contact_impulse_covariance is None:
            block = None
        else:
            positions = [index[name] for name in support]
            block = [[joint_net_contact_impulse_covariance[i][j]
                      for j in positions] for i in positions]
        if block is None or any(value is None for row in block for value in row):
            checks.append({**base, "status": "INSUFFICIENT_COVARIANCE",
                           "constraint_variance_in_relation_units2": None,
                           "standardized_residual": None,
                           "gaussian_two_sided_tail_area": None})
            continue
        covariance, block_rank = _validated_impulse_covariance(block)
        exact_variance = sum((coefficients[left] *
                              Fraction.from_float(covariance[i][j]) * coefficients[right]
                              for i, left in enumerate(support)
                              for j, right in enumerate(support)), Fraction(0))
        if exact_variance < 0:
            raise ValueError("planar relation variance is negative")
        try:
            variance = float(exact_variance)
        except OverflowError as error:
            raise ValueError("planar relation variance exceeds numeric range") from error
        if not math.isfinite(variance) or (exact_variance > 0 and variance == 0.0):
            raise ValueError("planar relation variance exceeds numeric range")
        if exact_variance == 0:
            checks.append({**base, "status": ("EXACT_CONSTRAINT_CONFLICT" if exact_residual
                                                else "EXACT_CONSTRAINT_CONSISTENT"),
                           "support_covariance_rank": block_rank,
                           "constraint_variance_in_relation_units2": 0.0,
                           "standardized_residual": None,
                           "gaussian_two_sided_tail_area": None})
            continue
        standardized = residual / math.sqrt(variance)
        if not math.isfinite(standardized):
            raise ValueError("standardized planar relation exceeds numeric range")
        checks.append({**base, "status": "CONDITIONAL_GAUSSIAN_CONSTRAINT_DIAGNOSTIC",
                       "support_covariance_rank": block_rank,
                       "constraint_variance_in_relation_units2": variance,
                       "standardized_residual": standardized,
                       "gaussian_two_sided_tail_area": math.erfc(abs(standardized) / math.sqrt(2))})
    statuses = {check["status"] for check in checks}
    overall = ("NO_OBSERVED_COMPATIBILITY_CONSTRAINT" if not checks
               else "EXACT_CONSTRAINT_CONFLICT" if "EXACT_CONSTRAINT_CONFLICT" in statuses
               else "INSUFFICIENT_COVARIANCE" if "INSUFFICIENT_COVARIANCE" in statuses
               else "EXACT_CONSTRAINT_CONSISTENT" if statuses == {"EXACT_CONSTRAINT_CONSISTENT"}
               else "CONDITIONAL_CONSTRAINT_DIAGNOSTICS")
    return {
        "method": "CORRELATED_PLANAR_CONTACT_CONSTRAINT_REFERENCE",
        "structural_rank": exact["structural_rank"],
        "structural_nullity": exact["structural_nullity"],
        "equation_order": expected,
        "covariance_equation_order": covariance_order,
        "status": overall,
        "observed_constraint_checks": checks,
        "joint_constraint_statistic": None,
        "contact_impulse_values_Ns": None,
        "assumptions": [*exact["assumptions"],
                        "CONDITIONAL_JOINT_GAUSSIAN_NET_CONTACT_IMPULSE_ESTIMATES"],
        "physical_validation_status": "UNVERIFIED",
    }


def audit_planar_contact_geometry_alternatives(
    body_ids: Sequence[str], branches: Sequence[PlanarGeometryBranch],
    linear_net_impulse_known_body_ids: Sequence[str],
    angular_net_impulse_known_body_ids: Sequence[str],
) -> dict:
    """Retain finite lever-arm branches without choosing one geometry."""
    if not branches:
        raise ValueError("at least one geometry branch is required")
    results: dict[str, dict] = {}
    common_topology: tuple[tuple[str, str, str | None], ...] | None = None
    for branch in branches:
        if not isinstance(branch, PlanarGeometryBranch):
            raise ValueError("geometry alternatives must use PlanarGeometryBranch records")
        if (not isinstance(branch.branch_id, str) or not branch.branch_id
                or branch.branch_id in results):
            raise ValueError("geometry branch IDs must be unique nonempty strings")
        result = audit_planar_contact_impulse_rank(
            body_ids, branch.contacts, linear_net_impulse_known_body_ids,
            angular_net_impulse_known_body_ids)
        topology = tuple(sorted((contact.contact_id, contact.left_body, contact.right_body)
                                for contact in branch.contacts))
        if common_topology is None:
            common_topology = topology
        elif topology != common_topology:
            raise ValueError("geometry branches must share oriented contact topology")
        results[branch.branch_id] = result
    branch_order = sorted(results)
    first = results[branch_order[0]]
    statuses: dict[str, str] = {}
    failing: dict[str, list[str]] = {}
    for component in first["variable_order"]:
        failing[component] = [branch_id for branch_id in branch_order
                              if results[branch_id]["contact_impulse_component_status"][component]
                              != "IDENTIFIABLE_GIVEN_EXACT_NET_BODY_IMPULSES"]
        statuses[component] = (
            "CONDITIONALLY_UNIQUE_IN_EVERY_DECLARED_GEOMETRY_BRANCH"
            if not failing[component]
            else "NOT_IDENTIFIABLE_IN_AT_LEAST_ONE_DECLARED_GEOMETRY_BRANCH")
    return {
        "method": "FINITE_PLANAR_CONTACT_GEOMETRY_ALTERNATIVE_RANK_REFERENCE",
        "body_order": first["body_order"],
        "contact_order": first["contact_order"],
        "variable_order": first["variable_order"],
        "branch_order": branch_order,
        "branch_rank_results": {branch_id: results[branch_id] for branch_id in branch_order},
        "component_status_across_declared_branches": statuses,
        "branches_with_component_gauge": failing,
        "branch_probabilities": None,
        "cross_branch_impulse_value_invariance": "NOT_ASSESSED_NO_IMPULSE_VALUES",
        "contact_impulse_values_Ns": None,
        "assumptions": ["FIXED_ORIENTED_PLANAR_CONTACT_TOPOLOGY_ACROSS_BRANCHES",
                        "FINITE_EXPLICIT_METRIC_LEVER_ARM_ALTERNATIVES",
                        "NO_EXHAUSTIVENESS_OR_BRANCH_PROBABILITY_CLAIM"],
        "uncertainty_status": "DISCRETE_GEOMETRY_ALTERNATIVES_UNWEIGHTED",
        "physical_validation_status": "UNVERIFIED",
    }


def _solve_exact_affine(
    rows: list[list[Fraction]], right_hand_side: list[Fraction], width: int,
) -> tuple[bool, list[Fraction], list[list[Fraction]]]:
    reduced = [row.copy() + [value] for row, value in zip(rows, right_hand_side)]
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
    particular = [Fraction(0)] * width
    if consistent:
        for row, pivot in enumerate(pivots):
            particular[pivot] = reduced[row][width]
    directions: list[list[Fraction]] = []
    for free in range(width):
        if free in pivots:
            continue
        direction = [Fraction(0)] * width
        direction[free] = Fraction(1)
        for row, pivot in enumerate(pivots):
            direction[pivot] = -reduced[row][free]
        directions.append(direction)
    return consistent, particular, directions


def audit_planar_contact_impulse_across_geometries(
    body_ids: Sequence[str], branches: Sequence[PlanarGeometryBranch],
    linear_net_contact_impulse_Ns: Mapping[str, tuple[float, float]],
    angular_net_contact_impulse_Nms: Mapping[str, float],
) -> dict:
    """Compare exact component solutions across finite fixed-topology branches."""
    if (not isinstance(linear_net_contact_impulse_Ns, Mapping)
            or not isinstance(angular_net_contact_impulse_Nms, Mapping)):
        raise ValueError("net contact impulse inputs must be body-keyed mappings")
    geometry = audit_planar_contact_geometry_alternatives(
        body_ids, branches, list(linear_net_contact_impulse_Ns),
        list(angular_net_contact_impulse_Nms))
    by_id = {branch.branch_id: branch for branch in branches}
    branch_results: dict[str, dict] = {}
    compatible: list[str] = []
    for branch_id in geometry["branch_order"]:
        exact = audit_planar_contact_impulse_compatibility(
            body_ids, by_id[branch_id].contacts,
            linear_net_contact_impulse_Ns, angular_net_contact_impulse_Nms)
        if exact["exact_contact_model_status"] != "CONSISTENT_EXACT_DECLARED_INPUTS":
            branch_results[branch_id] = {
                "status": "MODEL_CONFLICT_EXACT_PLANAR_CONTACT_BALANCE",
                "necessary_relations": exact["necessary_relations"],
                "fixed_component_values_exact_Ns": None,
            }
            continue
        order = exact["equation_order"]
        matrix = [[Fraction(value) for value in row]
                  for row in exact["sensitivity_rows_exact"]]
        rhs = [Fraction(exact["declared_net_contact_impulses_exact"][name])
               for name in order]
        consistent, particular, directions = _solve_exact_affine(
            matrix, rhs, len(geometry["variable_order"]))
        if not consistent:
            raise AssertionError("left-null compatibility and affine solve disagree")
        compatible.append(branch_id)
        fixed = {name: str(particular[index]) if all(direction[index] == 0
                                                       for direction in directions) else None
                 for index, name in enumerate(geometry["variable_order"])}
        branch_results[branch_id] = {
            "status": "CONSISTENT_EXACT_DECLARED_INPUTS",
            "necessary_relations": exact["necessary_relations"],
            "fixed_component_values_exact_Ns": fixed,
        }
    component_status: dict[str, str] = {}
    invariant_values: dict[str, str | None] = {}
    for component in geometry["variable_order"]:
        values = [branch_results[branch_id]["fixed_component_values_exact_Ns"][component]
                  for branch_id in compatible]
        if not compatible:
            status = "MODEL_CONFLICT_ALL_DECLARED_GEOMETRY_BRANCHES"
            invariant = None
        elif any(value is None for value in values):
            status = "NOT_IDENTIFIABLE_IN_COMPATIBLE_GEOMETRY_BRANCH"
            invariant = None
        elif len(set(values)) != 1:
            status = "MODEL_DEPENDENT_GEOMETRY_BRANCH_VALUE"
            invariant = None
        else:
            status = "INVARIANT_EXACT_VALUE_ACROSS_COMPATIBLE_DECLARED_BRANCHES"
            invariant = values[0]
        component_status[component] = status
        invariant_values[component] = invariant
    return {
        "method": "EXACT_PLANAR_CONTACT_IMPULSE_ACROSS_GEOMETRIES_REFERENCE",
        "branch_order": geometry["branch_order"],
        "variable_order": geometry["variable_order"],
        "branch_results": branch_results,
        "compatible_branch_ids": compatible,
        "conflicting_branch_ids": [branch_id for branch_id in geometry["branch_order"]
                                   if branch_id not in compatible],
        "component_status_across_compatible_branches": component_status,
        "invariant_component_values_exact_Ns": invariant_values,
        "branch_probabilities": None,
        "assumptions": [*geometry["assumptions"],
                        "EXACT_DECLARED_NET_CONTACT_IMPULSES",
                        "NONCONTACT_IMPULSES_ABSENT_OR_SUBTRACTED"],
        "uncertainty_status": "EXACT_INPUT_ALGEBRA_NO_MEASUREMENT_UNCERTAINTY",
        "physical_validation_status": "UNVERIFIED",
    }
