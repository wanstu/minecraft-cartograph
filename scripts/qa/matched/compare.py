"""Compare identical matched-QA observer runs; never certify a partial run."""
import argparse
import json
import math
import re

PHASES = ("world-first", "second", "world-return")
CONFIG = re.compile(r"MATCHED-QA config mode=(baseline|candidate) renderer=(.+?) render=(\d+) sim=(\d+) fps=(\d+) vsync=(true|false)$")
FIELDS = ("seconds", "frameN", "frameMeanMs", "frameP95Ms", "frameP99Ms", "frameMaxMs",
          "tickN", "tickMeanMs", "tickP95Ms", "tickP99Ms", "tickMaxMs", "ticksOver50")
COUNTS = ("frameN", "tickN", "ticksOver50")


def parse(lines, mode):
    config = None
    results = {}
    passed = False
    for raw in lines:
        line = raw.strip()
        if "MATCHED-QA FAIL" in line:
            raise ValueError("QA reported failure")
        if "MATCHED-QA config " in line:
            match = CONFIG.search(line)
            if not match or config is not None or match[1] != mode:
                raise ValueError("invalid/duplicate config or unexpected mode")
            config = match.groups()[1:]
        if "MATCHED-QA result " in line:
            if config is None or passed:
                raise ValueError("out-of-order result")
            payload = line.split("MATCHED-QA result ", 1)[1]
            pairs = [entry.split("=", 1) for entry in payload.split()]
            values = dict(pairs)
            phase = values.pop("phase", None)
            if (len(pairs) != len(FIELDS)+1 or tuple(results) != PHASES[:len(results)]
                    or len(results) >= len(PHASES) or phase != PHASES[len(results)]
                    or set(values) != set(FIELDS)):
                raise ValueError("invalid, duplicate or unexpected phase/fields")
            try:
                data = {k: int(v) if k in COUNTS else float(v) for k, v in values.items()}
            except ValueError as exc:
                raise ValueError("non-numeric result") from exc
            if (not all(math.isfinite(v) and v >= 0 for v in data.values())
                    or not 20 <= data["seconds"] <= 25
                    or not 20 <= data["frameN"] <= 24000
                    or not 20 <= data["tickN"] <= 2048
                    or data["ticksOver50"] > data["tickN"]):
                raise ValueError("invalid measurement range")
            for prefix in ("frame", "tick"):
                if not (0 < data[prefix+"P95Ms"] <= data[prefix+"P99Ms"] <= data[prefix+"MaxMs"]
                        and 0 < data[prefix+"MeanMs"] <= data[prefix+"MaxMs"]):
                    raise ValueError("invalid measurement percentiles")
            results[phase] = data
        if "MATCHED-QA PASS " in line:
            if passed or not line.endswith("MATCHED-QA PASS mode="+mode) or tuple(results) != PHASES:
                raise ValueError("invalid completion marker")
            passed = True
    if not passed or config is None or tuple(results) != PHASES:
        raise ValueError("incomplete QA run")
    return config, results


def compare(baseline, candidate):
    bconfig, b = parse(baseline, "baseline")
    cconfig, c = parse(candidate, "candidate")
    if bconfig != cconfig:
        raise ValueError("renderer, view distance, sim distance, FPS cap or vsync differs")
    metrics = ("frameMeanMs", "frameP95Ms", "frameP99Ms", "tickMeanMs", "tickP95Ms", "tickP99Ms")
    out = {}
    for phase in PHASES:
        row = {}
        for key in metrics:
            row[key] = {"baseline": b[phase][key], "candidate": c[phase][key],
                        "delta_ms": round(c[phase][key]-b[phase][key], 3)}
        for name, run in (("baseline", b), ("candidate", c)):
            row[name+"_fps_estimate"] = round(1000/run[phase]["frameMeanMs"], 2)
            row[name+"_ticks_over_50_fraction"] = run[phase]["ticksOver50"]/run[phase]["tickN"]
            row[name+"_sample_counts"] = {k: run[phase][k] for k in ("frameN", "tickN", "seconds")}
        out[phase] = row
    return {"observed_config": dict(zip(("renderer", "render", "sim", "fps_cap", "vsync"), bconfig)),
            "phases": out, "note": "Second phase is baseline world versus candidate map. "
            "World-first/return isolate map-installed world-view overhead. Check fixture, hardware, "
            "process exit, saves, archive/live pressure and repeated runs separately; no causal proof."}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline")
    parser.add_argument("candidate")
    args = parser.parse_args()
    try:
        with open(args.baseline, encoding="utf-8") as b, open(args.candidate, encoding="utf-8") as c:
            print(json.dumps(compare(b, c), indent=2))
    except (OSError, ValueError) as exc:
        parser.exit(2, f"invalid comparison: {exc}\n")


if __name__ == "__main__":
    main()
