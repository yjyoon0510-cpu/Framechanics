"""Exact synthetic log-mass graph reference; independent of Android production.

Ratio and anchor factors are ideal equations on one fixed body/model topology.
Numerical consistency here is not a noisy-data acceptance test or uncertainty
calibration. Conflicting factors are retained as conflicts, never averaged.
"""

from __future__ import annotations

import math
import sys
from collections import deque
from collections.abc import Sequence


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


def _exp_if_representable(log_value: float) -> float | None:
    if log_value > math.log(sys.float_info.max):
        return None
    result = math.exp(log_value)
    return result if math.isfinite(result) and result > 0.0 else None


def _same_log_value(left: float, right: float, body_count: int, operation_scale: float) -> bool:
    # Permit accumulated double-precision log/add roundoff, not measurement error.
    return abs(left - right) <= 8 * body_count * math.ulp(max(abs(left), abs(right), operation_scale))


def analyze_mass_graph(
    body_ids: Sequence[str],
    ratios: Sequence[tuple[str, str, float]],
    anchors_kg: Sequence[tuple[str, float]],
) -> dict:
    """Analyze exact mass-ratio constraints, component gauges, and conflicts.

    Each ratio tuple (a, b, r) means m_a / m_b = r. Each anchor is an
    independently calibrated mass in kg. Cycle/anchor consistency allows only
    accumulated floating-point roundoff, not measurement error.
    """
    if not body_ids or any(not isinstance(body, str) or not body for body in body_ids):
        raise ValueError("body IDs must be nonempty strings")
    if len(set(body_ids)) != len(body_ids):
        raise ValueError("body IDs must be unique")
    bodies = sorted(body_ids)
    adjacency: dict[str, list[tuple[str, float]]] = {body: [] for body in bodies}
    anchored: dict[str, list[float]] = {body: [] for body in bodies}
    for left, right, ratio in ratios:
        if left not in adjacency or right not in adjacency or left == right:
            raise ValueError("ratio endpoints must name distinct known bodies")
        log_ratio = math.log(_positive_finite(ratio, "mass ratio"))
        adjacency[left].append((right, -log_ratio))
        adjacency[right].append((left, log_ratio))
    for body, mass_kg in anchors_kg:
        if body not in anchored:
            raise ValueError("anchor must name a known body")
        anchored[body].append(math.log(_positive_finite(mass_kg, "mass anchor in kg")))

    components: list[dict] = []
    unseen = set(bodies)
    while unseen:
        reference = min(unseen)
        potential = {reference: 0.0}
        path_magnitude = {reference: 0.0}
        queue = deque([reference])
        ratio_conflict = False
        while queue:
            current = queue.popleft()
            for neighbor, delta in sorted(adjacency[current]):
                predicted = potential[current] + delta
                predicted_magnitude = path_magnitude[current] + abs(delta)
                if neighbor not in potential:
                    potential[neighbor] = predicted
                    path_magnitude[neighbor] = predicted_magnitude
                    queue.append(neighbor)
                elif not _same_log_value(potential[neighbor], predicted, len(bodies),
                                         max(path_magnitude[neighbor], predicted_magnitude)):
                    ratio_conflict = True
        component_bodies = sorted(potential)
        unseen.difference_update(component_bodies)
        anchor_scales = [(log_mass - potential[body], abs(log_mass) + path_magnitude[body])
                         for body in component_bodies for log_mass in anchored[body]]
        anchor_conflict = bool(anchor_scales) and any(
            not _same_log_value(scale, anchor_scales[0][0], len(bodies),
                                max(magnitude, anchor_scales[0][1]))
            for scale, magnitude in anchor_scales[1:]
        )
        conflict = ratio_conflict or anchor_conflict
        status = "FACTOR_CONFLICT" if conflict else "ABSOLUTE_IDENTIFIABLE" if anchor_scales else "RATIO_ONLY" if len(component_bodies) > 1 else "NOT_IDENTIFIABLE"
        absolute_logs = {body: potential[body] + anchor_scales[0][0] for body in component_bodies} if anchor_scales and not conflict else {}
        absolute_masses = {body: _exp_if_representable(value) for body, value in absolute_logs.items()}
        components.append({
            "reference_body_id": reference,
            "body_ids": component_bodies,
            "status": status,
            "structural_scale_nullity": 0 if anchor_scales else 1,
            "ratio_cycle_conflict": ratio_conflict,
            "anchor_conflict": anchor_conflict,
            "relative_log_mass_to_reference": dict(sorted(potential.items())) if not conflict and len(component_bodies) > 1 else {},
            "absolute_log_mass_kg": absolute_logs,
            "absolute_mass_kg": absolute_masses,
            "mass_out_of_numeric_range_body_ids": sorted(body for body, mass in absolute_masses.items() if mass is None),
        })
    has_conflict = any(component["status"] == "FACTOR_CONFLICT" for component in components)
    gauges = sum(component["structural_scale_nullity"] for component in components)
    status = (
        "FACTOR_CONFLICT" if has_conflict
        else "ABSOLUTE_IDENTIFIABLE" if gauges == 0
        else "PARTIALLY_IDENTIFIABLE" if any(component["status"] == "ABSOLUTE_IDENTIFIABLE" for component in components)
        else "RATIO_ONLY" if any(component["status"] == "RATIO_ONLY" for component in components)
        else "NOT_IDENTIFIABLE"
    )
    return {
        "method": "EXACT_SYNTHETIC_LOG_MASS_GRAPH",
        "status": status,
        "structural_scale_nullity": gauges,
        "components": components,
        "uncertainty_status": "NOT_MODELED_EXACT_SYNTHETIC_FACTORS",
        "physical_validation_status": "UNVERIFIED",
    }


