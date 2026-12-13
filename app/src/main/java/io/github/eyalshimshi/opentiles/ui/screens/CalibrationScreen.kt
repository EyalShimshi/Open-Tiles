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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private const val FIRST_BEAT_MS = 1000.0
private const val BEAT_MS = 600.0
private const val BEATS = 36
private const val COUNT_IN = 4
private const val NEEDED_TAPS = 16
private const val LEAD_IN_MS = 300
private const val MAX_TAP_OFFSET_MS = 250.0
private const val SHOWN_RANGE_MS = 150f

/**
 * Measures how late (or early) the player taps to what they hear: a metronome plays through the
 * game's own audio path, the player taps along, and the median offset becomes the timing setting.
 * It covers the sound delay of the headphones as well as the player's habit.
 */
@Composable
fun CalibrationScreen(currentOffset: Int, onUse: (Int) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var player by remember { mutableStateOf<SongPlayer?>(null) }
    val taps = remember { mutableStateListOf<Double>() }
    var result by remember { mutableStateOf<Int?>(null) }
    var tooFew by remember { mutableStateOf(false) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(lastTap) {
        if (lastTap == 0L) return@LaunchedEffect
        lit = true
        delay(120)
        lit = false
    }
    DisposableEffect(Unit) { onDispose { player?.release() } }

    fun stop() {
        player?.release()
        player = null
    }

    fun start() {
        stop()
        taps.clear()
        result = null
        tooFew = false
        val metronome = SongPlayer(
            context = context,
            uri = Uri.fromFile(metronomeFile(context)),
            leadInMs = LEAD_IN_MS,
            onReady = {},
            onProblem = { stop() },
        )
        metronome.prepare()
        metronome.play()
        player = metronome
    }

    fun onTap(uptimeMs: Long) {
        lastTap = SystemClock.uptimeMillis()
        val metronome = player ?: return
        if (result != null) return
        val age = (SystemClock.uptimeMillis() - uptimeMs).coerceIn(0L, 100L)
        val time = metronome.positionMs(System.nanoTime()) - age
        val beat = ((time - FIRST_BEAT_MS) / BEAT_MS).roundToInt()
        if (beat < COUNT_IN || beat >= BEATS) return
        val offset = time - (FIRST_BEAT_MS + beat * BEAT_MS)
        if (abs(offset) > MAX_TAP_OFFSET_MS) return
        taps.add(offset)
        if (taps.size >= NEEDED_TAPS) {
            val sorted = taps.sorted()
            result = sorted[sorted.size / 2].roundToInt().coerceIn(SettingsRepository.MIN_OFFSET_MS, SettingsRepository.MAX_OFFSET_MS)
            stop()
        }
    }

    LaunchedEffect(player) {
        val metronome = player ?: return@LaunchedEffect
        while (true) {
            delay(200)
            if (metronome.positionMs(System.nanoTime()) > FIRST_BEAT_MS + BEATS * BEAT_MS + 400) {
                if (result == null) tooFew = true
                stop()
                break
            }
        }
    }

    val accent = LocalNeon.current.accent
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.calibrate_title), onBack)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.calibrate_body),
                style = MaterialTheme.typography.bodyLarge,
                color = Neon.TextMuted,
                textAlign = TextAlign.Center,
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(220.dp)
                    .neonGlow(accent, strength = if (player != null) 1.4f else 0.6f)
                    .border(2.dp, accent)
                    .background(accent.copy(alpha = if (lit) 0.45f else 0.12f))
                    .pointerInput(Unit) {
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
                    text = stringResource(R.string.calibrate_use, if (measured > 0) "+$measured" else measured.toString()),
                    onClick = {
                        onUse(measured)
                        onBack()
                    },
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
            Text(
                text = stringResource(R.string.calibrate_current, if (currentOffset > 0) "+$currentOffset" else currentOffset.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = Neon.TextMuted,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Each tap as a mark on a line from 150 ms early (left) to 150 ms late (right). */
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
            val middle = size.width / 2
            drawLine(muted, Offset(middle, 4f), Offset(middle, size.height - 4f), strokeWidth = 2f)
            val side = 8.dp.toPx()
            for (tap in taps) {
                val x = middle + (tap.toFloat() / SHOWN_RANGE_MS * (middle - side)).coerceIn(-middle + side, middle - side)
                drawRect(accent, topLeft = Offset(x - side / 2, size.height / 2 - side / 2), size = Size(side, side))
            }
        }
    }
}

/** A metronome (accent every 4 beats) as a WAV in the cache, played through the game's audio path. */
private fun metronomeFile(context: Context): File {
    val file = File(context.cacheDir, "metronome-v1.wav")
    if (file.exists()) return file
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
