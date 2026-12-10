package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.content.SharedPreferences
import io.github.eyalshimshi.opentiles.analysis.ChartTuning
import io.github.eyalshimshi.opentiles.game.Difficulty
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.Json

/** How the game board looks. */
enum class BoardStyle {
    /** Glowing tiles on a dark board, in the app's neon color. */
    NEON,

    /** Black tiles on a white board, like the original piano-tiles games. */
    CLASSIC,

    /** Neon, in the color of the song's artwork. */
    SONG,
}

/** The app's neon color, and the [partner] color it is paired with in gradients. */
enum class NeonColor(val argb: Int, val partner: Int) {
    CYAN(0xFF00F0FF.toInt(), 0xFFFF2BD6.toInt()),
    MAGENTA(0xFFFF2BD6.toInt(), 0xFF00F0FF.toInt()),
    LIME(0xFFB6FF1A.toInt(), 0xFF00C8FF.toInt()),
    ORANGE(0xFFFF8A1F.toInt(), 0xFFFF2BD6.toInt()),
    VIOLET(0xFFA36BFF.toInt(), 0xFF00F0FF.toInt()),
    RED(0xFFFF2E63.toInt(), 0xFFFFE14D.toInt()),
    YELLOW(0xFFFFE14D.toInt(), 0xFFFF2BD6.toInt()),
    BLUE(0xFF3D8BFF.toInt(), 0xFFB6FF1A.toInt()),
}

/** How fast tiles fall: a factor on each difficulty's fall time. */
enum class TileSpeed(val factor: Float) { SLOWER(1.25f), NORMAL(1f), FASTER(0.8f) }

data class AppSettings(
    val neonColor: NeonColor = NeonColor.CYAN,
    val boardStyle: BoardStyle = BoardStyle.NEON,
    /** One missed tile, or a tap on the empty board, ends the game. */
    val classic: Boolean = false,
    val speed: TileSpeed = TileSpeed.NORMAL,
    /** Moves the game later (positive) or earlier, to match audio delay such as Bluetooth headphones'. */
    val offsetMs: Int = 0,
    /** Flashes, bursts and pulses. */
    val effects: Boolean = true,
    /** A tick on every tile's beat, mixed into the song. */
    val clicks: Boolean = false,
    val difficulty: Difficulty = Difficulty.NORMAL,
    /** How the tile maker is tuned (Tile Lab). */
    val tuning: ChartTuning = ChartTuning(),
    /** Every song at about the same loudness. */
    val evenVolume: Boolean = true,
    /** The game's volume, 0 to 100%. */
    val volume: Int = 100,
    /** Watch demo shows what the analysis heard. */
    val xray: Boolean = true,
    /** Mistakes allowed in Classic mode: the game ends at the [lives]th. */
    val lives: Int = 1,
    /** A light tap felt on every tile hit, and a heavier one on mistakes. */
    val vibration: Boolean = true,
)

fun Context.openTilesPreferences(): SharedPreferences =
    applicationContext.getSharedPreferences("open_tiles", Context.MODE_PRIVATE)

/** Settings as a flow, from one preferences file. */
class SettingsRepository(private val prefs: SharedPreferences) {