def evaluate_mass_ratio_target(analysis: dict, numerator: str, denominator: str) -> dict:
    """Audit one ordered ratio target against every exact component-scale gauge."""
    if analysis.get("method") != "EXACT_SYNTHETIC_LOG_MASS_GRAPH":
        raise ValueError("unsupported mass-graph analysis")
    if not isinstance(numerator, str) or not isinstance(denominator, str) or numerator == denominator:
        raise ValueError("ratio target requires two distinct body IDs")
    components = {body: component for component in analysis["components"] for body in component["body_ids"]}
    if numerator not in components or denominator not in components:
        raise ValueError("ratio target names an unknown body")
    left = components[numerator]
    right = components[denominator]
    result = {
        "numerator_body_id": numerator,
        "denominator_body_id": denominator,
        "status": "NOT_IDENTIFIABLE",
        "log_ratio": None,
        "ratio": None,
        "ratio_numeric_status": "NOT_COMPUTED",
        "reason": "INDEPENDENT_UNANCHORED_COMPONENT_SCALE",
        "uncertainty_status": analysis["uncertainty_status"],
        "physical_validation_status": analysis["physical_validation_status"],
    }
    if left["status"] == "FACTOR_CONFLICT" or right["status"] == "FACTOR_CONFLICT":
        result.update({"status":"FACTOR_CONFLICT", "reason":"PARTICIPATING_COMPONENT_FACTOR_CONFLICT"})
        return result
    if left is right:
        potentials = left["relative_log_mass_to_reference"]
        log_ratio = potentials[numerator] - potentials[denominator]
    elif left["status"] == "ABSOLUTE_IDENTIFIABLE" and right["status"] == "ABSOLUTE_IDENTIFIABLE":
        log_ratio = left["absolute_log_mass_kg"][numerator] - right["absolute_log_mass_kg"][denominator]
    else:
        return result
    ratio = _exp_if_representable(log_ratio)
    result.update({
        "status":"IDENTIFIABLE_EXACT_MODEL",
        "log_ratio":log_ratio,
        "ratio":ratio,
        "ratio_numeric_status":"REPRESENTABLE" if ratio is not None else "OUT_OF_FLOAT_RANGE",
        "reason":"GAUGE_INVARIANT_TARGET" if left is right else "SEPARATELY_ANCHORED_COMPONENTS",
    })
    return result
