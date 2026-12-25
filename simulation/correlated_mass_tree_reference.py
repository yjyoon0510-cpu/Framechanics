"""Conditional analytic log-mass uncertainty on one anchored ratio tree.

This reference accepts a complete joint covariance for log anchor and log
ratio factors. It makes no claim that mobile observations are Gaussian or that
the chosen identity/contact topology is correct.
"""

from __future__ import annotations

import math
import sys
from collections import deque
from collections.abc import Sequence
from fractions import Fraction
from statistics import NormalDist


def _positive_finite(value: float, label: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError(f"{label} must be positive and finite")
    try:
        number = float(value)
    except OverflowError as error:
        raise ValueError(f"{label} must be positive and finite") from error
    if not math.isfinite(number) or number <= 0.0:
        raise ValueError(f"{label} must be positive and finite")
    return number


def _exp_or_none(log_value: float) -> float | None:
    if log_value > math.log(sys.float_info.max):
        return None
    value = math.exp(log_value)
    return value if math.isfinite(value) and value > 0.0 else None


def _exact_psd_rank(covariance: Sequence[Sequence[float]]) -> int:
    """Exact PSD and rank of the admitted finite binary-float matrix."""
    remainder = [[Fraction.from_float(value) for value in row] for row in covariance]
    rank = 0
    for pivot_index in range(len(remainder)):
        pivot = remainder[pivot_index][pivot_index]
        if pivot < 0:
            raise ValueError("joint log-factor covariance is not positive semidefinite")
        if pivot == 0:
            if any(remainder[pivot_index][column] != 0
                   for column in range(pivot_index + 1, len(remainder))):
                raise ValueError("joint log-factor covariance has an impossible zero-variance cross term")
            continue
        rank += 1
        for row in range(pivot_index + 1, len(remainder)):
            for column in range(row, len(remainder)):
                remainder[row][column] -= (remainder[row][pivot_index] / pivot) * remainder[column][pivot_index]
                remainder[column][row] = remainder[row][column]
    return rank


def _validated_covariance(matrix: Sequence[Sequence[float]], count: int) -> tuple[list[list[float]], int]:
    if len(matrix) != count or any(len(row) != count for row in matrix):
        raise ValueError("joint log-factor covariance dimensions do not match factor order")
    covariance: list[list[float]] = []
    for row in matrix:
        converted = []
        for value in row:
            try:
                converted_value = float(value)
            except (TypeError, ValueError, OverflowError) as error:
                raise ValueError("joint log-factor covariance must be finite") from error
            if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(converted_value):
                raise ValueError("joint log-factor covariance must be finite")
            converted.append(converted_value)
        covariance.append(converted)
    scale = max((abs(value) for row in covariance for value in row), default=0.0)
    tolerance = 8 * count * math.ulp(scale)
    for left in range(count):
        for right in range(left + 1, count):
            if abs(covariance[left][right] - covariance[right][left]) > tolerance:
                raise ValueError("joint log-factor covariance is asymmetric")
            average = covariance[left][right] / 2.0 + covariance[right][left] / 2.0
            covariance[left][right] = covariance[right][left] = average
    return covariance, _exact_psd_rank(covariance)


def _supported_covariance(
    matrix: Sequence[Sequence[float | None]] | None,
    order: Sequence[str],
    sensitivities: Sequence[Sequence[int]],
) -> tuple[list[list[float]], int, list[int]] | None:
    """Require only the complete principal block used by named linear targets."""
    if matrix is None:
        return None
    if len(matrix) != len(order) or any(len(row) != len(order) for row in matrix):
        raise ValueError("joint log-factor covariance dimensions do not match factor order")
    support = [index for index in range(len(order))
               if any(row[index] for row in sensitivities)]
    block = [[matrix[left][right] for right in support] for left in support]
    if any(value is None for row in block for value in row):
        return None
    covariance, rank = _validated_covariance(block, len(support))
    return covariance, rank, support


def _exact_cycle_nullspace(
    covariance: Sequence[Sequence[float]],
    sensitivities: Sequence[Sequence[int]],
    support: Sequence[int],
) -> list[list[Fraction]]:
    """Null directions of R C R^T over the exact supplied binary floats."""
    dimension = len(sensitivities)
    rational = [[Fraction.from_float(value) for value in row] for row in covariance]
    matrix = [
        [sum(Fraction(sensitivities[left][support[i]]) * rational[i][j]
             * sensitivities[right][support[j]]
             for i in range(len(support)) for j in range(len(support)))
         for right in range(dimension)]
        for left in range(dimension)
    ]
    pivot_columns: list[int] = []
    pivot_row = 0
    for column in range(dimension):
        candidate = next((row for row in range(pivot_row, dimension)
                          if matrix[row][column] != 0), None)
        if candidate is None:
            continue
        matrix[pivot_row], matrix[candidate] = matrix[candidate], matrix[pivot_row]
        pivot = matrix[pivot_row][column]
        matrix[pivot_row] = [value / pivot for value in matrix[pivot_row]]
        for row in range(dimension):
            if row == pivot_row:
                continue
            multiple = matrix[row][column]
            if multiple:
                matrix[row] = [value - multiple * basis
                               for value, basis in zip(matrix[row], matrix[pivot_row])]
        pivot_columns.append(column)
        pivot_row += 1
    nullspace: list[list[Fraction]] = []
    for free in range(dimension):
        if free in pivot_columns:
            continue
        direction = [Fraction(0)] * dimension
        direction[free] = Fraction(1)
        for row, pivot in enumerate(pivot_columns):
            direction[pivot] = -matrix[row][free]
        scale = max(abs(value) for value in direction)
        nullspace.append([value / scale for value in direction])
    return nullspace


def analyze_correlated_mass_tree(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    anchor_factor: tuple[str, str, float],
    factor_order: Sequence[str],
    joint_log_factor_covariance: Sequence[Sequence[float]] | None,
) -> dict:
    """Propagate one declared joint Gaussian factor block through an anchored tree.

    Ratio tuple (factor_id, a, b, r) states m_a/m_b = r. Anchor tuple
    (factor_id, body, mass_kg) supplies one calibrated absolute mass.
    """
    if not body_ids or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("body IDs must be unique nonempty strings")
    bodies = sorted(body_ids)
    anchor_id, anchor_body, anchor_mass_kg = anchor_factor
    if not isinstance(anchor_id, str) or not anchor_id:
        raise ValueError("anchor factor ID must be a nonempty string")
    if anchor_body not in bodies:
        raise ValueError("anchor must name a known body")
    anchor_mass = _positive_finite(anchor_mass_kg, "anchor mass in kg")
    adjacency: dict[str, list[tuple[str, str, int]]] = {body: [] for body in bodies}
    factor_values = {anchor_id: math.log(anchor_mass)}
    if len(ratio_factors) != len(bodies) - 1:
        raise ValueError("ratio graph must have exactly one fewer edge than bodies")
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_values:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in adjacency or right not in adjacency or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        factor_values[factor_id] = math.log(_positive_finite(ratio, "mass ratio"))
        adjacency[left].append((right, factor_id, -1))
        adjacency[right].append((left, factor_id, 1))
    if (len(factor_order) != len(factor_values)
            or any(not isinstance(factor_id, str) or not factor_id for factor_id in factor_order)
            or len(set(factor_order)) != len(factor_order)
            or set(factor_order) != set(factor_values)):
        raise ValueError("factor order must exactly name one anchor and every ratio factor")
    order = list(factor_order)
    index = {factor_id: position for position, factor_id in enumerate(order)}
    rows: dict[str, list[int]] = {anchor_body: [int(factor_id == anchor_id) for factor_id in order]}
    queue = deque([anchor_body])
    while queue:
        current = queue.popleft()
        for neighbor, factor_id, sign in sorted(adjacency[current]):
            if neighbor in rows:
                continue
            weights = rows[current].copy()
            weights[index[factor_id]] += sign
            rows[neighbor] = weights
            queue.append(neighbor)
    if len(rows) != len(bodies):
        raise ValueError("ratio graph is disconnected or cyclic; one anchored tree is required")
    log_factors = [factor_values[factor_id] for factor_id in order]
    means = {body: sum(weight * value for weight, value in zip(rows[body], log_factors)) for body in bodies}
    if any(not math.isfinite(value) for value in means.values()):
        raise ValueError("log-mass mean exceeds numeric range")
    base = {
        "method":"JOINT_GAUSSIAN_LOG_MASS_TREE_REFERENCE",
        "body_order":bodies,
        "factor_order":order,
        "factor_to_log_mass_sensitivity":[rows[body] for body in bodies],
        "log_mass_mean_kg":means,
        "assumptions":["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "ONE_CALIBRATED_MASS_ANCHOR", "JOINT_GAUSSIAN_LOG_FACTORS"],
        "physical_validation_status":"UNVERIFIED",
    }
    if joint_log_factor_covariance is None:
        return {**base, "status":"INSUFFICIENT_COVARIANCE", "log_mass_covariance":None,
                "mass_95_interval_kg":None, "reason":"COMPLETE_CROSS_FACTOR_COVARIANCE_REQUIRED"}
    if any(any(value is None for value in row) for row in joint_log_factor_covariance):
        return {**base, "status":"INSUFFICIENT_COVARIANCE", "log_mass_covariance":None,
                "mass_95_interval_kg":None, "reason":"COMPLETE_CROSS_FACTOR_COVARIANCE_REQUIRED"}
    covariance, rank = _validated_covariance(joint_log_factor_covariance, len(order))
    projected = [[0.0 for _ in bodies] for _ in bodies]
    for left_index, left in enumerate(bodies):
        for right_index in range(left_index, len(bodies)):
            right = bodies[right_index]
            terms = [rows[left][i] * covariance[i][j] * rows[right][j]
                     for i in range(len(order)) for j in range(len(order))]
            if any(not math.isfinite(term) for term in terms):
                raise ValueError("propagated log-mass covariance exceeds numeric range")
            value = math.fsum(terms)
            if not math.isfinite(value):
                raise ValueError("propagated log-mass covariance exceeds numeric range")
            if left_index == right_index and value < 0.0:
                numerical_tolerance = 8 * len(terms) * math.ulp(max(map(abs, terms), default=0.0))
                if -value > numerical_tolerance:
                    raise ValueError("propagated log-mass variance is negative")
                value = 0.0
            projected[left_index][right_index] = projected[right_index][left_index] = value
    quantile = NormalDist().inv_cdf(0.975)
    intervals: dict[str, tuple[float | None, float | None]] = {}
    medians: dict[str, float | None] = {}
    for body_index, body in enumerate(bodies):
        variance = projected[body_index][body_index]
        sigma = math.sqrt(variance)
        median = _exp_or_none(means[body])
        medians[body] = median
        intervals[body] = (_exp_or_none(means[body] - quantile * sigma), _exp_or_none(means[body] + quantile * sigma))
    return {**base, "status":"CONDITIONAL_GAUSSIAN_ANALYTIC", "joint_factor_covariance_rank":rank,
            "log_mass_covariance":projected, "mass_median_kg":medians,
            "mass_95_interval_kg":intervals, "interval_semantics":"EQUAL_TAILED_95_PERCENT_CONDITIONAL_LOGNORMAL"}


def evaluate_unanchored_correlated_ratio_tree(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    numerator: str,
    denominator: str,
    factor_order: Sequence[str],
    joint_log_ratio_covariance: Sequence[Sequence[float]] | None,
) -> dict:
    """Query one gauge-invariant mass ratio on a fixed unanchored ratio tree."""
    if not body_ids or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("body IDs must be unique nonempty strings")
    bodies = sorted(body_ids)
    if numerator not in bodies or denominator not in bodies or numerator == denominator:
        raise ValueError("ratio target requires two distinct known bodies")
    if len(ratio_factors) != len(bodies) - 1:
        raise ValueError("ratio graph must have exactly one fewer edge than bodies")
    adjacency: dict[str, list[tuple[str, str, int]]] = {body: [] for body in bodies}
    log_factors: dict[str, float] = {}
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in log_factors:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in adjacency or right not in adjacency or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        log_factors[factor_id] = math.log(_positive_finite(ratio, "mass ratio"))
        adjacency[left].append((right, factor_id, -1))
        adjacency[right].append((left, factor_id, 1))
    if (len(factor_order) != len(log_factors)
            or any(not isinstance(factor_id, str) or not factor_id for factor_id in factor_order)
            or len(set(factor_order)) != len(factor_order)
            or set(factor_order) != set(log_factors)):
        raise ValueError("factor order must exactly name every ratio factor")
    order = list(factor_order)
    index = {factor_id: position for position, factor_id in enumerate(order)}
    rows: dict[str, list[int]] = {denominator: [0] * len(order)}
    queue = deque([denominator])
    while queue:
        current = queue.popleft()
        for neighbor, factor_id, sign in sorted(adjacency[current]):
            if neighbor in rows:
                continue
            weights = rows[current].copy()
            weights[index[factor_id]] += sign
            rows[neighbor] = weights
            queue.append(neighbor)
    if len(rows) != len(bodies):
        raise ValueError("ratio graph is disconnected or cyclic; one tree is required")
    sensitivity = rows[numerator]
    log_ratio = math.fsum(weight * log_factors[factor_id] for weight, factor_id in zip(sensitivity, order))
    if not math.isfinite(log_ratio):
        raise ValueError("log mass ratio exceeds numeric range")
    base = {
        "method": "UNANCHORED_JOINT_GAUSSIAN_LOG_RATIO_TREE_REFERENCE",
        "numerator_body_id": numerator,
        "denominator_body_id": denominator,
        "factor_order": order,
        "factor_to_log_ratio_sensitivity": sensitivity,
        "target_support_factor_ids": [factor_id for factor_id, weight in zip(order, sensitivity) if weight],
        "log_ratio_mean": log_ratio,
        "ratio_median": _exp_or_none(log_ratio),
        "identifiability_status": "IDENTIFIABLE_RATIO_ONLY",
        "absolute_mass_status": "NOT_IDENTIFIABLE_COMMON_SCALE_GAUGE",
        "assumptions": ["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "CONNECTED_RATIO_TREE"],
        "physical_validation_status": "UNVERIFIED",
    }
    supported = _supported_covariance(joint_log_ratio_covariance, order, [sensitivity])
    if supported is None:
        return {**base, "uncertainty_status": "INSUFFICIENT_COVARIANCE",
                "log_ratio_variance": None, "ratio_95_interval": None,
                "reason": "COMPLETE_TARGET_SUPPORT_COVARIANCE_REQUIRED"}
    covariance, rank, support = supported
    terms = [sensitivity[support[i]] * covariance[i][j] * sensitivity[support[j]]
             for i in range(len(support)) for j in range(len(support))]
    if any(not math.isfinite(term) for term in terms):
        raise ValueError("propagated log-ratio covariance exceeds numeric range")
    variance = math.fsum(terms)
    if not math.isfinite(variance):
        raise ValueError("propagated log-ratio covariance exceeds numeric range")
    if variance < 0.0:
        tolerance = 8 * len(terms) * math.ulp(max(map(abs, terms), default=0.0))
        if -variance > tolerance:
            raise ValueError("propagated log-ratio variance is negative")
        variance = 0.0
    half_width = NormalDist().inv_cdf(0.975) * math.sqrt(variance)
    return {**base, "uncertainty_status": "CONDITIONAL_GAUSSIAN_ANALYTIC",
            "target_support_covariance_rank": rank, "log_ratio_variance": variance,
            "ratio_95_interval": (_exp_or_none(log_ratio - half_width), _exp_or_none(log_ratio + half_width)),
            "interval_semantics": "EQUAL_TAILED_95_PERCENT_CONDITIONAL_LOGNORMAL"}


def diagnose_single_cycle_ratio_closure(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    factor_order: Sequence[str],
    joint_log_ratio_covariance: Sequence[Sequence[float]] | None,
) -> dict:
    """Diagnose one redundant log-ratio cycle without fitting body masses."""
    if len(body_ids) < 2 or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("at least two unique nonempty body IDs are required")
    bodies = sorted(body_ids)
    if len(ratio_factors) != len(bodies):
        raise ValueError("connected single-cycle graph requires one ratio edge per body")
    factor_values: dict[str, float] = {}
    edges: list[tuple[str, str, str]] = []
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_values:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in bodies or right not in bodies or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        factor_values[factor_id] = math.log(_positive_finite(ratio, "mass ratio"))
        edges.append((factor_id, left, right))
    if (len(factor_order) != len(factor_values)
            or any(not isinstance(factor_id, str) or not factor_id for factor_id in factor_order)
            or len(set(factor_order)) != len(factor_order)
            or set(factor_order) != set(factor_values)):
        raise ValueError("factor order must exactly name every ratio factor")
    order = list(factor_order)
    index = {factor_id: position for position, factor_id in enumerate(order)}
    parent = {body: body for body in bodies}

    def root(body: str) -> str:
        while parent[body] != body:
            body = parent[body]
        return body

    tree: list[tuple[str, str, str]] = []
    chords: list[tuple[str, str, str]] = []
    for factor_id, left, right in sorted(edges):
        left_root, right_root = root(left), root(right)
        if left_root == right_root:
            chords.append((factor_id, left, right))
        else:
            parent[right_root] = left_root
            tree.append((factor_id, left, right))
    if len(tree) != len(bodies) - 1 or len(chords) != 1:
        raise ValueError("ratio graph must be connected with exactly one cycle")
    adjacency: dict[str, list[tuple[str, str, int]]] = {body: [] for body in bodies}
    for factor_id, left, right in tree:
        adjacency[left].append((right, factor_id, -1))
        adjacency[right].append((left, factor_id, 1))
    rows: dict[str, list[int]] = {bodies[0]: [0] * len(order)}
    queue = deque([bodies[0]])
    while queue:
        current = queue.popleft()
        for neighbor, factor_id, sign in sorted(adjacency[current]):
            if neighbor in rows:
                continue
            weights = rows[current].copy()
            weights[index[factor_id]] += sign
            rows[neighbor] = weights
            queue.append(neighbor)
    chord_id, chord_left, chord_right = chords[0]
    sensitivity = [int(factor_id == chord_id) - rows[chord_left][i] + rows[chord_right][i]
                   for i, factor_id in enumerate(order)]
    closure_terms = [weight * factor_values[factor_id] for weight, factor_id in zip(sensitivity, order)]
    residual = math.fsum(closure_terms)
    if not math.isfinite(residual):
        raise ValueError("cycle closure residual exceeds numeric range")
    base = {
        "method": "SINGLE_CYCLE_LOG_MASS_RATIO_CLOSURE_REFERENCE",
        "body_ids": bodies,
        "factor_order": order,
        "chord_factor_id": chord_id,
        "closure_sensitivity": sensitivity,
        "closure_support_factor_ids": [factor_id for factor_id, weight in zip(order, sensitivity) if weight],
        "log_closure_residual": residual,
        "absolute_mass_status": "NOT_IDENTIFIABLE_COMMON_SCALE_GAUGE",
        "assumptions": ["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "ONE_CONNECTED_RATIO_CYCLE"],
        "physical_validation_status": "UNVERIFIED",
    }
    supported = _supported_covariance(joint_log_ratio_covariance, order, [sensitivity])
    if supported is None:
        return {**base, "status": "INSUFFICIENT_COVARIANCE", "closure_variance": None,
                "standardized_residual": None, "gaussian_two_sided_tail_area": None,
                "reason": "COMPLETE_CLOSURE_SUPPORT_COVARIANCE_REQUIRED"}
    covariance, rank, support = supported
    terms = [sensitivity[support[i]] * covariance[i][j] * sensitivity[support[j]]
             for i in range(len(support)) for j in range(len(support))]
    if any(not math.isfinite(term) for term in terms):
        raise ValueError("cycle closure covariance exceeds numeric range")
    variance = math.fsum(terms)
    if not math.isfinite(variance):
        raise ValueError("cycle closure covariance exceeds numeric range")
    if variance < 0.0:
        tolerance = 8 * len(terms) * math.ulp(max(map(abs, terms), default=0.0))
        if -variance > tolerance:
            raise ValueError("cycle closure variance is negative")
        variance = 0.0
    if variance == 0.0:
        roundoff = 8 * len(closure_terms) * math.ulp(max(abs(term) for term in closure_terms))
        return {**base, "status": "EXACT_FACTOR_CONFLICT" if abs(residual) > roundoff else "EXACT_CLOSURE_CONSISTENT",
                "closure_support_covariance_rank": rank, "closure_variance": 0.0,
                "standardized_residual": None, "gaussian_two_sided_tail_area": None,
                "exact_roundoff_tolerance": roundoff}
    standardized = residual / math.sqrt(variance)
    if not math.isfinite(standardized):
        raise ValueError("standardized cycle closure exceeds numeric range")
    return {**base, "status": "CONDITIONAL_GAUSSIAN_CLOSURE_DIAGNOSTIC",
            "closure_support_covariance_rank": rank, "closure_variance": variance,
            "standardized_residual": standardized,
            "gaussian_two_sided_tail_area": math.erfc(abs(standardized) / math.sqrt(2.0)),
            "tail_semantics": "TWO_SIDED_GAUSSIAN_MODEL_CONDITIONAL_NO_SELECTION_THRESHOLD"}


def diagnose_joint_ratio_cycle_closures(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    factor_order: Sequence[str],
    joint_log_ratio_covariance: Sequence[Sequence[float]] | None,
) -> dict:
    """Retain all fundamental cycle residuals and their joint covariance."""
    if len(body_ids) < 2 or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("at least two unique nonempty body IDs are required")
    bodies = sorted(body_ids)
    if len(ratio_factors) < len(bodies):
        raise ValueError("at least one redundant edge is required")
    factor_values: dict[str, float] = {}
    edges: list[tuple[str, str, str]] = []
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_values:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in bodies or right not in bodies or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        factor_values[factor_id] = math.log(_positive_finite(ratio, "mass ratio"))
        edges.append((factor_id, left, right))
    if (len(factor_order) != len(factor_values)
            or any(not isinstance(factor_id, str) or not factor_id for factor_id in factor_order)
            or len(set(factor_order)) != len(factor_order)
            or set(factor_order) != set(factor_values)):
        raise ValueError("factor order must exactly name every ratio factor")
    order = list(factor_order)
    index = {factor_id: position for position, factor_id in enumerate(order)}
    parent = {body: body for body in bodies}

    def root(body: str) -> str:
        while parent[body] != body:
            body = parent[body]
        return body

    tree: list[tuple[str, str, str]] = []
    chords: list[tuple[str, str, str]] = []
    for factor_id, left, right in sorted(edges):
        left_root, right_root = root(left), root(right)
        if left_root == right_root:
            chords.append((factor_id, left, right))
        else:
            parent[right_root] = left_root
            tree.append((factor_id, left, right))
    if len(tree) != len(bodies) - 1 or len(chords) != len(edges) - len(bodies) + 1:
        raise ValueError("ratio graph must be connected")
    adjacency: dict[str, list[tuple[str, str, int]]] = {body: [] for body in bodies}
    for factor_id, left, right in tree:
        adjacency[left].append((right, factor_id, -1))
        adjacency[right].append((left, factor_id, 1))
    rows: dict[str, list[int]] = {bodies[0]: [0] * len(order)}
    queue = deque([bodies[0]])
    while queue:
        current = queue.popleft()
        for neighbor, factor_id, sign in sorted(adjacency[current]):
            if neighbor in rows:
                continue
            weights = rows[current].copy()
            weights[index[factor_id]] += sign
            rows[neighbor] = weights
            queue.append(neighbor)
    sensitivities = [
        [int(factor_id == chord_id) - rows[left][i] + rows[right][i]
         for i, factor_id in enumerate(order)]
        for chord_id, left, right in chords
    ]
    residuals = [math.fsum(weight * factor_values[factor_id]
                           for weight, factor_id in zip(sensitivity, order))
                 for sensitivity in sensitivities]
    if any(not math.isfinite(value) for value in residuals):
        raise ValueError("cycle closure residual exceeds numeric range")
    base = {
        "method": "JOINT_LOG_MASS_RATIO_CYCLE_CLOSURE_REFERENCE",
        "body_ids": bodies,
        "factor_order": order,
        "chord_factor_ids": [factor_id for factor_id, _, _ in chords],
        "closure_sensitivities": sensitivities,
        "closure_support_factor_ids": [factor_id for index, factor_id in enumerate(order)
                                       if any(row[index] for row in sensitivities)],
        "log_closure_residuals": residuals,
        "cycle_dimension": len(chords),
        "absolute_mass_status": "NOT_IDENTIFIABLE_COMMON_SCALE_GAUGE",
        "assumptions": ["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "CONNECTED_RATIO_MULTIGRAPH"],
        "physical_validation_status": "UNVERIFIED",
    }
    supported = _supported_covariance(joint_log_ratio_covariance, order, sensitivities)
    if supported is None:
        return {**base, "status": "INSUFFICIENT_COVARIANCE", "closure_covariance": None,
                "joint_quadratic_discrepancy": None,
                "reason": "COMPLETE_CLOSURE_SUPPORT_COVARIANCE_REQUIRED"}
    covariance, rank, support = supported
    dimension = len(chords)
    closure_covariance = [[0.0] * dimension for _ in range(dimension)]
    for left in range(dimension):
        for right in range(left, dimension):
            terms = [sensitivities[left][support[i]] * covariance[i][j] * sensitivities[right][support[j]]
                     for i in range(len(support)) for j in range(len(support))]
            if any(not math.isfinite(term) for term in terms):
                raise ValueError("cycle closure covariance exceeds numeric range")
            value = math.fsum(terms)
            if not math.isfinite(value):
                raise ValueError("cycle closure covariance exceeds numeric range")
            closure_covariance[left][right] = closure_covariance[right][left] = value
    scale = max(abs(value) for row in closure_covariance for value in row)
    tolerance = 64 * dimension * math.ulp(scale)
    cholesky = [[0.0] * dimension for _ in range(dimension)]
    for row in range(dimension):
        pivot = closure_covariance[row][row] - math.fsum(cholesky[row][column] ** 2 for column in range(row))
        if not math.isfinite(pivot):
            raise ValueError("cycle closure factorization exceeds numeric range")
        if pivot <= tolerance:
            nullspace = _exact_cycle_nullspace(covariance, sensitivities, support)
            projections: list[float] = []
            roundoff_bounds: list[float] = []
            for direction in nullspace:
                combined = [sum(direction[row] * sensitivities[row][column]
                                for row in range(dimension))
                            for column in range(len(order))]
                projection_terms = [float(weight) * factor_values[factor_id]
                                    for weight, factor_id in zip(combined, order)]
                projection = math.fsum(projection_terms)
                if not math.isfinite(projection):
                    raise ValueError("exact cycle subspace residual exceeds numeric range")
                magnitude = math.fsum(abs(term) for term in projection_terms)
                bound = 16 * len(order) * math.ulp(magnitude)
                projections.append(projection)
                roundoff_bounds.append(bound)
            conflict = any(abs(value) > bound for value, bound in zip(projections, roundoff_bounds))
            return {**base,
                    "status": "EXACT_CYCLE_SUBSPACE_CONFLICT" if conflict
                              else "JOINT_DIAGNOSTIC_WITHHELD_SINGULAR_OR_ILL_CONDITIONED",
                    "closure_support_covariance_rank": rank, "closure_covariance": closure_covariance,
                    "joint_quadratic_discrepancy": None,
                    "exact_cycle_nullity": len(nullspace),
                    "exact_cycle_null_directions": [[float(value) for value in direction]
                                                    for direction in nullspace],
                    "exact_cycle_null_projections": projections,
                    "exact_cycle_null_roundoff_bounds": roundoff_bounds,
                    "reason": "EXACT_CLOSURE_CONSTRAINT_VIOLATED" if conflict
                              else "CYCLE_COVARIANCE_NOT_STABLY_POSITIVE_DEFINITE"}
        cholesky[row][row] = math.sqrt(pivot)
        for below in range(row + 1, dimension):
            previous = math.fsum(cholesky[below][column] * cholesky[row][column]
                                 for column in range(row))
            cholesky[below][row] = (closure_covariance[below][row] - previous) / cholesky[row][row]
    whitened: list[float] = []
    for row in range(dimension):
        previous = math.fsum(cholesky[row][column] * whitened[column] for column in range(row))
        whitened.append((residuals[row] - previous) / cholesky[row][row])
    quadratic = math.fsum(value * value for value in whitened)
    if not math.isfinite(quadratic):
        raise ValueError("joint cycle discrepancy exceeds numeric range")
    return {**base, "status": "CONDITIONAL_GAUSSIAN_JOINT_CLOSURE_DIAGNOSTIC",
            "closure_support_covariance_rank": rank, "closure_covariance": closure_covariance,
            "joint_quadratic_discrepancy": quadratic,
            "quadratic_semantics": "GAUSSIAN_CONDITIONAL_NO_SELECTION_THRESHOLD"}


def diagnose_two_anchor_mass_tree(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    anchor_factors: Sequence[tuple[str, str, float]],
    factor_order: Sequence[str],
    joint_log_factor_covariance: Sequence[Sequence[float]] | None,
) -> dict:
    """Audit two absolute anchors against a ratio tree without fusing masses."""
    if not body_ids or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("body IDs must be unique nonempty strings")
    bodies = sorted(body_ids)
    if len(ratio_factors) != len(bodies) - 1 or len(anchor_factors) != 2:
        raise ValueError("one ratio tree and exactly two anchors are required")
    adjacency: dict[str, list[str]] = {body: [] for body in bodies}
    factor_ids: set[str] = set()
    validated_ratios: list[tuple[str, str, str, float]] = []
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_ids:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in adjacency or right not in adjacency or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        validated_ratios.append((factor_id, left, right, _positive_finite(ratio, "mass ratio")))
        factor_ids.add(factor_id)
        adjacency[left].append(right)
        adjacency[right].append(left)
    visited = {bodies[0]}
    queue = deque([bodies[0]])
    while queue:
        for neighbor in adjacency[queue.popleft()]:
            if neighbor not in visited:
                visited.add(neighbor)
                queue.append(neighbor)
    if len(visited) != len(bodies):
        raise ValueError("ratio graph must be a connected tree")
    unit_body = "__kg_reference__"
    while unit_body in adjacency:
        unit_body += "_"
    unit_edges: list[tuple[str, str, str, float]] = []
    anchor_ids: list[str] = []
    for factor_id, body, mass_kg in anchor_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_ids:
            raise ValueError("anchor factor IDs must be unique nonempty strings")
        if body not in adjacency:
            raise ValueError("anchor must name a known body")
        factor_ids.add(factor_id)
        anchor_ids.append(factor_id)
        unit_edges.append((factor_id, body, unit_body, _positive_finite(mass_kg, "anchor mass in kg")))
    closure = diagnose_single_cycle_ratio_closure(
        [*bodies, unit_body], [*validated_ratios, *unit_edges], factor_order,
        joint_log_factor_covariance,
    )
    return {
        **closure,
        "method": "TWO_ANCHOR_MASS_TREE_COMPATIBILITY_REFERENCE",
        "body_ids": bodies,
        "anchor_factor_ids": anchor_ids,
        "reference_mass_unit": "kg",
        "absolute_mass_status": "NOT_REPORTED_ANCHOR_COMPATIBILITY_ONLY",
        "assumptions": ["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "CONNECTED_RATIO_TREE",
                        "TWO_CALIBRATED_ANCHORS", "COMPLETE_JOINT_COVARIANCE_FOR_STATISTICAL_DIAGNOSTIC"],
    }


def evaluate_cross_component_mass_ratio(
    body_ids: Sequence[str],
    ratio_factors: Sequence[tuple[str, str, str, float]],
    anchor_factors: Sequence[tuple[str, str, float]],
    numerator: str,
    denominator: str,
    factor_order: Sequence[str],
    joint_log_factor_covariance: Sequence[Sequence[float | None]] | None,
) -> dict:
    """Query one ratio across separately anchored components of a forest."""
    if len(body_ids) < 2 or any(not isinstance(body, str) or not body for body in body_ids) or len(set(body_ids)) != len(body_ids):
        raise ValueError("at least two unique nonempty body IDs are required")
    bodies = sorted(body_ids)
    if numerator not in bodies or denominator not in bodies or numerator == denominator:
        raise ValueError("ratio target requires two distinct known bodies")
    adjacency: dict[str, list[tuple[str, str, int]]] = {body: [] for body in bodies}
    parent = {body: body for body in bodies}

    def root(body: str) -> str:
        while parent[body] != body:
            body = parent[body]
        return body

    factor_values: dict[str, float] = {}
    for factor_id, left, right, ratio in ratio_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_values:
            raise ValueError("factor IDs must be unique nonempty strings")
        if left not in adjacency or right not in adjacency or left == right:
            raise ValueError("ratio endpoints must be distinct known bodies")
        left_root, right_root = root(left), root(right)
        if left_root == right_root:
            raise ValueError("ratio graph must be an acyclic forest")
        parent[right_root] = left_root
        factor_values[factor_id] = math.log(_positive_finite(ratio, "mass ratio"))
        adjacency[left].append((right, factor_id, -1))
        adjacency[right].append((left, factor_id, 1))
    if root(numerator) == root(denominator):
        raise ValueError("cross-component query requires distinct ratio components")
    component_anchors: dict[str, list[tuple[str, str]]] = {}
    for factor_id, body, mass_kg in anchor_factors:
        if not isinstance(factor_id, str) or not factor_id or factor_id in factor_values:
            raise ValueError("factor IDs must be unique nonempty strings")
        if body not in adjacency:
            raise ValueError("anchor must name a known body")
        factor_values[factor_id] = math.log(_positive_finite(mass_kg, "anchor mass in kg"))
        component_anchors.setdefault(root(body), []).append((factor_id, body))
    if (len(factor_order) != len(factor_values)
            or any(not isinstance(factor_id, str) or not factor_id for factor_id in factor_order)
            or len(set(factor_order)) != len(factor_order)
            or set(factor_order) != set(factor_values)):
        raise ValueError("factor order must exactly name every ratio and anchor factor")
    order = list(factor_order)
    base = {
        "method": "CROSS_COMPONENT_ANCHORED_LOG_MASS_RATIO_REFERENCE",
        "numerator_body_id": numerator,
        "denominator_body_id": denominator,
        "factor_order": order,
        "physical_validation_status": "UNVERIFIED",
        "assumptions": ["FIXED_IDENTITY_AND_CONTACT_TOPOLOGY", "ACYCLIC_RATIO_FOREST",
                        "ONE_CALIBRATED_ANCHOR_PER_TARGET_COMPONENT"],
    }
    selected = [component_anchors.get(root(body), []) for body in (numerator, denominator)]
    if any(len(anchors) != 1 for anchors in selected):
        missing = any(not anchors for anchors in selected)
        return {**base,
                "identifiability_status": "NOT_IDENTIFIABLE" if missing else "MODEL_AMBIGUOUS",
                "reason": "INDEPENDENT_UNANCHORED_COMPONENT_SCALE" if missing
                          else "MULTIPLE_ANCHORS_REQUIRE_COMPATIBILITY_AUDIT",
                "log_ratio_mean": None, "ratio_median": None,
                "ratio_95_interval": None, "uncertainty_status": "NOT_COMPUTED"}
    index = {factor_id: position for position, factor_id in enumerate(order)}

    def body_sensitivity(anchor: tuple[str, str], target: str) -> list[int]:
        anchor_id, anchor_body = anchor
        rows = {anchor_body: [int(factor_id == anchor_id) for factor_id in order]}
        queue = deque([anchor_body])
        while queue:
            current = queue.popleft()
            for neighbor, factor_id, sign in sorted(adjacency[current]):
                if neighbor in rows:
                    continue
                weights = rows[current].copy()
                weights[index[factor_id]] += sign
                rows[neighbor] = weights
                queue.append(neighbor)
        return rows[target]

    left_row = body_sensitivity(selected[0][0], numerator)
    right_row = body_sensitivity(selected[1][0], denominator)
    sensitivity = [left - right for left, right in zip(left_row, right_row)]
    log_ratio = math.fsum(weight * factor_values[factor_id]
                          for weight, factor_id in zip(sensitivity, order))
    if not math.isfinite(log_ratio):
        raise ValueError("cross-component log ratio exceeds numeric range")
    result = {**base,
              "identifiability_status": "IDENTIFIABLE_CROSS_COMPONENT_RATIO",
              "selected_anchor_factor_ids": [selected[0][0][0], selected[1][0][0]],
              "factor_to_log_ratio_sensitivity": sensitivity,
              "target_support_factor_ids": [factor_id for factor_id, weight in zip(order, sensitivity) if weight],
              "log_ratio_mean": log_ratio,
              "ratio_median": _exp_or_none(log_ratio)}
    supported = _supported_covariance(joint_log_factor_covariance, order, [sensitivity])
    if supported is None:
        return {**result, "uncertainty_status": "INSUFFICIENT_COVARIANCE",
                "log_ratio_variance": None, "ratio_95_interval": None,
                "reason": "COMPLETE_TARGET_SUPPORT_COVARIANCE_REQUIRED"}
    covariance, rank, support = supported
    terms = [sensitivity[support[i]] * covariance[i][j] * sensitivity[support[j]]
             for i in range(len(support)) for j in range(len(support))]
    if any(not math.isfinite(term) for term in terms):
        raise ValueError("cross-component ratio covariance exceeds numeric range")
    variance = math.fsum(terms)
    if not math.isfinite(variance):
        raise ValueError("cross-component ratio covariance exceeds numeric range")
    if variance < 0.0:
        tolerance = 8 * len(terms) * math.ulp(max(map(abs, terms), default=0.0))
        if -variance > tolerance:
            raise ValueError("cross-component ratio variance is negative")
        variance = 0.0
    half_width = NormalDist().inv_cdf(0.975) * math.sqrt(variance)
    return {**result, "uncertainty_status": "CONDITIONAL_GAUSSIAN_ANALYTIC",
            "target_support_covariance_rank": rank, "log_ratio_variance": variance,
            "ratio_95_interval": (_exp_or_none(log_ratio - half_width), _exp_or_none(log_ratio + half_width)),
            "interval_semantics": "EQUAL_TAILED_95_PERCENT_CONDITIONAL_LOGNORMAL"}
