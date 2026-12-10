"""Line-by-line Python mirror of ChartGenerator.kt version 7 (app/src/main/.../analysis), to check its
rules on real songs and to try changes before porting them. Keep it in step with the Kotlin.

It runs on the app's features (appfeatures.py) and the beat grid from a Tap Studio file. Random
numbers differ from Kotlin's, the rules don't. TUNING holds Tile Lab's defaults (ChartTuning.kt).
"""
import math
import numpy as np
from appfeatures import FRAME_RATE, TIME_OFFSET

LANES = 4
STRAIGHT = [0.0, 0.25, 0.5, 0.75, 1.0]
SWUNG = [0.0, 1 / 3, 2 / 3, 1.0]
LEVEL_WEIGHT = [1.25, 1.0, 0.9, 0.7]
NEIGHBOUR_BARS = [-4, -2, -1, 1, 2, 4]
DOUBLE_PAIRS = [(0, 2), (1, 3)]
START_MARGIN, END_MARGIN = 0.15, 0.3
MAX_SNAP_SECONDS, SNAP_SHARE = 0.05, 0.42
REFERENCE_SECONDS, FLOOR = 6.0, 0.05
SILENCE_BELOW_DB, LOUDNESS_RANGE_DB, PULSE_LOUDNESS, EPS = 40.0, 24.0, 0.3, 1e-6
DYNAMICS, LOUDNESS_SHARE, INTENSITY_POWER = 0.75, 0.5, 1.15
STYLE_ONSET, DRIVE_FROM, DRIVE_RANGE = 0.3, 0.5, 0.25
DRIVE_LIFT, DRIVE_FILL, DRIVE_OFFBEATS, DRIVE_DOUBLES = 0.15, 0.1, 0.6, 1.0
SUSTAIN_DB, SUSTAIN_RANGE_DB = 2.5, 2.0
REPEAT_SIMILARITY, REPEAT_LOOKBACK_BARS, REPEAT_INTENSITY = 0.98, 16, 0.2
MAX_HOLD_BEATS, HOLD_ROOM_BEATS, HOLD_CALM = 4.0, 1.0, 0.6
HOLD_MIN_MELODY, HOLD_MIN_ONSET, SWALLOW, HOLD_BREAKING_ONSET = 0.25, 0.3, 0.7, 0.35
STEP_SLACK_SECONDS, OWN_ATTACK_SECONDS, OWN_NOTE_SECONDS = 0.07, 0.08, 0.2
MELODY_WINDOW_SECONDS, PITCH_MEMORY_SECONDS, JUMP_SEMITONES = 6.0, 2.5, 5.0
RUN_KEEPS_DIRECTION, WALK_KEEPS_DIRECTION, WALK_JUMP_CHANCE = 0.7, 0.6, 0.3
SAME_LANE_CHANCE, RECENT_LANES, NO_PITCH, FILL_MIN_STRENGTH = 0.45, 4, 99, 0.03

TUNING = dict(melody=0.8, sensitivity=1.0, offBeats=1.0, pulse=False, repeatBars=0.8, density=1.0, contrast=1.0,
              rowLength=1.0, holds=1.0, holdFade=9.0, doubles=1.0, laneMelody=1.0, alternate=True, jumps=1.0, variety=0.35)

RULES = {  # targetRowMs, calmFill, busyFill, minStrength, pulse, holdShare, doubleShare, doubleGap, minPerSecond, legato
    "EASY": (420.0, 0.10, 0.85, (0.14, 0.20, 9.0, 9.0), True, 0.22, 0.0, 99.0, 0.0, 0.5),
    "NORMAL": (280.0, 0.08, 0.70, (0.14, 0.17, 0.60, 1.1), True, 0.16, 0.03, 4.0, 0.0, 0.6),
    "HARD": (215.0, 0.09, 0.90, (0.14, 0.17, 0.42, 0.77), False, 0.15, 0.07, 2.0, 0.0, 0.7),
    "HARDEST": (190.0, 0.25, 1.0, (0.07, 0.085, 0.21, 0.35), False, 0.10, 0.10, 1.0, 3.0, 0.4),
}


