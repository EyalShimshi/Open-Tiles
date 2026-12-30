package io.github.eyalshimshi.opentiles.ui.screens

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.audio.AudioOutput
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChoice
import io.github.eyalshimshi.opentiles.ui.components.NeonSlider
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private const val FIRST_BEAT_MS = 1000.0
private const val BEAT_MS = 750.0
private const val BEATS = 96
private const val TAP_BEATS = 40
private const val COUNT_IN = 4
private const val NEEDED_TAPS = 16
private const val LEAD_IN_MS = 300

/**
 * A tap belongs to the beat it follows by up to [LATEST_TAP_MS], or comes before by up to
 * [EARLIEST_TAP_MS]: so even half a second of Bluetooth delay comes out as a delay, not as an
 * early tap on the next beat (GitHub #10).
 */
private const val EARLIEST_TAP_MS = 200.0
private const val LATEST_TAP_MS = 550.0

/** Look and listen: the board shows this much of the metronome, drawn [VISUAL_LEAD_FRAMES] measured frames ahead (as the game draws). */
private const val SHOWN_MS = 1500.0
private const val VISUAL_LEAD_FRAMES = 2.0
private const val DEFAULT_FRAME_NANOS = 16_666_667.0
private const val MIN_FRAME_NANOS = 4_000_000L
private const val MAX_FRAME_NANOS = 50_000_000L
private const val FLASH_MS = 90.0

private enum class Mode { LOOK, TAP }

/**
 * Sets the timing offset (round 7, GitHub #10), in two ways:
 * - **Look and listen:** a metronome plays through the game's own audio path while a tile falls
 *   onto the line on every click, drawn exactly as the game draws (with the offset being tried).
 *   The player moves the offset until the line flashes just as the click sounds: no reaction time
 *   counts. Steps of 1 and 10 ms set a value the player already knows.
 * - **Tap along:** the player taps along to the metronome; the median offset covers the sound's
 *   delay and the player's habit.
 */
@Composable
fun CalibrationScreen(currentOffset: Int, output: AudioOutput, onUse: (Int) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var mode by remember { mutableStateOf(Mode.LOOK) }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.calibrate_title), onBack)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            // Each sound output keeps its own offset (GitHub #11): this one is set for the output in use.
            Text(
                text = stringResource(R.string.settings_calibrate_for, outputName(output)),
                style = MaterialTheme.typography.bodyMedium,
                color = Neon.Text,
                textAlign = TextAlign.Center,
            )
            NeonChoice(
                options = listOf(stringResource(R.string.calibrate_mode_look), stringResource(R.string.calibrate_mode_tap)),
                selected = mode.ordinal,
                onSelect = { mode = Mode.entries[it] },
            )
            when (mode) {
                Mode.LOOK -> LookAndListen(currentOffset) { value ->
                    onUse(value)
                    onBack()
                }
                Mode.TAP -> TapAlong { value ->
                    onUse(value)
                    onBack()
                }
            }
            Text(
                text = stringResource(R.string.calibrate_current, signed(currentOffset)),
                style = MaterialTheme.typography.bodySmall,
                color = Neon.TextMuted,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * The metronome through the game's audio path, played again from the start when it ends ([loop]);
 * null until it plays. It stops while the app isn't on screen, and when another app takes the
 * sound (a call); it plays again when the app comes back.
 */
@Composable
private fun rememberMetronome(running: Boolean, loop: Boolean): SongPlayer? {
    val context = LocalContext.current
    var player by remember { mutableStateOf<SongPlayer?>(null) }
    var onScreen by remember { mutableStateOf(true) }
    var interrupted by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        onScreen = true
        interrupted = false
        onStopOrDispose { onScreen = false }
    }
    val playing = running && onScreen && !interrupted
    DisposableEffect(playing) {
        if (playing) {
            player = SongPlayer(
                context = context,
                uri = Uri.fromFile(metronomeFile(context)),
                leadInMs = LEAD_IN_MS,
                onReady = {},
                onProblem = { interrupted = true },
            ).also {
                it.prepare()
                it.play()
            }
        }
        onDispose {
            player?.release()
            player = null
        }
    }
    LaunchedEffect(player, loop) {
        val metronome = player ?: return@LaunchedEffect
        if (!loop) return@LaunchedEffect
        while (true) {
            delay(250)
            if (metronome.positionMs(System.nanoTime()) > FIRST_BEAT_MS + BEATS * BEAT_MS) {
                metronome.release()
                player = SongPlayer(
                    context = context,
                    uri = Uri.fromFile(metronomeFile(context)),
                    leadInMs = LEAD_IN_MS,
                    onReady = {},
                    onProblem = { interrupted = true },
                ).also {
                    it.prepare()
                    it.play()
                }
                break
            }
        }
    }
    return player
}

