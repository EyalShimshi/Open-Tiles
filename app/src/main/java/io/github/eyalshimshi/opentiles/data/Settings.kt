package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.content.SharedPreferences
import io.github.eyalshimshi.opentiles.analysis.ChartTuning
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.audio.AudioOutput
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Modifier
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json


/** The neon colors of the Neon, Album art and Classic designs, each with the [partner] color it is paired with. */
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
    /** The app's look (Settings → Design): one of [DesignIds.ALL]. */
    val design: String = DesignIds.NEON,
    /** The color of the designs that come in the neon colors (Neon, Album art, Classic). */
    val neonColor: NeonColor = NeonColor.CYAN,

    val speed: TileSpeed = TileSpeed.NORMAL,
    /** Moves the game later (positive) or earlier, to match audio delay such as Bluetooth headphones'. */
    val offsetMs: Int = 0,
    /** Flashes, bursts and pulses. */
    val effects: Boolean = true,
    /** A tick on every tile's beat, mixed into the song. */
    val clicks: Boolean = false,
    val difficulty: Difficulty = Difficulty.NORMAL,
    /** How the tile maker is tuned for each level (Tile Lab). */
    val tunings: LevelTunings = LevelTunings(),
    /** Every song at about the same loudness. */
    val evenVolume: Boolean = true,
    /** The game's volume, 0 to 100%. */
    val volume: Int = 100,
    /** Watch demo shows what the analysis heard. */
    val xray: Boolean = true,

    /** A light tap felt on every tile hit, and a heavier one on mistakes. */
    val vibration: Boolean = true,
    /** Once a day, ask GitHub whether a newer Open Tiles is out (D-51); off, the app never goes online by itself. */
    val autoUpdateCheck: Boolean = true,
    /** The line moves to where the player taps (round 7), and [linePosition] is where it was left. */
    val followTaps: Boolean = true,
    val linePosition: Float = SettingsRepository.DEFAULT_LINE,
    /** The slide tutorial was shown (before the first level with slides). */
    val slideTutorialSeen: Boolean = false,
    /** Songs just downloaded that the player put off ("Not now" in the music scanner), by file. */
    val dismissedNewSongs: Set<String> = emptySet(),
    /** Tiles are made while a song is played too (off: they wait, for the smoothest game). */
    val tilesWhilePlaying: Boolean = true,
    /** Tiles go on being made when Open Tiles is in the background, with a notification. */
    val tilesInBackground: Boolean = true,
    /** Android 13 and newer: the notification permission was asked for once (for that notification). */
    val notificationsAsked: Boolean = false,
    /** How a long tile is joined to the slide tile it ends in (round 11: Elbow again by default, the others to choose from). */
    val slideLook: SlideLook = SlideLook.ELBOW,
    /** The modifiers chosen, kept between games (round 11). */
    val modifiers: Modifiers = Modifiers.NONE,
    /** The tile ticks' volume, 0 to 100% (GitHub #15). */
    val tickVolume: Int = SettingsRepository.DEFAULT_TICK_VOLUME,
    /** Settings shows everything, and the song panel the tuning tools (round 11). */
    val advanced: Boolean = false,
    /** The pause button sits at the bottom of the game, within reach (GitHub #13). */
    val pauseAtBottom: Boolean = false,
    /** Where the sound plays now: [offsetMs] is this output's (GitHub #11). */
    val output: AudioOutput = AudioOutput.SPEAKER,
    /** Album tags whose suggested album the player put off ("Not now"). */
    val dismissedAlbumTags: Set<String> = emptySet(),
)


fun Context.openTilesPreferences(): SharedPreferences =
    applicationContext.getSharedPreferences("open_tiles", Context.MODE_PRIVATE)

/** Settings as a flow, from one preferences file. */
class SettingsRepository(private val prefs: SharedPreferences, private val outputs: StateFlow<AudioOutput> = MutableStateFlow(AudioOutput.SPEAKER)) {

    private object Keys {
        const val DESIGN = "design"
        const val NEON_COLOR = "neon_color"

