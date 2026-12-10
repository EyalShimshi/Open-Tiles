"""Compares Open Tiles' charts with your Tap Studio sheets (TUNING.md, SPEC-04 section 13).

    python tools/tap-lab/compare.py            every take in tuning/taps/
    python tools/tap-lab/compare.py --grids    also prints a few bars of each song as a grid

For every take it analyzes the song the way the phone does (appfeatures.py), makes the four
levels with the tile maker (engine_v7.py, a mirror of ChartGenerator.kt) and scores each against
your taps (score.py); the levels the app made when you recorded come along for comparison.
"""
import argparse
import os
import sys
from collections import Counter

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import appfeatures  # noqa: E402
import engine_v7  # noqa: E402
from score import merge_times, score  # noqa: E402
from taps import CACHE, beat_position, load_audio, load_takes  # noqa: E402

LEVELS = ("EASY", "NORMAL", "HARD", "HARDEST")


def features(take):
    os.makedirs(CACHE, exist_ok=True)
    path = os.path.join(CACHE, f"{take['key']}-features.npz")
    if os.path.exists(path):
        data = np.load(path)
        return {k: data[k] for k in data.files if k != "onsets"}, data["onsets"]
    audio = load_audio(take["song"])
    feats = appfeatures.features(audio)
    onsets = appfeatures.onsets(feats)
    np.savez_compressed(path, onsets=onsets, **feats)
    return feats, onsets


def lane_steps(tiles):
    rows = {}
    for beat, lane, _ in tiles:
        rows.setdefault(beat, []).append(lane)
    singles = [rows[b][0] for b in sorted(rows) if len(rows[b]) == 1]
    steps = Counter(abs(a - b) for a, b in zip(singles, singles[1:]))
    total = max(1, sum(steps.values()))
    return " ".join(f"{k}:{steps.get(k, 0) / total:.2f}" for k in range(4))


def grid_line(positions, marks, start, bars, beats_per_bar):
    cells = [" "] * (bars * beats_per_bar * 4)
    for position, mark in zip(positions, marks):
        q = int(np.round((position - start) * 4))
        if 0 <= q < len(cells):
            cells[q] = mark if cells[q] == " " else "#"
    text = ""
    for k, c in enumerate(cells):
        text += "|" if k % (beats_per_bar * 4) == 0 else (":" if k % 4 == 0 else "")
        text += c
    return text + "|"


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--grids", action="store_true", help="print a few bars of each song as a grid")
    args = parser.parse_args()
    takes = load_takes()
    if not takes:
        print("No Tap Studio files in tuning/taps/ (TUNING.md).")
        return
    for take in takes:
        if take["song"] is None:
            print(f"== {take['title']}: its song isn't in tuning/songs/, skipped")
            continue
        feats, onsets = features(take)
        grid = engine_v7.Grid(take["beats"], take["downbeat"], take["bpb"])
        song = engine_v7.SongMap(feats, onsets, grid)
        mine = merge_times(take["t"])
        print(f"== {take['title']} ({take['file']}): {len(mine)} taps, {len(mine) / take['end']:.2f}/s, "
              f"{take['bpm']} BPM; drive {song.drive:.2f}, sustain {song.sustain:.2f}")
        print(f"   {'':12s} {'rows/s':>7s} {'F':>5s} {'lag ms':>7s} {'density':>8s} {'holds':>6s} {'doubles':>8s}  lane steps |0 1 2 3|")
        charts = {}
        for seed, level in enumerate(LEVELS):
            unit, tiles = song.level(level, seed + 1)
            charts[level] = tiles
            problems = engine_v7.check_playable(unit, tiles)
            s = score(take, tiles)
            print(f"   v7 {level:8s} {s['rows_per_s']:7.2f} {s['F']:5.2f} {s['lag'] * 1000:+7.0f} {s['density_rho']:+8.2f} "
                  f"{s['holds']:6.0%} {s['doubles']:8.0%}  {lane_steps(tiles)}" + (f"  NOT PLAYABLE: {problems[:2]}" if problems else ""))
        for level, data in take["levels"].items():
            tiles = [(t["beat"], t["lane"], t["hold"]) for t in data["tiles"]]
            s = score(take, tiles)
            print(f"   app {level:7s} {s['rows_per_s']:7.2f} {s['F']:5.2f} {s['lag'] * 1000:+7.0f} {s['density_rho']:+8.2f} "
                  f"{s['holds']:6.0%} {s['doubles']:8.0%}  (made when you recorded)")
        s = score(take, charts["HARD"])
        print(f"   your taps    {s['taps_per_s']:7.2f} {'':5s} {'':7s} {'':8s} {s['holds_mine']:6.0%} {s['doubles_mine']:8.0%}  "
              f"{lane_steps([(t, int(l), 0) for t, l in zip(np.round(take['t'], 2), take['lane'])])}")
        if args.grids:
            lag = s["lag"]
            positions = beat_position(np.sort(take["t"]) - lag, take["beats"])
            held = take["hold"][np.argsort(take["t"])] >= 0.9 * float(np.median(np.diff(take["beats"])))
            for start in (take["downbeat"] + 32, take["downbeat"] + 144):
                print(f"   bars from beat {start} (16ths; T: a held tap, H: a long tile, digits: lanes)")
                print("   taps ", grid_line(positions, ["T" if h else "t" for h in held], start, 4, take["bpb"]))
                tiles = charts["HARD"]
                print("   Hard ", grid_line([t[0] for t in tiles], ["H" if t[2] > 0 else str(t[1]) for t in tiles], start, 4, take["bpb"]))


if __name__ == "__main__":
    main()
