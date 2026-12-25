"""Necessary continuous event-time support from all four-sample subsets."""

from __future__ import annotations

from collections import Counter
from collections.abc import Sequence
from fractions import Fraction
from itertools import combinations
from math import comb

from simulation.bounded_event_time_support_reference import (
    audit_bounded_affine_event_time,
)
from simulation.continuous_event_velocity_interval_reference import (
    MetricPositionIntervalSample,
)
from simulation.planar_group_interval_reference import _interval
from simulation.shared_mass_contact_linear_reference import (
    _POSITIVE_FEASIBILITY_INEQUALITY_CAP, _contradictory_constant,
    _eliminate_last_variable, _exact_finite,
)


def audit_multisample_affine_event_time_outer(
    body_id: str,
    pre_samples: Sequence[MetricPositionIntervalSample],
    post_samples: Sequence[MetricPositionIntervalSample],
    search_interval_seconds: tuple[float, float],
    metric_position_support_declared: bool,
    exact_timestamps_declared: bool,
    joint_rectangular_position_support_declared: bool = False,
    max_pair_subsets: int = 256,
    max_affine_elimination_inequalities: int = _POSITIVE_FEASIBILITY_INEQUALITY_CAP,
) -> dict:
    """Intersect necessary pairwise timing supports, with no exactness upgrade."""
    if not isinstance(body_id, str) or not body_id:
        raise ValueError("body ID must be a nonempty anonymous identity")
    for name, value in (
        ("metric position support", metric_position_support_declared),
        ("exact timestamps", exact_timestamps_declared),
        ("joint position rectangle", joint_rectangular_position_support_declared),
    ):
        if not isinstance(value, bool):
            raise ValueError(f"{name} declaration must be boolean")
    if isinstance(max_pair_subsets, bool) or not isinstance(max_pair_subsets, int) or max_pair_subsets < 1:
        raise ValueError("subset resource cap must be a positive integer")
    if (isinstance(max_affine_elimination_inequalities, bool)
            or not isinstance(max_affine_elimination_inequalities, int)
            or max_affine_elimination_inequalities < 1):
        raise ValueError("affine elimination cap must be a positive integer")
    if (not isinstance(search_interval_seconds, (tuple, list))
            or len(search_interval_seconds) != 2):
        raise ValueError("search interval requires two finite times")
    window = tuple(_exact_finite(value, "search interval time seconds")
                   for value in search_interval_seconds)
    if window[0] >= window[1]:
        raise ValueError("search interval must have positive width")
    if any(not isinstance(side, (tuple, list))
           for side in (pre_samples, post_samples)):
        raise ValueError("pre/post observations must be sequences")
    seen = set()
    ordered = {}
    declared_samples = {}
    for side, samples in (("pre", pre_samples), ("post", post_samples)):
        pairs = []
        for sample in samples:
            if not isinstance(sample, MetricPositionIntervalSample):
                raise ValueError("samples must use MetricPositionIntervalSample")
            if (not isinstance(sample.sample_id, str) or not sample.sample_id
                    or sample.sample_id in seen):
                raise ValueError("sample IDs must be unique nonempty strings")
            seen.add(sample.sample_id)
            time = _exact_finite(sample.time_seconds, "sample time seconds")
            if (side == "pre" and time >= window[0]
                    or side == "post" and time <= window[1]):
                raise ValueError("samples must lie strictly outside the search window")
            if (not isinstance(sample.position_interval_m, (tuple, list))
                    or len(sample.position_interval_m) != 2):
                raise ValueError("sample requires metric x/y position intervals")
            intervals = []
            for component in sample.position_interval_m:
                lower, upper = _interval(component, "metric position interval")
                if lower is None or upper is None:
                    raise ValueError("metric position intervals require finite endpoints")
                intervals.append((lower, upper))
            declared_samples[sample.sample_id] = {
                "side": side,
                "time_seconds": str(time),
                "position_interval_m": [[str(value) for value in pair]
                                        for pair in intervals],
            }
            pairs.append((time, sample.sample_id, sample))
        ordered[side] = [row[2] for row in sorted(pairs)]
    pair_counts = {}
    for side in ("pre", "post"):
        times = Counter(sample.time_seconds for sample in ordered[side])
        size = len(ordered[side])
        pair_counts[side] = (comb(size, 2) - sum(comb(multiplicity, 2)
                                                for multiplicity in times.values())
                             if size >= 2 else 0)
    count = pair_counts["pre"] * pair_counts["post"]
    result = {
        "method": "MULTISAMPLE_AFFINE_EVENT_TIME_OUTER_REFERENCE",
        "body_id": body_id,
        "search_interval_exact_seconds": [str(value) for value in window],
        "pre_sample_order": [sample.sample_id for sample in ordered["pre"]],
        "post_sample_order": [sample.sample_id for sample in ordered["post"]],
        "declared_samples_exact": {
            name: declared_samples[name] for name in sorted(declared_samples)},
        "metric_position_support_declared": metric_position_support_declared,
        "exact_timestamps_declared": exact_timestamps_declared,
        "joint_rectangular_position_support_declared":
            joint_rectangular_position_support_declared,
        "pair_subset_count": count,
        "pair_subset_resource_cap": max_pair_subsets,
        "affine_elimination_inequality_cap": max_affine_elimination_inequalities,
        "global_affine_segment_feasibility_by_axis": {},
        "global_affine_constraint_provenance": [],
        "pair_subset_results": {},
        "conflicting_pair_subset_ids": [],
        "status": None,
        "event_time_outer_support_exact_seconds": None,
        "event_time_identified_exact_seconds": None,
        "assumptions": ["EVERY_FULL_AFFINE_TRAJECTORY_FITS_EVERY_FOUR_SAMPLE_SUBSET",
                        "PAIRWISE_INTERSECTION_IS_NECESSARY_NOT_SUFFICIENT",
                        "EXACT_TIMESTAMPS_AND_METRIC_POSITION_INTERVALS",
                        "NO_PHYSICAL_CONTACT_DETECTION_CLAIM"],
        "uncertainty_status": "OUTER_SUPPORT_ONLY_NO_MEASUREMENT_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
    if not metric_position_support_declared:
        result["status"] = "WITHHELD_METRIC_POSITION_SUPPORT_UNDECLARED"
        return result
    if not exact_timestamps_declared:
        result["status"] = "WITHHELD_EXACT_TIMESTAMPS_UNDECLARED"
        return result
    if count == 0:
        result["status"] = "INSUFFICIENT_TWO_SAMPLES_PER_SIDE"
        return result
    if count > max_pair_subsets:
        result["status"] = "WITHHELD_SUBSET_RESOURCE_LIMIT"
        return result
    for side in ("pre", "post"):
        result["global_affine_segment_feasibility_by_axis"][side] = {}
        for axis_index, axis in enumerate("xy"):
            halfspaces: dict[tuple[Fraction, ...], bool] = {}
            for sample in ordered[side]:
                time = _exact_finite(sample.time_seconds, "sample time seconds")
                lower, upper = _interval(sample.position_interval_m[axis_index],
                                         "metric position interval")
                for label, row in (("lower", (-lower, Fraction(1), time)),
                                   ("upper", (upper, Fraction(-1), -time))):
                    halfspaces[row] = False
                    result["global_affine_constraint_provenance"].append({
                        "source_id": f"{sample.sample_id}:{axis}:{label}",
                        "side": side,
                        "coefficients_exact": [str(value) for value in row],
                    })
            reduced = halfspaces
            feasibility = "FEASIBLE"
            for column in (2, 1):
                outcome, reduced = _eliminate_last_variable(
                    reduced, column, max_affine_elimination_inequalities)
                if outcome != "OK":
                    feasibility = ("MODEL_CONFLICT_INFEASIBLE_AFFINE_SEGMENT"
                                   if outcome == "INFEASIBLE" else
                                   "WITHHELD_RESOURCE_LIMIT")
                    break
            if (feasibility == "FEASIBLE" and any(
                    _contradictory_constant(row, strict)
                    for row, strict in reduced.items())):
                feasibility = "MODEL_CONFLICT_INFEASIBLE_AFFINE_SEGMENT"
            result["global_affine_segment_feasibility_by_axis"][side][axis] = feasibility
    segment_statuses = [status for side in result[
        "global_affine_segment_feasibility_by_axis"].values()
        for status in side.values()]
    if "MODEL_CONFLICT_INFEASIBLE_AFFINE_SEGMENT" in segment_statuses:
        result["status"] = "MODEL_CONFLICT_GLOBAL_AFFINE_SEGMENT"
        return result
    if "WITHHELD_RESOURCE_LIMIT" in segment_statuses:
        result["status"] = "WITHHELD_GLOBAL_AFFINE_FEASIBILITY_RESOURCE_LIMIT"
        return result
    valid_pairs = {
        side: [pair for pair in combinations(ordered[side], 2)
               if pair[0].time_seconds != pair[1].time_seconds]
        for side in ("pre", "post")}
    support = window
    for pre_pair in valid_pairs["pre"]:
        for post_pair in valid_pairs["post"]:
            subset_id = (f"pre:{pre_pair[0].sample_id}|{pre_pair[1].sample_id}"
                         f";post:{post_pair[0].sample_id}|{post_pair[1].sample_id}")
            subset = audit_bounded_affine_event_time(
                body_id, pre_pair, post_pair, search_interval_seconds,
                True, True, joint_rectangular_position_support_declared)
            result["pair_subset_results"][subset_id] = subset
            if subset["status"].startswith("MODEL_CONFLICT_"):
                result["conflicting_pair_subset_ids"].append(subset_id)
                continue
            low, high = (Fraction(value) for value in
                         subset["event_time_support_exact_seconds"])
            support = (max(support[0], low), min(support[1], high))
    if result["conflicting_pair_subset_ids"]:
        result["status"] = "MODEL_CONFLICT_FOUR_SAMPLE_SUBSET"
    elif support[0] > support[1]:
        result["status"] = "MODEL_CONFLICT_PAIRWISE_TIME_INTERSECTION"
    else:
        result["event_time_outer_support_exact_seconds"] = [str(value)
                                                              for value in support]
        result["status"] = "OUTER_TIME_SUPPORT_PAIRWISE_NECESSARY_ONLY"
        if (len(ordered["pre"]) == len(ordered["post"]) == 2
                and joint_rectangular_position_support_declared):
            result["status"] = result["pair_subset_results"][next(iter(
                result["pair_subset_results"]))]["status"]
            if result["status"] == "IDENTIFIABLE_CONDITIONAL_CONTINUOUS_EVENT_TIME":
                result["event_time_identified_exact_seconds"] = str(support[0])
    return result