def tuned(r, t):
    target, calm, busy, ms, pulse, hs, ds, dg, mps, leg = r
    middle = (calm + busy) / 2
    fill = lambda v: min(max((middle + (v - middle) * t["contrast"]) * t["density"], 0.03), 1.0)
    stricter = math.sqrt(t["density"])
    return dict(targetRowMs=target * t["rowLength"], calmFill=fill(calm), busyFill=fill(busy),
                minStrength=[ms[l] / t["sensitivity"] / stricter / (t["offBeats"] if l >= 2 else 1.0) for l in range(4)],
                pulse=pulse and t["pulse"], holdShare=min(hs * t["holds"], 0.6), doubleShare=min(ds * t["doubles"], 0.5),
                doubleGapBeats=dg, minPerSecond=mps * t["density"], legato=min(max(leg * t["holds"], 0.0), 1.0))


def percentile(values, fraction):
    if len(values) == 0:
        return 0.0
    s = sorted(values)
    return s[int(math.floor((len(s) - 1) * fraction + 0.5))]


def fold_octave(p, ref):
    if math.isnan(p) or math.isnan(ref):
        return p
    while p - ref > 6: p -= 12
    while ref - p > 6: p += 12
    return p


class Grid:
    def __init__(self, beats, downbeat, bpb):
        self.beats = np.asarray(beats, float); self.downbeat = downbeat; self.beatsPerBar = bpb
        self.beatSeconds = float(np.median(np.diff(self.beats)))
        idx = np.arange(len(self.beats), dtype=float)
        p0 = self.beats[1] - self.beats[0]; p1 = self.beats[-1] - self.beats[-2]
        self._t = np.concatenate([[self.beats[0] - 64 * p0], self.beats, [self.beats[-1] + 64 * p1]])
        self._i = np.concatenate([[-64.0], idx, [len(self.beats) - 1 + 64.0]])
    def timeOf(self, pos): return float(np.interp(pos, self._i, self._t))
    def positionAt(self, t): return float(np.interp(t, self._t, self._i))
    def isDownbeat(self, b): return (b - self.downbeat) % self.beatsPerBar == 0
    def beatLength(self, b):
        b = int(min(max(b, 0), len(self.beats) - 2)); return self.beats[b + 1] - self.beats[b]


class Feat:
    def __init__(self, F):
        self.F = F; self.n = int(F["n"])
        self.durationSeconds = self.n / FRAME_RATE
    def frameAt(self, s):
        return int(min(max(round((s - TIME_OFFSET) * FRAME_RATE), 0), max(0, self.n - 1)))
    def _new(self, s):
        nP = self.F["newPitch"]; nS = self.F["newStr"]
        if len(nP) == 0: return (math.nan, 0.0)
        we = 1.0 / FRAME_RATE
        first = max(0, math.ceil((s + 0.03 - we) * FRAME_RATE / 4))
        last = min(len(nP) - 1, math.floor((s + 0.16 - we) * FRAME_RATE / 4))
        best = math.nan; bs = 0.0
        for k in range(first, last + 1):
            if not math.isnan(nP[k]) and nS[k] > bs:
                best = float(nP[k]); bs = float(nS[k])
        return (best, bs)
    def newNoteAt(self, s): return self._new(s)[0]
    def newNoteStrength(self, s): return self._new(s)[1]


class Point:
    def __init__(self, position, time, beat, step, level, bar, barStep):
        self.position, self.time, self.beat, self.step, self.level, self.bar, self.barStep = position, time, beat, step, level, bar, barStep
        self.onset = self.low = self.high = self.melody = self.score = self.strength = 0.0
        self.persistence = 0.0
        self.pitch = math.nan


