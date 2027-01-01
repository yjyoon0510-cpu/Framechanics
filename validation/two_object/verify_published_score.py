"""Check the archived v49 synthetic score against fresh decoding and saved Android JSON.

This verifies reproducibility of constructed media, not physical mass accuracy.
Run from the repository root with Python 3.12 and requirements.txt installed.
"""

from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "evidence/v49/manifest.json"
ARCHIVED = ROOT / "evidence/v49/v49_saved_results_score.json"
KIT = ROOT / "testdata/synthetic_abcd/verification/encoded_inputs.json"
H_RECEIPT = ROOT / "evidence/v49/H_generation_receipt_sanitized.json"


def digest(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest().lower()


def compare(expected: object, actual: object, location: str = "score") -> None:
    if isinstance(expected, dict):
        assert isinstance(actual, dict) and expected.keys() == actual.keys(), f"{location}: keys differ"
        for key in expected:
            compare(expected[key], actual[key], f"{location}.{key}")
    elif isinstance(expected, list):
        assert isinstance(actual, list) and len(expected) == len(actual), f"{location}: list length differs"
        for index, (old, new) in enumerate(zip(expected, actual)):
            compare(old, new, f"{location}[{index}]")
    elif isinstance(expected, float):
        assert isinstance(actual, (float, int)) and math.isclose(
            expected, actual, rel_tol=1e-6, abs_tol=1e-5
        ), f"{location}: {actual} differs from archived {expected}"
    else:
        assert type(expected) is type(actual) and expected == actual, f"{location}: {actual!r} != {expected!r}"


def main() -> None:
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    archived = json.loads(ARCHIVED.read_text(encoding="utf-8"))
    kit = json.loads(KIT.read_text(encoding="utf-8"))
    h_receipt = json.loads(H_RECEIPT.read_text(encoding="utf-8"))
    assert set(manifest) == set("ABCDH")
    assert set(archived) == set("ABCDH") | {"B_minus_A_rms_peak_us"}
    analyses = {}
    for label, item in manifest.items():
        assert set(item) == {"video", "analysis"}
        video, saved = (ROOT / item["video"], ROOT / item["analysis"])
        assert video.is_file() and saved.is_file(), f"{label}: input missing"
        analysis = json.loads(saved.read_text(encoding="utf-8"))
        analyses[label] = analysis
        raw = [x for x in analysis["raw_artifacts"] if x["artifact_id"] == "imported_media"]
        assert len(raw) == 1 and raw[0]["byte_length"] == video.stat().st_size
        assert digest(video) == raw[0]["sha256"].lower(), f"{label}: media differs from saved Android source hash"
        expected_hash = kit["inputs"][label]["sha256"] if label != "H" else h_receipt["sha256"]
        assert digest(video) == expected_hash.lower(), f"{label}: original constructed video changed"

    output = subprocess.check_output(
        [sys.executable, "validation/two_object/score_saved_results.py", "evidence/v49/manifest.json"],
        cwd=ROOT, text=True, encoding="utf-8",
    )
    fresh = json.loads(output)
    compare(archived, fresh)
    assert fresh["B_minus_A_rms_peak_us"] == 400_000
    assert fresh["D"] == "Visual mass withheld; acoustic RMS retained"

    # The two files have the same encoded H.264 and the persisted visual output agrees.
    assert kit["inputs"]["A"]["h264_sha256"] == kit["inputs"]["B"]["h264_sha256"]
    assert analyses["A"]["trajectories"] == analyses["B"]["trajectories"]
    def ratios(analysis: dict) -> list[dict]:
        return [m for m in analysis["measurements"] if m["name"].startswith("relative_mass_ratio_") and m["value"] is not None]
    assert ratios(analyses["A"]) == ratios(analyses["B"])
    assert len(analyses["D"]["trajectories"]) == 0
    assert not ratios(analyses["D"])
    assert "IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT" in analyses["D"]["withheld"]
    assert analyses["D"]["audio_rms_timeline"]["maximum_bin"] is not None
    assert analyses["H"]["audio_rms_timeline"]["maximum_bin"] is None
    assert analyses["H"]["audio_rms_timeline"]["decoded_frame_count"] == 0
    assert archived["C"]["conditional_range"][0] <= 1.0 <= archived["C"]["conditional_range"][1]

    for label in "ABCH":
        result = fresh[label]
        assert result["relative_ratio_error"] < 0.10, f"{label}: ordered ratio error exceeded 10%"
        assert result["identity_switch_samples"] == 0
        assert result["reported_ids_initial_left_right"] == archived[label]["reported_ids_initial_left_right"]
        expected_count = 88 if label == "C" else 87
        tracks = {x["track_id"]: x for x in analyses[label]["trajectories"]}
        meeting = result["reference_closest_approach_s"]
        for side, body in zip(("left", "right"), result["reported_ids_initial_left_right"]):
            assert body in tracks
            samples = tracks[body]["samples"]
            assert result["track_position_error"][side]["samples"] == expected_count
            assert sum(x["presentation_time_us"] < (meeting - 0.05) * 1e6 for x in samples) >= 3
            assert sum(x["presentation_time_us"] > (meeting + 0.05) * 1e6 for x in samples) >= 3
        if label in "AB":
            assert result["conditional_range"][0] > 1.0
        if label == "H":
            assert result["conditional_range"][1] < 1.0
    print("PASS: original hashes, saved records, exact classifications/counts/IDs, and tight numerical score comparison")


if __name__ == "__main__":
    main()
