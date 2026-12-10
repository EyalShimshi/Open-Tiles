# SPEC-07 — Hearing the lead on a phone (research, round 3)

[← Spec index](SPEC.md)

Research for the lead-following tile maker (D-32), done on 2026-12-10 by a research agent with web access, for round 4. It informs, but doesn't decide: the owner's Tap Studio sheets will show which sounds he follows, and the licence question in §5(d) is his to answer.

> **Outcome (round 4).** The owner allowed RMVPE "if it's clearly better". Both RMVPE (from the mix, 60× real time on a PC) and Basic Pitch (250×) were run on his four Tap Studio songs. His taps follow the song's main rhythm: they matched the attacks the app already finds (F 0.47–0.88) better than RMVPE's vocal notes (0.20–0.46) or Basic Pitch's notes (0.28–0.49), and his long holds don't follow sung notes. So neither model ships (SPEC.md D-46); the measurements are in SPEC-04 §13 and the scripts in `tools/tap-lab/research`.

**Legend.** Unmarked claims are ones I read myself at the linked page. "(sub-agent)" marks claims from two research sub-agents; I re-checked their most decision-relevant items. "(est.)" marks my own derivations, with inputs shown. Web pages were read without line numbers, so I cite URLs; repo citations use `file:line`.

## 0. Bottom line

