"""Decodes the songs in tuning/songs/ for the tap lab's harness (README.md).

    python tools/tap-lab/decode.py

Writes tuning/cache/taplab/pcm/<name>.pcm: 16-bit little-endian mono at 22,050 Hz, what the phone
analyzes. <name> is a short ASCII name made from the file name; the same name is used by report.py
to find the song's Tap Studio takes.
"""
import glob
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from taps import CACHE, SONGS, load_audio  # noqa: E402

TAPLAB = os.path.join(CACHE, "taplab")


def short_name(path):
    """A short ASCII name for a song file ("Crazy Frog - Axel F.mp3" -> "crazy-frog-axel-f")."""
    stem = os.path.splitext(os.path.basename(path))[0]
    words = re.sub(r"[^A-Za-z0-9]+", " ", stem).lower().split()
    words = [w for w in words if w not in ("official", "video", "lyric", "audio", "spotisaver", "feat")]
    return "-".join(words[:4]) or f"song-{abs(hash(stem)) % 10000}"


def main():
    out = os.path.join(TAPLAB, "pcm")
    os.makedirs(out, exist_ok=True)
    for path in sorted(glob.glob(os.path.join(SONGS, "*"))):
        if not path.lower().endswith((".mp3", ".m4a", ".flac", ".ogg", ".wav", ".opus")):
            continue
        name = short_name(path)
        target = os.path.join(out, name + ".pcm")
        if os.path.exists(target):
            continue
        audio = load_audio(path)
        np.clip(np.round(audio * 32768), -32768, 32767).astype("<i2").tofile(target)
        print(f"{name}: {len(audio) / 22050:.1f} s")
    print(f"PCM files in {out}")


if __name__ == "__main__":
    main()