/** Look and listen: a tile falls onto the line on every click; the offset is moved until flash and click are one. */
@Composable
private fun LookAndListen(currentOffset: Int, onUse: (Int) -> Unit) {
    var trial by remember { mutableIntStateOf(currentOffset) }
    val player = rememberMetronome(running = true, loop = true)
    var frame by remember { mutableLongStateOf(0L) }
    // Drawn two frames ahead, as the game draws: a frame reaches the screen about two frames after it starts.
    var frameNanos by remember { mutableDoubleStateOf(DEFAULT_FRAME_NANOS) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { nanos ->
                val interval = nanos - frame
                if (frame != 0L && interval in MIN_FRAME_NANOS..MAX_FRAME_NANOS) frameNanos = frameNanos * 0.9 + interval * 0.1
                frame = nanos
            }
        }
    }
    val accent = LocalNeon.current.accent
    val partner = LocalNeon.current.partner
    val muted = Neon.TextMuted
    Text(
        text = stringResource(R.string.calibrate_look_body),
        style = MaterialTheme.typography.bodyLarge,
        color = Neon.TextMuted,
        textAlign = TextAlign.Center,
    )
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clipToBounds()
            .border(1.dp, accent.copy(alpha = 0.4f)),
    ) {
        val now = frame
        val metronome = player ?: return@Canvas
        // Where the song is on screen, exactly as the game works it out, with the offset being tried.
        val shown = metronome.positionMs(now) - trial + VISUAL_LEAD_FRAMES * frameNanos / 1_000_000.0
        val lineY = size.height * 0.75f
        val pxPerMs = (size.height / SHOWN_MS).toFloat()
        val tileWidth = size.width * 0.3f
        val tileHeight = size.height * 0.16f
        val left = (size.width - tileWidth) / 2
        val first = ceil((shown - FIRST_BEAT_MS - SHOWN_MS * 0.25) / BEAT_MS).toInt().coerceAtLeast(0)
        val last = floor((shown - FIRST_BEAT_MS + SHOWN_MS) / BEAT_MS).toInt()
        for (beat in first..last) {
            val bottom = lineY - ((FIRST_BEAT_MS + beat * BEAT_MS - shown) * pxPerMs).toFloat()
            val past = bottom > lineY
            drawRect(if (past) muted else accent, Offset(left, bottom - tileHeight), Size(tileWidth, tileHeight), alpha = if (past) 0.25f else 0.9f)
        }
        val since = shown - FIRST_BEAT_MS
        val flashing = since >= 0 && since % BEAT_MS < FLASH_MS
        if (flashing) drawRect(partner, Offset(0f, lineY - size.height * 0.04f), Size(size.width, size.height * 0.08f), alpha = 0.5f)
        drawLine(if (flashing) partner else accent, Offset(0f, lineY), Offset(size.width, lineY), strokeWidth = if (flashing) 6.dp.toPx() else 2.dp.toPx())
    }
    GlowText(
        text = stringResource(R.string.offset_value, signed(trial)),
        style = MaterialTheme.typography.headlineMedium,
        color = Neon.Text,
        glow = accent,
    )
    Text(stringResource(R.string.calibrate_look_hint), style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted, textAlign = TextAlign.Center)
    NeonSlider(
        value = trial.toFloat(),
        onValueChange = { trial = it.roundToInt() },
        valueRange = SettingsRepository.MIN_OFFSET_MS.toFloat()..SettingsRepository.MAX_OFFSET_MS.toFloat(),
        step = 1f,
        description = stringResource(R.string.offset_value, signed(trial)),
    )
    OffsetSteps(trial) { trial = it }
    NeonButton(
        text = stringResource(R.string.calibrate_use, signed(trial)),
        onClick = { onUse(trial) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Tap along: the median of 16 taps to the metronome, each counted against the beat it belongs to. */
@Composable
private fun TapAlong(onUse: (Int) -> Unit) {
    var running by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val taps = remember { mutableStateListOf<Double>() }
    var result by remember { mutableStateOf<Int?>(null) }
    var tooFew by remember { mutableStateOf(false) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var lit by remember { mutableStateOf(false) }
    val player = key(round) { rememberMetronome(running, loop = false) }
    LaunchedEffect(lastTap) {
        if (lastTap == 0L) return@LaunchedEffect
        lit = true
        delay(120)
        lit = false
    }

    fun start() {
        taps.clear()
        result = null
        tooFew = false
        running = true
        round++
    }

    fun onTap(uptimeMs: Long) {
        lastTap = SystemClock.uptimeMillis()
        val metronome = player ?: return
        if (result != null) return
        val age = (SystemClock.uptimeMillis() - uptimeMs).coerceIn(0L, 100L)
        val offset = tapOffset(metronome.positionMs(System.nanoTime()) - age) ?: return
        taps.add(offset)
        if (taps.size >= NEEDED_TAPS) {
            val sorted = taps.sorted()
            result = sorted[sorted.size / 2].roundToInt().coerceIn(SettingsRepository.MIN_OFFSET_MS, SettingsRepository.MAX_OFFSET_MS)
            running = false
        }
    }

    LaunchedEffect(player) {
        val metronome = player ?: return@LaunchedEffect
        while (true) {
            delay(200)
            if (metronome.positionMs(System.nanoTime()) > FIRST_BEAT_MS + TAP_BEATS * BEAT_MS + 400) {
                if (result == null) tooFew = true
                running = false
                break
            }
        }
    }

    val accent = LocalNeon.current.accent
    Text(
        text = stringResource(R.string.calibrate_body),
        style = MaterialTheme.typography.bodyLarge,
        color = Neon.TextMuted,
        textAlign = TextAlign.Center,
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(200.dp)
            .neonGlow(accent, strength = if (player != null) 1.4f else 0.6f)
            .border(2.dp, accent)
            .background(accent.copy(alpha = if (lit) 0.45f else 0.12f))
            // Keyed by the player, so taps always go to the metronome that plays now.
            .pointerInput(player) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.changedToDown()) {
                                onTap(change.uptimeMillis)
                                change.consume()
                            }
                        }
                    }
                }
            },
    ) {
        GlowText(
            text = when {
                result != null -> stringResource(R.string.calibrate_done)
                player != null -> "${taps.size} / $NEEDED_TAPS"
                else -> stringResource(R.string.calibrate_tap)
            },
            style = MaterialTheme.typography.headlineMedium,
            color = Neon.Text,
            glow = accent,
        )
    }
    TapSpread(taps)
    Text(stringResource(R.string.calibrate_scale), style = MaterialTheme.typography.labelMedium, color = Neon.TextMuted)
    val measured = result
    if (measured != null) {
        Text(
            text = when {
                measured > 0 -> stringResource(R.string.calibrate_late, measured)
                measured < 0 -> stringResource(R.string.calibrate_early, -measured)
                else -> stringResource(R.string.calibrate_exact)
            },
            style = MaterialTheme.typography.titleMedium,
            color = Neon.Text,
            textAlign = TextAlign.Center,
        )
        NeonButton(
            text = stringResource(R.string.calibrate_use, signed(measured)),
            onClick = { onUse(measured) },
            modifier = Modifier.fillMaxWidth(),
        )
        NeonButton(stringResource(R.string.calibrate_again), ::start, Modifier.fillMaxWidth(), filled = false)
    } else {
        if (tooFew) {
            Text(stringResource(R.string.calibrate_too_few), style = MaterialTheme.typography.bodyMedium, color = Neon.Danger, textAlign = TextAlign.Center)
        }
        NeonButton(
            text = stringResource(if (player == null) R.string.calibrate_start else R.string.calibrate_restart),
            onClick = ::start,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * How far a tap at metronome time [timeMs] is from the beat it belongs to: the beat it follows by
 * up to [LATEST_TAP_MS], or comes before by up to [EARLIEST_TAP_MS]; null for a tap during the
 * count-in or after the last beat.
 */
internal fun tapOffset(timeMs: Double): Double? {
    val beat = floor((timeMs - FIRST_BEAT_MS + EARLIEST_TAP_MS) / BEAT_MS).toInt()
    if (beat < COUNT_IN || beat >= TAP_BEATS) return null
    val offset = timeMs - (FIRST_BEAT_MS + beat * BEAT_MS)
    return if (offset >= -EARLIEST_TAP_MS && offset < LATEST_TAP_MS) offset else null
}

/** Each tap as a mark on a line from 200 ms early (left) to 500 ms late (right), 0 marked. */
@Composable
private fun TapSpread(taps: List<Double>) {
    val accent = LocalNeon.current.accent
    val muted = Neon.TextMuted
    Row(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .border(1.dp, accent.copy(alpha = 0.4f)),
        ) {
            val side = 8.dp.toPx()
            fun xOf(ms: Double): Float = (side + (ms - SPREAD_FROM) / (SPREAD_TO - SPREAD_FROM) * (size.width - 2 * side)).toFloat()
            val zero = xOf(0.0)
            drawLine(muted, Offset(zero, 4f), Offset(zero, size.height - 4f), strokeWidth = 2f)
            for (tap in taps) {
                val x = xOf(tap.coerceIn(SPREAD_FROM, SPREAD_TO))
                drawRect(accent, topLeft = Offset(x - side / 2, size.height / 2 - side / 2), size = Size(side, side))
            }
        }
    }
}

private const val SPREAD_FROM = -200.0
private const val SPREAD_TO = 500.0

private fun signed(ms: Int): String = if (ms > 0) "+$ms" else ms.toString()

/** A metronome at 80 BPM (accent every 4 beats) as a WAV in the cache, played through the game's audio path. */
private fun metronomeFile(context: Context): File {
    val file = File(context.cacheDir, "metronome-v2.wav")
    if (file.exists()) return file
    File(context.cacheDir, "metronome-v1.wav").delete()
    val rate = 44_100
    val total = ((FIRST_BEAT_MS + BEAT_MS * BEATS + 1000) / 1000.0 * rate).toInt()
    val samples = FloatArray(total)
    for (beat in 0 until BEATS) {
        val start = ((FIRST_BEAT_MS + beat * BEAT_MS) / 1000.0 * rate).toInt()
        val frequency = if (beat % 4 == 0) 1800.0 else 1200.0
        for (i in 0 until (0.05 * rate).toInt()) {
            val t = i.toDouble() / rate
            if (start + i < total) samples[start + i] = (0.8 * sin(2 * PI * frequency * t) * exp(-t / 0.01)).toFloat()
        }
    }
    val temporary = File(context.cacheDir, "metronome.tmp")
    FileOutputStream(temporary).use { DemoSong.writeWav(samples, rate, it) }
    temporary.renameTo(file)
    return file
}
