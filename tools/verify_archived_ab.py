"""Verify supplied file hashes and compare stored independent references with archived RC9 outputs.

This does not execute Android or re-decode audio. For a fresh independent PCM decode, run
recompute_rms_pyav.py or the supplied verification/check_inputs.py with its dependencies.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def read_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> None:
    kit = ROOT / "testdata/synthetic_abcd"
    reference = read_json(kit / "verification/encoded_inputs.json")
    actual = read_json(ROOT / "evidence/rc9/archived_app_outputs_selected.json")
    for label in "ABCD":
        media = kit / "media" / f"{label}.mp4"
        digest = hashlib.sha256(media.read_bytes()).hexdigest().lower()
        assert digest == reference["inputs"][label]["sha256"], f"{label}: source-file hash mismatch"
        app = actual["clips"][label]
        maximum = app["audio_rms_timeline"]["maximum_bin"]
        expected = reference["inputs"][label]["rms_peak_10ms_interval_ms"]
        assert [maximum["start_time_us"] // 1000, maximum["end_time_us"] // 1000] == expected, (
            f"{label}: app/reference strongest-bin mismatch"
        )
        print(f"{label}: archived RC9 strongest bin {expected[0]}-{expected[1]} ms; "
              f"RMS {maximum['rms_full_scale']:.6f} full scale; {app['trajectory_count']} feature/region trajectories")
    a = actual["clips"]["A"]["audio_rms_timeline"]["maximum_bin"]
    b = actual["clips"]["B"]["audio_rms_timeline"]["maximum_bin"]
    shift_us = b["start_time_us"] - a["start_time_us"]
    expected_shift_us = round(reference["decoded_B_minus_A_s"] * 1_000_000)
    assert shift_us == expected_shift_us == 400_000
    assert actual["clips"]["D"]["trajectory_count"] == 0
    assert "IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT" in actual["clips"]["D"]["withheld"]
    print(f"A/B: archived app bin-start shift +{shift_us / 1000:.0f} ms; "
          f"stored independent synthetic reference +{expected_shift_us / 1000:.0f} ms")
    print("D: archived app withheld visual motion.")
    print("Scope: checks retained hashes and archived outputs. No fresh Android or PCM analysis.")


if __name__ == "__main__":
    main()

