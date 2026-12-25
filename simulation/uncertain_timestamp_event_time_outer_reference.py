"""Sound outer contact-time cells from uncertain sample timestamps."""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass
from fractions import Fraction
from collections.abc import Sequence

from simulation.planar_group_interval_reference import _interval
from simulation.planar_group_velocity_interval_reference import _velocity_interval


@dataclass(frozen=True)
class TimedMetricPositionIntervalSample:
    sample_id: str
    time_interval_seconds: tuple[float, float]
    position_interval_m: tuple[tuple[float, float], tuple[float, float]]


def _add(a: tuple[Fraction, Fraction],
         b: tuple[Fraction, Fraction]) -> tuple[Fraction, Fraction]:
    return a[0] + b[0], a[1] + b[1]


def _subtract(a: tuple[Fraction, Fraction],
              b: tuple[Fraction, Fraction]) -> tuple[Fraction, Fraction]:
    return a[0] - b[1], a[1] - b[0]


def _multiply(a: tuple[Fraction, Fraction],
              b: tuple[Fraction, Fraction]) -> tuple[Fraction, Fraction]:
    products = [left * right for left in a for right in b]
    return min(products), max(products)


def _divide_positive(a: tuple[Fraction, Fraction],
                     b: tuple[Fraction, Fraction]) -> tuple[Fraction, Fraction]:
    if b[0] <= 0:
        raise AssertionError("timestamp interval denominator must be positive")
    return _multiply(a, (Fraction(1) / b[1], Fraction(1) / b[0]))


