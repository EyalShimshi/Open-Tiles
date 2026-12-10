"""Vocal note events from RMVPE salience."""
import numpy as np
from scipy.ndimage import median_filter, maximum_filter1d, uniform_filter1d
from models import rmvpe_decode

RM_FPS = 100.0

def vocal_track(sal, thr=0.5):
    f0, conf = rmvpe_decode(sal.astype(np.float32), thred=0.03)
    midi = np.where(f0 > 0, 69 + 12 * np.log2(np.maximum(f0, 1e-6) / 440.0), np.nan)
    voiced = (conf > thr) & (f0 > 0)
    return midi, conf, voiced

def vocal_notes(sal, thr=0.5, min_len=0.06, jump=0.8, settle=4):
    """Segments of voiced frames split at pitch changes; returns (start, end, midi, conf_mean)."""
    midi, conf, voiced = vocal_track(sal, thr)
    T = len(midi)
    # fill tiny unvoiced gaps (<= 2 frames)
    v = voiced.copy()
    for k in range(1, T - 2):
        if not v[k] and v[k - 1] and (v[k + 1] or v[k + 2]):
            v[k] = True
    m = np.where(v, np.nan_to_num(midi, nan=0), np.nan)
    # smooth pitch within voiced runs
    ms = m.copy()
    notes = []
    k = 0
    while k < T:
        if not v[k]:
            k += 1; continue
        s = k
        while k < T and v[k]:
            k += 1
        e = k  # [s, e)
        seg = median_filter(np.nan_to_num(m[s:e]), size=5, mode="nearest")
        # split at sustained pitch changes
        starts = [0]
        ref = np.median(seg[:settle]) if e - s >= settle else seg[0]
        j = 1
        while j < len(seg):
            if abs(seg[j] - ref) > jump:
                # require the new pitch to hold for `settle` frames
                nxt = seg[j:j + settle]
                if len(nxt) >= settle and np.all(np.abs(nxt - np.median(nxt)) < 0.5):
                    starts.append(j); ref = np.median(nxt); j += settle; continue
            else:
                ref = 0.9 * ref + 0.1 * seg[j]
            j += 1
        starts.append(len(seg))
        for a, b in zip(starts[:-1], starts[1:]):
            if (b - a) / RM_FPS >= min_len:
                notes.append(((s + a) / RM_FPS, (s + b) / RM_FPS, float(np.median(seg[a:b])), float(conf[s + a:s + b].mean())))
    return np.array(notes) if notes else np.zeros((0, 4))