        /** The board picked before designs existed; read once to choose the matching design. */
        const val BOARD_STYLE = "board_style"
        /** Classic mode, its lives and the precision setting, before modifiers: read once, to carry them over. */
        const val CLASSIC = "classic"
        const val SPEED = "speed"
        const val OFFSET = "offset_ms"
        const val EFFECTS = "animations"
        const val CLICKS = "clicks"
        const val DIFFICULTY = "difficulty"
        /** One tuning for every level (before Tile Lab tuned each level): read once, to carry it over. */
        const val TUNING = "chart_tuning"
        const val TUNINGS = "level_tunings"
        const val EVEN_VOLUME = "even_volume"
        const val VOLUME = "volume"
        const val XRAY = "xray"
        const val LIVES = "lives"
        const val ACCURACY = "accuracy"
        const val VIBRATION = "vibration"
        const val AUTO_UPDATE_CHECK = "auto_update_check"
        const val FOLLOW_TAPS = "follow_taps"
        const val LINE_POSITION = "line_position"
        const val SLIDE_TUTORIAL = "slide_tutorial_seen"
        const val DISMISSED_NEW_SONGS = "dismissed_new_songs"
        const val TILES_WHILE_PLAYING = "tiles_while_playing"
        const val TILES_IN_BACKGROUND = "tiles_in_background"
        const val NOTIFICATIONS_ASKED = "notifications_asked"
        /** Round 10's slide look, left unread: round 11 sets everyone to Elbow once ([SLIDE_LOOK_V11]). */
        const val SLIDE_LOOK = "slide_look"
        const val SLIDE_LOOK_V11 = "slide_look_v11"
        const val MODIFIERS = "modifiers"
        const val TICK_VOLUME = "tick_volume"
        const val ADVANCED = "advanced"
        const val PAUSE_AT_BOTTOM = "pause_at_bottom"
        /** The timing offset of each sound output (GitHub #11), as JSON; [OFFSET] is the phone's own speaker and the fallback. */
        const val DEVICE_OFFSETS = "device_offsets"
        const val DISMISSED_ALBUM_TAGS = "dismissed_album_tags"
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = combine(prefs.observe { it }, outputs) { p, output -> read(p, output) }
        .distinctUntilChanged()

    private fun read(p: SharedPreferences, output: AudioOutput): AppSettings =
            AppSettings(
                design = DesignIds.resolve(p.getString(Keys.DESIGN, null), p.getString(Keys.BOARD_STYLE, null)),
                neonColor = p.getString(Keys.NEON_COLOR, null).toEnum(NeonColor.CYAN),

                speed = p.getString(Keys.SPEED, null).toEnum(TileSpeed.NORMAL),
                offsetMs = offsetFor(p, output),
                effects = p.getBoolean(Keys.EFFECTS, true),
                clicks = p.getBoolean(Keys.CLICKS, false),
                difficulty = p.getString(Keys.DIFFICULTY, null).toEnum(Difficulty.NORMAL),
                tunings = readTunings(p),
                evenVolume = p.getBoolean(Keys.EVEN_VOLUME, true),
                volume = p.getInt(Keys.VOLUME, MAX_VOLUME).coerceIn(0, MAX_VOLUME),
                xray = p.getBoolean(Keys.XRAY, true),

                vibration = p.getBoolean(Keys.VIBRATION, true),
                autoUpdateCheck = p.getBoolean(Keys.AUTO_UPDATE_CHECK, true),
                followTaps = p.getBoolean(Keys.FOLLOW_TAPS, true),
                linePosition = p.getFloat(Keys.LINE_POSITION, DEFAULT_LINE),
                slideTutorialSeen = p.getBoolean(Keys.SLIDE_TUTORIAL, false),
                dismissedNewSongs = p.getStringSet(Keys.DISMISSED_NEW_SONGS, null)?.toSet().orEmpty(),
                tilesWhilePlaying = p.getBoolean(Keys.TILES_WHILE_PLAYING, true),
                tilesInBackground = p.getBoolean(Keys.TILES_IN_BACKGROUND, true),
                notificationsAsked = p.getBoolean(Keys.NOTIFICATIONS_ASKED, false),
                slideLook = SlideLook.entries.firstOrNull { it.name == p.getString(Keys.SLIDE_LOOK_V11, null) } ?: SlideLook.ELBOW,
                modifiers = readModifiers(p),
                tickVolume = p.getInt(Keys.TICK_VOLUME, DEFAULT_TICK_VOLUME).coerceIn(0, MAX_VOLUME),
                advanced = p.getBoolean(Keys.ADVANCED, false),
                pauseAtBottom = p.getBoolean(Keys.PAUSE_AT_BOTTOM, false),
                output = output,
                dismissedAlbumTags = p.getStringSet(Keys.DISMISSED_ALBUM_TAGS, null)?.toSet().orEmpty(),
            )

