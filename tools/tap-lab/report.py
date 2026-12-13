"""How the tile maker's charts compare with each other and with your Tap Studio sheets (README.md).

    python tools/tap-lab/report.py [name ...]

Reads tuning/cache/taplab/out/<name>.json, written by the harness (TapLabHarness, run by Gradle
with TAPLAB_DIR set), and prints per song: the tempo and grid, its parts (intro, build-up, drop,
climax…), and per level the row length (the scroll speed), effort per second and the busiest four
seconds (as the app rates levels), the longest run of back-to-back rows, long tiles, slides and
doubles; for songs with Tap Studio takes, how well Hard's tiles match your taps.
"""
import glob
import json
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from decode import TAPLAB, short_name  # noqa: E402
from score import match, merge_times  # noqa: E402
from taps import load_takes  # noqa: E402

LEVELS = ("easy", "normal", "hard", "hardest")
DOUBLE_EFFORT = 1.5
PEAK_SECONDS = 4.0


def times_of(beats_ms, positions):
    beats = np.asarray(beats_ms, float) / 1000
    index = np.arange(len(beats), dtype=float)
    first = beats[1] - beats[0]
    last = beats[-1] - beats[-2]
    return np.interp(
        positions,
        np.concatenate([[-64], index, [len(beats) - 1 + 64]]),
        np.concatenate([[beats[0] - 64 * first], beats, [beats[-1] + 64 * last]]),
    )


def rate(tiles, beats_ms):
    """Effort per second and the busiest four seconds' effort per second, as game/Rating.kt counts them."""
    rows = {}
    for tile in tiles:
        rows.setdefault(tile["beat"], []).append(tile)
    keys = sorted(rows)
    if not keys:
        return 0.0, 0.0, keys, np.zeros(0)
    times = times_of(beats_ms, np.array(keys))
    effort = np.array([DOUBLE_EFFORT if len(rows[k]) > 1 else 1.0 for k in keys])
    playing = max(1.0, sum(min(g, 1.0) if g > 4 else g for g in np.diff(times)))
    peak = window = 0.0
    start = 0
    for k in range(len(times)):
        window += effort[k]
        while times[k] - times[start] >= PEAK_SECONDS:
            window -= effort[start]
            start += 1
        peak = max(peak, window)
    return effort.sum() / playing, peak / PEAK_SECONDS, keys, times


def longest_run(keys, unit):
    best = run = 1
    for a, b in zip(keys, keys[1:]):
        run = run + 1 if b - a <= unit + 1e-6 else 1
        best = max(best, run)
    return best


def main():
    wanted = set(sys.argv[1:])
    takes = {}
    for take in load_takes():
        if take["song"] is not None:
            takes.setdefault(short_name(take["song"]), take)
    paths = sorted(glob.glob(os.path.join(TAPLAB, "out", "*.json")))
    if not paths:
        print("No harness output yet: run decode.py, then the harness (README.md).")
    for path in paths:
        data = json.load(open(path, encoding="utf-8"))
        name = data["name"]
        if wanted and name not in wanted:
            continue
        chart = data["chart"]
        beats = chart["beats"]
        beat_ms = float(np.median(np.diff(beats)))
        print(f"== {name}: {data['bpm']:.1f} BPM, {'steady' if data['steady'] else 'moving'} grid; drive {data['drive']:.2f}, sustain {data['sustain']:.2f}")
        print("   parts: " + "  ".join(f"{times_of(beats, s[0]):.0f}s {s[2]}" for s in data["sections"]))
        take = takes.get(name)
        for level in LEVELS:
            tiles = chart[level]["tiles"]
            unit = chart[level]["tileBeats"]
            mean, peak, keys, times = rate(tiles, beats)
            holds = sum(1 for t in tiles if t.get("hold", 0) > 0)
            slides = sum(1 for t in tiles if t.get("slide"))
            extra = ""
            if take is not None and level == "hard":
                taps = merge_times(np.sort(take["t"]))
                best = 0.0
                for lag in np.arange(-0.15, 0.151, 0.01):
                    _, p, r = match(times, taps - lag, 0.1)
                    best = max(best, 2 * p * r / max(p + r, 1e-9))
                extra = f"   F {best:.2f} against your taps ({len(taps) / take['end']:.2f}/s)"
            print(f"   {level:8s} rows of {unit * beat_ms:4.0f} ms  effort {mean:4.2f}/s  busiest {peak:4.2f}/s  "
                  f"longest run {longest_run(keys, unit):2d}  {len(keys):4d} rows  {holds:3d} long  {slides:3d} slides  "
                  f"{len(tiles) - len(keys):3d} doubles{extra}")


if __name__ == "__main__":
    main()
