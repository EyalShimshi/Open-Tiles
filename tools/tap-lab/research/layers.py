"""Event layers for matching taps: Basic Pitch notes, percussive onsets, grids."""
import numpy as np
from scipy.ndimage import maximum_filter1d
from feats import spectrogram, hpss, flux, peaks

BP_FPS = 22050 / 256

def bp_maps(npz):
    d = np.load(npz)
    return d["StatefulPartitionedCall:1"], d["StatefulPartitionedCall:2"], d["StatefulPartitionedCall:0"]  # note, onset, contour

def bp_notes(note, onset, on_thr=0.5, note_thr=0.3, min_frames=4, tol=11):
    """Notes as (start_s, end_s, midi, amp)."""
    T, P = note.shape
    pk = (onset == maximum_filter1d(onset, size=3, axis=0)) & (onset > on_thr)
    out = []
    for p in range(P):
        ks = np.where(pk[:, p])[0]
        for i, k in enumerate(ks):
            nxt = ks[i + 1] if i + 1 < len(ks) else T
            e = k; miss = 0
            while e + 1 < nxt and miss < tol:
                e += 1
                miss = miss + 1 if note[e, p] < note_thr else 0
            e -= miss
            if e - k + 1 < min_frames:
                continue
            amp = float(note[k:e + 1, p].mean())
            out.append((k / BP_FPS, (e + 1) / BP_FPS, p + 21, amp, float(onset[k, p])))
    out.sort()
    return np.array(out) if out else np.zeros((0, 5))

def skyline(notes, min_midi=48, window=0.05):
    """Onsets of notes that are the highest sounding note at their start (a lead-line proxy)."""
    keep = []
    for i, (s, e, m, a, o) in enumerate(notes):
        if m < min_midi:
            continue
        sounding = notes[(notes[:, 0] <= s + window) & (notes[:, 1] > s + window) & (notes[:, 2] > m)]
        if len(sounding) == 0:
            keep.append(i)
    return notes[keep]

def merge_times(ts, gap=0.05):
    ts = np.sort(np.asarray(ts))
    if len(ts) == 0:
        return ts
    out = [ts[0]]
    for t in ts[1:]:
        if t - out[-1] >= gap:
            out.append(t)
    return np.array(out)

def match(ref, est, tol=0.06):
    """Greedy one-to-one matching; returns (hits, precision of est vs ref, recall of ref)."""
    ref = np.sort(ref); est = np.sort(est)
    used = np.zeros(len(ref), bool)
    hits = 0
    j0 = 0
    for t in est:
        while j0 < len(ref) and ref[j0] < t - tol:
            j0 += 1
        best = -1; bd = tol + 1
        j = j0
        while j < len(ref) and ref[j] <= t + tol:
            if not used[j] and abs(ref[j] - t) < bd:
                bd = abs(ref[j] - t); best = j
            j += 1
        if best >= 0:
            used[best] = True; hits += 1
    p = hits / max(len(est), 1); r = hits / max(len(ref), 1)
    return hits, p, r

def best_lag(ref, taps, tol=0.06, lags=np.arange(-0.15, 0.1501, 0.005)):
    best = None
    for L in lags:
        h, p, r = match(ref, taps - L, tol)
        f = 2 * p * r / max(p + r, 1e-9)
        if best is None or f > best[0]:
            best = (f, L, p, r)
    return best