class SongMap:
    def __init__(self, F, onsets, grid, tuning=TUNING):
        self.features = Feat(F); self.grid = grid; self.onsets = onsets; self.tuning = tuning
        self.duration = self.features.durationSeconds
        self.beatsPerBar = grid.beatsPerBar
        self.onsetTimes = onsets[:, 0]
        self.frameDb = 20 * np.log10(F["energy"] + 1e-9)
        self.loudDb = percentile([d for d in self.frameDb if d > -60], 0.95)
        pos = [v for v in F["newStr"] if v > 0]
        self.melodyReference = max(percentile(pos, 0.95), 1e-6)
        self.steps = self.detectSwing()
        self.firstBar = (-grid.downbeat) // self.beatsPerBar
        self.points = self.buildPoints()
        self.barCount = max(p.bar for p in self.points) + 1
        self.byBar = [[] for _ in range(self.barCount)]
        for p in self.points: self.byBar[p.bar].append(p)
        self.loudness = [self.barLoudness(b) for b in range(self.barCount)]
        self.lastPosition = grid.positionAt(self.duration - END_MARGIN)
        self.scorePoints()
        self.drive = self.measureDrive()
        self.sustain = self.measureSustain()
        self.intensity = self.barIntensity()

    def level(self, difficulty, seed):
        rng = np.random.RandomState(seed)
        rules = tuned(RULES[difficulty], self.tuning)
        unit = self.rowBeats(rules)
        selected = self.select(rules, unit)
        chosen, holds = self.legato(selected, self.holds(selected, rules, unit), rules, unit, rng)
        doubles = self.doubles(chosen, holds, rules)
        return unit, self.route(chosen, holds, doubles, unit, rng)

    def barOf(self, beat): return (beat - self.grid.downbeat) // self.beatsPerBar - self.firstBar

    def detectSwing(self):
        se = sw = 0.0; c = 0
        for t, s, lo, hi, per in self.onsets:
            if s < 0.2: continue
            pos = self.grid.positionAt(t)
            if pos < 0 or pos >= len(self.grid.beats) - 1: continue
            ph = pos - math.floor(pos)
            if min(ph, 1 - ph) < 0.12: continue
            se += s * min(abs(ph - x) for x in STRAIGHT); sw += s * min(abs(ph - x) for x in SWUNG); c += 1
        return 3 if (c >= 24 and sw < 0.7 * se) else 4

    def buildPoints(self):
        out = []
        for beat in range(len(self.grid.beats) - 1):
            inBar = (beat - self.grid.downbeat) % self.beatsPerBar
            for step in range(self.steps):
                position = beat + step / self.steps
                time = self.grid.timeOf(position)
                if time < START_MARGIN or time > self.duration - END_MARGIN: continue
                level = (0 if self.grid.isDownbeat(beat) else 1) if step == 0 else (2 if step == 2 else 3)
                out.append(Point(position, time, beat, step, level, self.barOf(beat), inBar * self.steps + step))
        return out

    def barLoudness(self, bar):
        inBar = self.byBar[bar]
        if not inBar: return -1.0
        a = self.features.frameAt(inBar[0].time)
        z = max(a + 1, self.features.frameAt(inBar[-1].time + self.grid.beatSeconds / self.steps))
        db = self.frameDb[a:min(z, len(self.frameDb))].sum() / max(1, min(z, len(self.frameDb)) - a)
        if db < self.loudDb - SILENCE_BELOW_DB: return -1.0
        return min(max(1 + (db - self.loudDb) / LOUDNESS_RANGE_DB, 0.0), 1.0)

    def key(self, position): return int(round(position * self.steps))

    def melodyAt(self, time): return min(max(self.features.newNoteStrength(time) / self.melodyReference, 0.0), 1.2)

    def scorePoints(self):
        index = {self.key(p.position): p for p in self.points}
        for t, s, lo, hi, per in self.onsets:
            pos = self.grid.positionAt(t)
            p = index.get(self.key(round(pos * self.steps) / self.steps))
            if p is None: continue
            tol = min(MAX_SNAP_SECONDS, SNAP_SHARE * self.grid.beatLength(p.beat) / self.steps)
            if abs(t - p.time) > tol: continue
            if s > p.onset: p.persistence = per
            p.onset = max(p.onset, s); p.low = max(p.low, lo); p.high = max(p.high, hi)
        for p in self.points:
            p.melody = self.melodyAt(p.time); p.pitch = self.features.newNoteAt(p.time)
            m = self.tuning["melody"] * p.melody
            p.score = (max(p.onset, m) + 0.25 * min(p.onset, m)) * LEVEL_WEIGHT[p.level]
        self.smoothAcrossBars()
        dyn = min(max(DYNAMICS * self.tuning["contrast"], 0.0), 1.0)
        bp = [p for p in self.points if p.level <= 1]
        bt = np.array([p.time for p in bp]); bs = np.array([p.score for p in bp])
        whole = max(FLOOR, percentile(list(bs), 0.8)) if len(bs) else FLOOR
        for p in self.points:
            m = (bt >= p.time - REFERENCE_SECONDS) & (bt <= p.time + REFERENCE_SECONDS)
            local = max(FLOOR, percentile(list(bs[m]), 0.8)) if m.any() else FLOOR
            p.strength = p.score / max(FLOOR, local ** (1 - dyn) * whole ** dyn)

    def smoothAcrossBars(self):
        by = {(p.bar, p.barStep): p.score for p in self.points}
        sm = []
        for p in self.points:
            tot = 0.0; c = 0
            for off in NEIGHBOUR_BARS:
                b = p.bar + off
                if b < 0 or b >= self.barCount or abs(self.loudness[b] - self.loudness[p.bar]) > 0.25: continue
                v = by.get((b, p.barStep))
                if v is None: continue
                tot += v; c += 1
            w = self.tuning["repeatBars"]
            sm.append((1 - w) * p.score + w * tot / c if c else p.score)
        for p, v in zip(self.points, sm): p.score = v

    def loudBars(self):
        loud = [l > 0.5 for l in self.loudness]
        if not any(loud): loud = [l >= 0 for l in self.loudness]
        return loud

    def measureDrive(self):
        loud = self.loudBars(); e = s = 0
        for p in self.points:
            if p.level > 2 or not loud[p.bar]: continue
            e += 1
            if p.onset >= STYLE_ONSET: s += 1
        return 0.0 if e == 0 else min(max((s / e - DRIVE_FROM) / DRIVE_RANGE, 0.0), 1.0)

    def averageDb(self, a, b):
        i = self.features.frameAt(a); j = max(i, self.features.frameAt(b))
        return self.frameDb[i:j + 1].mean()

    def measureSustain(self):
        loud = self.loudBars(); beat = self.grid.beatSeconds; drops = []
        for p in self.points:
            if p.step != 0 or not loud[p.bar] or p.onset < STYLE_ONSET or p.time + beat > self.duration: continue
            drops.append(self.averageDb(p.time + 0.03, p.time + 0.12) - self.averageDb(p.time + beat - 0.05, p.time + beat - 0.01))
        if not drops: return 0.0
        return min(max((SUSTAIN_DB - percentile(drops, 0.5)) / SUSTAIN_RANGE_DB, 0.0), 1.0)

    def barIntensity(self):
        act = [0.0] * self.barCount
        for p in self.points: act[p.bar] += p.onset * LEVEL_WEIGHT[p.level]
        busy = [a for a in act if a > 0]
        ref = max(percentile(busy, 0.8), 1e-6) if busy else 1.0
        raw = [-1.0 if self.loudness[b] < 0 else LOUDNESS_SHARE * self.loudness[b] + (1 - LOUDNESS_SHARE) * min(1.0, act[b] / ref) for b in range(self.barCount)]
        out = []
        for b in range(self.barCount):
            if raw[b] < 0: out.append(-1.0); continue
            s = w = 0.0
            for off in (-1, 0, 1):
                o = b + off
                if o < 0 or o >= self.barCount or raw[o] < 0: continue
                ww = 0.5 if off == 0 else 0.25
                s += ww * raw[o]; w += ww
            out.append(min(1.0, s / w + DRIVE_LIFT * self.drive))
        return out

    def rowBeats(self, rules):
        cands = [2.0, 1.0, 0.5, 1 / 3] if self.steps == 3 else [2.0, 1.0, 0.5, 0.25]
        beatMs = self.grid.beatSeconds * 1000
        return min(cands, key=lambda c: abs(math.log(c * beatMs / rules["targetRowMs"])))

    def allowed(self, p, unit):
        if unit >= 2 - EPS: return p.step == 0 and (p.beat - self.grid.downbeat) % 2 == 0
        if unit >= 1 - EPS: return p.step == 0
        if unit >= 0.5 - EPS: return p.step in (0, 2)
        return True

    @staticmethod
    def fits(chosen, p, unit):
        keys = sorted(chosen)
        import bisect
        i = bisect.bisect_right(keys, p.position)
        before = keys[i - 1] if i > 0 else None
        j = bisect.bisect_left(keys, p.position)
        after = keys[j] if j < len(keys) else None
        if before is not None and p.position - before < unit - EPS: return False
        if after is not None and after - p.position < unit - EPS: return False
        return True

    def select(self, rules, unit):
        chosen = {}
        rows = self.beatsPerBar / unit
        least = int(round(min(rows, rules["minPerSecond"] * self.beatsPerBar * self.grid.beatSeconds)))
        ms = list(rules["minStrength"]); ms[2] *= 1 - DRIVE_OFFBEATS * self.drive
        busy = min(1.0, rules["busyFill"] + DRIVE_FILL * self.drive)
        rhythms = {}
        for bar in range(self.barCount):
            level = self.intensity[bar]; inBar = self.byBar[bar]
            if level < 0 or not inBar: continue
            places = [p for p in inBar if self.allowed(p, unit)]
            rhythm = self.rhythmLike(bar, rhythms)
            if rhythm is not None:
                by = {p.barStep: p for p in places}
                copied = [by[s] for s in rhythm if s in by]
                if len(copied) == len(rhythm) and all(self.fits(chosen, p, unit) for p in copied):
                    for p in copied: chosen[p.position] = p
                    rhythms[bar] = rhythm
                    continue
            budget = int(math.floor(rows * (rules["calmFill"] + (busy - rules["calmFill"]) * level ** INTENSITY_POWER) + 0.5))
            cands = [p for p in places if p.strength >= ms[p.level] or (rules["pulse"] and p.level <= 1 and self.loudness[bar] > PULSE_LOUDNESS)]
            cands.sort(key=lambda p: -(p.strength if p.strength >= ms[p.level] else -1.0 + 0.1 * (2 - p.level)))
            placed = 0
            for p in cands:
                if placed >= budget: break
                if not self.fits(chosen, p, unit): continue
                chosen[p.position] = p; placed += 1
            if placed == 0:
                sounding = [p for p in places if p.onset > 0 or p.melody > 0]
                if sounding:
                    anchor = max(sounding, key=lambda p: p.strength if p.level <= 1 else 0.5 * p.strength)
                    if self.fits(chosen, anchor, unit):
                        chosen[anchor.position] = anchor; placed += 1
            if placed < least:
                extra = sorted([p for p in places if p.position not in chosen], key=lambda p: (0 if p.strength >= FILL_MIN_STRENGTH else 1, p.level, -p.strength))
                for p in extra:
                    if placed >= least: break
                    if not self.fits(chosen, p, unit): continue
                    chosen[p.position] = p; placed += 1
            rhythms[bar] = [p.barStep for p in places if p.position in chosen]
        return [chosen[k] for k in sorted(chosen)]

    def rhythmLike(self, bar, rhythms):
        if self.tuning["repeatBars"] <= 0: return None
        best = None; bs = 0.0
        for other in range(bar - 1, max(0, bar - REPEAT_LOOKBACK_BARS) - 1, -1):
            r = rhythms.get(other)
            if r is None: continue
            if self.intensity[other] < 0 or abs(self.intensity[other] - self.intensity[bar]) > REPEAT_INTENSITY: continue
            s = self.similarity(self.byBar[bar], self.byBar[other])
            if s is None or s < REPEAT_SIMILARITY: continue
            if best is None or s > bs: best = r; bs = s
        return best

    @staticmethod
    def similarity(a, b):
        if len(a) != len(b): return None
        dot = aa = bb = 0.0
        for x, y in zip(a, b):
            if x.barStep != y.barStep: return None
            dot += x.score * y.score; aa += x.score ** 2; bb += y.score ** 2
        if aa <= 0 or bb <= 0: return None
        return dot / math.sqrt(aa * bb)

    def strongOnsetBetween(self, a, b):
        m = (self.onsetTimes >= a) & (self.onsetTimes < b)
        return bool((self.onsets[m, 1] >= HOLD_BREAKING_ONSET).any())

    def anotherNoteAt(self, held, time, a, b):
        if self.melodyAt(time) < HOLD_MIN_MELODY: return False
        pitch = self.features.newNoteAt(time)
        if math.isnan(pitch): return False
        if abs(fold_octave(pitch, held.pitch) - held.pitch) >= 1: return True
        return time - held.time >= OWN_NOTE_SECONDS and self.strongOnsetBetween(a, b)

    def ringsFor(self, p, limit):
        attack = self.averageDb(p.time + 0.03, p.time + 0.12)
        pitched = p.melody >= HOLD_MIN_MELODY and not math.isnan(p.pitch)
        sb = 1.0 / self.steps; after = p.time + OWN_ATTACK_SECONDS; beats = 0.0
        while beats + sb <= limit + EPS:
            reached = beats + sb; time = self.grid.timeOf(p.position + reached)
            a = max(after, time - STEP_SLACK_SECONDS); b = time + STEP_SLACK_SECONDS
            new = self.anotherNoteAt(p, time, a, b) if pitched else self.strongOnsetBetween(a, b)
            if new: return reached
            if self.averageDb(time - 0.02, time + 0.02) < attack - self.tuning["holdFade"]: break
            if not pitched and self.strongOnsetBetween(after, a): break
            beats = reached
        return beats

    def soundsFor(self, p, limit):
        attack = self.averageDb(p.time + 0.03, p.time + 0.12)
        sb = 1.0 / self.steps; beats = 0.0
        while beats + sb <= limit + EPS:
            time = self.grid.timeOf(p.position + beats + sb)
            if self.averageDb(time - 0.02, time + 0.02) < attack - self.tuning["holdFade"]: break
            beats += sb
        return beats

    def holds(self, chosen, rules, unit):
        h = [0.0] * len(chosen)
        for i, p in enumerate(chosen):
            if p.melody < HOLD_MIN_MELODY and p.onset < HOLD_MIN_ONSET: continue
            nxt = chosen[i + 1].position if i + 1 < len(chosen) else self.lastPosition
            room = min(nxt - p.position, MAX_HOLD_BEATS)
            if room < max(HOLD_ROOM_BEATS, 2 * unit) - EPS: continue
            if self.intensity[p.bar] > HOLD_CALM and room < 2.0 - EPS: continue
            beats = math.floor(self.ringsFor(p, room) / unit + EPS) * unit
            if beats >= 2 * unit - EPS: h[i] = beats
        allowed = int(math.floor(len(chosen) * rules["holdShare"] + 0.5))
        idx = [i for i in range(len(h)) if h[i] > 0]
        if len(idx) > allowed:
            keep = set(sorted(idx, key=lambda i: -h[i])[:allowed])
            for i in idx:
                if i not in keep: h[i] = 0.0
        return h

    def legato(self, chosen, holds, rules, unit, rng):
        chance = rules["legato"] * self.sustain
        if chance <= 0 or not chosen: return chosen, holds
        kp, kh = [], []
        least = max(1.0, 2 * unit); i = 0
        while i < len(chosen):
            p = chosen[i]; hold = holds[i]; nxt = i + 1
            roll = rng.rand()
            rings = p.persistence >= 0.5 and self.intensity[p.bar] <= 0.85
            if hold == 0 and p.level <= 2 and rings and roll < chance:
                k = i + 1
                while k < len(chosen) and chosen[k].position - p.position < MAX_HOLD_BEATS and chosen[k].strength < SWALLOW * p.strength: k += 1
                end = chosen[k].position if k < len(chosen) else self.lastPosition
                room = min(end - p.position, MAX_HOLD_BEATS)
                if room >= least - EPS:
                    beats = math.floor(self.soundsFor(p, room) / unit + EPS) * unit
                    if beats >= least - EPS: hold = beats; nxt = k
            kp.append(p); kh.append(hold); i = nxt
        return kp, kh

    def doubles(self, chosen, holds, rules):
        d = [False] * len(chosen)
        target = int(math.floor(len(chosen) * rules["doubleShare"] * (1 + DRIVE_DOUBLES * self.drive) + 0.5))
        if target <= 0: return d
        per = [0] * self.barCount
        for p in chosen: per[p.bar] += 1
        acc = []
        for i, p in enumerate(chosen):
            if holds[i] != 0 or p.level > 1 or p.onset <= 0: continue
            a = p.onset * (1 + 0.5 * p.low) * (1 + 0.5 * p.high)
            if p.level == 0:
                a *= 1.15
                if p.bar > 0 and self.intensity[p.bar] - self.intensity[p.bar - 1] >= 0.2: a *= 1.5
                if per[p.bar] <= 2: a *= 1.3
            acc.append((i, a))
        acc.sort(key=lambda x: -x[1])
        taken = []
        for i, a in acc:
            if len(taken) >= target: break
            pos = chosen[i].position
            if any(abs(pos - t) < rules["doubleGapBeats"] for t in taken): continue
            d[i] = True; taken.append(pos)
        return d

    def follows(self, lanes, previous):
        return all(l not in previous for l in lanes) and (not self.tuning["alternate"] or all((pv + l) % 2 == 1 for l in lanes for pv in previous))

    def signature(self, chosen, holds, doubles, unit, start, end):
        first = math.nan
        for k in range(start, end):
            if not math.isnan(chosen[k].pitch): first = chosen[k].pitch; break
        out = []
        for k in range(start, end):
            p = chosen[k]
            out += [p.barStep, (1 if doubles[k] else 0) + 2 * int(round(holds[k] / unit)),
                    NO_PITCH if (math.isnan(p.pitch) or math.isnan(first)) else int(round(fold_octave(p.pitch, first) - first))]
        return tuple(out)

    def melodyTarget(self, melody, pitch):
        if math.isnan(pitch) or len(melody) < 3: return -1
        lo = min(m[1] for m in melody); hi = max(m[1] for m in melody)
        if hi - lo < 5:
            mid = (hi + lo) / 2; lo = mid - 2.5; hi = mid + 2.5
        return int(min(max(round((pitch - lo) / (hi - lo) * (LANES - 1)), 0), LANES - 1))

    def route(self, chosen, holds, doubles, unit, rng):
        lanes = [None] * len(chosen); patterns = {}
        previous = (int(rng.randint(LANES)),); prevEnd = -1e18
        direction = 1 if rng.rand() < 0.5 else -1
        prevPitch = math.nan; prevPitchTime = -1e18
        recent = []; melody = []
        start = 0; t = self.tuning
        while start < len(chosen):
            end = start
            while end < len(chosen) and chosen[end].bar == chosen[start].bar: end += 1
            sig = self.signature(chosen, holds, doubles, unit, start, end)
            known = patterns.get(sig) if (end - start >= 2 and t["repeatBars"] > 0) else None
            touchingStart = chosen[start].position - prevEnd < 0.5 * unit
            tuneless = all(math.isnan(chosen[k].pitch) for k in range(start, end))
            reuse = None
            if known is not None:
                variants = [known, [tuple(sorted(LANES - 1 - l for l in row)) for row in known]] if tuneless else [known]
                for v in variants:
                    if not touchingStart or self.follows(v[0], previous): reuse = v; break
            for k in range(start, end):
                p = chosen[k]; touching = p.position - prevEnd < 0.5 * unit; pitch = p.pitch
                if not math.isnan(pitch): melody.append((p.time, pitch))
                while melody and melody[0][0] < p.time - MELODY_WINDOW_SECONDS: melody.pop(0)
                if reuse is not None:
                    ls = reuse[k - start]
                elif doubles[k]:
                    free = [pr for pr in DOUBLE_PAIRS if all(l not in previous for l in pr)] or DOUBLE_PAIRS
                    ls = free[rng.randint(len(free))]
                else:
                    last = previous[0] if len(previous) == 1 else previous[rng.randint(len(previous))]
                    step = 1
                    if t["laneMelody"] > 0 and not math.isnan(pitch) and not math.isnan(prevPitch) and p.time - prevPitchTime < PITCH_MEMORY_SECONDS:
                        ch = fold_octave(pitch, prevPitch) - prevPitch
                        wanted = 1 if ch > 0.5 else -1 if ch < -0.5 else 0
                        if abs(ch) >= JUMP_SEMITONES / max(t["jumps"], 0.1): step = 2
                    else:
                        keeps = RUN_KEEPS_DIRECTION if touching else WALK_KEEPS_DIRECTION
                        wanted = direction if rng.rand() < keeps else -direction
                        if not touching and rng.rand() < WALK_JUMP_CHANCE * t["jumps"]: step = 2
                    target = self.melodyTarget(melody, pitch) if t["laneMelody"] > 0 else -1
                    best = -1; bestScore = -1e18
                    for lane in range(LANES):
                        if touching and not self.follows((lane,), previous): continue
                        if not touching and lane in previous and rng.rand() >= SAME_LANE_CHANCE: continue
                        dl = lane - last
                        if wanted != 0: s = 2.0 if dl * wanted > 0 else (-0.5 if dl == 0 else -2.0)
                        else: s = 1.0 if abs(dl) == 1 else (0.3 if dl == 0 else 0.0)
                        s -= 0.6 * abs(abs(dl) - step)
                        if abs(dl) == LANES - 1: s -= 1.0
                        if target >= 0: s -= 0.6 * t["laneMelody"] * abs(lane - target)
                        s -= t["variety"] * recent.count(lane)
                        s += rng.rand() * 0.3
                        if s > bestScore: bestScore = s; best = lane
                    if best < 0: best = next(l for l in range(LANES) if l not in previous)
                    ls = (best,)
                if len(ls) == 1 and len(previous) == 1 and ls[0] != previous[0]: direction = 1 if ls[0] > previous[0] else -1
                if len(ls) == 1 and ls[0] == 0: direction = 1
                if len(ls) == 1 and ls[0] == LANES - 1: direction = -1
                lanes[k] = tuple(ls); recent += list(ls); recent = recent[-RECENT_LANES:]
                previous = tuple(ls); prevEnd = p.position + max(unit, holds[k])
                if not math.isnan(pitch): prevPitch = pitch; prevPitchTime = p.time
            if reuse is None and end - start >= 2: patterns.setdefault(sig, [lanes[k] for k in range(start, end)])
            start = end
        tiles = []
        for k, p in enumerate(chosen):
            for l in lanes[k]:
                tiles.append((round(p.position, 6), l, round(holds[k], 6) if len(lanes[k]) == 1 else 0.0))
        tiles.sort()
        return tiles


def check_playable(unit, tiles):
    """The rules of AnalysisTest.checkPlayable; returns a list of problems."""
    problems = []
    rows = {}
    for b, l, h in tiles: rows.setdefault(b, []).append((l, h))
    keys = sorted(rows)
    for k in keys:
        r = rows[k]
        if len(r) > 2: problems.append(f"row {k} has {len(r)} tiles")
        if len(r) == 2 and abs(r[0][0] - r[1][0]) != 2: problems.append(f"double at {k} lanes {r}")
    for a, b in zip(keys, keys[1:]):
        end = max(a + max(unit, h) for l, h in rows[a])
        if b < end - 1e-6: problems.append(f"overlap {a}->{b}")
        if b - end < 0.5 * unit and any(l in [x[0] for x in rows[a]] for l, h in rows[b]): problems.append(f"lane repeat {a}->{b}")
    for b, l, h in tiles:
        if 0 < h < 2 * unit - 1e-6: problems.append(f"short hold at {b}")
    return problems
