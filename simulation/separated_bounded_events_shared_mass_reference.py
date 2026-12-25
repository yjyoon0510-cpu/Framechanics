"""One shared anonymous mass vector across separated bounded-time events."""

from __future__ import annotations

from collections.abc import Mapping
from dataclasses import dataclass, replace
from fractions import Fraction

from simulation.event_time_partial_order_reference import (
    CalibratedClockAffineInterval, CalibratedClockOffsetInterval,
    audit_event_time_partial_order,
)
from simulation.planar_group_interval_reference import _interval
from simulation.planar_group_velocity_interval_reference import (
    IndependentMassAnchorInterval, PlanarGroupVelocityIntervalEvent,
    _velocity_interval, audit_planar_group_velocity_interval_support,
)


_TIME_ADMITTED = {
    "IDENTIFIABLE_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "BOUNDED_CONDITIONAL_COMMON_CONTINUOUS_EVENT_TIME",
    "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED",
}
_JUMP_METHODS = {
    "BOUNDED_CONTINUOUS_AFFINE_EVENT_TIME_REFERENCE",
    "UNCERTAIN_TIMESTAMP_AFFINE_EVENT_TIME_OUTER_REFERENCE",
}


def _velocity_records_per_reference_unit(result: dict) -> dict:
    """Relabel canonical velocity observations when reference time is non-SI."""
    return {
        pair_id: {
            "event_id": record["event_id"],
            "body_id": record["body_id"],
            "components_exact_m_per_reference_unit": record["components_exact_mps"],
        }
        for pair_id, record in result["declared_velocity_intervals_by_pair_id"].items()
    }


@dataclass(frozen=True)
class SeparatedBoundedEvent:
    common_time_result: dict
    external_linear_impulse_interval_Ns: tuple[
        tuple[float | None, float | None], tuple[float | None, float | None]]
    complete_isolated_group_declared: bool
    impulsive_event_model_declared: bool = False
    external_linear_bias_group_id: str | None = None
    interaction_window_support_seconds: tuple[float | str, float | str] | None = None
    complete_interaction_window_support_declared: bool = False
    external_impulse_axes_registered_declared: bool = False
    common_body_metric_axes_declared: bool = False


def _audit_cross_event_velocity_phases(
    event_inputs: Mapping[str, SeparatedBoundedEvent], force_order: dict,
    clocks: Mapping[str, str], reference_clock: str | None,
    offsets: dict, affine: dict,
) -> dict:
    """Check that shared-body velocity samples exclude other interactions."""
    checks = []

    def mapped(time: tuple[Fraction, Fraction], domain: str,
               cross_clock: bool) -> tuple[Fraction, Fraction] | None:
        if not cross_clock or domain == reference_clock:
            return time
        if domain in offsets and offsets[domain].calibrated_relation_declared:
            shift = _velocity_interval(offsets[domain].interval_seconds,
                                       "clock offset seconds")
            return time[0] + shift[0], time[1] + shift[1]
        if domain in affine and affine[domain].calibrated_relation_declared:
            rate = _velocity_interval(affine[domain].rate_interval, "clock rate")
            shift = _velocity_interval(affine[domain].offset_interval_seconds,
                                       "clock affine offset seconds")
            products = [endpoint * factor for endpoint in time
                        for factor in rate]
            return min(products) + shift[0], max(products) + shift[1]
        return None

    for pair in force_order["pair_results"].values():
        earlier, later = pair["before_event_id"], pair["after_event_id"]
        support = pair["compared_support_exact_seconds_by_event"]
        earlier_force = _velocity_interval(support[earlier], "earlier force time")
        later_force = _velocity_interval(support[later], "later force time")
        cross_clock = clocks[earlier] != clocks[later]
        first_bodies = event_inputs[earlier].common_time_result[
            "body_time_support_results"]
        second_bodies = event_inputs[later].common_time_result[
            "body_time_support_results"]
        for body in sorted(set(first_bodies) & set(second_bodies)):
            def sample_supports(result: dict, side: str,
                                domain: str) -> list[tuple[Fraction, Fraction] | None]:
                values = []
                for sample_id in result[f"{side}_sample_order"]:
                    record = result["declared_samples_exact"][sample_id]
                    if result["method"] == "BOUNDED_CONTINUOUS_AFFINE_EVENT_TIME_REFERENCE":
                        exact = Fraction(record["time_seconds"])
                        interval = (exact, exact)
                    else:
                        interval = _velocity_interval(
                            record["time_interval_seconds"],
                            "sample timestamp support")
                    values.append(mapped(interval, domain, cross_clock))
                return values

            post = sample_supports(first_bodies[body], "post", clocks[earlier])
            pre = sample_supports(second_bodies[body], "pre", clocks[later])
            available = all(value is not None for value in (*post, *pre))
            latest_post = max(value[1] for value in post) if available else None
            earliest_pre = min(value[0] for value in pre) if available else None
            bracketed = (available and latest_post < later_force[0]
                         and earliest_pre > earlier_force[1])
            checks.append({
                "earlier_event_id": earlier,
                "later_event_id": later,
                "body_id": body,
                "earlier_post_sample_ids": list(
                    first_bodies[body]["post_sample_order"]),
                "later_pre_sample_ids": list(
                    second_bodies[body]["pre_sample_order"]),
                "earlier_post_latest_exact_seconds": (
                    str(latest_post) if latest_post is not None else None),
                "later_pre_earliest_exact_seconds": (
                    str(earliest_pre) if earliest_pre is not None else None),
                "earlier_force_upper_exact_seconds": str(earlier_force[1]),
                "later_force_lower_exact_seconds": str(later_force[0]),
                "status": ("BRACKETED_SHARED_BODY_VELOCITY_PHASES" if bracketed
                           else "WITHHELD_CROSS_EVENT_VELOCITY_PHASE_CONTAMINATION"),
            })
    return {"admitted": all(check["status"]
                             == "BRACKETED_SHARED_BODY_VELOCITY_PHASES"
                             for check in checks),
            "checks": checks}


