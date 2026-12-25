"""Exact structural rank audit for one simultaneous 1D contact hypothesis.

No impulse values, contact ordering, or physical event are inferred here.
"""

from __future__ import annotations

import math
from collections import deque
from collections.abc import Mapping, Sequence
from fractions import Fraction


def _nullspace(rows: list[list[int]], width: int) -> tuple[int, list[list[Fraction]]]:
    matrix = [[Fraction(value) for value in row] for row in rows]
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
            if row == pivot_row:
                continue
            multiple = matrix[row][column]
            if multiple:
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


def audit_simultaneous_contact_impulse_rank(
    body_ids: Sequence[str],
    contact_edges: Sequence[tuple[str, str, str | None]],
) -> dict:
    """Audit uniqueness of contact impulses given exact body net impulses."""
    if (not body_ids or any(not isinstance(body, str) or not body for body in body_ids)
            or len(set(body_ids)) != len(body_ids)):
        raise ValueError("body IDs must be unique nonempty strings")
    bodies = sorted(body_ids)
    contacts: dict[str, tuple[str, str | None]] = {}
    adjacency: dict[str, set[str]] = {body: set() for body in bodies}
    environment_bodies: set[str] = set()
    for contact_id, left, right in contact_edges:
        if not isinstance(contact_id, str) or not contact_id or contact_id in contacts:
            raise ValueError("contact IDs must be unique nonempty strings")
        if left not in adjacency or (right is not None and (right not in adjacency or right == left)):
            raise ValueError("contact endpoints must name distinct known bodies or environment")
        contacts[contact_id] = (left, right)
        if right is None:
            environment_bodies.add(left)
        else:
            adjacency[left].add(right)
            adjacency[right].add(left)
    contact_order = sorted(contacts)
    body_index = {body: index for index, body in enumerate(bodies)}
    rows = [[0] * len(contact_order) for _ in bodies]
    for column, contact_id in enumerate(contact_order):
        left, right = contacts[contact_id]
        rows[body_index[left]][column] = 1 if right is None else -1
        if right is not None:
            rows[body_index[right]][column] = 1
    rank, directions = _nullspace(rows, len(contact_order))
    unseen = set(bodies)
    components: list[dict] = []
    while unseen:
        seed = min(unseen)
        visited = {seed}
        queue = deque([seed])
        while queue:
            for neighbor in sorted(adjacency[queue.popleft()]):
                if neighbor not in visited:
                    visited.add(neighbor)
                    queue.append(neighbor)
        unseen.difference_update(visited)
        has_environment_contact = bool(visited & environment_bodies)
        components.append({
            "body_ids": sorted(visited),
            "explicit_environment_contact": has_environment_contact,
            "net_body_impulse_sum_constraint": not has_environment_contact,
        })
    return {
        "method": "EXACT_SIMULTANEOUS_1D_CONTACT_INCIDENCE_RANK_REFERENCE",
        "body_order": bodies,
        "contact_order": contact_order,
        "body_by_contact_incidence": rows,
        "structural_rank": rank,
        "contact_impulse_nullity": len(contact_order) - rank,
        "body_net_impulse_constraint_count": len(bodies) - rank,
        "contact_impulse_null_directions": [
            [float(value) for value in direction] for direction in directions
        ],
        "contact_impulse_status": {
            contact_id: ("IDENTIFIABLE_GIVEN_EXACT_BODY_NET_IMPULSES"
                         if all(direction[index] == 0 for direction in directions)
                         else "NOT_IDENTIFIABLE_CONTACT_CYCLE_GAUGE")
            for index, contact_id in enumerate(contact_order)
        },
        "components": components,
        "contact_impulse_values": None,
        "body_net_impulse_values": None,
        "event_order_status": "NOT_INFERRED_SIMULTANEOUS_HYPOTHESIS",
        "assumptions": ["FIXED_CONTACT_AND_PARTICIPANT_GRAPH", "ONE_RESOLVED_SIGNED_IMPULSE_AXIS",
                        "EXACT_BODY_NET_IMPULSES_ONLY_IF_LATER_ADMITTED"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def _validated_body_impulses(
    body_order: Sequence[str], body_net_impulse_Ns: Mapping[str, float]
) -> tuple[dict[str, float], dict[str, Fraction]]:
    if not isinstance(body_net_impulse_Ns, Mapping) or set(body_net_impulse_Ns) != set(body_order):
        raise ValueError("one net impulse in N s is required for every body")
    exact_impulses: dict[str, Fraction] = {}
    admitted_values: dict[str, float] = {}
    for body in body_order:
        value = body_net_impulse_Ns[body]
        if isinstance(value, bool) or not isinstance(value, (int, float)):
            raise ValueError("body net impulses must be finite N s values")
        try:
            number = float(value)
        except OverflowError as error:
            raise ValueError("body net impulses must be finite N s values") from error
        if not math.isfinite(number):
            raise ValueError("body net impulses must be finite N s values")
        admitted_values[body] = number
        exact_impulses[body] = Fraction.from_float(number)
    return admitted_values, exact_impulses


def audit_exact_component_impulse_compatibility(
    body_ids: Sequence[str],
    contact_edges: Sequence[tuple[str, str, str | None]],
    body_net_impulse_Ns: Mapping[str, float],
) -> dict:
    """Check exact isolated-component impulse closure without fitting contacts."""
    structural = audit_simultaneous_contact_impulse_rank(body_ids, contact_edges)
    admitted_values, exact_impulses = _validated_body_impulses(
        structural["body_order"], body_net_impulse_Ns
    )
    checks: list[dict] = []
    for component in structural["components"]:
        total = sum(exact_impulses[body] for body in component["body_ids"])
        try:
            numeric_sum = float(total)
        except OverflowError:
            numeric_sum = None
        constrained = component["net_body_impulse_sum_constraint"]
        checks.append({
            "body_ids": component["body_ids"],
            "isolated_sum_constraint": constrained,
            "observed_net_impulse_sum_Ns": numeric_sum,
            "exact_sum_fraction_Ns": str(total),
            "status": ("ISOLATED_COMPONENT_IMPULSE_CONFLICT" if constrained and total != 0
                       else "EXACT_ISOLATED_SUM_CONSISTENT" if constrained
                       else "NO_ISOLATED_SUM_CONSTRAINT_EXPLICIT_ENVIRONMENT"),
            "unexplained_impulse_Ns": numeric_sum if constrained and total != 0 else None,
        })
    conflict = any(check["status"] == "ISOLATED_COMPONENT_IMPULSE_CONFLICT" for check in checks)
    return {
        **structural,
        "method": "EXACT_SIMULTANEOUS_COMPONENT_IMPULSE_COMPATIBILITY_REFERENCE",
        "status": "ISOLATED_MODEL_CONFLICT" if conflict else "EXACT_GRAPH_CONSISTENT",
        "admitted_body_net_impulse_Ns": admitted_values,
        "component_impulse_checks": checks,
        "external_or_model_discrepancy_alternative": (
            "REQUIRED_BUT_CAUSE_UNRESOLVED" if conflict else "NOT_REQUIRED_BY_EXACT_GRAPH"
        ),
        "assumptions": [*structural["assumptions"], "DECLARED_EXACT_BODY_NET_IMPULSES_N_S"],
    }


def _validated_impulse_covariance(block: Sequence[Sequence[float]]) -> tuple[list[list[float]], int]:
    count = len(block)
    matrix: list[list[float]] = []
    for row in block:
        if len(row) != count:
            raise ValueError("body impulse covariance principal block must be square")
        converted: list[float] = []
        for value in row:
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("body impulse covariance must be finite")
            try:
                number = float(value)
            except OverflowError as error:
                raise ValueError("body impulse covariance must be finite") from error
            if not math.isfinite(number):
                raise ValueError("body impulse covariance must be finite")
            converted.append(number)
        matrix.append(converted)
    scale = max((abs(value) for row in matrix for value in row), default=0.0)
    tolerance = 8 * count * math.ulp(scale)
    for left in range(count):
        for right in range(left + 1, count):
            if abs(matrix[left][right] - matrix[right][left]) > tolerance:
                raise ValueError("body impulse covariance is asymmetric")
            average = matrix[left][right] / 2.0 + matrix[right][left] / 2.0
            matrix[left][right] = matrix[right][left] = average
    remainder = [[Fraction.from_float(value) for value in row] for row in matrix]
    rank = 0
    for pivot_index in range(count):
        pivot = remainder[pivot_index][pivot_index]
        if pivot < 0:
            raise ValueError("body impulse covariance is not positive semidefinite")
        if pivot == 0:
            if any(remainder[pivot_index][column] != 0
                   for column in range(pivot_index + 1, count)):
                raise ValueError("body impulse covariance has impossible zero-variance cross term")
            continue
        rank += 1
        for row in range(pivot_index + 1, count):
            for column in range(row, count):
                remainder[row][column] -= (remainder[row][pivot_index] / pivot) * remainder[column][pivot_index]
                remainder[column][row] = remainder[row][column]
    return matrix, rank


def audit_correlated_component_impulse_closure(
    body_ids: Sequence[str],
    contact_edges: Sequence[tuple[str, str, str | None]],
    body_net_impulse_Ns: Mapping[str, float],
    covariance_body_order: Sequence[str],
    joint_body_net_impulse_covariance_Ns2: Sequence[Sequence[float | None]] | None,
) -> dict:
    """Audit each isolated component with its full declared body covariance."""
    structural = audit_simultaneous_contact_impulse_rank(body_ids, contact_edges)
    admitted_values, exact_impulses = _validated_body_impulses(
        structural["body_order"], body_net_impulse_Ns
    )
    if (len(covariance_body_order) != len(structural["body_order"])
            or any(not isinstance(body, str) for body in covariance_body_order)
            or len(set(covariance_body_order)) != len(covariance_body_order)
            or set(covariance_body_order) != set(structural["body_order"])):
        raise ValueError("covariance body order must exactly name every body")
    order = list(covariance_body_order)
    if joint_body_net_impulse_covariance_Ns2 is not None:
        if (len(joint_body_net_impulse_covariance_Ns2) != len(order)
                or any(len(row) != len(order) for row in joint_body_net_impulse_covariance_Ns2)):
            raise ValueError("body impulse covariance dimensions do not match body order")
    body_index = {body: index for index, body in enumerate(order)}
    checks: list[dict] = []
    for component in structural["components"]:
        total = sum(exact_impulses[body] for body in component["body_ids"])
        try:
            numeric_sum = float(total)
        except OverflowError:
            numeric_sum = None
        base = {
            "body_ids": component["body_ids"],
            "observed_net_impulse_sum_Ns": numeric_sum,
            "exact_sum_fraction_Ns": str(total),
        }
        if not component["net_body_impulse_sum_constraint"]:
            checks.append({**base, "status": "NO_ISOLATED_SUM_CONSTRAINT_EXPLICIT_ENVIRONMENT",
                           "closure_variance_Ns2": None, "standardized_residual": None,
                           "gaussian_two_sided_tail_area": None})
            continue
        positions = [body_index[body] for body in component["body_ids"]]
        if joint_body_net_impulse_covariance_Ns2 is None:
            block = None
        else:
            block = [[joint_body_net_impulse_covariance_Ns2[i][j] for j in positions]
                     for i in positions]
        if block is None or any(value is None for row in block for value in row):
            checks.append({**base, "status": "INSUFFICIENT_COVARIANCE",
                           "closure_variance_Ns2": None, "standardized_residual": None,
                           "gaussian_two_sided_tail_area": None})
            continue
        covariance, rank = _validated_impulse_covariance(block)
        exact_variance = sum(Fraction.from_float(value) for row in covariance for value in row)
        if exact_variance < 0:
            raise ValueError("isolated component closure variance is negative")
        try:
            variance = float(exact_variance)
        except OverflowError as error:
            raise ValueError("isolated component closure variance exceeds numeric range") from error
        if exact_variance > 0 and variance == 0.0:
            raise ValueError("positive isolated component closure variance underflows numeric range")
        if exact_variance == 0:
            status = "EXACT_COMPONENT_CONFLICT" if total != 0 else "EXACT_COMPONENT_CONSISTENT"
            checks.append({**base, "status": status, "covariance_support_body_ids": component["body_ids"],
                           "support_covariance_rank": rank, "closure_variance_Ns2": 0.0,
                           "standardized_residual": None, "gaussian_two_sided_tail_area": None})
            continue
        if numeric_sum is None:
            raise ValueError("component net impulse sum exceeds numeric range")
        standardized = numeric_sum / math.sqrt(variance)
        if not math.isfinite(standardized):
            raise ValueError("standardized component impulse closure exceeds numeric range")
        checks.append({**base, "status": "CONDITIONAL_GAUSSIAN_CLOSURE_DIAGNOSTIC",
                       "covariance_support_body_ids": component["body_ids"],
                       "support_covariance_rank": rank, "closure_variance_Ns2": variance,
                       "standardized_residual": standardized,
                       "gaussian_two_sided_tail_area": math.erfc(abs(standardized) / math.sqrt(2.0))})
    statuses = {check["status"] for check in checks}
    overall = ("EXACT_COMPONENT_CONFLICT" if "EXACT_COMPONENT_CONFLICT" in statuses
               else "INSUFFICIENT_COVARIANCE" if "INSUFFICIENT_COVARIANCE" in statuses
               else "NO_ISOLATED_CONSTRAINT" if all(not component["net_body_impulse_sum_constraint"]
                                                    for component in structural["components"])
               else "EXACT_COMPONENT_CONSISTENT" if all(
                   status in ("EXACT_COMPONENT_CONSISTENT",
                              "NO_ISOLATED_SUM_CONSTRAINT_EXPLICIT_ENVIRONMENT")
                   for status in statuses)
               else "CONDITIONAL_COMPONENT_DIAGNOSTICS")
    return {**structural,
            "method": "CORRELATED_SIMULTANEOUS_COMPONENT_IMPULSE_CLOSURE_REFERENCE",
            "status": overall,
            "admitted_body_net_impulse_Ns": admitted_values,
            "covariance_body_order": order,
            "component_impulse_checks": checks,
            "joint_cross_component_statistic": None,
            "assumptions": [*structural["assumptions"],
                            "JOINT_GAUSSIAN_BODY_NET_IMPULSES_WITHIN_EACH_TESTED_COMPONENT"],
            }


def audit_partial_body_contact_impulse_rank(
    body_ids: Sequence[str],
    contact_edges: Sequence[tuple[str, str, str | None]],
    observed_body_ids: Sequence[str],
) -> dict:
    """Project contact gauges after retaining only observed body equations."""
    full = audit_simultaneous_contact_impulse_rank(body_ids, contact_edges)
    if (any(not isinstance(body, str) or body not in full["body_order"]
            for body in observed_body_ids)
            or len(set(observed_body_ids)) != len(observed_body_ids)):
        raise ValueError("observed body IDs must be a unique subset of graph bodies")
    observed = sorted(observed_body_ids)
    index = {body: position for position, body in enumerate(full["body_order"])}
    rows = [full["body_by_contact_incidence"][index[body]] for body in observed]
    rank, directions = _nullspace(rows, len(full["contact_order"]))
    transpose = [[rows[row][column] for row in range(len(observed))]
                 for column in range(len(full["contact_order"]))]
    left_rank, body_constraints = _nullspace(transpose, len(observed))
    if left_rank != rank or len(body_constraints) != len(observed) - rank:
        raise ValueError("observed contact incidence rank is internally inconsistent")
    return {
        "method": "PARTIAL_BODY_SIMULTANEOUS_CONTACT_RANK_REFERENCE",
        "status": ("INSUFFICIENT_OBSERVED_BODY_NET_IMPULSES" if not observed
                   else "FULL_STRUCTURAL_AUDIT" if len(observed) == len(full["body_order"])
                   else "PARTIAL_STRUCTURAL_AUDIT"),
        "body_order": full["body_order"],
        "observed_body_order": observed,
        "unobserved_body_ids": [body for body in full["body_order"] if body not in observed],
        "contact_order": full["contact_order"],
        "observed_body_by_contact_incidence": rows,
        "observed_equation_rank": rank,
        "contact_impulse_nullity": len(full["contact_order"]) - rank,
        "observed_body_equation_constraint_count": len(observed) - rank,
        "observed_body_net_impulse_constraint_directions": [
            [float(value) for value in direction] for direction in body_constraints
        ],
        "contact_impulse_null_directions": [
            [float(value) for value in direction] for direction in directions
        ],
        "contact_impulse_status": {
            contact_id: ("IDENTIFIABLE_GIVEN_LISTED_BODY_NET_IMPULSES"
                         if all(direction[column] == 0 for direction in directions)
                         else "NOT_IDENTIFIABLE_WITH_OBSERVED_BODIES")
            for column, contact_id in enumerate(full["contact_order"])
        },
        "full_graph_components_topology_only": full["components"],
        "body_net_impulse_values": None,
        "contact_impulse_values": None,
        "event_order_status": "NOT_INFERRED_SIMULTANEOUS_HYPOTHESIS",
        "assumptions": ["FIXED_CONTACT_AND_PARTICIPANT_GRAPH", "ONE_RESOLVED_SIGNED_IMPULSE_AXIS",
                        "UNOBSERVED_BODY_NET_IMPULSES_ARE_NOT_ZERO"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def audit_correlated_partial_body_contact_constraints(
    body_ids: Sequence[str],
    contact_edges: Sequence[tuple[str, str, str | None]],
    observed_body_ids: Sequence[str],
    observed_body_net_impulse_Ns: Mapping[str, float],
    covariance_body_order: Sequence[str],
    joint_observed_body_impulse_covariance_Ns2: Sequence[Sequence[float | None]] | None,
) -> dict:
    """Evaluate only observed-body left-null constraints with their covariance."""
    partial = audit_partial_body_contact_impulse_rank(body_ids, contact_edges, observed_body_ids)
    observed = partial["observed_body_order"]
    admitted, exact_impulses = _validated_body_impulses(observed, observed_body_net_impulse_Ns)
    if (len(covariance_body_order) != len(observed)
            or any(not isinstance(body, str) for body in covariance_body_order)
            or len(set(covariance_body_order)) != len(covariance_body_order)
            or set(covariance_body_order) != set(observed)):
        raise ValueError("covariance body order must exactly name observed bodies")
    covariance_order = list(covariance_body_order)
    if joint_observed_body_impulse_covariance_Ns2 is not None:
        if (len(joint_observed_body_impulse_covariance_Ns2) != len(covariance_order)
                or any(len(row) != len(covariance_order)
                       for row in joint_observed_body_impulse_covariance_Ns2)):
            raise ValueError("observed body covariance dimensions do not match order")
    index = {body: position for position, body in enumerate(covariance_order)}
    checks: list[dict] = []
    for direction in partial["observed_body_net_impulse_constraint_directions"]:
        coefficients = {body: Fraction.from_float(weight)
                        for body, weight in zip(observed, direction)}
        support = [body for body in observed if coefficients[body] != 0]
        exact_residual = sum(coefficients[body] * exact_impulses[body] for body in support)
        try:
            numeric_residual = float(exact_residual)
        except OverflowError:
            numeric_residual = None
        base = {
            "observed_body_order": observed,
            "constraint_sensitivity": direction,
            "support_body_ids": support,
            "constraint_residual_Ns": numeric_residual,
            "exact_residual_fraction_Ns": str(exact_residual),
        }
        if joint_observed_body_impulse_covariance_Ns2 is None:
            block = None
        else:
            positions = [index[body] for body in support]
            block = [[joint_observed_body_impulse_covariance_Ns2[i][j]
                      for j in positions] for i in positions]
        if block is None or any(value is None for row in block for value in row):
            checks.append({**base, "status": "INSUFFICIENT_COVARIANCE",
                           "constraint_variance_Ns2": None, "standardized_residual": None,
                           "gaussian_two_sided_tail_area": None})
            continue
        covariance, rank = _validated_impulse_covariance(block)
        exact_variance = sum(
            coefficients[left] * Fraction.from_float(covariance[i][j]) * coefficients[right]
            for i, left in enumerate(support) for j, right in enumerate(support)
        )
        if exact_variance < 0:
            raise ValueError("observed contact constraint variance is negative")
        try:
            variance = float(exact_variance)
        except OverflowError as error:
            raise ValueError("observed contact constraint variance exceeds numeric range") from error
        if exact_variance > 0 and variance == 0.0:
            raise ValueError("positive observed constraint variance underflows numeric range")
        if exact_variance == 0:
            checks.append({**base, "status": ("EXACT_CONSTRAINT_CONFLICT" if exact_residual != 0
                                               else "EXACT_CONSTRAINT_CONSISTENT"),
                           "support_covariance_rank": rank, "constraint_variance_Ns2": 0.0,
                           "standardized_residual": None, "gaussian_two_sided_tail_area": None})
            continue
        if numeric_residual is None:
            raise ValueError("observed contact constraint residual exceeds numeric range")
        standardized = numeric_residual / math.sqrt(variance)
        if not math.isfinite(standardized):
            raise ValueError("standardized observed contact constraint exceeds numeric range")
        checks.append({**base, "status": "CONDITIONAL_GAUSSIAN_CONSTRAINT_DIAGNOSTIC",
                       "support_covariance_rank": rank, "constraint_variance_Ns2": variance,
                       "standardized_residual": standardized,
                       "gaussian_two_sided_tail_area": math.erfc(abs(standardized) / math.sqrt(2.0))})
    statuses = {check["status"] for check in checks}
    overall = ("NO_OBSERVED_COMPATIBILITY_CONSTRAINT" if not checks
               else "EXACT_CONSTRAINT_CONFLICT" if "EXACT_CONSTRAINT_CONFLICT" in statuses
               else "INSUFFICIENT_COVARIANCE" if "INSUFFICIENT_COVARIANCE" in statuses
               else "EXACT_CONSTRAINT_CONSISTENT" if statuses == {"EXACT_CONSTRAINT_CONSISTENT"}
               else "CONDITIONAL_CONSTRAINT_DIAGNOSTICS")
    return {**partial,
            "method": "CORRELATED_PARTIAL_BODY_CONTACT_CONSTRAINT_REFERENCE",
            "status": overall,
            "admitted_observed_body_net_impulse_Ns": admitted,
            "covariance_body_order": covariance_order,
            "observed_constraint_checks": checks,
            "joint_constraint_statistic": None,
            "assumptions": [*partial["assumptions"],
                            "JOINT_GAUSSIAN_OBSERVED_BODY_NET_IMPULSES_PER_CONSTRAINT"],
            }
