#!/usr/bin/env python3
"""Independent deterministic Gate 6 spectral-observation checks; not a production dependency."""
from __future__ import annotations

import json
from math import exp, pi, sin, sqrt
from pathlib import Path


def local_peaks(samples: list[float], sample_rate_hz: int) -> list[float]:
    """Return independently supported local DFT bins in uncalibrated sample units."""
    n = min(2048, 1 << (len(samples).bit_length() - 1))
    powers: list[tuple[int, float]] = []
    for frequency_bin in range(1, n // 2):
        real = sum(samples[index] * __import__("math").cos(2 * pi * frequency_bin * index / n) for index in range(n))
        imaginary = sum(-samples[index] * sin(2 * pi * frequency_bin * index / n) for index in range(n))
        powers.append((frequency_bin, real * real + imaginary * imaginary))
    total = max(sum(power for _, power in powers), 1e-20)
    peaks = [
        (frequency_bin, power)
        for index, (frequency_bin, power) in enumerate(powers)
        if power >= (powers[index - 1][1] if index else float("-inf"))
        and power > (powers[index + 1][1] if index + 1 < len(powers) else float("-inf"))
        and power / total >= 0.02
    ]
    return [frequency_bin * sample_rate_hz / n for frequency_bin, _ in sorted(peaks, key=lambda item: -item[1])[:8]]


def transient_count(samples: list[float]) -> int:
    blocks = [samples[index:index + 32] for index in range(0, len(samples), 32)]
    energies = [sqrt(sum(value * value for value in block) / len(block)) for block in blocks]
    baseline = max(sorted(energies)[len(energies) // 2], 1e-12)
    return sum(energy > baseline * 3 for energy in energies)


def generated_samples(case: dict[str, object], rate: int, size: int) -> list[float]:
    generator = case["generator"]
    if generator == "silence": return [0.0] * size
    if generator == "damped_tone": return [exp(-case["damping_per_second"] * index / rate) * sin(2 * pi * case["frequency_hz"] * index / rate) for index in range(size)]
    if generator == "two_tone": return [sum(amplitude * sin(2 * pi * frequency * index / rate) for frequency, amplitude in zip(case["frequencies_hz"], case["amplitudes"])) for index in range(size)]
    if generator == "tone_with_unrelated_transient":
        samples = [sin(2 * pi * case["frequency_hz"] * index / rate) for index in range(size)]
        samples[case["transient_sample_index"]] += case["transient_amplitude"]
        return samples
    if generator == "broadband_noise_lcg":
        state = case["seed"]
        samples = []
        for _ in range(size):
            state = (1664525 * state + 1013904223) & 0xffffffff
            samples.append((state / 4294967296.0) * 2.0 - 1.0)
        return samples
    if generator == "tone_with_speech_like_proxy":
        return [sin(2 * pi * case["frequency_hz"] * index / rate) + sum(amplitude * sin(2 * pi * frequency * index / rate) for frequency, amplitude in zip(case["proxy_frequencies_hz"], case["proxy_amplitudes"])) for index in range(size)]
    raise AssertionError(f"unknown generator: {generator}")


def self_test() -> None:
    document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate6/reference_cases_v1.json").read_text(encoding="utf-8"))
    repeated_document = json.loads((Path(__file__).resolve().parents[1] / "testdata/gate6/repeated_reference_cases_v1.json").read_text(encoding="utf-8"))
    rate, size = document["sample_rate_hz"], document["sample_count"]
    for case in document["cases"]:
        samples = generated_samples(case, rate, size)
        peaks = local_peaks(samples, rate)
        for expected in case["expected_frequencies_hz"]: assert any(abs(actual - expected) <= rate / size for actual in peaks), (case["case_id"], peaks)
        if not case["expected_frequencies_hz"]: assert not peaks
        assert transient_count(samples) >= case.get("minimum_transient_count", 0), (case["case_id"], transient_count(samples))
    for case in repeated_document["cases"]:
        if case["generator"] == "repeated_damped_tone": windows = [[exp(-damping * index / rate) * sin(2 * pi * case["frequency_hz"] * index / rate) for index in range(size)] for damping in case["dampings_per_second"]]
        elif case["generator"] == "repeated_two_tone": windows = [[sum(amplitude * sin(2 * pi * frequency * index / rate) for frequency, amplitude in zip(case["frequencies_hz"], case["amplitudes"])) for index in range(size)] for _ in range(case["repeat_count"])]
        else: windows = [[.7 * sin(2 * pi * frequency * index / rate) + .2 * sin(2 * pi * (frequency + 84) * index / rate) for index in range(size)] for frequency in case["frequencies_hz"]]
        per_window = [local_peaks(window, rate) for window in windows]
        repeated = [frequency for frequency in sorted({frequency for peaks in per_window for frequency in peaks}) if sum(any(abs(peak - frequency) <= rate / size for peak in peaks) for peaks in per_window) >= 2]
        for expected in case["expected_frequencies_hz"]: assert any(abs(actual - expected) <= rate / size for actual in repeated), (case["case_id"], repeated)
        if not case["expected_frequencies_hz"]: assert not repeated
    print(f"gate6 reference self-test passed: {len(document['cases'])} local and {len(repeated_document['cases'])} repeated spectral cases")


if __name__ == "__main__":
    self_test()