    /**
     * The modifiers kept (round 11); before them, Classic mode with its lives and the precision
     * setting become the matching modifiers once.
     */
    private fun readModifiers(p: SharedPreferences): Modifiers {
        p.getString(Keys.MODIFIERS, null)?.let { return Modifiers.decode(it) }
        var carried = Modifiers.NONE
        if (p.getBoolean(Keys.CLASSIC, false)) {
            carried = carried.toggled(if (p.getInt(Keys.LIVES, 1) <= 1) Modifier.ONE_LIFE else Modifier.FOUR_LIVES)
        }
        val accuracy = p.getInt(Keys.ACCURACY, DEFAULT_ACCURACY)
        if (accuracy <= RELAXED_BELOW) carried = carried.toggled(Modifier.RELAXED)
        if (accuracy >= STRICT_FROM) carried = carried.toggled(Modifier.STRICT)
        return carried
    }

    /** The offset of [output], or the phone's own (the one set before offsets were kept per device). */
    private fun offsetFor(p: SharedPreferences, output: AudioOutput): Int {
        val own = p.getInt(Keys.OFFSET, 0)
        if (output.key == AudioOutput.SPEAKER.key) return own
        return deviceOffsets(p)[output.key] ?: own
    }

    private fun deviceOffsets(p: SharedPreferences): Map<String, Int> =
        p.getString(Keys.DEVICE_OFFSETS, null)?.let { text ->
            runCatching { json.decodeFromString(MapSerializer(String.serializer(), Int.serializer()), text) }.getOrNull()
        }.orEmpty()

    fun setModifiers(value: Modifiers) = putString(Keys.MODIFIERS, value.encode())

    fun setTickVolume(value: Int) {
        prefs.edit().putInt(Keys.TICK_VOLUME, value.coerceIn(0, MAX_VOLUME)).apply()
    }

    fun setAdvanced(value: Boolean) = putBoolean(Keys.ADVANCED, value)

    /** The album suggested from [tag] isn't offered again. */
    fun dismissAlbumTag(tag: String) {
        val kept = (prefs.getStringSet(Keys.DISMISSED_ALBUM_TAGS, null).orEmpty() + tag).toList().takeLast(MAX_DISMISSED).toSet()
        prefs.edit().putStringSet(Keys.DISMISSED_ALBUM_TAGS, kept).apply()
    }

    fun setPauseAtBottom(value: Boolean) = putBoolean(Keys.PAUSE_AT_BOTTOM, value)

    /** Tile Lab's tuning of each level as it is now (read when a song is analyzed). */
    fun currentTunings(): LevelTunings = readTunings(prefs)

    fun setTunings(value: LevelTunings) {
        val limited = value.limited()
        val edit = prefs.edit().remove(Keys.TUNING)
        if (limited.isDefault) {
            edit.remove(Keys.TUNINGS)
        } else {
            edit.putString(Keys.TUNINGS, json.encodeToString(LevelTunings.serializer(), limited))
        }
        edit.apply()
    }

    fun setEvenVolume(value: Boolean) = putBoolean(Keys.EVEN_VOLUME, value)

    fun setVolume(value: Int) {
        prefs.edit().putInt(Keys.VOLUME, value.coerceIn(0, MAX_VOLUME)).apply()
    }

    fun setXray(value: Boolean) = putBoolean(Keys.XRAY, value)


    fun setVibration(value: Boolean) = putBoolean(Keys.VIBRATION, value)


