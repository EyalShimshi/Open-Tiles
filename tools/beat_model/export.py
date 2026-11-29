"""Exports the Beat This! beat tracker to ONNX for Open Tiles, checks the export against PyTorch,
and writes reference data that the app's unit tests compare its own Kotlin pipeline with.

Beat This! is by Francesco Foscarin, Jan Schlüter and Gerhard Widmer (ISMIR 2024),
https://github.com/CPJKU/beat_this, MIT license (code and model weights).

CI runs this before every build that doesn't have the outputs cached (.github/workflows/build.yml).
The outputs are not committed:
  app/src/main/assets/beat_this_small0.onnx        the model the app runs
  app/src/test/resources/beat_reference/
    signal.wav       a 40 s synthetic band (22,050 Hz, 16-bit mono), long enough for two model windows
    mel.f32          its log-mel spectrogram (beat_this.preprocessing.LogMelSpect), frames x 128, float32 LE
    beat.f32         Beat This! beat logits per frame (PyTorch, windows as beat_this.inference cuts them)
    downbeat.f32     downbeat logits per frame
    reference.json   frame count, true beat times, and the beats and downbeats beat_this finds
"""

import hashlib
import inspect
import json
import sys
import urllib.request
import wave
from pathlib import Path

import numpy as np
import onnxruntime
import torch

CHECKPOINT = "small0"
CHECKPOINT_URL = f"https://cloud.cp.jku.at/public.php/dav/files/7ik4RrBKTS273gp/{CHECKPOINT}.ckpt"
CHECKPOINT_SHA256 = "6074be2c4d490c5f6101fcc374a1ec72ae93456e23bb6019783b849f5dc7d47b"

ROOT = Path(__file__).resolve().parents[2]
MODEL_PATH = ROOT / "app/src/main/assets/beat_this_small0.onnx"
REFERENCE_DIR = ROOT / "app/src/test/resources/beat_reference"
WORK_DIR = ROOT / "build/beat_model"

SAMPLE_RATE = 22050
BPM = 128.0
FIRST_BEAT = 0.75
SECONDS = 40.0


class Wrapper(torch.nn.Module):
    """Returns the model's outputs as a tuple, which ONNX needs, instead of a dict."""

    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, spectrogram):
        out = self.model(spectrogram)
        return out["beat"], out["downbeat"]


def download_checkpoint() -> Path:
    WORK_DIR.mkdir(parents=True, exist_ok=True)
    path = WORK_DIR / f"{CHECKPOINT}.ckpt"
    if not path.exists():
        print(f"Downloading {CHECKPOINT_URL}")
        urllib.request.urlretrieve(CHECKPOINT_URL, path)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != CHECKPOINT_SHA256:
        sys.exit(f"The checkpoint's SHA-256 is {digest}, expected {CHECKPOINT_SHA256}")
    return path


def load_model(path: Path):
    from beat_this.model.beat_tracker import BeatThis
    from beat_this.utils import replace_state_dict_key

    checkpoint = torch.load(path, map_location="cpu", weights_only=True)
    parameters = set(inspect.signature(BeatThis).parameters)
    hyper = {k: v for k, v in checkpoint["hyper_parameters"].items() if k in parameters}
    model = BeatThis(**hyper)
    model.load_state_dict(replace_state_dict_key(checkpoint["state_dict"], "model.", ""))
    return model.eval()


def export(model):
    MODEL_PATH.parent.mkdir(parents=True, exist_ok=True)
    options = {}
    if "dynamo" in inspect.signature(torch.onnx.export).parameters:
        options["dynamo"] = False
    with torch.no_grad():
        torch.onnx.export(
            Wrapper(model).eval(),
            torch.randn(1, 1500, 128),
            str(MODEL_PATH),
            input_names=["spectrogram"],
            output_names=["beat", "downbeat"],
            dynamic_axes={"spectrogram": {1: "time"}, "beat": {1: "time"}, "downbeat": {1: "time"}},
            opset_version=17,
            **options,
        )
    print(f"Exported {MODEL_PATH} ({MODEL_PATH.stat().st_size} bytes)")


def check_export(model):
    """The ONNX model must give PyTorch's logits, for a full window and for a shorter one."""
    session = onnxruntime.InferenceSession(str(MODEL_PATH), providers=["CPUExecutionProvider"])
    generator = torch.Generator().manual_seed(3)
    for frames in (1500, 812):
        spect = torch.rand(1, frames, 128, generator=generator) * 6
        with torch.no_grad():
            expected = model(spect)
        beat, downbeat = session.run(["beat", "downbeat"], {"spectrogram": spect.numpy()})
        worst = max(
            float(np.abs(beat - expected["beat"].numpy()).max()),
            float(np.abs(downbeat - expected["downbeat"].numpy()).max()),
        )
        print(f"ONNX vs PyTorch, {frames} frames: largest logit difference {worst:.2e}")
        if worst > 1e-3:
            sys.exit("The ONNX export doesn't match PyTorch")


