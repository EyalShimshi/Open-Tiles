"""Which sounds do your taps follow? The round 4 study (SPEC-04 section 13.2).

    python tools/tap-lab/research/follow.py

For every take it lists sets of moments in the song ("layers") and how well the taps match each,
after fitting the take's own lateness: attacks of all kinds, the drum bands, the beats and the
eighth- and sixteenth-note grids, and, when the models are in tuning/cache/models/ (models.py),
the vocal notes heard by RMVPE and the notes heard by Basic Pitch. A high F means the taps fall on
that layer's moments and that layer's moments get tapped; "taps on layer" alone rewards dense
layers, so read the two together.
"""
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(HERE, ".."))

from taps import beat_time, load_takes  # noqa: E402
from feats import flux, hpss, load_mono, peaks, spectrogram  # noqa: E402
from layers import best_lag, bp_notes, merge_times, skyline  # noqa: E402


def attack_layers(path):
    x, sr = load_mono(path, 22050)
    spectrum, freqs, times = spectrogram(x, sr)
    harmonic, percussive = hpss(spectrum)

    def picked(env):
        env = env / (np.percentile(env, 99) + 1e-9)
        t, v = peaks(env, times, delta=0.05)
        return t[v > 0.15]

    return {
        "all attacks": picked(flux(spectrum, freqs, 30, 11000)),
        "percussive": picked(flux(percussive, freqs, 30, 11000)),
        "kick (< 150 Hz)": picked(flux(percussive, freqs, 30, 150)),
        "snare band": picked(flux(percussive, freqs, 150, 4000)),
        "hi-hats (> 4 kHz)": picked(flux(percussive, freqs, 4000, 11000)),
        "harmonic": picked(flux(harmonic, freqs, 150, 4000)),
    }


def model_layers(path):
    out = {}
    try:
        import models
        from vocal import vocal_notes
    except ImportError as e:
        print(f"   (models skipped: {e})")
        return out
    if os.path.exists(os.path.join(models.MODELS, "nmp.onnx")):
        x, _ = load_mono(path, 22050)
        maps = models.basic_pitch(x)
        notes = bp_notes(maps["StatefulPartitionedCall:1"], maps["StatefulPartitionedCall:2"])
        out["Basic Pitch notes"] = merge_times(notes[:, 0])
        out["Basic Pitch top line"] = merge_times(skyline(notes)[:, 0])
    if os.path.exists(os.path.join(models.MODELS, "rmvpe.onnx")):
        x, _ = load_mono(path, 16000)
        out["RMVPE vocal notes"] = vocal_notes(models.rmvpe_salience(x), 0.5)[:, 0]
    return out


def main():
    for take in load_takes():
        if take["song"] is None:
            continue
        taps = merge_times(take["t"], 0.06)
        end = take["end"]
        beats = take["beats"]
        grids = {
            "beats": beats,
            "eighth-note grid": beat_time(np.arange(-8, len(beats) + 8, 0.5), beats),
            "16th-note grid": beat_time(np.arange(-8, len(beats) + 8, 0.25), beats),
        }
        layers = {**attack_layers(take["song"]), **grids, **model_layers(take["song"])}
        print(f"== {take['title']}: {len(taps)} taps ({len(taps) / end:.2f}/s)")
        print(f"   {'layer':22s} {'per s':>6s} {'lag ms':>7s} {'F':>5s} {'taps on layer':>14s} {'layer tapped':>13s}")
        for name, moments in layers.items():
            moments = moments[(moments > 0) & (moments < end)]
            f, lag, on_layer, tapped = best_lag(moments, taps)
            print(f"   {name:22s} {len(moments) / end:6.1f} {lag * 1000:+7.0f} {f:5.2f} {on_layer:14.2f} {tapped:13.2f}")


if __name__ == "__main__":
    main()
