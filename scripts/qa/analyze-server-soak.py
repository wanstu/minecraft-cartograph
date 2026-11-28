#!/usr/bin/env python3
"""Summarize the managed server soak's JSONL, without claiming leak freedom."""
import argparse
import json
import re
import statistics
from pathlib import Path


def analyze(rows, expected_minutes=120):
    if not rows:
        raise ValueError("no samples")
    minutes = [r["minute"] for r in rows]
    if any(type(m) is not int or m < 0 or m > expected_minutes for m in minutes):
        raise ValueError("invalid minute")
    if minutes != sorted(set(minutes)):
        raise ValueError("duplicate or out-of-order minute")
    samples = []
    for r in rows:
        m = r["minute"]
        elapsed = float(r["elapsed_seconds"])
        if not m * 60 <= elapsed <= m * 60 + 60:
            raise ValueError(f"sample {m} outside its observation window")
        if r["explicit_gc"] is not (m % 10 == 0):
            raise ValueError(f"incorrect explicit GC flag at {m}")
        fields = {}
        for line in r["process"]:
            match = re.fullmatch(r"(VmRSS|VmHWM|Threads):\s*(\d+)(?:\s+kB)?", line)
            if match:
                fields[match[1]] = int(match[2])
        heap = re.search(r"garbage-first heap\s+total\s+(\d+)K,\s+used\s+(\d+)K", r["heap"])
        if not heap or not all(k in fields for k in ("VmRSS", "VmHWM", "Threads")):
            raise ValueError(f"missing resource data at {m}")
        total, used = map(int, heap.groups())
        if not 0 < used <= total or not 0 < fields["VmRSS"] <= fields["VmHWM"] or fields["Threads"] <= 0:
            raise ValueError(f"invalid resource data at {m}")
        samples.append(dict(minute=m, elapsed=elapsed, gc=r["explicit_gc"], heap_used_kib=used,
                            heap_total_kib=total, rss_kib=fields["VmRSS"], threads=fields["Threads"]))
    gc = [s for s in samples if s["gc"]]
    missing = sorted(set(range(minutes[-1]+1)) - set(minutes))
    complete = minutes == list(range(expected_minutes+1)) and samples[-1]["elapsed"] >= expected_minutes*60
    result = dict(sample_count=len(samples), last_minute=minutes[-1], expected_minutes=expected_minutes,
                  missing_minutes=missing, observation_complete=complete,
                  latest=samples[-1], peak_rss_kib=max(s["rss_kib"] for s in samples),
                  peak_threads=max(s["threads"] for s in samples),
                  post_gc=[dict(minute=s["minute"], heap_used_kib=s["heap_used_kib"]) for s in gc])
    if len(gc) >= 2:
        result["post_gc_change_kib"] = gc[-1]["heap_used_kib"] - gc[0]["heap_used_kib"]
        result["post_gc_last3_range_kib"] = max(s["heap_used_kib"] for s in gc[-3:])-min(s["heap_used_kib"] for s in gc[-3:])
        result["post_gc_median_kib"] = statistics.median(s["heap_used_kib"] for s in gc)
    result["qualification"] = "Resource samples only. Check process exit, final save, capture errors, tick latency and workload separately; no automatic leak verdict."
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("jsonl", type=Path)
    p.add_argument("--minutes", type=int, default=120)
    args = p.parse_args()
    try:
        if args.minutes <= 0:
            raise ValueError("minutes must be positive")
        # A concurrently appended line may be incomplete. Only a non-newline
        # terminated tail is ignored; malformed completed records fail.
        raw = args.jsonl.read_bytes()
        lines = raw.splitlines(keepends=True)
        if lines and not lines[-1].endswith(b"\n"):
            lines.pop()
        result = analyze([json.loads(line) for line in lines], args.minutes)
    except (ValueError, KeyError, TypeError, OSError) as exc:
        p.exit(2, f"invalid observation: {exc}\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
