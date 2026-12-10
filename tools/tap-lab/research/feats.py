"""Audio features for the round 4 lab: decoding, STFT flux per band, HPSS."""
import os
import sys

import numpy as np
from scipy.signal import stft as _stft
from scipy.ndimage import maximum_filter1d, median_filter

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from taps import load_audio  # noqa: E402

def load_mono(path, sr_out=22050):
    return load_audio(path, sr_out), sr_out

def spectrogram(x, sr, n_fft=2048, hop=220):
    # frames centred at k*hop/sr
    pad = n_fft // 2
    xp = np.pad(x, (pad, pad))
    n = 1 + (len(xp) - n_fft) // hop
    idx = np.arange(n_fft)[None, :] + hop * np.arange(n)[:, None]
    win = np.hanning(n_fft).astype(np.float32)
    frames = xp[idx] * win
    S = np.abs(np.fft.rfft(frames, axis=1)).astype(np.float32)
    freqs = np.fft.rfftfreq(n_fft, 1 / sr)
    times = np.arange(n) * hop / sr
    return S, freqs, times

def hpss(S, kh=17, kp=17):
    H = median_filter(S, size=(kh, 1))
    P = median_filter(S, size=(1, kp))
    eps = 1e-9
    mH = H ** 2 / (H ** 2 + P ** 2 + eps)
    return S * mH, S * (1 - mH)

def flux(S, freqs, lo, hi, lag=1, maxf=3):
    band = (freqs >= lo) & (freqs < hi)
    L = np.log1p(100 * S[:, band])
    ref = maximum_filter1d(L, size=maxf, axis=1)  # superflux-style vibrato suppression
    d = L[lag:] - ref[:-lag]
    d = np.maximum(d, 0).sum(axis=1)
    return np.concatenate([np.zeros(lag), d])

def peaks(env, times, pre=3, post=3, delta=0.0, wait=3):
    """Local maxima above a moving mean, at most one per `wait` frames."""
    n = len(env)
    mx = maximum_filter1d(env, size=pre + post + 1, origin=(pre - post) // 2)
    from scipy.ndimage import uniform_filter1d
    mean = uniform_filter1d(env, size=2 * 10 + 1)
    cand = np.where((env == mx) & (env > mean + delta))[0]
    out = []
    last = -10 ** 9
    for k in cand:
        if k - last >= wait:
            out.append(k); last = k
    out = np.array(out, int)
    return times[out], env[out]
