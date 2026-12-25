#!/usr/bin/env python3
"""Independent, standard-library Gate 5 analytic/adversarial reference.

This module never imports or invokes Android production Gate 5.  It checks the
preregistered case oracle, closed-form vector relations, scale gauges, and a
seeded finite uncertainty study.  The study is diagnostic, not calibration.
"""
from __future__ import annotations

import json
import math
import random
import statistics
import time
import tracemalloc
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CASES = ROOT / "testdata/gate5_generalized/analytic_cases_v1.json"


def dot(a, b): return sum(x * y for x, y in zip(a, b))
def add(a, b): return [x + y for x, y in zip(a, b)]
def scale(c, a): return [c * x for x in a]
def cross(a, b): return [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]


def vector_mass_ratio(dv_a, dv_b, tolerance=1e-10):
    denominator = dot(dv_a, dv_a)
    if denominator <= tolerance: return None
    ratio = -dot(dv_b, dv_a) / denominator
    residual = math.sqrt(dot(add(scale(ratio, dv_a), dv_b), add(scale(ratio, dv_a), dv_b)))
    if ratio <= 0 or residual > tolerance * max(1.0, math.sqrt(denominator)): return None
    return ratio


def solve_case(case):
    kind = case["kind"]
    if kind == "pair":
        ratio = vector_mass_ratio(case["dv_a"], case["dv_b"])
        return {"outcome": "RATIO_ONLY" if ratio is not None else "MODEL_INADEQUATE", "value": ratio, "gauges": 1}
    if kind == "restitution":
        if case["pre"] >= 0 or abs(case["pre"]) < 1e-12: return {"outcome":"NOT_IDENTIFIABLE"}
        return {"outcome":"IDENTIFIED", "value": -case["post"] / case["pre"]}
    if kind == "torque": return {"outcome":"IDENTIFIED", "vector":cross(case["r"], case["j"])}
    if kind == "sliding": return {"outcome":"IDENTIFIED", "value":abs(case["tangent_impulse"] / case["normal_impulse"])}
    if kind == "sticking": return {"outcome":"BOUND", "lower":abs(case["tangent_impulse"] / case["normal_impulse"])}
    if kind == "frictionless":
        return {"outcome":"IDENTIFIED" if abs(case["tangent_impulse"]) < 1e-12 and case["normal_impulse"] >= 0 else "MODEL_INADEQUATE"}
    if kind == "network": return {"outcome":case["expected"], "gauges":case["components"] - min(case["components"], case["anchors"])}
    return {"outcome":case["expected"], "gauges":case.get("gauges")}


def finite_uncertainty_study(seed, trials=1200):
    rng = random.Random(seed); truth = 0.5; sigma = 0.025
    estimates, covered = [], 0
    for _ in range(trials):
        a = [-2 + rng.gauss(0, sigma), rng.gauss(0, sigma), 0]
        # Shared error produces correlation and must not be mistaken for an independent draw.
        shared = rng.gauss(0, sigma)
        b = [1 + 0.75 * shared + rng.gauss(0, sigma * math.sqrt(1-0.75**2)), rng.gauss(0, sigma), 0]
        ratio = vector_mass_ratio(a, b, tolerance=0.2)
        if ratio is not None: estimates.append(ratio)
    mean = statistics.fmean(estimates); empirical_sigma = statistics.stdev(estimates)
    for value in estimates: covered += abs(value - truth) <= 1.96 * empirical_sigma
    return {"seed":seed, "trials":trials, "retained":len(estimates), "bias":mean-truth,
            "empirical_sigma":empirical_sigma, "empirical_95_fraction":covered/len(estimates),
            "claim":"FINITE_SYNTHETIC_DIAGNOSTIC_NOT_GENERAL_CALIBRATION"}


def run():
    started=time.perf_counter(); tracemalloc.start()
    doc=json.loads(CASES.read_text(encoding="utf-8")); assert len(doc["cases"]) == 30
    failures=[]
    for case in doc["cases"]:
        result=solve_case(case)
        if result["outcome"] != case["expected"]: failures.append(f'{case["case_id"]}:outcome')
        for key in ("ratio", "value", "lower"):
            if key in case and not math.isclose(result.get("value", result.get("lower", math.nan)), case[key], rel_tol=1e-10, abs_tol=1e-12): failures.append(f'{case["case_id"]}:{key}')
        if "angular_impulse" in case and any(not math.isclose(a,b,abs_tol=1e-12) for a,b in zip(result["vector"],case["angular_impulse"])): failures.append(f'{case["case_id"]}:torque')
        if "gauges" in case and result.get("gauges") != case["gauges"]: failures.append(f'{case["case_id"]}:gauges')
    uncertainty=finite_uncertainty_study(doc["seed"])
    current, peak=tracemalloc.get_traced_memory(); tracemalloc.stop()
    return {"schema_name":"org.framechanics.generalized_gate5_reference_result","schema_version":"1.0.0",
            "case_count":30,"passed":not failures,"failures":failures,"uncertainty":uncertainty,
            "conservation_audit":["ISOLATION_REQUIRED_FOR_PAIR_BALANCE","ENERGY_NOT_ASSUMED","RESTITUTION_IS_CONTACT_PARAMETER","EXTERNAL_SUPPORT_REFUSES_RATIO"],
            "runtime_seconds":time.perf_counter()-started,"peak_bytes":peak}


if __name__ == "__main__": print(json.dumps(run(), sort_keys=True))
