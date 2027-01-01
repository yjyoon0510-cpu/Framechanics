"""Generate the reserved silent synthetic MP4 only after production code is frozen.

Usage: python validation/two_object/generate_silent_holdout.py OUTPUT.mp4
This imports the repository's synthetic A-D renderer for identical disk appearance
and background. Requires Python 3.12, NumPy, OpenCV and Pillow; see
requirements.txt for the tested publication-verification versions.
It never writes into the supplied A-D media directory and refuses to overwrite output.
"""
import hashlib
import json
from pathlib import Path
import sys

import cv2
import numpy as np
from PIL import Image, ImageDraw

RENDERER = Path(__file__).resolve().parents[2] / "testdata" / "synthetic_abcd" / "verification"
if not (RENDERER / "make_inputs.py").is_file():
    raise RuntimeError(f"Synthetic renderer missing from repository: {RENDERER / 'make_inputs.py'}")
sys.path.insert(0, str(RENDERER))
from make_inputs import canvas, puck, TEAL, GOLD, WIDTH, HEIGHT  # noqa: E402


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    output = Path(sys.argv[1]).resolve()
    if output.exists():
        raise SystemExit(f"Refusing to overwrite existing held-out result: {output}")
    output.parent.mkdir(parents=True, exist_ok=True)
    writer = cv2.VideoWriter(str(output), cv2.VideoWriter_fourcc(*"mp4v"), 30, (WIDTH, HEIGHT))
    if not writer.isOpened():
        raise RuntimeError("MP4 video writer unavailable")
    background = canvas()
    try:
        for frame_index in range(90):
            time_from_meeting = (frame_index - 36) / 30.0
            left_x = 292.0 + (90.0 if time_from_meeting < 0 else -45.0) * time_from_meeting
            right_x = 348.0 + (-60.0 if time_from_meeting < 0 else 30.0) * time_from_meeting
            image = background.copy()
            draw = ImageDraw.Draw(image)
            puck(draw, left_x, TEAL, False)
            puck(draw, right_x, GOLD, True)
            rgb = np.asarray(image.resize((WIDTH, HEIGHT), Image.Resampling.LANCZOS))
            writer.write(cv2.cvtColor(rgb, cv2.COLOR_RGB2BGR))
    finally:
        writer.release()
    digest = hashlib.sha256(output.read_bytes()).hexdigest().upper()
    receipt = {
        "video": str(output), "sha256": digest,
        "renderer": str(RENDERER / "make_inputs.py"),
        "frames": 90, "size": [WIDTH, HEIGHT], "fps": 30, "audio": False,
        "meeting_time_s": 1.2,
        "independent_generator_velocities_px_s": {
            "initially_left": [90.0, -45.0], "initially_right": [-60.0, 30.0],
        },
    }
    output.with_suffix(".receipt.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(receipt, indent=2))


if __name__ == "__main__":
    main()
