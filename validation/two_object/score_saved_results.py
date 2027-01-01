"""Independently score persisted Android JSON against decoded synthetic pixels.

Usage: python validation/two_object/score_saved_results.py MANIFEST.json
Manifest maps A,B,C,D,H to {"video":"...mp4","analysis":"...json"}.
The color masks are from the supplied independent check_inputs.py and are used
only for evaluation. No Framechanics prediction enters the reference tracks.
"""
import json
from pathlib import Path
import sys

import cv2
import numpy as np


def reference(video):
    cap = cv2.VideoCapture(str(video))
    fps = cap.get(cv2.CAP_PROP_FPS)
    result = []
    while True:
        ok, bgr = cap.read()
        if not ok:
            break
        r, g, b = cv2.split(cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB))
        masks = [(r < 105) & (g > 165) & (b > 135),
                 (r > 190) & (g > 100) & (b < 115)]
        centers = []
        for mask in masks:
            yy, xx = np.nonzero(mask)
            centers.append((float(xx.mean() + 0.5), float(yy.mean() + 0.5)) if len(xx) > 1200 else None)
        result.append(centers)
    cap.release()
    return np.asarray(result, dtype=object), fps


def fit_reference(centers, fps):
    x = np.array([[pair[0][0], pair[1][0]] for pair in centers], dtype=float)
    t = np.arange(len(x)) / fps
    meeting = int(np.argmin(x[:, 1] - x[:, 0]))
    pre = t < t[meeting] - 0.05
    post = t > t[meeting] + 0.05
    velocity = np.array([[np.polyfit(t[mask], x[mask, side], 1)[0]
                          for mask in (pre, post)] for side in range(2)])
    changes = velocity[:, 1] - velocity[:, 0]
    return t[meeting], velocity, float(-changes[1] / changes[0])


def measurement(analysis, name):
    return next((entry for entry in analysis['measurements'] if entry['name'] == name), None)


def score_positive(label, video, analysis):
    centers, fps = reference(video)
    if any(pair[0] is None or pair[1] is None for pair in centers):
        raise AssertionError(f'{label}: independent color centers unavailable')
    meeting, expected_velocity, expected_ratio = fit_reference(centers, fps)
    ratios = [m for m in analysis['measurements'] if m['name'].startswith('relative_mass_ratio_') and m['value'] is not None]
    if len(ratios) != 1:
        raise AssertionError(f'{label}: expected one admitted production ratio, found {len(ratios)}')
    ratio = ratios[0]
    left_id, right_id = ratio['name'].removeprefix('relative_mass_ratio_').split('_over_', 1)
    tracks = {track['track_id']: track for track in analysis['trajectories']}
    assert left_id in tracks and right_id in tracks, f'{label}: ratio identities missing from saved tracks'
    errors = {}
    switches = 0
    for side, body in enumerate((left_id, right_id)):
        observed = tracks[body]['samples']
        side_errors = []
        for sample in observed:
            frame_index = round(sample['presentation_time_us'] / 1_000_000 * fps)
            if frame_index < 0 or frame_index >= len(centers):
                continue
            xy = np.array([sample['x_px'], sample['y_px']]) * 2.0
            own = np.array(centers[frame_index][side], dtype=float)
            other = np.array(centers[frame_index][1 - side], dtype=float)
            own_error = float(np.linalg.norm(xy - own))
            side_errors.append(own_error)
            if own_error > float(np.linalg.norm(xy - other)):
                switches += 1
        errors['left' if side == 0 else 'right'] = {
            'samples': len(side_errors), 'median_source_px': float(np.median(side_errors)),
            'p95_source_px': float(np.percentile(side_errors, 95)),
        }
    actual_velocity = np.array([[measurement(analysis, f'{body}_{phase}_velocity_x')['value'] * 2
                                 for phase in ('pre', 'post')]
                                for body in (left_id, right_id)])
    result = {
        'expected_left_over_right': expected_ratio,
        'observed_left_over_right': ratio['value'],
        'conditional_range': [ratio['lower'], ratio['upper']],
        'relative_ratio_error': abs(ratio['value'] / expected_ratio - 1),
        'reference_source_px_s': expected_velocity.tolist(),
        'observed_source_px_s': actual_velocity.tolist(),
        'velocity_error_source_px_s': (actual_velocity - expected_velocity).tolist(),
        'track_position_error': errors, 'identity_switch_samples': switches,
        'reference_closest_approach_s': meeting,
        'reported_ids_initial_left_right': [left_id, right_id],
    }
    if result['relative_ratio_error'] > 0.1 or switches:
        raise AssertionError(f'{label}: ratio or identity acceptance failed: {result}')
    if label == 'C' and not (ratio['lower'] <= 1.0 <= ratio['upper']):
        raise AssertionError('C: range does not support equal masses')
    return result


def main():
    manifest = json.loads(Path(sys.argv[1]).read_text(encoding='utf-8'))
    analyses = {name: json.loads(Path(item['analysis']).read_text(encoding='utf-8'))
                for name, item in manifest.items()}
    scores = {name: score_positive(name, Path(manifest[name]['video']), analyses[name])
              for name in ('A', 'B', 'C', 'H')}
    a = analyses['A']['audio_rms_timeline']['maximum_bin']['start_time_us']
    b = analyses['B']['audio_rms_timeline']['maximum_bin']['start_time_us']
    scores['B_minus_A_rms_peak_us'] = b - a
    assert b - a == 400_000
    assert not any(m['name'].startswith('relative_mass_ratio_') and m['value'] is not None
                   for m in analyses['D']['measurements'])
    assert analyses['D']['audio_rms_timeline']['maximum_bin'] is not None
    assert 'IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT' in analyses['D']['withheld']
    scores['D'] = 'Visual mass withheld; acoustic RMS retained'
    print(json.dumps(scores, indent=2))


if __name__ == '__main__':
    main()