    fun setAutoUpdateCheck(value: Boolean) = putBoolean(Keys.AUTO_UPDATE_CHECK, value)

    fun setTilesWhilePlaying(value: Boolean) = putBoolean(Keys.TILES_WHILE_PLAYING, value)

    fun setTilesInBackground(value: Boolean) = putBoolean(Keys.TILES_IN_BACKGROUND, value)

    fun setNotificationsAsked() = putBoolean(Keys.NOTIFICATIONS_ASKED, true)

    fun setSlideLook(look: SlideLook) {
        prefs.edit().putString(Keys.SLIDE_LOOK_V11, look.name).apply()
    }

    /** Whether tiles go on being made in the background (read off the main thread too). */
    fun tilesInBackground(): Boolean = prefs.getBoolean(Keys.TILES_IN_BACKGROUND, true)

    /** Off, the line goes back to its usual place. */
    fun setFollowTaps(value: Boolean) {
        prefs.edit().putBoolean(Keys.FOLLOW_TAPS, value).remove(Keys.LINE_POSITION).apply()
    }

    fun setLinePosition(value: Float) {
        prefs.edit().putFloat(Keys.LINE_POSITION, value).apply()
    }

    fun setSlideTutorialSeen() = putBoolean(Keys.SLIDE_TUTORIAL, true)

    /** The just-downloaded song at [uri] is not offered again (the newest [MAX_DISMISSED] are kept). */
    fun dismissNewSong(uri: String) {
        val kept = (prefs.getStringSet(Keys.DISMISSED_NEW_SONGS, null).orEmpty() + uri).toList().takeLast(MAX_DISMISSED).toSet()
        prefs.edit().putStringSet(Keys.DISMISSED_NEW_SONGS, kept).apply()
    }

    /** Whether the daily update check is on, as it is now (read as the app comes to the screen). */
    fun autoUpdateCheck(): Boolean = prefs.getBoolean(Keys.AUTO_UPDATE_CHECK, true)

    private fun readTunings(p: SharedPreferences): LevelTunings {
        p.getString(Keys.TUNINGS, null)?.let { text ->
            return runCatching { json.decodeFromString(LevelTunings.serializer(), text).limited() }.getOrDefault(LevelTunings())
        }
        // A tuning from before Tile Lab tuned each level applies to every level.
        val old = p.getString(Keys.TUNING, null) ?: return LevelTunings()
        return runCatching { LevelTunings.all(json.decodeFromString(ChartTuning.serializer(), old).limited()) }.getOrDefault(LevelTunings())
    }

    fun setNeonColor(value: NeonColor) = putString(Keys.NEON_COLOR, value.name)

    fun setDesign(value: String) = putString(Keys.DESIGN, DesignIds.resolve(value, null))


    fun setSpeed(value: TileSpeed) = putString(Keys.SPEED, value.name)

    /** The timing offset of the sound output in use now (GitHub #11): the phone's speaker, or the headphones plugged in or paired. */
    fun setOffset(value: Int) {
        val limited = value.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        val output = outputs.value
        if (output.key == AudioOutput.SPEAKER.key) {
            prefs.edit().putInt(Keys.OFFSET, limited).apply()
        } else {
            val offsets = deviceOffsets(prefs) + (output.key to limited)
            prefs.edit().putString(Keys.DEVICE_OFFSETS, json.encodeToString(MapSerializer(String.serializer(), Int.serializer()), offsets)).apply()
        }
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
        /** Bluetooth headphones can be this late (GitHub #10). */
        const val MAX_OFFSET_MS = 500
        const val MAX_VOLUME = 100
        /** The precision setting's default before modifiers (read to carry the setting over). */
        private const val DEFAULT_ACCURACY = 50
        /** The line's usual place, a share of the board's height from the top. */
        const val DEFAULT_LINE = 0.75f
        /** The tile ticks at 60%, as loud as they always were (GitHub #15). */
        const val DEFAULT_TICK_VOLUME = 60
        /** The precision setting that became Relaxed timing, and Strict timing (round 11). */
        private const val RELAXED_BELOW = 20
        private const val STRICT_FROM = 90
        private const val MAX_DISMISSED = 200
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