1. **Don't ship HTDemucs.** Its author wrote the weights "are not covered by the MIT license, and are provided only for scientific purposes" ([demucs #327](https://github.com/facebookresearch/demucs/issues/327#issuecomment-1134828611)). Third-party ONNX copies label themselves MIT ([StemSplit](https://huggingface.co/StemSplitio/htdemucs-onnx), [Intel](https://huggingface.co/Intel/demucs-openvino)), which contradicts the author. It is also too slow: a measured Android CPU run was RTF 2.19, about 8 min for a 4-min song ([PoC](https://github.com/Omoiyari-Works/demucs-onnx-android-poc)).
2. **You don't need separation to get the vocal melody.** RMVPE (code [Apache-2.0](https://github.com/Dream-High/RMVPE)) tracks vocal F0 straight from the mix. On MIR_ST500 it scores RPA 89.3 versus 83.0 for the best separate-then-track baseline ([paper](https://arxiv.org/abs/2306.15412)). It runs at 13.6× real time on one desktop core ([benchmark](https://github.com/lars76/pitch-benchmark)). The checkpoint is 362 MB as ONNX and 181 MB as fp16 ([HF](https://huggingface.co/lj1995/VoiceConversionWebUI/blob/main/rmvpe.onnx)).
3. **Lead instrument or hook:** Basic Pitch (Apache-2.0, weights included, [230 KB ONNX](https://github.com/spotify/basic-pitch/blob/main/basic_pitch/saved_models/icassp_2022/nmp.onnx)). It is polyphonic and built for one instrument at a time, so it needs a lead-picker.
4. **Optional "deep" mode:** UVR MDX-Net vocal separation (66.8 MB ONNX). The only on-device speed I found is 8.8× real time on a Snapdragon NPU; CPU speed is unmeasured.
5. **Licence wrinkle.** Every vocal-F0 checkpoint I found has non-commercial (NC) data somewhere in its provenance. RMVPE's usable checkpoint is a community retrain tagged MIT whose training data includes M4Singer-derived audio, and M4Singer is [CC BY-NC-SA, "NonCommercial!"](https://github.com/M4Singer/M4Singer/blob/master/dataset_license.md). This is an owner decision (see 5d).
6. **Accuracy ceiling.** The best published singing-note onset F1 on pop mixes is about 0.71–0.78 at ±50 ms and 0.81–0.82 at ±100 ms ([YourMT3+](https://arxiv.org/abs/2407.04822)). Chart rules must tolerate errors.
7. **Prior art does not say "follow the drums" or "follow the vocals".** Human guides say pick one layer per section and fall back when it is silent ([osu! wiki](https://osu.ppy.sh/wiki/en/Music_theory/Layer)). Piano Tiles 2 tiles come from the melody track ([format doc](https://github.com/HirenParekh/piano-tiles/blob/f7c200f/src/dev/PIANO_TILES_2_FORMAT.md)). Patterns repeat with repeated phrases ([GenéLive!](https://arxiv.org/abs/2202.12823)).
8. **Tapping studies measure the beat, not the melody.** "Tap the lead" is a game-design choice, not a finding from tapping research.

## 1. Source separation

| Model | Code licence | Weights licence (as declared) | Size / ONNX | Speed or memory evidence | Verdict |
|---|---|---|---|---|---|
| **HTDemucs v4** (`htdemucs`, `_ft`, `_6s`) | [MIT](https://github.com/facebookresearch/demucs) (README, License section) | Author: not MIT, "scientific purposes" ([#327](https://github.com/facebookresearch/demucs/issues/327#issuecomment-1134828611)); a contributor adds that MUSDB training data restricts use to research ([comment](https://github.com/facebookresearch/demucs/issues/327#issuecomment-2156362252)). The thread is locked. | 81 MB fp16 ([demucs.cpp](https://github.com/sevagh/demucs.cpp)); ONNX 316 MB fp32 or 166 MB fp16-weights ([PoC](https://github.com/Omoiyari-Works/demucs-onnx-android-poc), [StemSplit](https://github.com/StemSplit/demucs-onnx)) | Android CPU RTF 2.19 versus Xeon 0.79 ([PoC](https://github.com/Omoiyari-Works/demucs-onnx-android-poc)); PyTorch CPU ≈1.5× duration ([README](https://github.com/facebookresearch/demucs)); demucs.cpp takes 10 m 23 s for 4 min on a 16-core Ryzen ([PERFORMANCE.md](https://github.com/sevagh/demucs.cpp/blob/main/.github/PERFORMANCE.md)) | **Exclude** (licence and time) |
| **Spleeter** 2/4/5 stems | [MIT](https://github.com/deezer/spleeter) | No separate weights licence stated. Trained on a "large private dataset" ([wiki](https://github.com/deezer/spleeter/wiki/Separation-Performances)). README lists commercial users such as iZotope and Algoriddim NeuralMix. | 2-stem archive 73 MB ([release](https://github.com/deezer/spleeter/releases/tag/v1.4.0)); TFLite ports ([Fr4nKB](https://github.com/Fr4nKB/SpleeterAndroidPort), [FaceOnLive](https://github.com/FaceOnLive/Spleeter-Android-iOS)); ONNX not verified | Vocals SDR 6.55–6.86 (4-stem, MUSDB) ([wiki](https://github.com/deezer/spleeter/wiki/Separation-Performances)); output limited to 11 kHz ([FAQ](https://github.com/deezer/spleeter/wiki/5.-FAQ)); no phone timing found | Light option; weights licence unclear but low risk |
| **Open-Unmix** | [MIT](https://github.com/sigsep/open-unmix-pytorch) | `umxl` is CC BY-NC-SA 4.0 (README). `umxhq` is [MIT per its Zenodo record](https://zenodo.org/records/3370489) but trained on MUSDB18-HQ. | Bass model 35.6 MB (Zenodo file list); `umxl` ≈425 MB ([umx.cpp](https://github.com/sevagh/umx.cpp)); no official ONNX found | umx.cpp "slower than the PyTorch inference" | Low priority; `umxl` excluded |
| **UVR MDX-Net** (Voc_FT, Kim_Vocal_1/2) | [MIT](https://github.com/Anjok07/ultimatevocalremovergui) | README asks third parties to "honor the MIT license" for UVR-trained models; training data is undisclosed | ONNX 66.8 MB ([HF mirror listing](https://huggingface.co/seanghay/uvr_models/tree/main)) | Runs via ORT on Android in [MusicCut](https://github.com/homesweetlove/MusicCut) (Apache-2.0). [voiceger-android](https://github.com/xt239/voiceger-android) reports 8.8× real time on a Snapdragon NPU (APK 1.16 GB). No CPU figure found. | **Best quality candidate; heavy** |
| **BS/Mel-Band RoFormer** | [lucidrains MIT](https://github.com/lucidrains/BS-RoFormer), [MSST MIT](https://github.com/ZFTurbo/Music-Source-Separation-Training) | Kim's checkpoint is [tagged MIT](https://huggingface.co/KimberleyJSN/melbandroformer); viperx and others state none ([list](https://github.com/ZFTurbo/Music-Source-Separation-Training/blob/main/docs/pretrained_models.md)) | Kim's checkpoint is ≈913 MB; [ONNX export script exists](https://github.com/ZFTurbo/MSS_ONNX_TensorRT) | Vocals SDR 10.98 versus 8.78 for fine-tuned HTDemucs on MVSep ([list](https://github.com/ZFTurbo/Music-Source-Separation-Training/blob/main/docs/pretrained_models.md)) | Too big for a phone |
| **SCNet / DTTNet** | [MIT](https://github.com/starrytong/SCNet) / [Apache-2.0](https://github.com/junyuchen-cjy/DTTNet-Pytorch) | Checkpoints on Drive/Mega with no licence statement | DTTNet: vocals 10.12 dB cSDR with 86.7% fewer parameters than BSRNN ([paper](https://arxiv.org/abs/2309.08684)) | none | Watch list; licence unclear |
| **SubRoformer** (2026) | not checked | No licence tag; 103.6 M parameters, 207 MB GGUF ([HF](https://huggingface.co/archimickey/SubRoformer)) | CoreML/GGUF only | none | Exclude |

**Ops that live outside the graph**
- **HTDemucs:** the stock model fails ONNX export. demucs.onnx moves STFT/iSTFT, complex-as-channels, padding and masking out of the network and does them in C++ ([README](https://github.com/sevagh/demucs.onnx)). StemSplit instead replaces the complex STFT with a Conv1d real/imag split inside the graph, as described in the [PoC](https://github.com/Omoiyari-Works/demucs-onnx-android-poc).
- **MDX-Net:** the STFT (7680-point, hop 1024, 3072×256 tensor, overlapped chunks) is done in Kotlin, tested against Python in [MusicCut](https://github.com/homesweetlove/MusicCut).
- **RMVPE:** an Android app computes the mel front-end in C++ ([voiceger-android](https://github.com/xt239/voiceger-android)).
- **Basic Pitch:** the ONNX node names include `cq_t2010v2`, so the CQT front-end is inside the graph. I read this from the file header, not from documentation ([file](https://github.com/spotify/basic-pitch/blob/main/basic_pitch/saved_models/icassp_2022/nmp.onnx)).
- **SwiftF0:** the whole pipeline is in ONNX opset 18, with the STFTs as matrix products ([training README](https://github.com/lars76/swift-f0-training)).

**More anchors**
- **free-music-demixer:** its README says "the AI model weights and other website assets are proprietary and not covered by the MIT license". In WASM, a track of up to about 7 min took about 41 min single-threaded, or about 9 min with 8 workers ([README](https://github.com/sevagh/free-music-demixer)).
- **Pixel anecdote:** an app using htdemucs ONNX fp16 (166 MB) on a phone says "a few minutes of on-device processing per song" ([RingtoneHaptics](https://github.com/enslaved2die/RingtoneHaptics)).
- **int8:** dynamic int8 quantization of Demucs gave 316→197 MB but ran 1.8× slower and degraded the output ([PoC](https://github.com/Omoiyari-Works/demucs-onnx-android-poc)).
- **Android/iOS apps:**
  - [sevagh/demucs-android](https://github.com/sevagh/demucs-android) (archived; htdemucs via NDK).
  - [FaceOnLive Spleeter app](https://github.com/FaceOnLive/Spleeter-Android-iOS) (on-device, 5 stems).
  - [MusicCut](https://github.com/homesweetlove/MusicCut) (MDX-Net and HT-Demucs through ORT).
  - [voiceger-android](https://github.com/xt239/voiceger-android).
  - Algoriddim NeuralMix, which the [Spleeter README](https://github.com/deezer/spleeter) lists as a Spleeter user.

## 2. Lead and vocal note extraction

| Model | Code / weights licence | Size / ONNX | Needs clean vocals? | Accuracy evidence | Speed (one desktop core) | Verdict |
|---|---|---|---|---|---|---|
| **Basic Pitch** | [Apache-2.0](https://github.com/spotify/basic-pitch), weights included | 230,444-byte ONNX; TF/CoreML/TFLite/ONNX shipped. Input: 22.05 kHz mono, 2 s windows, hop 256 ([constants](https://github.com/spotify/basic-pitch/blob/main/basic_pitch/constants.py)). | "Works best on one instrument at a time" (README). Trained on MAESTRO, GuitarSet, MedleyDB-Pitch, iKala, Slakh; paper tests isolated stems ([paper](https://arxiv.org/abs/2203.09893)). | As a pitch tracker F1 0.557 ([benchmark](https://github.com/lars76/pitch-benchmark)); no full-mix number found | 59.7× real time | **Use for lead instrument and hooks** |
| **RMVPE** | Code [Apache-2.0](https://github.com/Dream-High/RMVPE). The authors' repo has no weights; the common checkpoint is on an [HF mirror tagged MIT](https://huggingface.co/lj1995/VoiceConversionWebUI). The [yxlllc retrain](https://github.com/yxlllc/RMVPE) lists MIR-1K, PTDB and M4Singer-synthesized data, and I found no LICENSE file there. | 362 MB ONNX, 181 MB fp16 (≈90 M parameters, est.) ([HF](https://huggingface.co/lj1995/VoiceConversionWebUI/blob/main/rmvpe.pt)) | **No**, it works on mixes | MIR_ST500 RPA/RCA/OA 89.3/89.8/84.5, Cmedia RPA 83.6, MIR-1K RPA 95.4; second-best baseline 83.0 ([paper](https://arxiv.org/html/2306.15412v2)); benchmark F1 0.768 | 13.6× | **Core of Pipeline A**; licence flag |
| **SwiftF0** | [MIT](https://github.com/lars76/swift-f0/blob/main/LICENSE); trained on a corpus the author licenses CC BY-NC-SA 4.0 ([training README](https://github.com/lars76/swift-f0-training)) | 14,386 parameters; whole pipeline in ONNX; built-in note segmenter (`segment_notes`) | Monophonic. README: it reports "any pitched sound… background music… detected wherever the voice pauses". | F1 0.781 (benchmark, not full mixes) | 179.6× | Fallback or clean-stem tracker; licence flag |
| **FCPE** | MIT code; DDSP_200k weights are [CC BY-NC-SA 4.0](https://huggingface.co/ChiTu/FCPE) | 43 MB | Mono | F1 0.728 | 27.8× | **Exclude** (NC) |
| **PESTO** | [LGPL-3.0](https://github.com/SonyCSLParis/pesto) | PyTorch | Mono | F1 0.680 | 20× | Skip |
| **CREPE** | [MIT](https://github.com/marl/crepe) | `tiny`…`full` capacities | Mono | F1 0.689 | 0.4× | Skip |
| **SOME → GAME** (OpenVPI) | SOME [MIT](https://github.com/openvpi/SOME); weights in releases with no licence stated. [GAME](https://github.com/openvpi/GAME): ≈50 M parameters, ONNX export, claims to work on "separated voice". | — | Clean or separated singing | none found | SOME: 9× on an i5-12400 | Optional note segmenter; weights unclear |
| **ROSVOT** | Released weights "trained with M4Singer only" ([README](https://github.com/RickyL-2000/ROSVOT)) | — | Claims accompaniment robustness | — | — | **Exclude** (NC data) |
| **VOCANO / Omnizart** | Omnizart [MIT](https://github.com/Music-and-Culture-Technology-Lab/omnizart); VOCANO segmenter "trained on monophonic data", separation recommended ([README](https://github.com/B05901022/VOCANO)) | TF / PyTorch+CUDA | Yes | — | — | Skip |
| **MT3 / YourMT3(+)** | [YourMT3 GPL-3.0](https://github.com/mimbres/YourMT3); weights unclear | Heavy transformer | No | MIR-ST500 onset F1 at ±50 ms: 70.6–71.1 on mixes, 71.6–72.1 on Spleeter-separated singing, 81.1–82.1 at ±100 ms; PerceiverTF baseline 78.5; MT3 has no singing class ([Table 2](https://arxiv.org/html/2407.04822)) | — | Accuracy ceiling only |
| **Pop2Piano** | HF card has [no licence metadata](https://huggingface.co/sweetcocoa/pop2piano); GitHub has no root LICENSE (404) | — | — | Outputs a piano cover, not the lead | — | Skip |

I could not retrieve MIR-ST500 COnPOff/COn F1; the onset F1 figures above are what I found. The [MIR-ST500 baseline](https://github.com/york135/singing_transcription_ICASSP2021) itself runs Spleeter first.

Two caveats on RMVPE:
- The paper's numbers are for the authors' model, which uses a 20 ms hop ([§3.2](https://arxiv.org/html/2306.15412v2)). yxlllc's retrain uses 10 ms frames. Treat the paper numbers as indicative for the checkpoint you would actually ship.
- GPL compatibility: Apache-2.0 and MIT weights or code can go into a GPLv3 app ([ASF](https://www.apache.org/licenses/GPL-compatibility.html)). NC licences cannot.

## 3. Prior art on charting

**Inputs and features.** No ML generator documents stems, vocal extraction or MIDI (sub-agent, READMEs and papers):
- **DDC** ([paper](https://arxiv.org/abs/1703.06891)): mono mix, 3-scale 80-band log-Mel.
- **GenéLive!** ([paper](https://arxiv.org/abs/2202.12823)): 229-band Mel plus a beat guide; AAAI-23, not 2022.
- **TaikoNation** ([abstract](https://arxiv.org/abs/2107.12506)): 80-band Mel; PCG Workshop 2021, not FDG 2022.
- **Mapperatorinator** ([README](https://github.com/OliBomby/Mapperatorinator)) and **InfernoSaber** ([repo](https://github.com/fred-brenner/InfernoSaber---BeatSaber-Automapper)): Mel frames, no stems.
- **Beat Sage** ([FAQ](https://github.com/beatsage/announcements/blob/master/faq.md)): DDC-like, "trained mostly on electronic music… may completely fail on other genres such as rock or vocal-heavy music".

**Only two 2026 preprints use stems or transcription:**
- STRUM ([abstract](https://arxiv.org/abs/2605.12135)): htdemucs_6s stems; onset F1 drums 0.838, bass 0.694, guitar 0.651, vocals 0.539 at ±100 ms. A sub-agent reports that charted vocal notes often span several syllables and do not match word boundaries.
- An et al. ([abstract](https://arxiv.org/abs/2610.14955)): "most chart times are note onsets", so they freeze an AMT encoder.
- Both are unreviewed.

**Melody versus drums in human charts.** No paper measures this directly, and none of my searches found one. The nearest statements:
- DDC data (sub-agent): "every DDR step corresponds to an onset", though not every onset is a step. The data is electronic music with a strong beat.
- osu! wiki: a beatmapper's layers are "percussion", "instruments forming the main melody" and "vocal party", switched "for emphasis and contrast" ([Layer](https://osu.ppy.sh/wiki/en/Music_theory/Layer)).
- BSMG frames mapping as "Representation" of rhythm, mood and feel ([wiki](https://bsmg.wiki/mapping/intermediate-mapping.html)). Detailed quotes (fall back to another instrument when silent; vocals are low-attack, so quantize) are from the sub-agent, not re-read.

**Tile games.**
- **Amanotes:** detects "drum, vocal, melody, chord, and instrument" plus onset, offset and power; the ML runs in 90 s per song ([blog](https://www.amanotes.com/post/music-ai-how-to-transfer-100k-songs-in-a-product)). A demo put tiles on "a new vocal note" and used drums for "mood change" ([AMA BEATS #3](https://bit.ly/AMABEATS3), sub-agent).
- **Piano Tiles 2:** "Index 0 = melody, index 1 = bass/accompaniment", and every token is one timeline slot ([format doc](https://github.com/HirenParekh/piano-tiles/blob/f7c200f/src/dev/PIANO_TILES_2_FORMAT.md)). Durations above 1/8 become long tiles, and doubles are two simultaneous black tiles ([wiki](https://github.com/pianotiles2-community/wiki/blob/23b15d1/wiki/song.md)). Converters ask for one main-melody MIDI track ([converter](https://github.com/cq-complex/Piano_Tiles_2_Custom_Score_Converter)).
- **PT2 density:** median ≈5.2 slots/s, 5th–95th percentile 3.4–7.0, from a third-party copy of its database ([sub-agent's computation](https://github.com/tastyForReal/pianotiles2web/blob/974bcaf/res/raw-assets/resources/DB/music_json.txt)).
- I found no Magic Tiles 3 level data, no talks and no patents.

**Patterning.**
- GenéLive!: KLab artists "tend to put identical note patterns on… repetitions of a phrase" ([§2.1](https://arxiv.org/abs/2202.12823)).
- TaikoNation: patterning is "a key identifier of high quality rhythm game content… in human rankings", but "feels human" was not tested with players.
- Per sub-agent: easy charts are thinned versions of harder ones (over 97% of easy notes also appear in harder charts, GenéLive! §5.3); lane follows pitch contour ([5argon](https://exceed7.com/native-audio/rhythm-game-crash-course/game-design-and-notecharting.html)).

## 4. What people spontaneously tap

All verified from abstracts or full text by the sub-agent (DOIs in the list below):
- Nearly all studies ask for the beat or pulse, not the melody.
- Preferred tapping period is about 500–600 ms, and fingers top out at 5–7 taps/s ([Repp 2005](https://doi.org/10.3758/BF03206433)). Tapped tempi peak near 120 BPM ([McKinney & Moelants 2006](https://doi.org/10.1525/mp.2006.24.2.155)).
- Pulse-finding is "largely independent of pitch" and cued by a predictable bass pattern ([Snyder & Krumhansl 2001](https://doi.org/10.1525/mp.2001.18.4.455)). Lower-pitched streams dominate synchronization ([Hove et al. 2014](https://doi.org/10.1073/pnas.1402039111)).
- With expressive music, listeners tap slower metrical levels ([Drake et al. 2000](https://doi.org/10.2307/40285899)).
- Tapping to speech anchors on vowel onsets ([Rathcke et al. 2021](https://doi.org/10.5334/labphon.248)).
- Hurley et al. ([2014](https://doi.org/10.1037/a0037154)) only the abstract was read: staggered instrument entrances raised coupling and groove ratings. Which part people couple to was not established.
- I found no study of free finger-drumming that contrasts melody rhythm with pulse.
- **Inference:** beat-tapping tracks bass and regularity, while "tap the song" plausibly tracks the melody. This supports a lead-following chart only as a design hypothesis.

## 5. Deliverables

### (a) Ranked on-device pipeline

The existing budget is up to 5 min per 4-min song and ≤0.8 GB peak memory (`SPEC-03-architecture.md:121-122`). Beat This! is about 30 GMAC per 30 s window (`SPEC-04-engine.md:71`). On a 2-core x86 emulator a 40 s song took 15.7–29.2 s (`SPEC.md:128-129`).

| Rank | Pipeline | Models | Est. phone time, 4-min song | Peak RAM | APK delta | Main risks |
|---|---|---|---|---|---|---|
| **1 (build first)** | **A: direct lead, no separation** | Beat This! (existing) + RMVPE ONNX + Basic Pitch ONNX | ≈1–4 min total (est.) | ≈0.6–1.0 GB (est.) | +181 MB (fp16 weights) +0.23 MB | RMVPE licence; weak on rap and spoken vocals; memory |
| 2 (opt-in "Deep analysis") | B: separate, then transcribe | A + MDX-Net Voc_FT (66.8 MB); RMVPE or SwiftF0 on the vocal stem; Basic Pitch on the instrumental | +2.5–7 min on CPU (est.), so ≈4–11 min total | unmeasured | +67 MB | Informal MDX licence; time over budget on mid-range phones |
| 3 (fallback) | C: light | See 5b | <1 min | small | <1 MB | Weaker lead selection |

**Pipeline A, step by step**
1. Grid from Beat This! (existing).
2. 16 kHz mono through RMVPE, in 20–30 s chunks with about 1 s overlap, giving F0 and a voicing confidence per frame. Reimplement the mel front-end to match the checkpoint, and pad the frame count as the U-Net requires.
3. 22.05 kHz mono through Basic Pitch, giving onset, note and contour posteriorgrams. Write your own note decoder. The default drops notes under about 120 ms ([paper](https://arxiv.org/abs/2203.09893)), too long for tile onsets.
4. Kotlin glue with no new models. Items (ii) to (v) are my inference:
   - (i) Vocal-lead map per bar from RMVPE voicing and level.
   - (ii) Note segmentation by a pitch-stability dynamic program like SwiftF0's `segment_notes` ([README](https://github.com/lars76/swift-f0)), splitting repeated pitches at loudness dips.
   - (iii) Onset refinement by running the existing SuperFlux only on the harmonic comb of RMVPE's F0, so drums don't pull onsets.
   - (iv) A lead-instrument picker over Basic Pitch notes: the most salient contiguous line in about 250–2000 Hz, scored by continuity, loudness and bar-level repetition.
   - (v) Per-bar choice of vocal, then instrument, then your existing beat pulse, with hysteresis.
5. Tiles on lead onsets snapped to the grid, holds for sustained notes, lanes from contour, and lane shapes reused for repeated phrases.

**Where the estimates come from**
- RMVPE: 13.6× real time on one Zen 4 core means about 18 s for 4 min. I assume a phone core is 1.7–4× slower and use 3–4 threads, giving about 10–70 s. I double that for ORT/ARM inefficiency to get ≈0.5–2 min. It could reach ≈3 min on a slow device.
- Basic Pitch: 59.7× real time on a desktop core gives ≈12–20 s on a phone.
- Anchors: [pitch-benchmark](https://github.com/lars76/pitch-benchmark) and the [Android/Xeon ratio of about 2.8×](https://github.com/Omoiyari-Works/demucs-onnx-android-poc).
- MDX-Net on CPU: scaled from the 8.8× real-time NPU figure assuming CPU is 5–15× slower. This is unmeasured.
- Memory: RMVPE's 362 MB of fp32 weights plus activations will exceed the 0.8 GB budget unless chunked. Run one ORT session at a time and free Beat This! first. fp16-on-disk with fp32 compute is a known pattern ("no runtime cost", [StemSplit README](https://github.com/StemSplit/demucs-onnx)).
- int8 is not advised, given the Demucs result above.

**Pipeline B changes only the front.** Separate first, then run RMVPE (or SwiftF0) on the vocal stem, Basic Pitch on the instrumental stem, and onset flux on the vocal stem. This fixes rap and gives cleaner vocal-versus-instrument detection. Spleeter 2-stem (73 MB, trained on private data) is a possible lighter separator with lower quality. I could not verify its phone speed or an ONNX export.

**Excluded:**
- HTDemucs and its ONNX copies.
- `umxl`.
- FCPE DDSP_200k.
- ROSVOT.
- The RoFormers (size), and SCNet/DTTNet/SubRoformer (no licence).
- Pop2Piano, VOCANO, MT3/YourMT3 and Omnizart (heavy, or weights unclear).

### (b) Lighter fallback if separation or RMVPE is too slow
- Basic Pitch on the mix (0.23 MB), plus the lead-picker, plus your existing band-flux and pitch features, plus the Beat This! grid.
- Optionally SwiftF0 (14 k parameters, about 180× real time) on the mix with energy gating. This is untested for mixes.
- Zero-weights option: a pYIN-type tracker (benchmark F1 0.506).
- Another cheap option is stereo-centre extraction, as in MusicCut's "Fast Separation". Its quality is not reported.
- Estimated time is under 1 min. It suits low-RAM devices.

### (c) Chart rules the prior art supports
1. **One layer per section.** Choose vocal, instrument hook or drums per phrase, switch deliberately, and fall back when the layer is silent ([osu!](https://osu.ppy.sh/wiki/en/Music_theory/Layer), [BSMG](https://bsmg.wiki/mapping/intermediate-mapping.html)).
2. **Lead first.** Put tiles on lead note onsets. Use drums for accents, doubles and gap-filling, and for "mood change" ([Amanotes](https://www.amanotes.com/post/music-ai-how-to-transfer-100k-songs-in-a-product)). Keep bass or accompaniment as a secondary layer, as PT2 does.
3. **Quantize vocals.** Charted vocal notes don't match word onsets ([STRUM](https://arxiv.org/abs/2605.12135), sub-agent), so snap to the grid and merge syllable runs faster than one row into a hold or double (inference).
4. **Sustained lead note becomes a long tile.** PT2 uses 1/8 beat as its cutoff ([wiki](https://github.com/pianotiles2-community/wiki/blob/23b15d1/wiki/song.md)). 5argon warns against "long note syndrome" (sub-agent).
5. **Density.** PT2 sits at 3.4–7 slots/s and fingers top out at 5–7 taps/s ([Repp](https://doi.org/10.3758/BF03206433)). Your 420/280/215 ms rows are 2.4/3.6/4.7 per second (`SPEC-04-engine.md:~150`), which fits that range.
6. **Doubles** for accents or simultaneous notes (DDC jumps and PT2 doubles; DDC quote from the sub-agent).
7. **Patterning.** Lane follows contour. Repeated phrases, found by self-similarity of interval and rhythm n-grams, reuse lane shapes with small variation ([GenéLive!](https://arxiv.org/abs/2202.12823), [TaikoNation](https://arxiv.org/abs/2107.12506)).
8. **Difficulty levels** are nested thinnings of one lead-ranked event list (GenéLive! §5.3, sub-agent).
9. **Timing tolerance.** Widening from ±50 to ±100 ms raises singing onset F1 by about 10 points ([YourMT3+](https://arxiv.org/abs/2407.04822)), so snap to the grid and don't chase exact onsets.

### (d) Open uncertainties
- **No phone numbers** for RMVPE, MDX-Net, Basic Pitch or Spleeter on ORT CPU. The estimates above come from desktop benchmarks and from the Android/PC ratio measured on htdemucs only.
- **Licence status of weights.**
  - RMVPE's usable checkpoint has an MIT tag, but the retrain used MIR-1K, PTDB and M4Singer-derived data and has no LICENSE in its repo.
  - SwiftF0 has an MIT tag, but its training corpus is CC BY-NC-SA.
  - Spleeter and UVR have only informal statements.
  - The legal effect of NC training data on weights is unsettled.
  - Options: accept the labels, ask the authors, or train your own RMVPE-like model on clean data (Apache-2.0 code).
  - Basic Pitch's Apache-2.0 declaration is the cleanest.
- **Lead selection is unvalidated for EDM hooks and rap.** RMVPE may track lead synths, or give weak voicing on rap. I found no published evaluation. Run candidates offline on about 20 songs across your genres before porting.
- **Do not rely on the paper numbers** for the shipped RMVPE checkpoint (hop and data differ).
- **Memory:** the 0.8 GB budget is tight with RMVPE's weights.
- **Not found:**
  - MIR-ST500 COnPOff/COn F1.
  - Magic Tiles numbers.
  - A direct study of free tapping on melody versus beat.
  - Any Spleeter weights licence statement.
  - CPU timings for MDX-Net.
- **Reliability.** STRUM is a single-author preprint. Mapperatorinator's "no stems" rests on its README. The two sub-agents' quotes not re-read are noted above.
