"""Exact structural gauge audit for a declared small-vibration modal family.

This is a log-linear identifiability reference, not an acoustic mass
estimator. It assumes each selected mode obeys omega^2 = k/(alpha*m_body).
"""

from __future__ import annotations

import math
from collections.abc import Sequence
from fractions import Fraction


def _calibration_ids(ids: Sequence[str], modes: set[str], label: str) -> set[str]:
    if any(not isinstance(mode, str) or mode not in modes for mode in ids):
        raise ValueError(f"{label} calibration must name observed modes")
    if len(set(ids)) != len(ids):
        raise ValueError(f"{label} calibration mode IDs must be unique")
    return set(ids)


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


def audit_modal_body_mass_gauge(
    mode_ids: Sequence[str],
    calibrated_stiffness_mode_ids: Sequence[str] = (),
    calibrated_participation_mode_ids: Sequence[str] = (),
) -> dict:
    """Audit body-mass target identifiability under explicit exact calibrations."""
    if (not mode_ids or any(not isinstance(mode, str) or not mode for mode in mode_ids)
            or len(set(mode_ids)) != len(mode_ids)):
        raise ValueError("mode IDs must be unique nonempty strings")
    modes = sorted(mode_ids)
    mode_set = set(modes)
    stiffness_calibrated = _calibration_ids(calibrated_stiffness_mode_ids, mode_set, "stiffness")
    participation_calibrated = _calibration_ids(calibrated_participation_mode_ids, mode_set, "participation")
    variables = ["log_body_mass_kg", *(f"log_k_{mode}" for mode in modes),
                 *(f"log_alpha_{mode}" for mode in modes)]
    width = len(variables)
    count = len(modes)
    rows: list[list[int]] = []
    equation_ids: list[str] = []
    for index, mode in enumerate(modes):
        row = [0] * width
        row[0] = -1
        row[1 + index] = 1
        row[1 + count + index] = -1
        rows.append(row)
        equation_ids.append(f"observed_frequency_{mode}")
    for index, mode in enumerate(modes):
        if mode in stiffness_calibrated:
            row = [0] * width
            row[1 + index] = 1
            rows.append(row)
            equation_ids.append(f"independent_stiffness_calibration_{mode}")
        if mode in participation_calibrated:
            row = [0] * width
            row[1 + count + index] = 1
            rows.append(row)
            equation_ids.append(f"independent_participation_calibration_{mode}")
    rank, directions = _nullspace(rows, width)
    body_mass_identifiable = all(direction[0] == 0 for direction in directions)
    return {
        "method": "EXACT_MODAL_BODY_MASS_GAUGE_REFERENCE",
        "mode_ids": modes,
        "variable_order": variables,
        "equation_ids": equation_ids,
        "log_sensitivity_rows": rows,
        "structural_rank": rank,
        "structural_nullity": width - rank,
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "null_directions": [[float(value) for value in direction] for direction in directions],
        "body_mass_status": ("IDENTIFIABLE_CONDITIONAL_MODAL_FAMILY" if body_mass_identifiable
                             else "NOT_IDENTIFIABLE_MODAL_SCALE_GAUGE"),
        "body_mass_value_kg": None,
        "assumptions": ["FIXED_MODE_IDENTITY_FAMILY_AND_BOUNDARY",
                        "FIXED_MODAL_COORDINATE_NORMALIZATION", "LINEAR_SMALL_VIBRATION",
                        "MODE_SPECIFIC_K_AND_ALPHA", "CALIBRATIONS_INDEPENDENT_AND_EXACT_IF_LISTED"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }


def audit_shared_stiffness_modal_mass_gauge(
    mode_coefficients: Sequence[tuple[str, float]],
    calibrated_shared_stiffness: bool = False,
    calibrated_participation_mode_ids: Sequence[str] = (),
) -> dict:
    """Audit mass gauge when known modal coefficients share one stiffness scale."""
    if not mode_coefficients:
        raise ValueError("at least one mode coefficient is required")
    coefficients: dict[str, float] = {}
    for mode, coefficient in mode_coefficients:
        if not isinstance(mode, str) or not mode or mode in coefficients:
            raise ValueError("mode IDs must be unique nonempty strings")
        if isinstance(coefficient, bool) or not isinstance(coefficient, (int, float)):
            raise ValueError("mode coefficients must be positive and finite")
        try:
            number = float(coefficient)
        except OverflowError as error:
            raise ValueError("mode coefficients must be positive and finite") from error
        if not math.isfinite(number) or number <= 0.0:
            raise ValueError("mode coefficients must be positive and finite")
        coefficients[mode] = number
    if not isinstance(calibrated_shared_stiffness, bool):
        raise ValueError("shared stiffness calibration flag must be boolean")
    modes = sorted(coefficients)
    participation_calibrated = _calibration_ids(
        calibrated_participation_mode_ids, set(modes), "participation"
    )
    variables = ["log_body_mass_kg", "log_shared_stiffness_scale",
                 *(f"log_alpha_{mode}" for mode in modes)]
    width = len(variables)
    rows: list[list[int]] = []
    equation_ids: list[str] = []
    for index, mode in enumerate(modes):
        row = [0] * width
        row[0] = -1
        row[1] = 1
        row[2 + index] = -1
        rows.append(row)
        equation_ids.append(f"observed_frequency_{mode}")
    if calibrated_shared_stiffness:
        row = [0] * width
        row[1] = 1
        rows.append(row)
        equation_ids.append("independent_shared_stiffness_calibration")
    for index, mode in enumerate(modes):
        if mode in participation_calibrated:
            row = [0] * width
            row[2 + index] = 1
            rows.append(row)
            equation_ids.append(f"independent_participation_calibration_{mode}")
    rank, directions = _nullspace(rows, width)
    body_mass_identifiable = all(direction[0] == 0 for direction in directions)
    return {
        "method": "EXACT_SHARED_STIFFNESS_MODAL_MASS_GAUGE_REFERENCE",
        "mode_ids": modes,
        "known_mode_coefficients": {mode: coefficients[mode] for mode in modes},
        "variable_order": variables,
        "equation_ids": equation_ids,
        "log_sensitivity_rows": rows,
        "structural_rank": rank,
        "structural_nullity": width - rank,
        "null_directions_exact": [[str(value) for value in direction]
                                  for direction in directions],
        "null_directions": [[float(value) for value in direction] for direction in directions],
        "body_mass_status": ("IDENTIFIABLE_CONDITIONAL_MODAL_FAMILY" if body_mass_identifiable
                             else "NOT_IDENTIFIABLE_MODAL_SCALE_GAUGE"),
        "body_mass_value_kg": None,
        "assumptions": ["FIXED_MODE_IDENTITY_FAMILY_AND_BOUNDARY",
                        "FIXED_MODAL_COORDINATE_NORMALIZATION", "LINEAR_SMALL_VIBRATION",
                        "KNOWN_MODE_STIFFNESS_COEFFICIENTS", "ONE_SHARED_STIFFNESS_SCALE",
                        "CALIBRATIONS_INDEPENDENT_AND_EXACT_IF_LISTED"],
        "uncertainty_status": "NOT_MODELED_STRUCTURAL_REFERENCE",
        "physical_validation_status": "UNVERIFIED",
    }
