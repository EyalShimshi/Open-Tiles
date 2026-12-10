"""RMVPE (vocal F0 from the mix) and Basic Pitch (polyphonic notes) on the PC, via onnxruntime."""
import numpy as np, os, onnxruntime as ort
from scipy.signal import resample_poly

# Download the models into tuning/cache/models/ (they are not part of the repository):
# - Basic Pitch (Apache-2.0): https://github.com/spotify/basic-pitch/raw/main/basic_pitch/saved_models/icassp_2022/nmp.onnx
# - RMVPE (weights tagged MIT, trained partly on non-commercial data; SPEC-07): 
#   https://huggingface.co/lj1995/VoiceConversionWebUI/resolve/main/rmvpe.onnx  (362 MB)
MODELS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", "tuning", "cache", "models")

# ---------- RMVPE ----------
def htk_mel_basis(sr=16000, n_fft=1024, n_mels=128, fmin=30.0, fmax=8000.0):
    def hz2mel(f): return 2595.0 * np.log10(1.0 + np.asarray(f, float) / 700.0)
    def mel2hz(m): return 700.0 * (10.0 ** (np.asarray(m, float) / 2595.0) - 1.0)
    fftfreqs = np.linspace(0, sr / 2, n_fft // 2 + 1)
    mel_f = mel2hz(np.linspace(hz2mel(fmin), hz2mel(fmax), n_mels + 2))
    fdiff = np.diff(mel_f)
    ramps = mel_f[:, None] - fftfreqs[None, :]
    w = np.zeros((n_mels, len(fftfreqs)))
    for i in range(n_mels):
        lower = -ramps[i] / fdiff[i]
        upper = ramps[i + 2] / fdiff[i + 1]
        w[i] = np.maximum(0, np.minimum(lower, upper))
    enorm = 2.0 / (mel_f[2:n_mels + 2] - mel_f[:n_mels])
    w *= enorm[:, None]
    return w.astype(np.float32)

def rmvpe_mel(audio16k, n_fft=1024, hop=160):
    win = (0.5 - 0.5 * np.cos(2 * np.pi * np.arange(n_fft) / n_fft)).astype(np.float32)  # periodic hann
    pad = n_fft // 2
    x = np.pad(audio16k.astype(np.float32), (pad, pad), mode="reflect")
    n = 1 + (len(x) - n_fft) // hop
    basis = htk_mel_basis()
    out = np.empty((128, n), np.float32)
    step = 4096
    for s in range(0, n, step):
        e = min(n, s + step)
        idx = np.arange(n_fft)[None, :] + hop * np.arange(s, e)[:, None]
        mag = np.abs(np.fft.rfft(x[idx] * win, axis=1)).astype(np.float32)  # (frames, 513)
        out[:, s:e] = basis @ mag.T
    return np.log(np.maximum(out, 1e-5))

_rm = None
def rmvpe_salience(audio16k, chunk_frames=32 * 100):
    """(T, 360) salience at 100 fps (hop 10 ms), frame k centred at k*0.01 s."""
    global _rm
    if _rm is None:
        so = ort.SessionOptions(); so.intra_op_num_threads = 8
        _rm = ort.InferenceSession(os.path.join(MODELS, "rmvpe.onnx"), so, providers=["CPUExecutionProvider"])
    mel = rmvpe_mel(audio16k)
    T = mel.shape[1]
    name_in = _rm.get_inputs()[0].name
    outs = []
    # chunked with overlap so long songs fit; 32-frame multiple
    ov = 64
    s = 0
    while s < T:
        e = min(T, s + chunk_frames)
        a = max(0, s - ov); b = min(T, e + ov)
        seg = mel[:, a:b]
        n = seg.shape[1]
        n_pad = 32 * ((n - 1) // 32 + 1) - n
        seg = np.pad(seg, ((0, 0), (0, n_pad)))
        h = _rm.run(None, {name_in: seg[None]})[0][0][:n]
        outs.append(h[s - a: s - a + (e - s)])
        s = e
    return np.concatenate(outs, axis=0)

CENTS = np.pad(20 * np.arange(360) + 1997.3794084376191, (4, 4))
def rmvpe_decode(sal, thred=0.03):
    center = np.argmax(sal, axis=1)
    salp = np.pad(sal, ((0, 0), (4, 4)))
    center = center + 4
    idx = center[:, None] + np.arange(-4, 5)[None, :]
    w = np.take_along_axis(salp, idx, axis=1)
    c = CENTS[idx]
    cents = (w * c).sum(1) / np.maximum(w.sum(1), 1e-9)
    conf = sal.max(axis=1)
    f0 = 10 * 2 ** (cents / 1200)
    f0[conf <= thred] = 0
    return f0, conf

# ---------- Basic Pitch ----------
BP_SR = 22050; BP_HOP = 256; BP_N = 43844; BP_OVF = 30
_bp = None
def basic_pitch(audio22k):
    """note (T,88), onset (T,88), contour (T,264) at 22050/256 fps, frame k at k*256/22050 s."""
    global _bp
    if _bp is None:
        so = ort.SessionOptions(); so.intra_op_num_threads = 8
        _bp = ort.InferenceSession(os.path.join(MODELS, "nmp.onnx"), so, providers=["CPUExecutionProvider"])
    ov_len = BP_OVF * BP_HOP
    hop = BP_N - ov_len
    x = np.concatenate([np.zeros(ov_len // 2, np.float32), audio22k.astype(np.float32)])
    wins = []
    for s in range(0, len(x), hop):
        w = x[s:s + BP_N]
        if len(w) < BP_N:
            w = np.pad(w, (0, BP_N - len(w)))
        wins.append(w)
    wins = np.stack(wins)[:, :, None]
    names = [o.name for o in _bp.get_outputs()]
    res = {n: [] for n in names}
    for i in range(0, len(wins), 16):
        out = _bp.run(None, {_bp.get_inputs()[0].name: wins[i:i + 16]})
        for n, o in zip(names, out):
            res[n].append(o)
    n_frames_orig = int(np.floor(len(audio22k) * (22050 / BP_HOP) / 22050))
    final = {}
    for n in names:
        o = np.concatenate(res[n], axis=0)  # (wins, 172, F)
        o = o[:, BP_OVF // 2: -BP_OVF // 2 if BP_OVF // 2 else None, :]
        o = o.reshape(-1, o.shape[-1])[:n_frames_orig]
        final[n] = o
    return final
