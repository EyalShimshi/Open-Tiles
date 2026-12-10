"""Scoring a chart against Tap Studio taps: hits, density over the song, long tiles and doubles."""
import numpy as np

from taps import beat_time


def merge_times(times, gap=0.06):
    """Sorted times with taps closer than [gap] (a double) counted once."""
    times = np.sort(np.asarray(times, float))
    if len(times) == 0:
        return times
    out = [times[0]]
    for t in times[1:]:
        if t - out[-1] >= gap:
            out.append(t)
    return np.array(out)


def match(reference, estimate, tolerance):
    """Greedy one-to-one matching; returns (hits, share of [estimate] matched, share of [reference] matched)."""
    reference = np.sort(reference)
    estimate = np.sort(estimate)
    used = np.zeros(len(reference), bool)
    hits = 0
    start = 0
    for t in estimate:
        while start < len(reference) and reference[start] < t - tolerance:
            start += 1
        best = -1
        distance = tolerance + 1
        j = start
        while j < len(reference) and reference[j] <= t + tolerance:
            if not used[j] and abs(reference[j] - t) < distance:
                distance = abs(reference[j] - t)
                best = j
            j += 1
        if best >= 0:
            used[best] = True
            hits += 1
    return hits, hits / max(len(estimate), 1), hits / max(len(reference), 1)


def rows_of(tiles, beats):
    """Times of a chart's rows (a double counted once), whether each is a double, and how long each is held (s)."""
    if not tiles:
        return np.zeros(0), np.zeros(0, bool), np.zeros(0)
    tiles = sorted(tiles)
    position = np.array([t[0] for t in tiles])
    hold = np.array([t[2] for t in tiles])
    times = beat_time(position, beats)
    rows, doubles, holds = [], [], []
    i = 0
    while i < len(times):
        j = i
        while j + 1 < len(times) and abs(position[j + 1] - position[i]) < 1e-6:
            j += 1
        rows.append(times[i])
        doubles.append(j > i)
        held = hold[i:j + 1].max()
        holds.append(beat_time(position[i] + held, beats) - times[i] if held > 0 else 0.0)
        i = j + 1
    return np.array(rows), np.array(doubles), np.array(holds)


def score(take, tiles, tolerance=0.1):
    """How a chart ([(beat, lane, hold beats)]) compares with one take.

    The take's own timing lag is fitted first (people tap a little early or late, differently per
    song); tiles then count as tapped within [tolerance] seconds. Density is compared per two bars.
    """
    beats = take["beats"]
    end = take["end"]
    times, doubles, holds = rows_of(tiles, beats)
    keep = times < end
    times, doubles, holds = times[keep], doubles[keep], holds[keep]
    order = np.argsort(take["t"])
    taps = merge_times(take["t"][order])
    period = float(np.median(np.diff(beats)))
    best = None
    for lag in np.arange(-0.15, 0.1501, 0.01):
        _, recall, precision = match(times, taps - lag, tolerance)
        f = 2 * recall * precision / max(recall + precision, 1e-9)
        if best is None or f > best[0]:
            best = (f, lag, recall, precision)
    f, lag, recall, precision = best
    mine, chart = [], []
    for b in range(take["downbeat"], len(beats) - 2 * take["bpb"], 2 * take["bpb"]):
        a, z = beats[b], beats[b + 2 * take["bpb"]]
        if z > end:
            break
        mine.append(np.sum((taps - lag >= a) & (taps - lag < z)))
        chart.append(np.sum((times >= a) & (times < z)))
    mine = np.array(mine, float)
    chart = np.array(chart, float)
    rho = float(np.corrcoef(mine, chart)[0, 1]) if chart.std() > 0 and mine.std() > 0 else 0.0
    return dict(
        F=f, lag=lag, recall=recall, precision=precision, density_rho=rho,
        rows=len(times), taps=len(taps), rows_per_s=len(times) / end, taps_per_s=len(taps) / end,
        holds=float(np.mean(holds >= 0.9 * period)) if len(holds) else 0.0,
        holds_mine=float(np.mean(take["hold"] >= 0.9 * period)),
        doubles=float(np.mean(doubles)) if len(doubles) else 0.0,
        doubles_mine=(len(take["t"]) - len(taps)) / max(len(taps), 1),
    )