def _propagate_kg_anchors_through_ratios(
    bodies: list[str], canonical_ratios: Mapping[str, dict],
    anchors: Mapping[str, IndependentMassAnchorInterval],
) -> dict:
    """Intersect necessary positive mass bounds without anchoring pseudo-mass."""
    admitted = {body: _velocity_interval(anchor.interval_kg, "mass anchor kg")
                for body, anchor in anchors.items()
                if anchor.independent_calibration_declared}
    if not admitted:
        return {"status": "NO_INDEPENDENT_KG_ANCHOR",
                "mass_bounds_kg": None, "conflicting_body_ids": []}
    pair_lookup = {tuple(record["body_ids"]): (pair_id, record["bound"])
                   for pair_id, record in canonical_ratios.items()}
    bounds_by_body = {}
    conflicts = []
    for target in bodies:
        candidates = []
        for anchor_body in sorted(admitted):
            anchor_lower, anchor_upper = admitted[anchor_body]
            if target == anchor_body:
                candidates.append((anchor_lower, False, anchor_upper, False,
                                   anchor_body, None))
                continue
            forward = (target, anchor_body) in pair_lookup
            pair = pair_lookup.get((target, anchor_body)) if forward else pair_lookup.get(
                (anchor_body, target))
            if pair is None:
                continue
            pair_id, bound = pair
            if bound["status"].startswith("WITHHELD_"):
                continue
            ratio_lower = Fraction(bound["lower_exact_dimensionless"])
            ratio_upper = (Fraction(bound["upper_exact_dimensionless"])
                           if bound["upper_exact_dimensionless"] is not None else None)
            if ratio_lower < 0 or (ratio_upper is not None and ratio_upper <= 0):
                raise AssertionError("positive mass ratio support is invalid")
            if forward:
                lower = anchor_lower * ratio_lower
                upper = (anchor_upper * ratio_upper
                         if ratio_upper is not None else None)
                lower_open = bound["lower_open"]
                upper_open = bound["upper_open"] if upper is not None else None
            else:
                lower = (anchor_lower / ratio_upper
                         if ratio_upper is not None else Fraction(0))
                upper = (anchor_upper / ratio_lower
                         if ratio_lower > 0 else None)
                lower_open = (bound["upper_open"] if ratio_upper is not None
                              else True)
                upper_open = (bound["lower_open"] if upper is not None else None)
            if lower == 0 and upper is None:
                continue
            candidates.append((lower, lower_open, upper, upper_open,
                               anchor_body, pair_id))
        if not candidates:
            bounds_by_body[target] = {"status": "WITHHELD_NO_ANCHORED_RATIO_PATH"}
            continue
        lower = max(candidate[0] for candidate in candidates)
        lower_open = any(candidate[1] for candidate in candidates
                         if candidate[0] == lower)
        finite_uppers = [candidate[2] for candidate in candidates
                         if candidate[2] is not None]
        upper = min(finite_uppers) if finite_uppers else None
        upper_open = (any(candidate[3] for candidate in candidates
                          if candidate[2] == upper)
                      if upper is not None else None)
        if upper is not None and (lower > upper or lower == upper
                                  and (lower_open or upper_open)):
            conflicts.append(target)
            continue
        bounds_by_body[target] = {
            "status": ("DECLARED_INDEPENDENT_KG_ANCHOR_INTERVAL"
                       if len(candidates) == 1 and candidates[0][5] is None
                       else "OUTER_KG_BOUND_FROM_ANCHOR_AND_RATIO"),
            "lower_exact_kg": str(lower), "lower_open": lower_open,
            "upper_exact_kg": str(upper) if upper is not None else None,
            "upper_open": upper_open,
            "source_anchor_body_ids": sorted({candidate[4]
                                              for candidate in candidates}),
            "source_ratio_pair_ids": sorted({candidate[5]
                                             for candidate in candidates
                                             if candidate[5] is not None}),
        }
    if conflicts:
        return {"status": "MODEL_CONFLICT_ANCHOR_RATIO_OUTER_SUPPORT",
                "mass_bounds_kg": None,
                "conflicting_body_ids": sorted(conflicts)}
    return {"status": "OUTER_KG_BOUNDS_FROM_INDEPENDENT_ANCHORS_AND_RATIOS",
            "mass_bounds_kg": bounds_by_body,
            "conflicting_body_ids": []}


