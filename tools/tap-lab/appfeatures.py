"""Python port of the app's FeatureExtractor and OnsetDetector (analysis/FeatureExtractor.kt, Onsets.kt).

Same frames, bands, flux, pitch frames and attacks as the phone computes, from 22,050 Hz mono audio.
"""
import numpy as np

SR = 22050; HOP = 220; N_ON = 1024; N_P = 4096; STRIDE = 4
FRAME_RATE = SR / HOP
TIME_OFFSET = (HOP - 0.5 * HOP) / SR

def _bands():
    binHz = SR / N_ON
    top = int(10000.0 * N_ON / SR)
    top = min(max(top, 2), N_ON // 2)
    band_of = np.full(top + 1, -1, int)
    band = -1; last = None; low = 0; midEnd = 0
    for k in range(1, top + 1):
        semi = int(np.floor(12 * np.log2(max(k * binHz, 40.0) / 40.0) + 0.5))
        if semi != last:
            band += 1; last = semi
            if k * binHz < 150.0: low = band + 1
            if k * binHz < 2000.0: midEnd = band + 1
        band_of[k] = band
    return band_of, band + 1, low, midEnd, top

def features(x):
    x = x.astype(np.float32)
    n = len(x) // HOP
    band_of, nb, low_b, mid_end, top = _bands()
    win = (0.5 - 0.5 * np.cos(2 * np.pi * np.arange(N_ON) / N_ON)).astype(np.float32)
    xp = np.concatenate([np.zeros(N_P, np.float32), x])  # pad with the longer window
    M = np.zeros((nb, top + 1), np.float32)
    for k in range(1, top + 1):
        M[band_of[k], k] = 1.0
    levels = np.empty((n, nb), np.float32)
    energy = np.empty(n, np.float32)
    for s in range(0, n, 2048):
        e = min(n, s + 2048)
        ends = (np.arange(s, e) + 1) * HOP + N_P  # index (exclusive) into xp
        idx = ends[:, None] - N_ON + np.arange(N_ON)[None, :]
        mags = np.abs(np.fft.rfft(xp[idx] * win, axis=1)).astype(np.float32)[:, :top + 1]
        bm = mags @ M.T
        levels[s:e] = np.log1p(10.0 * bm)
        hop_idx = ends[:, None] - HOP + np.arange(HOP)[None, :]
        energy[s:e] = np.sqrt((xp[hop_idx].astype(np.float64) ** 2).mean(axis=1)).astype(np.float32)
    prev = np.vstack([np.zeros((1, nb), np.float32), levels[:-1]])
    ref = prev.copy()
    ref[:, 1:] = np.maximum(ref[:, 1:], prev[:, :-1])
    ref[:, :-1] = np.maximum(ref[:, :-1], prev[:, 1:])
    rise = np.maximum(levels - ref, 0)
    flux = rise.sum(1); low = rise[:, :low_b].sum(1); high = rise[:, mid_end:].sum(1); mid = flux - low - high
    lowL = levels[:, :low_b].sum(1); midL = levels[:, low_b:mid_end].sum(1); highL = levels[:, mid_end:].sum(1)
    # pitch frames
    winP = (0.5 - 0.5 * np.cos(2 * np.pi * np.arange(N_P) / N_P)).astype(np.float32)
    pk = np.arange(0, n, STRIDE)
    binHzP = SR / N_P; nbinsP = N_P // 2 + 1
    hb = []
    for m in range(36, 89):
        f0 = 440.0 * 2 ** ((m - 69) / 12.0)
        b = [int(np.floor(f0 * h / binHzP + 0.5)) for h in range(1, 7)]
        hb.append([v for v in b if 1 <= v < nbinsP - 1])
    newPitch = np.full(len(pk), np.nan, np.float32); newStr = np.zeros(len(pk), np.float32)
    prevMag = np.zeros(nbinsP, np.float32)
    for s in range(0, len(pk), 512):
        ks = pk[s:s + 512]
        ends = (ks + 1) * HOP + N_P
        idx = ends[:, None] - N_P + np.arange(N_P)[None, :]
        mags = np.abs(np.fft.rfft(xp[idx] * winP, axis=1)).astype(np.float32)
        for j in range(len(ks)):
            r = np.maximum(mags[j] - prevMag, 0)
            prevMag = mags[j]
            rm = np.maximum(r, np.maximum(np.roll(r, 1), np.roll(r, -1)))
            scores = np.array([sum(rm[b] * (0.8 ** i) for i, b in enumerate(bins)) for bins in hb])
            best = int(np.argmax(scores)); bs = scores[best]; mean = scores.sum() / len(scores)
            if bs > 0 and bs >= 1.0 and bs >= mean * 2.0:
                newPitch[s + j] = 36 + best; newStr[s + j] = bs
    return dict(flux=flux, low=low, mid=mid, high=high, lowL=lowL, midL=midL, highL=highL, energy=energy,
                newPitch=newPitch, newStr=newStr, n=n)

def time_of(frame):
    return TIME_OFFSET + np.asarray(frame) / FRAME_RATE

def _normalize(v, active):
    ref = max(np.percentile(v[active].astype(np.float64), 99, method="linear") if active.any() else 0, 1e-6)
    return np.minimum(v / ref, 1.5).astype(np.float32)

def onsets(F):
    n = F["n"]
    loud = 20 * np.log10(F["energy"] + 1e-9) > -55.0
    active = np.zeros(n, bool)
    # Loud frames widened by 4 on each side, as the Kotlin loop does.
    idx = np.where(loud)[0]
    for d in range(-4, 5):
        j = idx + d
        j = j[(j >= 0) & (j < n)]
        active[j] = True
    total = _normalize(F["flux"], active); low = _normalize(F["low"], active); high = _normalize(F["high"], active)
    prefix = np.concatenate([[0.0], np.cumsum(total.astype(np.float64))])
    out = []
    last = -5
    for t in np.where((total >= 0.04) & active)[0]:
        v = total[t]
        a = max(0, t - 3); b = min(n - 1, t + 3)
        w = total[a:b + 1]
        # strict max with ties broken toward the earlier frame
        if (w > v).any() or (w[:t - a] == v).any():
            continue
        fr = max(0, t - 9); to = min(n, t + 7)
        if v < (prefix[to] - prefix[fr]) / (to - fr) + 0.06:
            continue
        if t - last <= 4:
            continue
        last = t
        off = 0.0
        if 1 <= t < n - 1:
            c = total[t - 1] - 2 * v + total[t + 1]
            if c < 0:
                off = float(np.clip(0.5 * (total[t - 1] - total[t + 1]) / c, -0.5, 0.5))
        p = _persistence(F, t)
        out.append((max(0.0, time_of(t) + off / FRAME_RATE), v * (0.4 + 0.6 * p), low[max(0, t - 1):t + 2].max(), high[max(0, t - 1):t + 2].max(), p))
    return np.array(out, dtype=np.float64)

def _avg(v, a, b):
    lo = min(max(a, 0), len(v) - 1); hi = min(max(b, 0), len(v) - 1)
    return v[lo:hi + 1].mean()

def _persistence(F, t):
    weighted = 0.0; total = 0.0
    for flux, level in ((F["low"], F["lowL"]), (F["mid"], F["midL"]), (F["high"], F["highL"])):
        fl = flux[t]
        if fl <= 1e-6:
            continue
        rise = _avg(level, t + 4, t + 8) - _avg(level, t - 6, t - 2)
        weighted += fl * min(max(rise / fl, 0.0), 1.0)
        total += fl
    return weighted / total if total > 0 else 0.0