def audit_uncertain_timestamp_event_time_outer(
    body_id: str,
    pre_samples: Sequence[TimedMetricPositionIntervalSample],
    post_samples: Sequence[TimedMetricPositionIntervalSample],
    search_interval_seconds: tuple[float, float],
    metric_position_support_declared: bool,
    timestamp_interval_support_declared: bool,
    max_partition_depth: int = 6,
    max_evaluated_cells: int = 256,
) -> dict:
    """Prune only contact-time cells impossible under interval extrapolation."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    for name, value in (("metric position", metric_position_support_declared),
                        ("timestamp interval", timestamp_interval_support_declared)):
        if not isinstance(value, bool):
            raise ValueError(f"{name} declaration must be boolean")
    if (isinstance(max_partition_depth, bool) or not isinstance(max_partition_depth, int)
            or max_partition_depth < 0):
        raise ValueError("partition depth must be a nonnegative integer")
    if (isinstance(max_evaluated_cells, bool) or not isinstance(max_evaluated_cells, int)
            or max_evaluated_cells < 1):
        raise ValueError("evaluated-cell cap must be a positive integer")
    window = _velocity_interval(search_interval_seconds, "contact search interval seconds")
    if window[0] >= window[1]:
        raise ValueError("contact search interval must have positive width")
    if any(not isinstance(side, (tuple, list))
           for side in (pre_samples, post_samples)):
        raise ValueError("pre/post samples must be sequences")
    observed = {}
    side_order = {}
    for side, samples in (("pre", pre_samples), ("post", post_samples)):
        names = []
        for sample in samples:
            if not isinstance(sample, TimedMetricPositionIntervalSample):
                raise ValueError("samples must use timestamp-interval position records")
            if (not isinstance(sample.sample_id, str) or not sample.sample_id
                    or sample.sample_id in observed):
                raise ValueError("sample IDs must be unique nonempty strings")
            time = _velocity_interval(sample.time_interval_seconds,
                                      "sample timestamp interval seconds")
            if (not isinstance(sample.position_interval_m, (tuple, list))
                    or len(sample.position_interval_m) != 2):
                raise ValueError("sample requires metric x/y position intervals")
            positions = []
            for component in sample.position_interval_m:
                lower, upper = _interval(component, "metric position interval")
                if lower is None or upper is None:
                    raise ValueError("metric position intervals require finite endpoints")
                positions.append((lower, upper))
            observed[sample.sample_id] = (side, time, tuple(positions))
            names.append(sample.sample_id)
        side_order[side] = sorted(names, key=lambda name: (
            observed[name][1][0], observed[name][1][1], name))
    result = {
        "method": "UNCERTAIN_TIMESTAMP_AFFINE_EVENT_TIME_OUTER_REFERENCE",
        "body_id": body_id,
        "search_interval_exact_seconds": [str(value) for value in window],
        "pre_sample_order": side_order["pre"],
        "post_sample_order": side_order["post"],
        "declared_samples_exact": {
            name: {"side": observed[name][0],
                   "time_interval_seconds": [str(value) for value in observed[name][1]],
                   "position_interval_m": [[str(value) for value in pair]
                                           for pair in observed[name][2]]}
            for name in sorted(observed)},
        "metric_position_support_declared": metric_position_support_declared,
        "timestamp_interval_support_declared": timestamp_interval_support_declared,
        "max_partition_depth": max_partition_depth,
        "max_evaluated_cells": max_evaluated_cells,
        "evaluated_cell_records": [],
        "outer_surviving_cells_exact_seconds": None,
        "outer_contact_time_hull_exact_seconds": None,
        "marginal_velocity_bounds_exact_mps": None,
        "status": None,
        "assumptions": ["TWO_STRICTLY_ORDERED_SAMPLES_ON_EACH_SIDE",
                        "AFFINE_POSITION_IN_PHYSICAL_TIME_PER_SIDE",
                        "CONTINUOUS_POSITION_AT_CONTACT",
                        "INTERVAL_ARITHMETIC_PRUNING_ONLY",
                        "NO_CONTACT_DETECTION_OR_COVERAGE_CLAIM"],
        "uncertainty_status": "OUTER_SUPPORT_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
    if not metric_position_support_declared:
        result["status"] = "WITHHELD_METRIC_POSITION_SUPPORT_UNDECLARED"
        return result
    if not timestamp_interval_support_declared:
        result["status"] = "WITHHELD_TIMESTAMP_INTERVAL_SUPPORT_UNDECLARED"
        return result
    if len(side_order["pre"]) != 2 or len(side_order["post"]) != 2:
        result["status"] = "INSUFFICIENT_OR_UNSUPPORTED_FOUR_SAMPLE_DESIGN"
        return result
    pre0, pre1 = (observed[name] for name in side_order["pre"])
    post0, post1 = (observed[name] for name in side_order["post"])
    if (not pre0[1][1] < pre1[1][0]
            or not pre1[1][1] < window[0]
            or not window[1] < post0[1][0]
            or not post0[1][1] < post1[1][0]):
        result["status"] = "WITHHELD_TIMESTAMP_PHASE_ORDER_UNRESOLVED"
        return result

    def position_outer(cell: tuple[Fraction, Fraction],
                       first: tuple, second: tuple, axis: int
                       ) -> tuple[Fraction, Fraction]:
        time0, position0 = first[1], first[2][axis]
        time1, position1 = second[1], second[2][axis]
        ratio = _divide_positive(_subtract(cell, time0),
                                 _subtract(time1, time0))
        return _add(position0, _multiply(ratio,
                                         _subtract(position1, position0)))

    queue = deque([(window, 0)])
    survivors = []
    while queue:
        if len(result["evaluated_cell_records"]) >= max_evaluated_cells:
            result["status"] = "WITHHELD_EVENT_TIME_PARTITION_RESOURCE_LIMIT"
            return result
        cell, depth = queue.popleft()
        compatible = True
        for axis in range(2):
            before = position_outer(cell, pre0, pre1, axis)
            after = position_outer(cell, post0, post1, axis)
            if before[1] < after[0] or after[1] < before[0]:
                compatible = False
                break
        result["evaluated_cell_records"].append({
            "cell_exact_seconds": [str(value) for value in cell],
            "depth": depth,
            "status": ("NOT_PRUNED_OUTER_POSSIBILITY" if compatible
                       else "PRUNED_BY_DISJOINT_POSITION_SUPPORT"),
        })
        if not compatible:
            continue
        if depth == max_partition_depth:
            survivors.append(cell)
        else:
            midpoint = (cell[0] + cell[1]) / 2
            queue.append(((cell[0], midpoint), depth + 1))
            queue.append(((midpoint, cell[1]), depth + 1))
    if not survivors:
        result["status"] = "MODEL_CONFLICT_NO_CONTACT_TIME_CELL_SURVIVES"
        result["outer_surviving_cells_exact_seconds"] = []
        return result
    result["outer_surviving_cells_exact_seconds"] = [
        [str(value) for value in cell] for cell in survivors]
    result["outer_contact_time_hull_exact_seconds"] = [
        str(min(cell[0] for cell in survivors)),
        str(max(cell[1] for cell in survivors))]
    velocity_bounds = {}
    for axis, axis_index in (("x", 0), ("y", 1)):
        pre_slope = _divide_positive(
            _subtract(pre1[2][axis_index], pre0[2][axis_index]),
            _subtract(pre1[1], pre0[1]))
        post_slope = _divide_positive(
            _subtract(post1[2][axis_index], post0[2][axis_index]),
            _subtract(post1[1], post0[1]))
        jump = _subtract(post_slope, pre_slope)
        velocity_bounds[axis] = {
            "pre_outer_interval_exact_mps": [str(value) for value in pre_slope],
            "post_outer_interval_exact_mps": [str(value) for value in post_slope],
            "jump_outer_interval_exact_mps": [str(value) for value in jump],
            "source_sample_ids": [*side_order["pre"], *side_order["post"]],
        }
    result["marginal_velocity_bounds_exact_mps"] = velocity_bounds
    result["status"] = "OUTER_CONTACT_TIME_SUPPORT_UNCERTAIN_TIMESTAMPS"
    return result
