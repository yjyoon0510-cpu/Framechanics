"""Fresh independent decoded-PCM RMS check of the supplied synthetic A/B inputs.

Requires PyAV and NumPy. Does not run Framechanics, alter inputs, or infer contact.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

import av
import numpy as np

ROOT = Path(__file__).resolve().parent.parent


def decoded_bins(path: Path) -> tuple[int, int, float]:
    with av.open(str(path)) as container:
        stream = container.streams.audio[0]
        assert stream.rate == 48_000 and stream.channels == 1
        frames = list(container.decode(stream))
        assert frames and frames[0].pts == 0
        samples = np.concatenate([frame.to_ndarray().reshape(-1) for frame in frames]).astype(np.float64)
    assert len(samples) >= 144_000
    bins = np.array([np.sqrt(np.mean(samples[i:i + 480] ** 2)) for i in range(0, len(samples), 480)])
    index = int(np.argmax(bins))
    return len(samples), index, float(bins[index])


def main() -> None:
    root = ROOT / "testdata/synthetic_abcd"
    app = json.loads((ROOT / "evidence/rc9/archived_app_outputs_selected.json").read_text(encoding="utf-8"))
    reference = json.loads((root / "verification/encoded_inputs.json").read_text(encoding="utf-8"))
    indices = {}
    for label in "AB":
        media = root / "media" / f"{label}.mp4"
        assert hashlib.sha256(media.read_bytes()).hexdigest() == reference["inputs"][label]["sha256"]
        samples, index, peak = decoded_bins(media)
        expected = reference["inputs"][label]["rms_peak_10ms_interval_ms"]
        archived = app["clips"][label]["audio_rms_timeline"]["maximum_bin"]
        assert [index * 10, index * 10 + 10] == expected
        assert archived["start_time_us"] == index * 10_000
        indices[label] = index
        print(f"{label}: fresh independent decoder {samples} samples, peak {index * 10}-{index * 10 + 10} ms, "
              f"RMS {peak:.6f}; archived RC9 RMS {archived['rms_full_scale']:.6f}")
    assert indices["B"] - indices["A"] == 40
    print("B-A strongest-bin shift: +400 ms. Decoder amplitudes may differ slightly.")
    print("Scope: synthetic PCM timing only; no fresh Android run or physical contact validation.")


if __name__ == "__main__":
    main()

