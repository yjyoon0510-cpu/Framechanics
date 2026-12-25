"""Exact structural audit of contact, clock, and propagation time gauges."""

from __future__ import annotations

import math
from collections.abc import Sequence
from fractions import Fraction
from statistics import NormalDist


def _calibrated_subset(ids: Sequence[str], events: set[str], label: str) -> set[str]:
    if any(not isinstance(event, str) or event not in events for event in ids):
        raise ValueError(f"{label} IDs must name known events")
    if len(set(ids)) != len(ids):
        raise ValueError(f"{label} IDs must be unique")
    return set(ids)


def _nullspace(rows: list[list[int | Fraction]], width: int) -> tuple[int, list[list[Fraction]]]:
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


def audit_audiovisual_contact_timing_gauge(
    event_ids: Sequence[str],
    independently_visual_timed_event_ids: Sequence[str] = (),
    independently_calibrated_propagation_event_ids: Sequence[str] = (),
) -> dict:
    """Identify timing targets from audio, visual, and delay row structure."""
    if (not event_ids or any(not isinstance(event, str) or not event for event in event_ids)
            or len(set(event_ids)) != len(event_ids)):
        raise ValueError("event IDs must be unique nonempty strings")
    events = sorted(event_ids)
    event_set = set(events)
    visual = _calibrated_subset(independently_visual_timed_event_ids, event_set, "visual timing")
    propagation = _calibrated_subset(
        independently_calibrated_propagation_event_ids, event_set, "propagation calibration"
    )
    count = len(events)
    variables = [*(f"contact_time_{event}" for event in events),
                 "audio_minus_visual_clock_offset",
                 *(f"propagation_delay_{event}" for event in events)]
    width = len(variables)
    rows: list[list[int]] = []
    equation_ids: list[str] = []
    for index, event in enumerate(events):
        row = [0] * width
        row[index] = 1
        row[count] = 1
        row[count + 1 + index] = 1
        rows.append(row)
        equation_ids.append(f"microphone_arrival_{event}")
    for index, event in enumerate(events):
        if event in visual:
            row = [0] * width
            row[index] = 1
            rows.append(row)
            equation_ids.append(f"independent_visual_contact_time_{event}")
        if event in propagation:
            row = [0] * width
            row[count + 1 + index] = 1
            rows.append(row)
            equation_ids.append(f"independent_propagation_delay_{event}")
    rank, directions = _nullspace(rows, width)

    def target_identified(position: int) -> bool:
        return all(direction[position] == 0 for direction in directions)

    return {
        "method": "EXACT_AUDIOVISUAL_CONTACT_TIMING_GAUGE_REFERENCE",
        "event_ids": events,
        "variable_order": variables,
        "equation_ids": equation_ids,
        "timing_sensitivity_rows": rows,
        "structural_rank": rank,
        "structural_nullity": width - rank,
        "null_directions": [[float(value) for value in direction] for direction in directions],
        "clock_offset_status": ("IDENTIFIABLE_CONDITIONAL_TIMING_MODEL" if target_identified(count)
                                else "NOT_IDENTIFIABLE_CLOCK_PROPAGATION_GAUGE"),
        "contact_time_status": {
            event: ("IDENTIFIABLE_CONDITIONAL_TIMING_MODEL" if target_identified(index)
                    else "NOT_IDENTIFIABLE_CLOCK_PROPAGATION_GAUGE")
            for index, event in enumerate(events)
        },
        "propagation_delay_status": {
            event: ("IDENTIFIABLE_CONDITIONAL_TIMING_MODEL" if target_identified(count + 1 + index)
                    else "NOT_IDENTIFIABLE_CLOCK_PROPAGATION_GAUGE")
            for index, event in enumerate(events)
        },
        "contact_time_values": None,
        "clock_offset_value": None,
        "assumptions": ["FIXED_EVENT_AUDIO_ASSOCIATION_TOPOLOGY", "ONE_SHARED_AUDIO_VISUAL_CLOCK_OFFSET",
                        "EVENT_SPECIFIC_ACOUSTIC_PROPAGATION_DELAY",
                        "CALIBRATION_ROWS_INDEPENDENT_IF_LISTED"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def audit_affine_audiovisual_clock_gauge(
    visual_contact_times_s: Sequence[tuple[str, float]],
    independently_calibrated_propagation_event_ids: Sequence[str] = (),
) -> dict:
    """Audit affine clock rate/offset from known visual times and delays."""
    if not visual_contact_times_s:
        raise ValueError("at least one independently timed visual event is required")
    times: dict[str, float] = {}
    for event, timestamp in visual_contact_times_s:
        if not isinstance(event, str) or not event or event in times:
            raise ValueError("event IDs must be unique nonempty strings")
        if isinstance(timestamp, bool) or not isinstance(timestamp, (int, float)):
            raise ValueError("visual contact times must be finite seconds")
        try:
            number = float(timestamp)
        except OverflowError as error:
            raise ValueError("visual contact times must be finite seconds") from error
        if not math.isfinite(number):
            raise ValueError("visual contact times must be finite seconds")
        times[event] = number
    events = sorted(times)
    propagation = _calibrated_subset(
        independently_calibrated_propagation_event_ids, set(events), "propagation calibration"
    )
    variables = ["audio_to_visual_clock_rate", "audio_minus_visual_clock_offset",
                 *(f"propagation_delay_{event}" for event in events)]
    width = len(variables)
    rows: list[list[int | Fraction]] = []
    equation_ids: list[str] = []
    for index, event in enumerate(events):
        row: list[int | Fraction] = [0] * width
        row[0] = Fraction.from_float(times[event])
        row[1] = 1
        row[2 + index] = 1
        rows.append(row)
        equation_ids.append(f"microphone_arrival_{event}")
    for index, event in enumerate(events):
        if event in propagation:
            row = [0] * width
            row[2 + index] = 1
            rows.append(row)
            equation_ids.append(f"independent_propagation_delay_{event}")
    rank, directions = _nullspace(rows, width)

    def target_identified(target: Sequence[Fraction]) -> bool:
        return all(sum(coefficient * value for coefficient, value in zip(target, direction)) == 0
                   for direction in directions)

    clock_rate_target = [Fraction(1), *([Fraction(0)] * (width - 1))]
    offset_target = [Fraction(0), Fraction(1), *([Fraction(0)] * (width - 2))]
    def status(identified: bool) -> str:
        return ("IDENTIFIABLE_CONDITIONAL_AFFINE_CLOCK_MODEL" if identified
                else "NOT_IDENTIFIABLE_CLOCK_PROPAGATION_GAUGE")
    return {
        "method": "EXACT_AFFINE_AUDIOVISUAL_CLOCK_GAUGE_REFERENCE",
        "event_ids": events,
        "visual_contact_times_s": {event: times[event] for event in events},
        "variable_order": variables,
        "equation_ids": equation_ids,
        "timing_sensitivity_rows_exact": [[str(value) for value in row] for row in rows],
        "structural_rank": rank,
        "structural_nullity": width - rank,
        "null_directions_exact": [[str(value) for value in direction] for direction in directions],
        "clock_rate_status": status(target_identified(clock_rate_target)),
        "clock_offset_status": status(target_identified(offset_target)),
        "clock_map_at_event_status": {
            event: status(target_identified(
                [Fraction.from_float(times[event]), Fraction(1),
                 *([Fraction(0)] * (width - 2))]
            ))
            for event in events
        },
        "clock_rate_value": None,
        "clock_offset_value": None,
        "assumptions": ["FIXED_EVENT_AUDIO_ASSOCIATION_TOPOLOGY", "AFFINE_AUDIO_VISUAL_CLOCK",
                        "VISUAL_CONTACT_TIMES_INDEPENDENTLY_CALIBRATED",
                        "EVENT_SPECIFIC_PROPAGATION_DELAY",
                        "PROPAGATION_CALIBRATIONS_INDEPENDENT_IF_LISTED"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def fit_correlated_affine_audiovisual_clock(
    calibrated_events: Sequence[tuple[str, float, float]],
    effective_arrival_covariance_s2: Sequence[Sequence[float]],
) -> dict:
    """Conditional GLS clock fit; arrivals already subtract calibrated path delays.

    Covariance must include the audio/propagation cross terms. Visual times
    and event/path associations are fixed, not estimated by this reference.
    """
    if not calibrated_events:
        raise ValueError("at least one calibrated event is required")
    events: list[tuple[str, float, float]] = []
    for event, visual_time, effective_arrival in calibrated_events:
        if not isinstance(event, str) or not event:
            raise ValueError("event IDs must be nonempty strings")
        for value in (visual_time, effective_arrival):
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("event times must be finite seconds")
            try:
                finite = math.isfinite(float(value))
            except OverflowError as error:
                raise ValueError("event times must be finite seconds") from error
            if not finite:
                raise ValueError("event times must be finite seconds")
        events.append((event, float(visual_time), float(effective_arrival)))
    ids = [event for event, _, _ in events]
    if len(set(ids)) != len(ids):
        raise ValueError("event IDs must be unique")
    count = len(events)
    if len(effective_arrival_covariance_s2) != count or any(
        len(row) != count for row in effective_arrival_covariance_s2
    ):
        raise ValueError("effective arrival covariance must be square and event ordered")
    covariance: list[list[float]] = []
    for row in effective_arrival_covariance_s2:
        converted: list[float] = []
        for value in row:
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("covariance entries must be finite seconds squared")
            try:
                number = float(value)
            except OverflowError as error:
                raise ValueError("covariance entries must be finite seconds squared") from error
            if not math.isfinite(number):
                raise ValueError("covariance entries must be finite seconds squared")
            converted.append(number)
        covariance.append(converted)
    if any(covariance[i][j] != covariance[j][i]
           for i in range(count) for j in range(i)):
        raise ValueError("effective arrival covariance must be symmetric")
    order = sorted(range(count), key=lambda index: events[index][0])
    events = [events[index] for index in order]
    covariance = [[covariance[i][j] for j in order] for i in order]

    lower = [[0.0] * count for _ in range(count)]
    for row in range(count):
        for column in range(row + 1):
            remainder = covariance[row][column] - math.fsum(
                lower[row][k] * lower[column][k] for k in range(column)
            )
            if row == column:
                if remainder <= 0.0 or not math.isfinite(remainder):
                    raise ValueError("effective arrival covariance must be positive definite")
                lower[row][column] = math.sqrt(remainder)
            else:
                lower[row][column] = remainder / lower[column][column]

    def whiten(values: Sequence[float]) -> list[float]:
        whitened: list[float] = []
        for index, value in enumerate(values):
            numerator = value - math.fsum(
                lower[index][j] * whitened[j] for j in range(index)
            )
            whitened.append(numerator / lower[index][index])
        return whitened

    def dot(first: Sequence[float], second: Sequence[float]) -> float:
        return math.fsum(left * right for left, right in zip(first, second))

    reference_time = events[0][1]
    elapsed = [visual_time - reference_time for _, visual_time, _ in events]
    ones = whiten([1.0] * count)
    timed = whiten(elapsed)
    observed = whiten([arrival for _, _, arrival in events])
    if not all(math.isfinite(value) for vector in (ones, timed, observed)
               for value in vector):
        raise ValueError("clock fit exceeds finite numerical range")
    weight = dot(ones, ones)
    if not math.isfinite(weight) or weight <= 0.0:
        raise ValueError("clock fit exceeds finite numerical range")
    mean_elapsed = dot(ones, timed) / weight
    centered = [time - mean_elapsed * one for time, one in zip(timed, ones)]
    rate_information = dot(centered, centered)
    if all(time == 0.0 for time in elapsed):
        return {
            "method": "CORRELATED_AFFINE_AUDIOVISUAL_CLOCK_GLS_REFERENCE",
            "event_ids": [event for event, _, _ in events],
            "reference_visual_time_s": reference_time,
            "status": "NOT_IDENTIFIABLE_AFFINE_CLOCK_RATE",
            "clock_rate": None,
            "clock_at_reference_time_s": None,
            "parameter_covariance": None,
            "uncertainty_status": "NOT_IDENTIFIABLE",
            "physical_validation_status": "UNVERIFIED",
        }
    if not math.isfinite(rate_information) or rate_information <= 0.0:
        raise ValueError("clock rate information exceeds finite numerical range")
    rate = dot(centered, observed) / rate_information
    reference_clock = dot(ones, observed) / weight - rate * mean_elapsed
    rate_variance = 1.0 / rate_information
    cross_covariance = -mean_elapsed * rate_variance
    reference_variance = 1.0 / weight + mean_elapsed * mean_elapsed * rate_variance
    residual = [measurement - rate * time - reference_clock * one
                for measurement, time, one in zip(observed, timed, ones)]
    outputs = (rate, reference_clock, rate_variance, cross_covariance,
               reference_variance, dot(residual, residual))
    if not all(math.isfinite(value) for value in outputs):
        raise ValueError("clock fit exceeds finite numerical range")
    return {
        "method": "CORRELATED_AFFINE_AUDIOVISUAL_CLOCK_GLS_REFERENCE",
        "event_ids": [event for event, _, _ in events],
        "reference_visual_time_s": reference_time,
        "status": "IDENTIFIABLE_CONDITIONAL_AFFINE_CLOCK_MODEL",
        "clock_rate": rate,
        "clock_at_reference_time_s": reference_clock,
        "parameter_order": ["clock_rate", "clock_at_reference_time_s"],
        "parameter_covariance": [[rate_variance, cross_covariance],
                                 [cross_covariance, reference_variance]],
        "weighted_residual_sum_squares": dot(residual, residual),
        "residual_degrees_of_freedom": count - 2,
        "assumptions": ["FIXED_EVENT_AUDIO_ASSOCIATION_TOPOLOGY",
                        "AFFINE_AUDIO_VISUAL_CLOCK",
                        "EXACT_VISUAL_CONTACT_TIMES_CONDITIONAL",
                        "CALIBRATED_PROPAGATION_ALREADY_SUBTRACTED",
                        "FULL_EFFECTIVE_ARRIVAL_COVARIANCE_SUPPLIED_POSITIVE_DEFINITE"],
        "uncertainty_status": "CONDITIONAL_GENERALIZED_LEAST_SQUARES_COVARIANCE",
        "model_adequacy_status": "NOT_ESTABLISHED_BY_RESIDUAL_ONLY",
        "physical_validation_status": "UNVERIFIED",
    }


def fit_affine_clock_from_joint_audio_path_covariance(
    calibrated_events: Sequence[tuple[str, float, float, float]],
    joint_audio_path_covariance_s2: Sequence[Sequence[float]],
) -> dict:
    """Transform joint audio/path covariance before the conditional fit.

    Joint order is all microphone arrivals followed by all propagation
    delays, each in the supplied event order. The caller supplies a
    calibrated joint covariance, not independent marginal variances.
    """
    if not calibrated_events:
        raise ValueError("at least one calibrated event is required")
    count = len(calibrated_events)
    width = 2 * count
    events: list[tuple[str, float, float, float]] = []
    for event, visual_time, arrival, delay in calibrated_events:
        if not isinstance(event, str) or not event:
            raise ValueError("event IDs must be nonempty strings")
        numbers: list[float] = []
        for value in (visual_time, arrival, delay):
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("timing means must be finite seconds")
            try:
                number = float(value)
            except OverflowError as error:
                raise ValueError("timing means must be finite seconds") from error
            if not math.isfinite(number):
                raise ValueError("timing means must be finite seconds")
            numbers.append(number)
        events.append((event, *numbers))
    if len({event for event, _, _, _ in events}) != count:
        raise ValueError("event IDs must be unique")
    matrix, joint_rank = _validated_joint_timing_covariance(
        joint_audio_path_covariance_s2, width
    )
    effective_covariance_exact = [
        [matrix[i][j] + matrix[count + i][count + j]
         - matrix[i][count + j] - matrix[count + i][j]
         for j in range(count)]
        for i in range(count)
    ]
    try:
        effective_covariance = [[float(value) for value in row]
                                for row in effective_covariance_exact]
    except OverflowError as error:
        raise ValueError("effective covariance exceeds finite numerical range") from error
    if any(not math.isfinite(value) for row in effective_covariance for value in row):
        raise ValueError("effective covariance exceeds finite numerical range")
    effective_events = []
    for event, visual_time, arrival, delay in events:
        effective_time = arrival - delay
        if not math.isfinite(effective_time):
            raise ValueError("effective arrival exceeds finite numerical range")
        effective_events.append((event, visual_time, effective_time))
    fit = fit_correlated_affine_audiovisual_clock(effective_events, effective_covariance)
    fit["conditional_fit_method"] = fit["method"]
    fit["method"] = "JOINT_AUDIO_PATH_COVARIANCE_AFFINE_CLOCK_REFERENCE"
    fit["joint_covariance_order"] = [
        *(f"microphone_arrival_{event}" for event, _, _, _ in events),
        *(f"propagation_delay_{event}" for event, _, _, _ in events),
    ]
    fit["joint_covariance_rank"] = joint_rank
    fit["effective_arrival_covariance_s2"] = effective_covariance
    fit["covariance_transform"] = "EXACT_LINEAR_AUDIO_MINUS_PATH_WITH_ALL_CROSS_TERMS"
    return fit


def _validated_joint_timing_covariance(
    covariance_s2: Sequence[Sequence[float]], width: int
) -> tuple[list[list[Fraction]], int]:
    if len(covariance_s2) != width or any(len(row) != width for row in covariance_s2):
        raise ValueError("joint timing covariance has wrong dimensions")
    matrix: list[list[Fraction]] = []
    for row in covariance_s2:
        converted: list[Fraction] = []
        for value in row:
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("joint timing covariance must be finite seconds squared")
            try:
                number = float(value)
            except OverflowError as error:
                raise ValueError("joint timing covariance must be finite seconds squared") from error
            if not math.isfinite(number):
                raise ValueError("joint timing covariance must be finite seconds squared")
            converted.append(Fraction.from_float(number))
        matrix.append(converted)
    if any(matrix[i][j] != matrix[j][i] for i in range(width) for j in range(i)):
        raise ValueError("joint timing covariance must be symmetric")

    remainder = [row.copy() for row in matrix]
    joint_rank = 0
    for pivot_index in range(width):
        pivot = remainder[pivot_index][pivot_index]
        if pivot < 0:
            raise ValueError("joint timing covariance must be positive semidefinite")
        if pivot == 0:
            if any(remainder[pivot_index][column] != 0
                   for column in range(pivot_index + 1, width)):
                raise ValueError("joint timing covariance has impossible exact cross term")
            continue
        joint_rank += 1
        for row in range(pivot_index + 1, width):
            for column in range(row, width):
                remainder[row][column] -= (remainder[row][pivot_index] / pivot) * remainder[column][pivot_index]
                remainder[column][row] = remainder[row][column]
    return matrix, joint_rank


def audit_uncertain_visual_time_residual_covariance(
    event_ids: Sequence[str],
    linearization_clock_rate: float,
    joint_visual_effective_audio_covariance_s2: Sequence[Sequence[float]],
) -> dict:
    """Local residual covariance only, with uncertain visual event times."""
    if (not event_ids or any(not isinstance(event, str) or not event for event in event_ids)
            or len(set(event_ids)) != len(event_ids)):
        raise ValueError("event IDs must be unique nonempty strings")
    if isinstance(linearization_clock_rate, bool) or not isinstance(
        linearization_clock_rate, (int, float)
    ):
        raise ValueError("linearization clock rate must be finite")
    try:
        rate = float(linearization_clock_rate)
    except OverflowError as error:
        raise ValueError("linearization clock rate must be finite") from error
    if not math.isfinite(rate):
        raise ValueError("linearization clock rate must be finite")
    count = len(event_ids)
    matrix, joint_rank = _validated_joint_timing_covariance(
        joint_visual_effective_audio_covariance_s2, 2 * count
    )
    exact_rate = Fraction.from_float(rate)
    residual_exact = [
        [matrix[count + i][count + j]
         + exact_rate * exact_rate * matrix[i][j]
         - exact_rate * (matrix[i][count + j] + matrix[count + i][j])
         for j in range(count)]
        for i in range(count)
    ]
    try:
        residual_covariance = [[float(value) for value in row] for row in residual_exact]
    except OverflowError as error:
        raise ValueError("residual covariance exceeds finite numerical range") from error
    if any(not math.isfinite(value) for row in residual_covariance for value in row):
        raise ValueError("residual covariance exceeds finite numerical range")
    return {
        "method": "LOCAL_UNCERTAIN_VISUAL_TIME_RESIDUAL_COVARIANCE_REFERENCE",
        "event_ids": list(event_ids),
        "joint_covariance_order": [
            *(f"visual_contact_time_{event}" for event in event_ids),
            *(f"effective_audio_arrival_{event}" for event in event_ids),
        ],
        "joint_covariance_rank": joint_rank,
        "linearization_clock_rate": rate,
        "residual_covariance_s2": residual_covariance,
        "residual_covariance_exact": [[str(value) for value in row] for row in residual_exact],
        "clock_rate_estimate": None,
        "clock_parameter_covariance": None,
        "status": "LOCAL_COVARIANCE_ONLY_NOT_AN_ERRORS_IN_VARIABLES_ESTIMATE",
        "uncertainty_status": "CONDITIONAL_FIRST_ORDER_JOINT_COVARIANCE",
        "physical_validation_status": "UNVERIFIED",
    }


def audit_two_event_clock_rate_confidence_set(
    visual_gap_estimate_s: float,
    effective_audio_gap_estimate_s: float,
    gap_covariance_s2: Sequence[Sequence[float]],
    confidence_level: float = 0.95,
) -> dict:
    """Invert the known-covariance Gaussian test for a two-event rate."""
    values = (visual_gap_estimate_s, effective_audio_gap_estimate_s, confidence_level)
    if any(isinstance(value, bool) or not isinstance(value, (int, float)) for value in values):
        raise ValueError("gap estimates and confidence level must be finite")
    try:
        visual_gap, audio_gap, level = (float(value) for value in values)
    except OverflowError as error:
        raise ValueError("gap estimates and confidence level must be finite") from error
    if not all(math.isfinite(value) for value in (visual_gap, audio_gap, level)):
        raise ValueError("gap estimates and confidence level must be finite")
    if not 0.0 < level < 1.0:
        raise ValueError("confidence level must lie strictly between zero and one")
    covariance, covariance_rank = _validated_joint_timing_covariance(gap_covariance_s2, 2)
    quantile = NormalDist().inv_cdf((1.0 + level) / 2.0)
    if not math.isfinite(quantile):
        raise ValueError("confidence level is too close to one for finite quantile")
    squared_quantile = Fraction.from_float(quantile) ** 2
    x = Fraction.from_float(visual_gap)
    y = Fraction.from_float(audio_gap)
    a = x * x - squared_quantile * covariance[0][0]
    b = -2 * (x * y - squared_quantile * covariance[0][1])
    c = y * y - squared_quantile * covariance[1][1]
    discriminant = b * b - 4 * a * c

    def endpoint(numerator: Fraction, denominator: Fraction) -> float:
        try:
            value = float(numerator / denominator)
        except OverflowError as error:
            raise ValueError("confidence endpoint exceeds finite numerical range") from error
        if not math.isfinite(value):
            raise ValueError("confidence endpoint exceeds finite numerical range")
        return value

    intervals: list[dict[str, float | None]]
    if a == 0:
        if b == 0:
            intervals = [{"lower": None, "upper": None}] if c <= 0 else []
        elif b > 0:
            intervals = [{"lower": None, "upper": endpoint(-c, b)}]
        else:
            intervals = [{"lower": endpoint(-c, b), "upper": None}]
    elif discriminant < 0:
        intervals = [] if a > 0 else [{"lower": None, "upper": None}]
    else:
        try:
            root = math.sqrt(float(discriminant))
        except OverflowError as error:
            raise ValueError("confidence endpoint exceeds finite numerical range") from error
        if not math.isfinite(root):
            raise ValueError("confidence endpoint exceeds finite numerical range")
        first = endpoint(-b - Fraction.from_float(root), 2 * a)
        second = endpoint(-b + Fraction.from_float(root), 2 * a)
        lower, upper = sorted((first, second))
        if discriminant > 0 and lower == upper:
            raise ValueError("distinct confidence endpoints unresolved at float precision")
        if a > 0:
            intervals = [{"lower": lower, "upper": upper}]
        elif discriminant == 0:
            intervals = [{"lower": None, "upper": None}]
        else:
            intervals = [{"lower": None, "upper": lower},
                         {"lower": upper, "upper": None}]
    if not intervals:
        shape = "EMPTY"
    elif len(intervals) == 2:
        shape = "DISJOINT_UNBOUNDED"
    elif intervals[0]["lower"] is None and intervals[0]["upper"] is None:
        shape = "ALL_REAL"
    elif intervals[0]["lower"] is None or intervals[0]["upper"] is None:
        shape = "ONE_SIDED_UNBOUNDED"
    elif discriminant == 0 and intervals[0]["lower"] == intervals[0]["upper"]:
        shape = "POINT"
    else:
        shape = "BOUNDED"
    return {
        "method": "TWO_EVENT_GAUSSIAN_CLOCK_RATE_CONFIDENCE_SET_REFERENCE",
        "confidence_level": level,
        "covariance_rank": covariance_rank,
        "quadratic_coefficients_exact": [str(a), str(b), str(c)],
        "set_shape": shape,
        "rate_intervals_unconstrained_real": intervals,
        "rate_domain_note": "ALGEBRAIC_REAL_RATE_SET; PHYSICAL_POSITIVITY_NOT_APPLIED",
        "assumptions": ["FIXED_EVENT_PATH_ASSOCIATION", "JOINT_GAUSSIAN_GAP_ESTIMATES",
                        "KNOWN_FULL_GAP_COVARIANCE", "AFFINE_CLOCK_RATE_SHARED_BY_PAIR"],
        "physical_validation_status": "UNVERIFIED",
    }


def audit_clock_rate_from_joint_event_time_covariance(
    calibrated_events: Sequence[tuple[str, float, float]],
    joint_event_time_covariance_s2: Sequence[Sequence[float]],
    confidence_level: float = 0.95,
) -> dict:
    """Carry full two-event timing covariance into the ratio set."""
    if len(calibrated_events) != 2:
        raise ValueError("exactly two calibrated events are required")
    events: list[tuple[str, float, float]] = []
    for event, visual_time, effective_arrival in calibrated_events:
        if not isinstance(event, str) or not event:
            raise ValueError("event IDs must be nonempty strings")
        numbers: list[float] = []
        for value in (visual_time, effective_arrival):
            if isinstance(value, bool) or not isinstance(value, (int, float)):
                raise ValueError("event times must be finite seconds")
            try:
                number = float(value)
            except OverflowError as error:
                raise ValueError("event times must be finite seconds") from error
            if not math.isfinite(number):
                raise ValueError("event times must be finite seconds")
            numbers.append(number)
        events.append((event, *numbers))
    if events[0][0] == events[1][0]:
        raise ValueError("event IDs must be unique")
    matrix, joint_rank = _validated_joint_timing_covariance(
        joint_event_time_covariance_s2, 4
    )
    transform = ((-1, 1, 0, 0), (0, 0, -1, 1))
    gap_covariance_exact = [
        [sum(Fraction(left * right) * matrix[i][j]
             for i, left in enumerate(transform[row])
             for j, right in enumerate(transform[column])
             if left and right)
         for column in range(2)]
        for row in range(2)
    ]
    try:
        gap_covariance = [[float(value) for value in row]
                          for row in gap_covariance_exact]
    except OverflowError as error:
        raise ValueError("gap covariance exceeds finite numerical range") from error
    if any(not math.isfinite(value) for row in gap_covariance for value in row):
        raise ValueError("gap covariance exceeds finite numerical range")
    visual_gap = events[1][1] - events[0][1]
    audio_gap = events[1][2] - events[0][2]
    if not math.isfinite(visual_gap) or not math.isfinite(audio_gap):
        raise ValueError("event gap exceeds finite numerical range")
    result = audit_two_event_clock_rate_confidence_set(
        visual_gap, audio_gap, gap_covariance, confidence_level
    )
    result["conditional_ratio_method"] = result["method"]
    result["method"] = "JOINT_EVENT_TIME_COVARIANCE_CLOCK_RATE_REFERENCE"
    result["event_ids"] = [event for event, _, _ in events]
    result["joint_covariance_order"] = [
        *(f"visual_contact_time_{event}" for event, _, _ in events),
        *(f"effective_audio_arrival_{event}" for event, _, _ in events),
    ]
    result["joint_covariance_rank"] = joint_rank
    result["gap_estimates_s"] = {"visual": visual_gap, "effective_audio": audio_gap}
    result["gap_covariance_s2"] = gap_covariance
    result["gap_covariance_exact"] = [[str(value) for value in row]
                                      for row in gap_covariance_exact]
    return result