    private object Keys {
        const val NEON_COLOR = "neon_color"
        const val BOARD_STYLE = "board_style"
        const val CLASSIC = "classic"
        const val SPEED = "speed"
        const val OFFSET = "offset_ms"
        const val EFFECTS = "animations"
        const val CLICKS = "clicks"
        const val DIFFICULTY = "difficulty"
        const val TUNING = "chart_tuning"
        const val EVEN_VOLUME = "even_volume"
        const val VOLUME = "volume"
        const val XRAY = "xray"
        const val LIVES = "lives"
        const val VIBRATION = "vibration"
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = prefs
        .observe { p ->
            AppSettings(
                neonColor = p.getString(Keys.NEON_COLOR, null).toEnum(NeonColor.CYAN),
                boardStyle = p.getString(Keys.BOARD_STYLE, null).toEnum(BoardStyle.NEON),
                classic = p.getBoolean(Keys.CLASSIC, false),
                speed = p.getString(Keys.SPEED, null).toEnum(TileSpeed.NORMAL),
                offsetMs = p.getInt(Keys.OFFSET, 0),
                effects = p.getBoolean(Keys.EFFECTS, true),
                clicks = p.getBoolean(Keys.CLICKS, false),
                difficulty = p.getString(Keys.DIFFICULTY, null).toEnum(Difficulty.NORMAL),
                tuning = readTuning(p),
                evenVolume = p.getBoolean(Keys.EVEN_VOLUME, true),
                volume = p.getInt(Keys.VOLUME, MAX_VOLUME).coerceIn(0, MAX_VOLUME),
                xray = p.getBoolean(Keys.XRAY, true),
                lives = p.getInt(Keys.LIVES, 1).coerceIn(1, MAX_LIVES),
                vibration = p.getBoolean(Keys.VIBRATION, true),
            )
        }
        .distinctUntilChanged()

    /** Tile Lab's tuning as it is now (read when a song is analyzed). */
    fun currentTuning(): ChartTuning = readTuning(prefs)

    fun setTuning(value: ChartTuning) {
        val limited = value.limited()
        if (limited.isDefault) {
            prefs.edit().remove(Keys.TUNING).apply()
        } else {
            prefs.edit().putString(Keys.TUNING, json.encodeToString(ChartTuning.serializer(), limited)).apply()
        }
    }

    fun setEvenVolume(value: Boolean) = putBoolean(Keys.EVEN_VOLUME, value)

    fun setVolume(value: Int) {
        prefs.edit().putInt(Keys.VOLUME, value.coerceIn(0, MAX_VOLUME)).apply()
    }

    fun setXray(value: Boolean) = putBoolean(Keys.XRAY, value)

    fun setLives(value: Int) {
        prefs.edit().putInt(Keys.LIVES, value.coerceIn(1, MAX_LIVES)).apply()
    }

    fun setVibration(value: Boolean) = putBoolean(Keys.VIBRATION, value)

    private fun readTuning(p: SharedPreferences): ChartTuning {
        val text = p.getString(Keys.TUNING, null) ?: return ChartTuning()
        return runCatching { json.decodeFromString(ChartTuning.serializer(), text).limited() }.getOrDefault(ChartTuning())
    }

    fun setNeonColor(value: NeonColor) = putString(Keys.NEON_COLOR, value.name)

    fun setBoardStyle(value: BoardStyle) = putString(Keys.BOARD_STYLE, value.name)

    fun setClassic(value: Boolean) = putBoolean(Keys.CLASSIC, value)

    fun setSpeed(value: TileSpeed) = putString(Keys.SPEED, value.name)

    fun setOffset(value: Int) {
        prefs.edit().putInt(Keys.OFFSET, value.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)).apply()
    }

    fun setEffects(value: Boolean) = putBoolean(Keys.EFFECTS, value)

    fun setClicks(value: Boolean) = putBoolean(Keys.CLICKS, value)

    fun setDifficulty(value: Difficulty) = putString(Keys.DIFFICULTY, value.name)

    private fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    private fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    companion object {
        const val MIN_OFFSET_MS = -300
        const val MAX_OFFSET_MS = 300
        const val MAX_VOLUME = 100
        const val MAX_LIVES = 9
    }
}

/** Emits [read] right away and again after every change to these preferences. */
private fun <T> SharedPreferences.observe(read: (SharedPreferences) -> T): Flow<T> = callbackFlow {
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, _ -> trySend(read(prefs)) }
    registerOnSharedPreferenceChangeListener(listener)
    trySend(read(this@observe))
    awaitClose { unregisterOnSharedPreferenceChangeListener(listener) }
}.conflate()

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
