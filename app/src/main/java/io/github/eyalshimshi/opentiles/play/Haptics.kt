package io.github.eyalshimshi.opentiles.play

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.eyalshimshi.opentiles.game.Judgement
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Taps you can feel: a click on every tile hit (stronger the better it was timed), a light tick on
 * each beat a long tile is held through, a click when it is held to its end, and a heavy buzz on a
 * mistake. The vibrations are made once; playing one is a single quick call, so it is made right
 * where the touch is handled. Does nothing on a phone that can't vibrate. Use it from the main
 * thread.
 */
class Haptics(context: Context) {

    private val vibrator: Vibrator? = findVibrator(context)
    private val effects: Effects? = vibrator?.let { makeEffects(it) }

    /** Marked as a game's, so Android counts these vibrations as media, like the music, not as touch feedback. */
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** The vibrator failed once; the game plays on without it. */
    private var failed = false

    /** Whether this phone can vibrate. */
    val available: Boolean get() = effects != null && !failed

    /** A tile was hit: the better the timing, the firmer the click. */
    fun hit(judgement: Judgement) {
        val made = effects ?: return
        play(
            when (judgement) {
                Judgement.PERFECT -> made.perfect
                Judgement.GREAT -> made.great
                Judgement.GOOD -> made.good
                Judgement.MISS -> made.mistake
            },
        )
    }

    /** A long tile being held passed a beat. */
    fun tick() {
        effects?.let { play(it.tick) }
    }

    /** A long tile was held to its end. */
    fun finish() {
        effects?.let { play(it.finish) }
    }

    /** A tile got away, or a tap on the empty board cost a life. */
    fun mistake() {
        effects?.let { play(it.mistake) }
    }

    private fun play(effect: VibrationEffect) {
        val vibrator = vibrator ?: return
        if (failed) return
        try {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attributes)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't vibrate", e)
            failed = true
        }
    }
}

/**
 * How many ticks a long tile from [startBeat] to [endBeat] has given by beat position [beat] while
 * held: one on each whole beat of the song it passes, but none within [HOLD_TICK_MARGIN] beats of
 * its start or end, where the hit and the finish are felt.
 */
fun holdTicksBy(startBeat: Double, endBeat: Double, beat: Double): Int {
    val first = ceil(startBeat + HOLD_TICK_MARGIN)
    val last = floor(min(beat, endBeat - HOLD_TICK_MARGIN))
    return if (last >= first) (last - first).toInt() + 1 else 0
}

private const val HOLD_TICK_MARGIN = 0.25
private const val TAG = "OpenTiles"

/** The vibrations, made once. */
private class Effects(
    val perfect: VibrationEffect,
    val great: VibrationEffect,
    val good: VibrationEffect,
    val tick: VibrationEffect,
    val finish: VibrationEffect,
    val mistake: VibrationEffect,
)

private fun findVibrator(context: Context): Vibrator? = try {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        legacyVibrator(context)
    }
    vibrator?.takeIf { it.hasVibrator() }
} catch (e: RuntimeException) {
    Log.w(TAG, "No vibrator", e)
    null
}

@Suppress("DEPRECATION")
private fun legacyVibrator(context: Context): Vibrator? = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

/**
 * The best this phone's vibrator can do: crisp composed clicks scaled by how good the hit was
 * (Android 11 and newer, when the vibrator has them), else Android's own click, tick and heavy
 * click (Android 10, or a vibrator without composed clicks), else short pulses.
 */
private fun makeEffects(vibrator: Vibrator): Effects? = try {
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK) ->
            composed(vibrator)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> predefined()
        else -> pulses(vibrator.hasAmplitudeControl())
    }
} catch (e: RuntimeException) {
    Log.w(TAG, "Can't make the vibrations", e)
    null
}

@RequiresApi(Build.VERSION_CODES.R)
private fun composed(vibrator: Vibrator): Effects {
    // A thud for mistakes where the vibrator has one (it became public in Android 12), else two clicks.
    val mistake = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)
    ) {
        VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f).compose()
    } else {
        VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, MISTAKE_GAP_MS)
            .compose()
    }
    return Effects(
        perfect = click(1f),
        great = click(0.75f),
        good = click(0.5f),
        tick = VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, TICK_SCALE).compose(),
        finish = click(0.9f),
        mistake = mistake,
    )
}

@RequiresApi(Build.VERSION_CODES.R)
private fun click(scale: Float): VibrationEffect =
    VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale).compose()

@RequiresApi(Build.VERSION_CODES.Q)
private fun predefined(): Effects {
    val click = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
    return Effects(
        perfect = click,
        great = click,
        good = click,
        tick = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK),
        finish = click,
        mistake = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK),
    )
}

/** Android 8 and 9: short pulses, softer for weaker hits where the vibrator can vary its strength. */
private fun pulses(amplitude: Boolean): Effects {
    fun pulse(ms: Long, strength: Int): VibrationEffect =
        VibrationEffect.createOneShot(ms, if (amplitude) strength else VibrationEffect.DEFAULT_AMPLITUDE)
    return Effects(
        perfect = pulse(14, 255),
        great = pulse(12, 200),
        good = pulse(10, 150),
        tick = pulse(8, 90),
        finish = pulse(14, 230),
        mistake = pulse(50, 255),
    )
}

/** The pause between a mistake's two clicks, on vibrators without a thud. */
private const val MISTAKE_GAP_MS = 60
private const val TICK_SCALE = 0.35f
