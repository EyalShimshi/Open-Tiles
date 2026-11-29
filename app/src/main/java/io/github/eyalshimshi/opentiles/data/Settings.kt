package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.content.SharedPreferences
import io.github.eyalshimshi.opentiles.game.Difficulty
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How the game board looks. */
enum class BoardStyle { CLASSIC, SONG, NEON }

/** How fast tiles fall: a factor on each difficulty's fall time. */
enum class TileSpeed(val factor: Float) { SLOWER(1.25f), NORMAL(1f), FASTER(0.8f) }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val pureBlack: Boolean = false,
    val dynamicColor: Boolean = true,
    /** Seed of the app's colors when [dynamicColor] is off; null is the Material baseline purple. */
    val accentColor: Int? = null,
    val boardStyle: BoardStyle = BoardStyle.CLASSIC,
    /** One missed tile, or a tap where no tile is, ends the game. */
    val classic: Boolean = false,
    val speed: TileSpeed = TileSpeed.NORMAL,
    /** Moves tiles later (positive) or earlier, to match audio delay such as Bluetooth headphones'. */
    val offsetMs: Int = 0,
    val animations: Boolean = true,
    val difficulty: Difficulty = Difficulty.NORMAL,
)

fun Context.openTilesPreferences(): SharedPreferences =
    applicationContext.getSharedPreferences("open_tiles", Context.MODE_PRIVATE)

/** Settings as a flow, from one preferences file. */
class SettingsRepository(private val prefs: SharedPreferences) {

    private object Keys {
        const val THEME = "theme_mode"
        const val PURE_BLACK = "pure_black"
        const val DYNAMIC_COLOR = "dynamic_color"
        const val ACCENT_COLOR = "accent_color"
        const val BOARD_STYLE = "board_style"
        const val CLASSIC = "classic"
        const val SPEED = "speed"
        const val OFFSET = "offset_ms"
        const val ANIMATIONS = "animations"
        const val DIFFICULTY = "difficulty"
    }

    val settings: Flow<AppSettings> = prefs
        .observe { p ->
            AppSettings(
                themeMode = p.getString(Keys.THEME, null).toEnum(ThemeMode.SYSTEM),
                pureBlack = p.getBoolean(Keys.PURE_BLACK, false),
                dynamicColor = p.getBoolean(Keys.DYNAMIC_COLOR, true),
                accentColor = if (p.contains(Keys.ACCENT_COLOR)) p.getInt(Keys.ACCENT_COLOR, 0) else null,
                boardStyle = p.getString(Keys.BOARD_STYLE, null).toEnum(BoardStyle.CLASSIC),
                classic = p.getBoolean(Keys.CLASSIC, false),
                speed = p.getString(Keys.SPEED, null).toEnum(TileSpeed.NORMAL),
                offsetMs = p.getInt(Keys.OFFSET, 0),
                animations = p.getBoolean(Keys.ANIMATIONS, true),
                difficulty = p.getString(Keys.DIFFICULTY, null).toEnum(Difficulty.NORMAL),
            )
        }
        .distinctUntilChanged()

    fun setThemeMode(value: ThemeMode) = putString(Keys.THEME, value.name)

    fun setPureBlack(value: Boolean) = putBoolean(Keys.PURE_BLACK, value)

    fun setDynamicColor(value: Boolean) = putBoolean(Keys.DYNAMIC_COLOR, value)

    /** Picks the app's accent color (null for the default one); this turns wallpaper colors off. */
    fun setAccentColor(value: Int?) {
        val editor = prefs.edit()
        if (value == null) editor.remove(Keys.ACCENT_COLOR) else editor.putInt(Keys.ACCENT_COLOR, value)
        editor.putBoolean(Keys.DYNAMIC_COLOR, false).apply()
    }

    fun setBoardStyle(value: BoardStyle) = putString(Keys.BOARD_STYLE, value.name)

    fun setClassic(value: Boolean) = putBoolean(Keys.CLASSIC, value)

    fun setSpeed(value: TileSpeed) = putString(Keys.SPEED, value.name)

    fun setOffset(value: Int) {
        prefs.edit().putInt(Keys.OFFSET, value).apply()
    }

    fun setAnimations(value: Boolean) = putBoolean(Keys.ANIMATIONS, value)

    fun setDifficulty(value: Difficulty) = putString(Keys.DIFFICULTY, value.name)

    private fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    private fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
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
