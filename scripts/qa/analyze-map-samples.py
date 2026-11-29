"""Summarize private X11 map ROI samples, not every presented GPU frame."""
import argparse
import csv
import json
import math
import statistics


def analyze(stream, pixels):
    if pixels <= 0:
        raise ValueError('positive ROI area required')
    phases = {}
    previous_time = None
    for row in csv.DictReader(stream, delimiter='\t'):
        phase = row['phase']
        timestamp = float(row['monotonic_s'])
        dark = int(row['near_black_pixels'])
        changed = int(row['changed_pixels'])
        if (not phase or not math.isfinite(timestamp) or
                (previous_time is not None and timestamp <= previous_time) or
                not 0 <= dark <= pixels or not -1 <= changed <= pixels or
                (changed == -1) != (previous_time is None)):
            raise ValueError('invalid or nonmonotonic sample')
        previous_time = timestamp
        phases.setdefault(phase, []).append((timestamp, dark, changed))
    if not phases:
        raise ValueError('no samples')
    result = {}
    for phase, rows in phases.items():
        gaps = [b[0] - a[0] for a, b in zip(rows, rows[1:])]
        result[phase] = {
            'samples': len(rows),
            'span_s': round(rows[-1][0] - rows[0][0], 3),
            'median_gap_s': round(statistics.median(gaps), 3) if gaps else None,
            'max_gap_s': round(max(gaps), 3) if gaps else None,
            'near_black_samples': sum(dark > 0 for _, dark, _ in rows),
            'max_near_black_pixels': max(dark for _, dark, _ in rows),
            'max_near_black_fraction': max(dark for _, dark, _ in rows) / pixels,
            'changed_samples': sum(changed > 0 for _, _, changed in rows),
        }
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('tsv')
    parser.add_argument('--pixels', required=True, type=int, help='sample ROI pixel count')
    args = parser.parse_args()
    with open(args.tsv, encoding='utf-8', newline='') as stream:
        print(json.dumps(analyze(stream, args.pixels), indent=2))


if __name__ == '__main__':
    main()
