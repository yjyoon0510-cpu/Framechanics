"""Independent, lightweight reference check for the frozen P12 mass-graph fixture.

This validates the fixture mathematics only. Android/Kotlin implementation
verification remains pending the consolidated safe Gradle execution.
"""

from __future__ import annotations

import json
import math
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "testdata" / "p12_mass_graph" / "sequential_relative_mass_v1.json"


def solve(rows: list[dict]) -> tuple[bool, dict[str, float], str | None]:
    if any(
        not row["first"].strip()
        or not row["second"].strip()
        or row["first"] == row["second"]
        or not math.isfinite(row["ratio_first_over_second"])
        or row["ratio_first_over_second"] <= 0.0
        or not math.isfinite(row["sigma_log_ratio"])
        or row["sigma_log_ratio"] <= 0.0
        or not row["dependency_group"].strip()
        or not row.get("provenance_ids")
        or any(not value.strip() for value in row["provenance_ids"])
        for row in rows
    ):
        return False, {}, "P12_MASS_GRAPH_INVALID_CONSTRAINT"
    if len(rows) < 2:
        return False, {}, "P12_MASS_GRAPH_AT_LEAST_TWO_INDEPENDENT_CONSTRAINTS_REQUIRED"
    if len({row["dependency_group"] for row in rows}) != len(rows):
        return False, {}, "P12_MASS_GRAPH_DEPENDENCY_GROUPS_NOT_INDEPENDENT"
    bodies = sorted({row[key] for row in rows for key in ("first", "second")})
    if len(bodies) < 3:
        return False, {}, "P12_MASS_GRAPH_AT_LEAST_THREE_BODIES_REQUIRED"
    adjacent = {body: set() for body in bodies}
    for row in rows:
        adjacent[row["first"]].add(row["second"])
        adjacent[row["second"]].add(row["first"])
    reached = {bodies[0]}
    pending = [bodies[0]]
    while pending:
        current = pending.pop()
        for neighbor in adjacent[current]:
            if neighbor not in reached:
                reached.add(neighbor)
                pending.append(neighbor)
    if len(reached) != len(bodies):
        return False, {}, "P12_MASS_GRAPH_DISCONNECTED_COMPONENTS"
    anchor = bodies[0]
    variables = bodies[1:]
    index = {body: position for position, body in enumerate(variables)}
    normal = [[0.0 for _ in variables] for _ in variables]
    rhs = [0.0 for _ in variables]
    for row in rows:
        vector = [0.0 for _ in variables]
        if row["first"] in index:
            vector[index[row["first"]]] += 1.0
        if row["second"] in index:
            vector[index[row["second"]]] -= 1.0
        weight = 1.0 / row["sigma_log_ratio"] ** 2
        observation = math.log(row["ratio_first_over_second"])
        for i in range(len(vector)):
            rhs[i] += weight * vector[i] * observation
            for j in range(len(vector)):
                normal[i][j] += weight * vector[i] * vector[j]
    augmented = [normal[i] + [rhs[i]] for i in range(len(variables))]
    for column in range(len(variables)):
        pivot = max(range(column, len(variables)), key=lambda row: abs(augmented[row][column]))
        if abs(augmented[pivot][column]) < 1e-12:
            return False, {}, "P12_MASS_GRAPH_SINGULAR_OR_UNIDENTIFIABLE"
        augmented[column], augmented[pivot] = augmented[pivot], augmented[column]
        divisor = augmented[column][column]
        augmented[column] = [value / divisor for value in augmented[column]]
        for row in range(len(variables)):
            if row != column:
                factor = augmented[row][column]
                augmented[row] = [value - factor * pivot_value for value, pivot_value in zip(augmented[row], augmented[column])]
    logs = {anchor: 0.0, **{body: augmented[position][-1] for position, body in enumerate(variables)}}
    dof = len(rows) - len(variables)
    standardized = math.sqrt(sum(((logs[row["first"]] - logs[row["second"]] - math.log(row["ratio_first_over_second"])) / row["sigma_log_ratio"]) ** 2 for row in rows) / dof) if dof > 0 else 0.0
    if standardized > 3.0:
        return False, {}, "P12_MASS_GRAPH_CONSTRAINTS_INCONSISTENT"
    return True, {body: math.exp(value) for body, value in logs.items()}, None


def main() -> None:
    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    for case in fixture["cases"]:
        admitted, masses, diagnostic = solve(case["constraints"])
        assert admitted is case["expected_admitted"], case["id"]
        if admitted:
            for body, expected in case["expected_normalized_mass"].items():
                assert math.isclose(masses[body], expected, rel_tol=0.0, abs_tol=1e-12), (case["id"], body, masses[body], expected)
        else:
            assert diagnostic == case["expected_diagnostic"], (case["id"], diagnostic)
    print(f"P12 mass-graph reference fixture: PASS ({len(fixture['cases'])}/{len(fixture['cases'])})")


if __name__ == "__main__":
    main()