def synthetic_band() -> np.ndarray:
    """A 40 s band at 128 BPM: kick on 1 and 3, snare on 2 and 4, eighth-note hi-hats, a bass line
    and chords. Deterministic; returns 16-bit samples."""
    rng = np.random.default_rng(7)
    total = int(SECONDS * SAMPLE_RATE)
    out = np.zeros(total)
    t = np.arange(total) / SAMPLE_RATE
    beat = 60.0 / BPM

    def add(start, signal):
        i = int(round(start * SAMPLE_RATE))
        if i >= total:
            return
        end = min(total, i + len(signal))
        out[i:end] += signal[: end - i]

    n_kick = int(0.25 * SAMPLE_RATE)
    tk = np.arange(n_kick) / SAMPLE_RATE
    kick = 0.9 * np.sin(2 * np.pi * (50 + 90 * np.exp(-tk / 0.03)) * tk) * np.exp(-tk / 0.12)
    n_snare = int(0.2 * SAMPLE_RATE)
    ts = np.arange(n_snare) / SAMPLE_RATE
    snare = (0.45 * rng.standard_normal(n_snare) + 0.3 * np.sin(2 * np.pi * 190 * ts)) * np.exp(-ts / 0.06)
    n_hat = int(0.05 * SAMPLE_RATE)
    th = np.arange(n_hat) / SAMPLE_RATE
    hat = 0.12 * np.diff(np.concatenate([[0], rng.standard_normal(n_hat)])) * np.exp(-th / 0.012)

    beats = []
    k = 0
    while FIRST_BEAT + k * beat < SECONDS - 1.0:
        time = FIRST_BEAT + k * beat
        beats.append(time)
        add(time, kick if k % 2 == 0 else snare)
        add(time, hat)
        add(time + beat / 2, hat * 0.7)
        if k % 4 == 0:
            n_chord = int(4 * beat * SAMPLE_RATE)
            tc = np.arange(n_chord) / SAMPLE_RATE
            root = [110.0, 87.31, 130.81, 98.0][(k // 4) % 4]
            chord = sum(np.sin(2 * np.pi * root * r * tc) for r in (2, 2.52, 3)) * 0.06 * np.exp(-tc / 1.5)
            add(time, chord)
            bass = 0.25 * np.sin(2 * np.pi * root * tc) * np.exp(-tc / 0.8)
            add(time, bass)
        k += 1
    out = out / max(1e-9, np.abs(out).max()) * 0.89
    return np.round(out * 32767).astype(np.int16), beats


def write_wav(path: Path, samples: np.ndarray):
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(SAMPLE_RATE)
        wav.writeframes(samples.astype("<i2").tobytes())


def write_reference(model):
    from beat_this.inference import split_predict_aggregate
    from beat_this.model.postprocessor import Postprocessor
    from beat_this.preprocessing import LogMelSpect

    REFERENCE_DIR.mkdir(parents=True, exist_ok=True)
    samples, true_beats = synthetic_band()
    write_wav(REFERENCE_DIR / "signal.wav", samples)
    signal = torch.tensor(samples.astype(np.float32) / 32768.0)
    with torch.no_grad():
        mel = LogMelSpect()(signal)
        prediction = split_predict_aggregate(mel, chunk_size=1500, border_size=6, overlap_mode="keep_first", model=model)
    beat = prediction["beat"].float()
    downbeat = prediction["downbeat"].float()
    beats, downbeats = Postprocessor(type="minimal")(beat, downbeat)
    mel.numpy().astype("<f4").tofile(REFERENCE_DIR / "mel.f32")
    beat.numpy().astype("<f4").tofile(REFERENCE_DIR / "beat.f32")
    downbeat.numpy().astype("<f4").tofile(REFERENCE_DIR / "downbeat.f32")
    reference = {
        "frames": int(mel.shape[0]),
        "bands": int(mel.shape[1]),
        "trueBeats": [round(b, 6) for b in true_beats],
        "beats": [round(float(b), 6) for b in beats],
        "downbeats": [round(float(b), 6) for b in downbeats],
    }
    (REFERENCE_DIR / "reference.json").write_text(json.dumps(reference, indent=1))
    errors = [min(abs(b - t) for t in true_beats) for b in beats]
    print(f"Reference: {mel.shape[0]} frames, {len(beats)} beats found for {len(true_beats)} true ones, "
          f"largest error {max(errors) * 1000:.1f} ms")


def main():
    torch.manual_seed(0)
    model = load_model(download_checkpoint())
    export(model)
    check_export(model)
    write_reference(model)


if __name__ == "__main__":
    main()
