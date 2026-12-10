"""Tap Studio files and the songs they were recorded on (TUNING.md).

The files go in tuning/taps/ and the songs in tuning/songs/ at the top of the repository; both
folders are git-ignored. Decoded audio and features are cached in tuning/cache/.
"""
import glob
import json
import os
import re
import unicodedata
from math import gcd

import numpy as np

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
TAPS = os.path.join(ROOT, "tuning", "taps")
SONGS = os.path.join(ROOT, "tuning", "songs")
CACHE = os.path.join(ROOT, "tuning", "cache")
AUDIO_EXTENSIONS = (".mp3", ".m4a", ".flac", ".ogg", ".wav", ".opus")


def _normalize(text):
    text = unicodedata.normalize("NFKC", text or "").lower()
    return re.sub(r"[\W_]+", " ", text).strip()


def slug(text):
    """A short ASCII (or Hebrew) name for printing and cache files."""
    words = _normalize(text).split()
    return "-".join(words[:4])[:32] or "song"


def find_song(title, artist=None, file_name=None):
    """The audio file in tuning/songs/ whose name contains the song's title (or its file name)."""
    files = [p for p in glob.glob(os.path.join(SONGS, "*")) if p.lower().endswith(AUDIO_EXTENSIONS)]
    wanted = _normalize(title)
    for path in files:
        if file_name and os.path.basename(path) == file_name:
            return path
    for path in files:
        if wanted and wanted in _normalize(os.path.basename(path)):
            return path
    if artist:
        for path in files:
            name = _normalize(os.path.basename(path))
            if _normalize(artist) in name and wanted.split()[0] in name:
                return path
    return None


def load_takes():
    """Every recording in tuning/taps/, newest file last; one dict per take."""
    out = []
    for path in sorted(glob.glob(os.path.join(TAPS, "*.json"))):
        data = json.load(open(path, encoding="utf-8"))
        if data.get("format") != "open-tiles-taps":
            continue
        for song in data["songs"]:
            audio = find_song(song["title"], song.get("artist"), song.get("fileName"))
            for take in song["takes"]:
                taps = take["taps"]
                if not taps:
                    continue
                out.append(dict(
                    key=slug(song["title"]), title=song["title"], artist=song.get("artist"), song=audio,
                    file=os.path.basename(path), beats=np.array(song["beats"], float) / 1000.0,
                    bpm=song["bpm"], bpb=song["beatsPerBar"], downbeat=song["downbeat"],
                    levels=song.get("levels", {}), dur=song["durationMs"] / 1000.0,
                    t=np.array([x["ms"] for x in taps], float) / 1000.0,
                    lane=np.array([x["lane"] for x in taps], int),
                    hold=np.array([x["holdMs"] for x in taps], float) / 1000.0,
                    offset=take["offsetMs"], end=take["endMs"] / 1000.0, complete=take["complete"],
                ))
    return out


def load_audio(path, rate=22050):
    """Mono audio at [rate], as the app's 16-bit samples (-1 to 1); cached."""
    import soundfile as sf
    from scipy.signal import resample_poly
    os.makedirs(CACHE, exist_ok=True)
    key = os.path.join(CACHE, slug(os.path.basename(path)) + f"-{rate}.npy")
    if os.path.exists(key):
        return np.load(key)
    x, sr = sf.read(path, dtype="float32", always_2d=True)
    x = x.mean(axis=1)
    if sr != rate:
        g = gcd(sr, rate)
        x = resample_poly(x, rate // g, sr // g).astype(np.float32)
    x = (np.round(np.clip(x, -1, 1) * 32767) / 32768).astype(np.float32)
    np.save(key, x)
    return x


def beat_time(position, beats):
    """Time (s) of a fractional beat position on the grid, extended past both ends."""
    idx = np.arange(len(beats), dtype=float)
    p0 = beats[1] - beats[0]
    p1 = beats[-1] - beats[-2]
    b = np.concatenate([[beats[0] - 64 * p0], beats, [beats[-1] + 64 * p1]])
    i = np.concatenate([[-64.0], idx, [len(beats) - 1 + 64.0]])
    return np.interp(position, i, b)


def beat_position(times, beats):
    """Fractional beat position of times (s) on the grid."""
    idx = np.arange(len(beats), dtype=float)
    p0 = beats[1] - beats[0]
    p1 = beats[-1] - beats[-2]
    b = np.concatenate([[beats[0] - 64 * p0], beats, [beats[-1] + 64 * p1]])
    i = np.concatenate([[-64.0], idx, [len(beats) - 1 + 64.0]])
    return np.interp(times, b, i)
