"""Summarise Macrobenchmark results (and compare them with main, measured on the same machine).

usage: bench_summary.py <label> <results dir> [<previous results dir>]
Prints a Markdown table; lines that got more than 10 % slower are marked, and a
GitHub warning is printed for each.
"""
import json
import pathlib
import sys

WANT = [  # (test, metric, statistic, what it is)
    ("startup", "timeToInitialDisplayMs", "median", "Start: first frame (ms)"),
    ("startup", "timeToFullDisplayMs", "median", "Start: Home with the catalog (ms)"),
    ("scrollHome", "frameDurationCpuMs", "P50", "Home scrolling: frame time, typical (ms)"),
    ("scrollHome", "frameDurationCpuMs", "P90", "Home scrolling: frame time, slowest 10% (ms)"),
    ("scrollHome", "frameOverrunMs", "P90", "Home scrolling: late by, slowest 10% (ms)"),
    ("openSeries", "frameDurationCpuMs", "P50", "Open a series: frame time, typical (ms)"),
    ("openSeries", "frameDurationCpuMs", "P90", "Open a series: frame time, slowest 10% (ms)"),
    ("openFromBrowse", "frameDurationCpuMs", "P50", "Open a series from Browse: frame time, typical (ms)"),
    ("openFromBrowse", "frameDurationCpuMs", "P90", "Open a series from Browse: frame time, slowest 10% (ms)"),
    ("tvRowFocus", "frameDurationCpuMs", "P50", "TV: moving along rows, frame time, typical (ms)"),
    ("tvRowFocus", "frameDurationCpuMs", "P90", "TV: moving along rows, frame time, slowest 10% (ms)"),
]
WORSE = 0.10


def load(folder):
    out = {}
    if not folder:
        return out
    for f in pathlib.Path(folder).rglob("*benchmarkData.json"):
        try:
            data = json.loads(f.read_text())
        except ValueError:
            continue
        for b in data.get("benchmarks", []):
            vals = {**b.get("metrics", {}), **b.get("sampledMetrics", {})}
            for name, stats in vals.items():
                for k, v in stats.items():
                    if isinstance(v, (int, float)):
                        out[(b["name"], name, k)] = v
    return out


def main():
    label, now_dir = sys.argv[1], sys.argv[2]
    before = load(sys.argv[3] if len(sys.argv) > 3 else None)
    now = load(now_dir)
    print(f"### {label}\n")
    if not now:
        print("No results (the benchmark did not run; see the log).\n")
        return
    print("| | This version | Main | |\n|---|---|---|---|")
    for test, metric, stat, what in WANT:
        v = now.get((test, metric, stat))
        if v is None:
            continue
        b = before.get((test, metric, stat))
        mark = ""
        if b:
            change = (v - b) / b
            mark = f"{change:+.0%}"
            if change > WORSE:
                mark += " ⚠️"
                print(f"::warning::{label}: {what} got slower: {b:.1f} -> {v:.1f}", file=sys.stderr)
        print(f"| {what} | {v:.1f} | {'' if b is None else f'{b:.1f}'} | {mark} |")
    print()


if __name__ == "__main__":
    main()