def audit_shared_mass_across_separated_bounded_events(
    event_inputs: Mapping[str, SeparatedBoundedEvent],
    event_order_result: dict,
    persistent_body_identity_declared: bool,
    mass_anchor_intervals_kg: Mapping[str, IndependentMassAnchorInterval] | None = None,
    physical_reference_clock_si_seconds_declared: bool = False,
) -> dict:
    """Run one outer group closure after certifying event separation."""
    if not isinstance(event_inputs, Mapping) or len(event_inputs) < 2:
        raise ValueError("at least two bounded group events are required")
    if any(not isinstance(event_id, str) or not event_id for event_id in event_inputs):
        raise ValueError("event IDs must be nonempty strings")
    events = sorted(event_inputs)
    if not isinstance(persistent_body_identity_declared, bool):
        raise ValueError("persistent body identity declaration must be boolean")
    if not isinstance(physical_reference_clock_si_seconds_declared, bool):
        raise ValueError("physical reference clock scale declaration must be boolean")
    if (not isinstance(event_order_result, dict) or event_order_result.get("method")
            != "EVENT_TIME_SUPPORT_PARTIAL_ORDER_REFERENCE"
            or event_order_result.get("event_order") != events):
        raise ValueError("event order must cover the same declared events")
    order_sources = event_order_result.get("source_event_time_results")
    if not isinstance(order_sources, Mapping) or set(order_sources) != set(events):
        raise ValueError("event order must preserve every source time result")
    body_ids = set()
    participation_counts: dict[str, int] = {}
    interaction_windows = {}
    axis_registration = {}
    body_axis_registration = {}
    for event_id in events:
        source = event_inputs[event_id]
        if not isinstance(source, SeparatedBoundedEvent):
            raise ValueError("events must use SeparatedBoundedEvent")
        if not isinstance(source.complete_isolated_group_declared, bool):
            raise ValueError("complete isolated group declaration must be boolean")
        if not isinstance(source.impulsive_event_model_declared, bool):
            raise ValueError("impulsive event model declaration must be boolean")
        if (source.external_linear_bias_group_id is not None
                and (not isinstance(source.external_linear_bias_group_id, str)
                     or not source.external_linear_bias_group_id)):
            raise ValueError("external bias group ID must be a nonempty string")
        if not isinstance(source.complete_interaction_window_support_declared, bool):
            raise ValueError("interaction window support declaration must be boolean")
        if not isinstance(source.external_impulse_axes_registered_declared, bool):
            raise ValueError("external impulse axis registration must be boolean")
        if not isinstance(source.common_body_metric_axes_declared, bool):
            raise ValueError("common body metric axes declaration must be boolean")
        if (source.interaction_window_support_seconds is None
                and source.complete_interaction_window_support_declared):
            raise ValueError("declared interaction window support is missing")
        common = source.common_time_result
        if (not isinstance(common, dict) or common.get("method")
                != "BOUNDED_COMMON_CONTINUOUS_EVENT_TIME_REFERENCE"
                or common.get("event_id") != event_id
                or order_sources[event_id] != common):
            raise ValueError("event time evidence must match the ordering source")
        body_ids.update(common["body_order"])
        body_axis_registration[event_id] = (
            "REQUIRED_ADMITTED" if len(common["body_order"]) >= 2
            and source.common_body_metric_axes_declared else
            "REQUIRED_WITHHELD" if len(common["body_order"]) >= 2 else
            "NOT_REQUIRED_SINGLE_BODY")
        for body in common["body_order"]:
            participation_counts[body] = participation_counts.get(body, 0) + 1
        if source.interaction_window_support_seconds is not None:
            window = _velocity_interval(
                source.interaction_window_support_seconds,
                "complete interaction window seconds")
            search = _velocity_interval(common["search_interval_exact_seconds"],
                                        "event search window seconds")
            if not search[0] <= window[0] <= window[1] <= search[1]:
                raise ValueError("interaction window must be bracketed by observations")
            if common["status"] in _TIME_ADMITTED:
                contact = _velocity_interval(
                    common["common_event_time_support_exact_seconds"],
                    "contact time support seconds")
                if not window[0] <= contact[0] <= contact[1] <= window[1]:
                    raise ValueError("interaction window must contain contact support")
            interaction_windows[event_id] = window
        external = source.external_linear_impulse_interval_Ns
        if not isinstance(external, (tuple, list)) or len(external) != 2:
            raise ValueError("external impulse requires x/y intervals")
        components = [_interval(component, "external linear impulse N s")
                      for component in external]
        requires_registration = (
            components != [(Fraction(0), Fraction(0))] * 2
            and components != [(None, None)] * 2)
        axis_registration[event_id] = (
            "REQUIRED_ADMITTED" if requires_registration
            and source.external_impulse_axes_registered_declared else
            "REQUIRED_WITHHELD" if requires_registration else
            "NOT_REQUIRED_EXACT_ZERO" if components
            == [(Fraction(0), Fraction(0))] * 2 else
            "NOT_REQUIRED_FULLY_UNBOUNDED")
    clocks = event_order_result.get("clock_domain_by_event")
    offset_records = event_order_result.get(
        "declared_clock_offset_intervals_exact_seconds")
    affine_records = event_order_result.get("declared_clock_affine_maps_exact")
    if (not isinstance(clocks, Mapping) or set(clocks) != set(events)
            or not isinstance(offset_records, Mapping)
            or not isinstance(affine_records, Mapping)):
        raise ValueError("event order clock provenance is incomplete")
    try:
        offsets = {domain: CalibratedClockOffsetInterval(
            tuple(record["interval_seconds"]), record["calibrated_relation_declared"])
            for domain, record in offset_records.items()}
        affine = {domain: CalibratedClockAffineInterval(
            tuple(record["rate_interval"]),
            tuple(record["offset_interval_seconds"]),
            record["calibrated_relation_declared"])
            for domain, record in affine_records.items()}
    except (KeyError, TypeError) as error:
        raise ValueError("event order clock provenance is malformed") from error
    recomputed_order = audit_event_time_partial_order(
        order_sources,
        {event_id: clock for event_id, clock in clocks.items()
         if clock is not None},
        event_order_result.get("reference_clock_domain_id"), offsets, affine)
    if event_order_result != recomputed_order:
        raise ValueError("event order certificate does not match its sources")
    clock_rates = {}
    for event_id in events:
        domain = clocks[event_id]
        record = affine.get(domain)
        clock_rates[event_id] = (
            _velocity_interval(record.rate_interval, "clock rate")
            if record is not None else (Fraction(1), Fraction(1)))
    interaction_order = None
    if (interaction_windows
            and all(event_inputs[event_id].common_time_result["status"] in _TIME_ADMITTED
                    for event_id in events)
            and all(event_inputs[event_id].impulsive_event_model_declared
                    or (event_id in interaction_windows and event_inputs[event_id]
                        .complete_interaction_window_support_declared)
                    for event_id in events)):
        force_time_sources = {}
        for event_id in events:
            common = event_inputs[event_id].common_time_result
            support = (interaction_windows[event_id] if event_id in interaction_windows
                       else _velocity_interval(
                           common["common_event_time_support_exact_seconds"],
                           "contact time support seconds"))
            force_time_sources[event_id] = {
                "method": "BOUNDED_COMMON_CONTINUOUS_EVENT_TIME_REFERENCE",
                "event_id": event_id,
                "status": "OUTER_COMMON_EVENT_TIME_SUPPORT_DEPENDENCE_UNRESOLVED",
                "common_event_time_support_exact_seconds": [str(value)
                                                            for value in support],
                "common_event_time_identified_exact_seconds": None,
                "time_interpretation": "FULL_INTERACTION_FORCE_TIME_SUPPORT",
                "source_common_event_time_result": common,
            }
        interaction_order = audit_event_time_partial_order(
            force_time_sources,
            {event_id: clock for event_id, clock in clocks.items()
             if clock is not None},
            event_order_result.get("reference_clock_domain_id"), offsets, affine)
    bodies = sorted(body_ids)
    anchors = {} if mass_anchor_intervals_kg is None else mass_anchor_intervals_kg
    if not isinstance(anchors, Mapping) or not set(anchors).issubset(bodies):
        raise ValueError("mass anchors must name known bodies")
    for body, anchor in anchors.items():
        if (not isinstance(anchor, IndependentMassAnchorInterval)
                or not isinstance(anchor.independent_calibration_declared, bool)):
            raise ValueError("mass anchors require typed independence declarations")
        lower, _ = _velocity_interval(anchor.interval_kg, "mass anchor kg")
        if lower <= 0:
            raise ValueError("mass anchor interval must be strictly positive")
    scale_free_zero_external = (
        all(value == "NOT_REQUIRED_EXACT_ZERO"
            for value in axis_registration.values())
        and all(event_inputs[event_id].external_linear_bias_group_id is None
                for event_id in events))
    dynamic = None
    scale_free_ratio_result = None
    zero_bias_comparator = None
    phase_result = None
    corrected_jumps = {}
    if not persistent_body_identity_declared:
        status = "WITHHELD_PERSISTENT_BODY_IDENTITY_UNDECLARED"
    elif not any(count >= 2 for count in participation_counts.values()):
        status = "INSUFFICIENT_REPEATED_BODY_PARTICIPATION"
    elif any(value == "REQUIRED_WITHHELD"
             for value in body_axis_registration.values()):
        status = "WITHHELD_COMMON_BODY_METRIC_AXES_UNDECLARED"
    elif any(value == "REQUIRED_WITHHELD"
             for value in axis_registration.values()):
        status = "WITHHELD_EXTERNAL_IMPULSE_AXES_UNREGISTERED"
    elif any(not event_inputs[event_id].complete_isolated_group_declared
             for event_id in events):
        status = "WITHHELD_COMPLETE_ISOLATED_EVENT_GROUP_UNDECLARED"
    elif any(not event_inputs[event_id].impulsive_event_model_declared
             and event_id not in interaction_windows for event_id in events):
        status = "WITHHELD_IMPULSIVE_EVENT_MODEL_UNDECLARED"
    elif any(event_id in interaction_windows and not event_inputs[event_id]
             .complete_interaction_window_support_declared for event_id in events):
        status = "WITHHELD_COMPLETE_INTERACTION_WINDOW_UNDECLARED"
    elif any(event_inputs[event_id].common_time_result["status"].startswith(
            "MODEL_CONFLICT_") for event_id in events):
        status = "MODEL_CONFLICT_EVENT_TIME_INPUT"
    elif any(event_inputs[event_id].common_time_result["status"]
             not in _TIME_ADMITTED for event_id in events):
        status = "WITHHELD_EVENT_TIME_INPUT"
    elif (len(event_order_result["pair_results"]) != len(events) * (len(events) - 1) // 2
          or any(pair["status"] != "STRICT_PRECEDENCE_FROM_DISJOINT_SUPPORT"
                 for pair in event_order_result["pair_results"].values())):
        status = "WITHHELD_EVENT_SEPARATION_UNRESOLVED"
    elif (interaction_order is not None
          and any(pair["status"] != "STRICT_PRECEDENCE_FROM_DISJOINT_SUPPORT"
                  for pair in interaction_order["pair_results"].values())):
        status = "WITHHELD_INTERACTION_WINDOW_SEPARATION_UNRESOLVED"
    elif any(clocks[event_id] in affine
             and not affine[clocks[event_id]].calibrated_relation_declared
             for event_id in events):
        status = "WITHHELD_VELOCITY_CLOCK_RATE_UNCALIBRATED"
    elif any(source["method"] not in _JUMP_METHODS
             or source["marginal_velocity_bounds_exact_mps"] is None
             for event_id in events
             for source in event_inputs[event_id].common_time_result
             ["body_time_support_results"].values()):
        status = "WITHHELD_EVENT_JUMP_SUPPORT_UNAVAILABLE"
    elif not (phase_result := _audit_cross_event_velocity_phases(
            event_inputs, interaction_order or event_order_result,
            clocks, event_order_result.get("reference_clock_domain_id"),
            offsets, affine))["admitted"]:
        status = "WITHHELD_CROSS_EVENT_VELOCITY_PHASE_CONTAMINATION"
    else:
        group_events = []
        for event_id in events:
            source = event_inputs[event_id]
            common = source.common_time_result
            velocity = {}
            corrected_jumps[event_id] = {}
            for body in common["body_order"]:
                bounds = (common["body_time_support_results"][body]
                          ["marginal_velocity_bounds_exact_mps"])
                components = []
                for axis in "xy":
                    local = _velocity_interval(
                        bounds[axis]["jump_outer_interval_exact_mps"],
                        "local-clock velocity jump")
                    quotients = [jump / rate for jump in local
                                 for rate in clock_rates[event_id]]
                    components.append((min(quotients), max(quotients)))
                velocity[body] = tuple(components)
                corrected_jumps[event_id][body] = {
                    axis: [str(value) for value in component]
                    for axis, component in zip("xy", components)}
            group_events.append(PlanarGroupVelocityIntervalEvent(
                event_id, common["body_order"], velocity,
                source.external_linear_impulse_interval_Ns,
                source.external_linear_bias_group_id))
        if (not physical_reference_clock_si_seconds_declared
                and not scale_free_zero_external):
            pseudo = audit_planar_group_velocity_interval_support(
                bodies, group_events, False)
            ratio_bounds = pseudo["mass_ratio_bounds_exact"]
            canonical_ratios = pseudo["mass_ratio_bounds_by_pair_id"]
            informative = any(
                bound.get("upper_exact_dimensionless") is not None
                or (bound.get("lower_exact_dimensionless") is not None
                    and Fraction(bound["lower_exact_dimensionless"]) > 0)
                for record in canonical_ratios.values()
                for bound in (record["bound"],)
                if not bound["status"].startswith("WITHHELD_"))
            if (pseudo["status"] == "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED"
                    and informative):
                status = "OUTER_RATIO_SUPPORT_PHYSICAL_CLOCK_SCALE_UNRESOLVED"
            elif pseudo["status"].startswith("MODEL_CONFLICT_"):
                status = "MODEL_CONFLICT_CLOCK_SCALE_FREE_IMPULSE_MODEL"
            else:
                status = "WITHHELD_PHYSICAL_REFERENCE_CLOCK_SCALE_UNDECLARED"
            anchor_propagation = (
                _propagate_kg_anchors_through_ratios(bodies, canonical_ratios, anchors)
                if pseudo["status"] == "OUTER_FEASIBLE_JOINT_DEPENDENCE_UNRESOLVED"
                and informative else None)
            if (anchor_propagation is not None and anchor_propagation["status"]
                    == "MODEL_CONFLICT_ANCHOR_RATIO_OUTER_SUPPORT"):
                status = anchor_propagation["status"]
            if informative or status.startswith("MODEL_CONFLICT_"):
                scale_free_ratio_result = {
                    "method": "CLOCK_SCALE_FREE_MASS_RATIO_OUTER_REFERENCE",
                    "status": status,
                    "ratio_solver_status": pseudo["status"],
                    "mass_ratio_bounds_exact": ratio_bounds,
                    "mass_ratio_status": pseudo["mass_ratio_status"],
                    "mass_ratio_bounds_by_pair_id": canonical_ratios,
                    "mass_ratio_status_by_pair_id": (
                        pseudo["mass_ratio_status_by_pair_id"]),
                    "legacy_mass_ratio_key_collisions": (
                        pseudo["legacy_mass_ratio_key_collisions"]),
                    "declared_velocity_intervals_exact_m_per_reference_unit":
                        pseudo["declared_velocity_intervals_exact_mps"],
                    "declared_velocity_intervals_by_pair_id": (
                        _velocity_records_per_reference_unit(pseudo)),
                    "legacy_velocity_key_collisions": (
                        pseudo["legacy_velocity_key_collisions"]),
                    "declared_external_impulse_intervals_exact_Ns":
                        pseudo["declared_external_impulse_intervals_exact_Ns"],
                    "external_linear_bias_bounds_exact_Ns":
                        pseudo["external_linear_bias_bounds_exact"],
                    "constraint_source_ids": [record["source_id"]
                                              for record in pseudo["constraint_provenance"]],
                    "kg_anchor_admission": {
                        body: ("ADMITTED_POST_RATIO_PROJECTION_NOT_PSEUDO_MASS"
                               if anchors[body].independent_calibration_declared else
                               "WITHHELD_INDEPENDENCE_UNDECLARED")
                        for body in sorted(anchors)},
                    "anchor_propagation_status": (
                        anchor_propagation["status"]
                        if anchor_propagation is not None else
                        "WITHHELD_NO_FEASIBLE_INFORMATIVE_RATIO"),
                    "anchor_propagation_conflicting_body_ids": (
                        anchor_propagation["conflicting_body_ids"]
                        if anchor_propagation is not None else []),
                    "absolute_mass_bounds_kg": (
                        anchor_propagation["mass_bounds_kg"]
                        if anchor_propagation is not None else None),
                    "uncertainty_status": "OUTER_SUPPORT_ONLY_NO_COVERAGE",
                    "physical_validation_status": "UNVERIFIED",
                }
        else:
            dynamic = audit_planar_group_velocity_interval_support(
                bodies, group_events, False, anchors)
            if not physical_reference_clock_si_seconds_declared:
                dynamic = {
                    **dynamic,
                    "declared_velocity_intervals_exact_m_per_reference_unit":
                        dynamic["declared_velocity_intervals_exact_mps"],
                    "declared_velocity_intervals_by_pair_id": (
                        _velocity_records_per_reference_unit(dynamic)),
                    "velocity_time_unit_interpretation":
                        "COMMON_REFERENCE_CLOCK_UNIT_ZERO_EXTERNAL_SCALE_CANCELLATION",
                    "assumptions": [*dynamic["assumptions"],
                                    "UNKNOWN_COMMON_REFERENCE_CLOCK_TO_SI_RATE_CANCELED"],
                }
                del dynamic["declared_velocity_intervals_exact_mps"]
            if any(event.external_linear_bias_group_id is not None
                   for event in group_events):
                zero_bias_comparator = audit_planar_group_velocity_interval_support(
                    bodies,
                    [replace(event, external_linear_bias_group_id=None)
                     for event in group_events], False, anchors)
            status = dynamic["status"]
    return {
        "method": "SEPARATED_BOUNDED_EVENTS_SHARED_MASS_OUTER_REFERENCE",
        "event_order": events,
        "body_order": bodies,
        "body_event_participation_count": {
            body: participation_counts[body] for body in bodies},
        "external_impulse_axis_registration_by_event": {
            event_id: axis_registration[event_id] for event_id in events},
        "body_metric_axis_registration_by_event": {
            event_id: body_axis_registration[event_id] for event_id in events},
        "source_event_inputs": {event_id: event_inputs[event_id]
                                for event_id in events},
        "source_event_order_result": event_order_result,
        "interaction_window_order_result": interaction_order,
        "cross_event_velocity_phase_audit": phase_result,
        "velocity_clock_rate_intervals_exact_by_event": {
            event_id: [str(value) for value in clock_rates[event_id]]
            for event_id in events},
        "rate_corrected_velocity_jump_bounds_exact_mps": (
            corrected_jumps if physical_reference_clock_si_seconds_declared else {}),
        "rate_corrected_velocity_jump_bounds_exact_m_per_reference_unit": (
            corrected_jumps if not physical_reference_clock_si_seconds_declared else {}),
        "physical_time_scale_handling": (
            "PHYSICAL_SI_SECONDS_DECLARED"
            if physical_reference_clock_si_seconds_declared else
            "UNKNOWN_COMMON_RATE_CANCELED_BY_EXACT_ZERO_EXTERNAL_IMPULSES"
            if scale_free_zero_external and dynamic is not None else
            "UNKNOWN_COMMON_RATE_CANCELLATION_AVAILABLE_IF_OTHER_GATES_ADMIT"
            if scale_free_zero_external else
            "UNKNOWN_COMMON_RATE_RATIO_ONLY_PSEUDO_MASS"
            if scale_free_ratio_result is not None else
            "WITHHELD_UNKNOWN_PHYSICAL_CLOCK_RATE"),
        "event_time_interpretation_by_event": {
            event_id: ("AFFINE_PRE_POST_INTERSECTION_MARKER_NOT_CONTACT_ONSET"
                       if event_id in interaction_windows else
                       "SELECTED_INSTANTANEOUS_CONTACT_TIME")
            for event_id in events},
        "persistent_body_identity_declared": persistent_body_identity_declared,
        "physical_reference_clock_si_seconds_declared": (
            physical_reference_clock_si_seconds_declared),
        "source_mass_anchor_intervals_kg": {
            body: anchors[body] for body in sorted(anchors)},
        "status": status,
        "dynamic_group_result": dynamic,
        "scale_free_ratio_result": scale_free_ratio_result,
        "absolute_mass_scale_structural_status": (
            dynamic["absolute_mass_scale_structural_status"]
            if dynamic is not None else
            "WITHHELD_ANCHOR_RATIO_MODEL_CONFLICT"
            if status == "MODEL_CONFLICT_ANCHOR_RATIO_OUTER_SUPPORT" else
            "MODEL_DEPENDENT_INDEPENDENT_ANCHOR_MASS_SCALE_OUTER"
            if (scale_free_ratio_result is not None and
                scale_free_ratio_result["absolute_mass_bounds_kg"] is not None) else
            "NOT_IDENTIFIABLE_UNKNOWN_REFERENCE_CLOCK_SCALE"
            if scale_free_ratio_result is not None else
            "WITHHELD_NO_ADMITTED_EVENT_CLOSURE"),
        "competing_zero_bias_group_result": zero_bias_comparator,
        "assumptions": ["PERSISTENT_ANONYMOUS_BODY_IDS_ACROSS_EVENTS",
                        "STRICTLY_SEPARATED_EVENT_TIME_SUPPORTS",
                        "COMPLETE_DECLARED_ISOLATED_GROUP_PER_EVENT",
                        "DECLARED_INSTANTANEOUS_OR_BRACKETED_FINITE_INTERACTION_PER_EVENT",
                        "OPTIONAL_DECLARED_COMPLETE_FINITE_INTERACTION_WINDOWS",
                        "SHARED_BODY_VELOCITY_SAMPLES_BRACKET_OTHER_INTERACTIONS",
                        "SAMPLE_TIMESTAMPS_SHARE_DECLARED_EVENT_CLOCK_DOMAIN",
                        "NONZERO_EXTERNAL_IMPULSE_REGISTERED_TO_EVENT_VELOCITY_AXES",
                        "MULTIBODY_VELOCITY_JUMPS_SHARE_EVENT_METRIC_AXES",
                        ("REFERENCE_CLOCK_SECONDS_DECLARED_PHYSICAL_SI"
                         if physical_reference_clock_si_seconds_declared else
                         "UNKNOWN_CLOCK_SCALE_ZERO_EXTERNAL_OR_RATIO_ONLY_ADMISSION"),
                        "AFFINE_CLOCK_RATE_CORRECTS_VELOCITY_BEFORE_IMPULSE_BALANCE",
                        "MARGINAL_VELOCITY_JUMPS_ONLY_OUTER_SUPPORT",
                        "OPTIONAL_INDEPENDENT_PERSISTENT_BODY_MASS_ANCHORS",
                        "OPTIONAL_NAMED_SHARED_EXTERNAL_IMPULSE_BIAS",
                        "ZERO_BIAS_COMPARATOR_FOR_NAMED_BIAS_MODEL",
                        "NO_EXPERIMENTAL_MASS_COVERAGE_CLAIM"],
        "uncertainty_status": "OUTER_SUPPORT_ONLY_NO_POSTERIOR_OR_COVERAGE",
        "physical_validation_status": "UNVERIFIED",
    }
