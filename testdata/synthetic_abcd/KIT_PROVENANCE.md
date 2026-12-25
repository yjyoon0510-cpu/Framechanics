# Synthetic A/B/C/D input provenance

These four three-second, 640 × 360 H.264/AAC MP4s and the accompanying generator and verifier came from the supplied Framechanics finish kit. The original kit description states that its materials were generated with **ChatGPT assistance**. The original description and full kit remain in the owner's separate retained archive; this public summary omits its local agent launch instructions and references to files not included here.

| Clip | Constructed input | Declared strongest decoded 10 ms RMS window |
| --- | --- | --- |
| A | Teal and orange rendered disks with an imposed 2:1 ideal mass-ratio scenario; synthetic tone | 1.500–1.510 s |
| B | Same encoded video as A; synthetic tone delayed 400 ms | 1.900–1.910 s |
| C | Rendered disks with an imposed 1:1 ideal ratio; same audio as A | 1.500–1.510 s |
| D | Uniform near-black visual control; same audio as A | 1.500–1.510 s |

The kit's [encoded input specification](verification/encoded_inputs.json), [independent checker](verification/check_inputs.py) and [generator](verification/make_inputs.py) remain unmodified. Its color-based motion reference is specific to these rendered disks and uses no Framechanics prediction. A/B decoded RGB video frames were checked equal in all 90 frames during publication preparation. The sound is an independent synthetic signal: its timing and frequency do not prove that a collision occurred or identify a physical source.

The model truths are **reference values**, never RC9 application results. RC9 recovered the 400 ms strongest-bin shift but did not identify an admissible physical-body pair in A/B/C. The 10 ms bin is a measurement window, not a confidence interval.
