"""Conservative event ordering from conditional and outer time supports."""

from __future__ import annotations

from collections.abc import Mapping
from dataclasses import dataclass
from fractions import Fraction
from itertools import combinations
import json

from simulation.planar_group_velocity_interval_reference import _velocity_interval


_ADMITTED = {
    "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "BOUNDED_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED",
}


@dataclass(frozen=True)
class CalibratedClockOffsetInterval:
    interval_seconds: tuple[float, float]
    calibrated_relation_declared: bool


@dataclass(frozen=True)
class CalibratedClockAffineInterval:
    rate_interval: tuple[float, float]
    offset_interval_seconds: tuple[float, float]
    calibrated_relation_declared: bool


def audit_event_time_partial_order(
    event_time_results: Mapping[str, dict],
    clock_domain_by_event: Mapping[str, str] | None = None,
    reference_clock_domain_id: str | None = None,
    clock_offset_to_reference_by_domain: Mapping[
        str, CalibratedClockOffsetInterval] | None = None,
    clock_affine_to_reference_by_domain: Mapping[
        str, CalibratedClockAffineInterval] | None = None,
) -> dict:
    """Report strict pairwise precedence only when supports separate."""
    if not isinstance(event_time_results, Mapping) or not event_time_results:
        raise ValueError("at least one event time result is required")
    events = sorted(event_time_results)
    if any(not isinstance(event_id, str) or not event_id for event_id in events):
        raise ValueError("event IDs must be nonempty strings")
    clocks = {} if clock_domain_by_event is None else clock_domain_by_event
    if not isinstance(clocks, Mapping) or not set(clocks).issubset(events):
        raise ValueError("clock domains must name known events")
    if any(not isinstance(domain, str) or not domain
           for domain in clocks.values()):
        raise ValueError("clock domain IDs must be nonempty strings")
    if reference_clock_domain_id is not None and (
            not isinstance(reference_clock_domain_id, str)
            or not reference_clock_domain_id):
        raise ValueError("reference clock domain ID must be nonempty")
    offset_input = ({} if clock_offset_to_reference_by_domain is None else
                    clock_offset_to_reference_by_domain)
    affine_input = ({} if clock_affine_to_reference_by_domain is None else
                    clock_affine_to_reference_by_domain)
    if not isinstance(offset_input, Mapping):
        raise ValueError("clock offset records must be a mapping")
    if not isinstance(affine_input, Mapping):
        raise ValueError("clock affine records must be a mapping")
    domains_with_maps = set(offset_input) | set(affine_input)
    if (domains_with_maps and reference_clock_domain_id is None
            or not domains_with_maps.issubset(set(clocks.values()))):
        raise ValueError("clock maps require a reference and known domains")
    if (reference_clock_domain_id in domains_with_maps
            or set(offset_input) & set(affine_input)):
        raise ValueError("reference or duplicate clock maps are not admitted")
    offsets = {}
    for domain in sorted(offset_input):
        record = offset_input[domain]
        if (not isinstance(record, CalibratedClockOffsetInterval)
                or not isinstance(record.calibrated_relation_declared, bool)):
            raise ValueError("clock offsets require typed calibration declarations")
        offsets[domain] = (_velocity_interval(record.interval_seconds,
                                             "clock offset seconds"),
                           record.calibrated_relation_declared)
    affine = {}
    for domain in sorted(affine_input):
        record = affine_input[domain]
        if (not isinstance(record, CalibratedClockAffineInterval)
                or not isinstance(record.calibrated_relation_declared, bool)):
            raise ValueError("affine clock maps require typed calibration declarations")
        rate = _velocity_interval(record.rate_interval, "clock rate")
        if rate[0] <= 0:
            raise ValueError("clock rate support must be strictly positive")
        offset = _velocity_interval(record.offset_interval_seconds,
                                    "clock affine offset seconds")
        affine[domain] = (rate, offset, record.calibrated_relation_declared)
    for event_id in events:
        result = event_time_results[event_id]
        if (not isinstance(result, dict) or result.get("method")
                != "BOUNDED_COMMON_CONTINUOUS_EVENT_TIME_REFERENCE"
                or result.get("event_id") != event_id):
            raise ValueError("event time results must match their declared event IDs")
    statuses = {event_id: event_time_results[event_id]["status"]
                for event_id in events}
    intervals = {}
    for event_id in events:
        if statuses[event_id] not in _ADMITTED:
            continue
        support = event_time_results[event_id].get(
            "common_event_time_support_exact_seconds")
        if not isinstance(support, (tuple, list)) or len(support) != 2:
            raise ValueError("admitted event requires two exact time endpoints")
        try:
            lower, upper = (Fraction(value) for value in support)
        except (TypeError, ValueError, ZeroDivisionError) as error:
            raise ValueError("admitted event needs rational time endpoints") from error
        if lower > upper:
            raise ValueError("event time support endpoints are reversed")
        if (statuses[event_id]
                == "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME"
                and (lower != upper or event_time_results[event_id].get(
                    "common_event_time_identified_exact_seconds") != str(lower))):
            raise ValueError("identified event time must match its singleton support")
        intervals[event_id] = (lower, upper)
    pair_results = {}
    precedence = []
    simultaneous = []
    unresolved = []
    withheld = []
    for first, second in combinations(events, 2):
        pair_id = json.dumps([first, second], ensure_ascii=False,
                             separators=(",", ":"))
        pair = {"event_ids": [first, second],
                "source_status_by_event": {first: statuses[first],
                                           second: statuses[second]},
                "clock_domain_by_event": {first: clocks.get(first),
                                          second: clocks.get(second)},
                "compared_support_exact_seconds_by_event": None,
                "status": None,
                "before_event_id": None,
                "after_event_id": None,
                "support_interpretation": None}
        if statuses[first] not in _ADMITTED or statuses[second] not in _ADMITTED:
            pair["status"] = "WITHHELD_EVENT_TIME_SUPPORT"
            withheld.append(pair_id)
        elif first not in clocks or second not in clocks:
            pair["status"] = "WITHHELD_CLOCK_DOMAIN_UNDECLARED"
            withheld.append(pair_id)
        else:
            a = intervals[first]
            b = intervals[second]
            cross_clock = clocks[first] != clocks[second]
            if cross_clock:
                def mapped(domain: str, support: tuple[Fraction, Fraction]
                           ) -> tuple[Fraction, Fraction] | None:
                    if domain == reference_clock_domain_id:
                        return support
                    if domain in offsets:
                        record = offsets[domain]
                        if not record[1]:
                            return None
                        return support[0] + record[0][0], support[1] + record[0][1]
                    record = affine.get(domain)
                    if record is None or not record[2]:
                        return None
                    products = [time * rate for time in support
                                for rate in record[0]]
                    return (min(products) + record[1][0],
                            max(products) + record[1][1])
                a = mapped(clocks[first], a)
                b = mapped(clocks[second], b)
            if a is None or b is None:
                pair["status"] = "WITHHELD_CROSS_CLOCK_MAPPING_UNAVAILABLE"
                withheld.append(pair_id)
                pair_results[pair_id] = pair
                continue
            pair["compared_support_exact_seconds_by_event"] = {
                first: [str(value) for value in a],
                second: [str(value) for value in b]}
            conditional = (not cross_clock and all(statuses[event_id]
                              != "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED"
                              for event_id in (first, second)))
            if a[1] < b[0]:
                before, after = first, second
            elif b[1] < a[0]:
                before, after = second, first
            else:
                before = after = None
            if before is not None:
                pair["status"] = "STRICT_PRECEDENCE_FROM_DISJOINT_SUPPORT"
                pair["before_event_id"] = before
                pair["after_event_id"] = after
                pair["support_interpretation"] = (
                    "DISJOINT_CALIBRATED_CROSS_CLOCK_OUTER_SUPPORT"
                    if cross_clock else
                    "DISJOINT_CONDITIONAL_SUPPORT" if conditional else
                    "DISJOINT_OUTER_SUPPORT_SUFFICIENT")
                precedence.append([before, after])
            elif (conditional and a[0] == a[1] == b[0] == b[1]
                  and statuses[first]
                  == "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME"
                  and statuses[second]
                  == "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME"):
                pair["status"] = "SIMULTANEOUS_CONDITIONAL_SELECTED_MODEL"
                pair["support_interpretation"] = "SAME_EXACT_CONDITIONAL_TIME"
                simultaneous.append([first, second])
            else:
                pair["status"] = "UNRESOLVED_ORDER_OVERLAPPING_SUPPORT"
                pair["support_interpretation"] = (
                    "CALIBRATED_CROSS_CLOCK_OUTER_SUPPORT_OVERLAP"
                    if cross_clock else
                    "CONDITIONAL_SUPPORT_OVERLAP" if conditional else
                    "OUTER_SUPPORT_OVERLAP")
                unresolved.append(pair_id)
        pair_results[pair_id] = pair
    return {
        "method": "EVENT_TIME_SUPPORT_PARTIAL_ORDER_REFERENCE",
        "event_order": events,
        "source_event_time_results": {
            event_id: event_time_results[event_id] for event_id in events},
        "status_by_event": statuses,
        "clock_domain_by_event": {
            event_id: clocks.get(event_id) for event_id in events},
        "reference_clock_domain_id": reference_clock_domain_id,
        "declared_clock_offset_intervals_exact_seconds": {
            domain: {"interval_seconds": [str(value) for value in offsets[domain][0]],
                     "calibrated_relation_declared": offsets[domain][1]}
            for domain in sorted(offsets)},
        "declared_clock_affine_maps_exact": {
            domain: {"rate_interval": [str(value) for value in affine[domain][0]],
                     "offset_interval_seconds": [str(value)
                                                 for value in affine[domain][1]],
                     "calibrated_relation_declared": affine[domain][2]}
            for domain in sorted(affine)},
        "pair_results": pair_results,
        "definite_precedence_edges": precedence,
        "conditional_simultaneous_pairs": simultaneous,
        "unresolved_pair_ids": unresolved,
        "withheld_pair_ids": withheld,
        "status": "PARTIAL_ORDER_FROM_DECLARED_TIME_SUPPORT",
        "assumptions": ["EACH_EVENT_TIME_SUPPORT_CONTAINS_TRUE_SELECTED_MODEL_TIME",
                        "MATCHING_DECLARED_CLOCK_DOMAIN_FOR_PAIRWISE_TIME",
                        "CROSS_CLOCK_ORDER_ONLY_WITH_DECLARED_AFFINE_SUPPORT",
                        "STRICT_DISJOINTNESS_ONLY_FOR_PRECEDENCE",
                        "NO_PAIRWISE_IMPULSE_OR_TOTAL_ORDER_INVENTION"],
        "uncertainty_status": "SUPPORT_ORDER_ONLY_NO_EVENT_TIME_POSTERIOR",
        "physical_validation_status": "UNVERIFIED",
    }
