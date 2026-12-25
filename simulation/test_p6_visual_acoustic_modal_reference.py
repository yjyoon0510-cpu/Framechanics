"""Independent fixture checker for conservative visual/acoustic modal compatibility.

It does not invoke Android/Kotlin code and intentionally has no mass or stiffness output.
"""

from __future__ import annotations

import json
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "testdata" / "p6_visual_acoustic_modal" / "cases_v1.json"


def evaluate(case: dict) -> str:
    visual = case["visual_frequency_interval_hz"]
    acoustic = case["acoustic_frequency_interval_hz"]
    if visual is None:
        return "NO_VISUAL_OBSERVATION"
    if not case["audio_video_clock_comparable"]:
        return "CLOCK_UNRESOLVED"
    if acoustic is None or max(visual[0], acoustic[0]) > min(visual[1], acoustic[1]):
        return "NO_COMPATIBILITY"
    return "COMPATIBLE_UNRESOLVED"


def main() -> None:
    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    for case in fixture["cases"]:
        actual = evaluate(case)
        assert actual == case["expected"], (case["id"], actual)
        assert "MASS" not in actual and "STIFFNESS" not in actual
    print(f"P6 visual/acoustic modal reference fixture: PASS ({len(fixture['cases'])}/{len(fixture['cases'])})")


if __name__ == "__main__":
    main()
