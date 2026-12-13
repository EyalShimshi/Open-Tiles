package io.github.eyalshimshi.opentiles.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.DesignIds
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.ui.board.BoardBackground
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import io.github.eyalshimshi.opentiles.ui.board.HitStyle
import io.github.eyalshimshi.opentiles.ui.board.HoldStyle
import io.github.eyalshimshi.opentiles.ui.board.LineStyle
import io.github.eyalshimshi.opentiles.ui.board.TileStyle

/**
 * Every design of the app (SPEC-02-design.md, "Designs"). Neon, Album art and Classic come in the
 * eight neon colors; the others have their own colors.
 */
object Designs {

    /** Today's look: Neon in cyan. */
    val Default: Design get() = resolve(DesignIds.NEON, NeonColor.CYAN)

    /** The design with [id] (Neon if there is none) in [neonColor] where it has the neon colors. */
    fun resolve(id: String, neonColor: NeonColor): Design =
        byColor.getValue(neonColor)[id] ?: byColor.getValue(neonColor).getValue(DesignIds.NEON)

    /** All designs in the gallery's order, those with neon colors in [neonColor]. */
    fun all(neonColor: NeonColor): List<Design> = DesignIds.ALL.map { resolve(it, neonColor) }

    private val fixed: Map<String, Design> by lazy { others().associateBy { it.id } }

    private val byColor: Map<NeonColor, Map<String, Design>> by lazy {
        NeonColor.entries.associateWith { color -> fixed + neonDesigns(color).associateBy { it.id } }
    }
}

/** The fixed colors of today's neon look. */
object NeonTones {
    val Background = Color(0xFF05040B)
    val Surface = Color(0xFF0C0A17)
    val SurfaceHigh = Color(0xFF17132D)
    val Text = Color(0xFFF4F1FF)
    val TextMuted = Color(0xFFA29BC7)
    val Danger = Color(0xFFFF2E63)
    val Gold = Color(0xFFFFE14D)
}

/** Neon (today's look), Album art (the old Song board) and Classic (the old Classic board), in [color]. */
private fun neonDesigns(color: NeonColor): List<Design> {
    val palette = DesignPalette(
        dark = true,
        background = NeonTones.Background,
        surface = NeonTones.Surface,
        surfaceHigh = NeonTones.SurfaceHigh,
        accent = Color(color.argb),
        partner = Color(color.partner),
        onAccent = NeonTones.Background,
        text = NeonTones.Text,
        textMuted = NeonTones.TextMuted,
        danger = NeonTones.Danger,
        gold = NeonTones.Gold,
    )
    val neon = NeonPalette(palette.accent, palette.partner)
    val type = DesignType(Fonts.Audiowide)
    fun neonBoard(songColors: Boolean) = BoardSkin(
        colors = neonBoardColors(neon),
        background = BoardBackground.HAZE,
        tile = TileStyle.NEON,
        hold = HoldStyle.NEON,
        line = LineStyle.GLOW,
        hit = HitStyle.SHARDS,
        pattern = neon.accent,
        pattern2 = neon.partner,
        beams = true,
        songColors = songColors,
    )
    return listOf(
        Design(
            id = DesignIds.NEON,
            name = R.string.board_neon,
            summary = R.string.board_neon_summary,
            family = DesignFamily.NEON,
            palette = palette,
            type = type,
            shapeStyle = ShapeStyle.CUT,
            glow = 1f,
            board = neonBoard(songColors = false),
            neonColors = true,
        ),
        Design(
            id = DesignIds.ALBUM_ART,
            name = R.string.design_album_art,
            summary = R.string.board_song_summary,
            family = DesignFamily.NEON,
            palette = palette,
            type = type,
            shapeStyle = ShapeStyle.CUT,
            glow = 1f,
            board = neonBoard(songColors = true),
            neonColors = true,
        ),
        Design(
            id = DesignIds.CLASSIC,
            name = R.string.board_classic,
            summary = R.string.board_classic_summary,
            family = DesignFamily.PIANO,
            palette = palette,
            type = type,
            shapeStyle = ShapeStyle.CUT,
            glow = 1f,
            board = BoardSkin(
                colors = classicBoardColors(neon.accent),
                background = BoardBackground.SOLID,
                tile = TileStyle.NEON,
                hold = HoldStyle.NEON,
                line = LineStyle.GLOW,
                hit = HitStyle.SHARDS,
                pattern = Color.Black,
                pattern2 = neon.accent,
                beams = true,
            ),
            neonColors = true,
        ),
    )
}

/** Board colors with sensible defaults from a few. */
private fun skinColors(
    board: Color,
    tile: Color,
    line: Color,
    text: Color,
    textMuted: Color,
    miss: Color,
    onTile: Color,
    great: Color,
    tileTop: Color = tile,
    glow: Color = Color.Transparent,
    haze: Color = Color.Transparent,
    laneLine: Color = line.copy(alpha = 0.14f),
    beatLine: Color = line.copy(alpha = 0.07f),
    barLine: Color = line.copy(alpha = 0.17f),
    tileHit: Color = tile.copy(alpha = 0.18f),
    holdBody: Color = tile.copy(alpha = 0.3f),
    holdLine: Color = Color.White,
    pressed: Color = line.copy(alpha = 0.08f),
    flash: Color = tile,
    perfect: Color = flash,
    good: Color = text,
) = BoardColors(
    board = board,
    haze = haze,
    laneLine = laneLine,
    beatLine = beatLine,
    barLine = barLine,
    tile = tile,
    tileTop = tileTop,
    glow = glow,
    tileHit = tileHit,
    holdBody = holdBody,
    holdLine = holdLine,
    line = line,
    pressed = pressed,
    miss = miss,
    text = text,
    textMuted = textMuted,
    flash = flash,
    perfect = perfect,
    great = great,
    good = good,
    onTile = onTile,
)

private fun others(): List<Design> = listOf(
    laser(), ice(),
    synthwave(), vaporwave(), nightDrive(),
    arcade(), handheld(),
    grandPiano(), ivory(),
    mono(), swiss(), flat(),
    paper(), daylight(),
    gilded(), velvet(),
    forest(), ocean(), pastel(),
    terminal(), amber(),
    glass(), aurora(),
    bubblegum(), soda(),
    comic(), popArt(),
)

private fun laser(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF070304),
        surface = Color(0xFF120709),
        surfaceHigh = Color(0xFF22090F),
        accent = Color(0xFFFF2A3D),
        partner = Color(0xFF22E4FF),
        onAccent = Color(0xFF070304),
        text = Color(0xFFFFEEF0),
        textMuted = Color(0xFFB78C93),
        danger = Color(0xFFFFB020),
        gold = Color(0xFFFFD34D),
    )
    return Design(
        id = DesignIds.LASER,
        name = R.string.design_laser,
        summary = R.string.design_laser_summary,
        family = DesignFamily.NEON,
        palette = p,
        type = DesignType(Fonts.ChakraPetch, headlineSpacing = 2f, labelSpacing = 2.5f),
        shapeStyle = ShapeStyle.CHAMFER,
        glow = 1.1f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = Color(0xFFFF8A95),
                glow = p.accent,
                line = p.accent,
                laneLine = p.accent.copy(alpha = 0.18f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.GRID,
            tile = TileStyle.OUTLINE,
            hold = HoldStyle.OUTLINE,
            line = LineStyle.GLOW,
            hit = HitStyle.SLICE,
            pattern = p.accent,
            pattern2 = p.partner,
            sparks = listOf(Color.White, p.accent, p.partner),
            beams = true,
        ),
    )
}

private fun ice(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF041322),
        surface = Color(0xFF0A1D31),
        surfaceHigh = Color(0xFF132B47),
        accent = Color(0xFF8BE9FF),
        partner = Color(0xFFC6B6FF),
        onAccent = Color(0xFF041322),
        text = Color(0xFFEAF9FF),
        textMuted = Color(0xFF8EB0C8),
        danger = Color(0xFFFF5C8A),
        gold = Color(0xFFFFE9A3),
    )
    return Design(
        id = DesignIds.ICE,
        name = R.string.design_ice,
        summary = R.string.design_ice_summary,
        family = DesignFamily.NEON,
        palette = p,
        type = DesignType(Fonts.SpaceGrotesk, headlineSpacing = 1.5f, labelSpacing = 2f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.9f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                haze = p.partner.copy(alpha = 0.08f),
                tile = Color(0xFFBFF3FF),
                tileTop = Color.White,
                glow = p.accent,
                line = p.accent,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = p.accent,
                great = p.partner,
            ),
            background = BoardBackground.SNOW,
            tile = TileStyle.GLASS,
            hold = HoldStyle.NEON,
            line = LineStyle.GLOW,
            hit = HitStyle.SHARDS,
            pattern = Color.White,
            pattern2 = p.accent,
            beams = true,
        ),
    )
}

private fun synthwave(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF14061F),
        surface = Color(0xFF1E0A30),
        surfaceHigh = Color(0xFF2C1146),
        accent = Color(0xFFFF3EA5),
        partner = Color(0xFF3DF5FF),
        onAccent = Color(0xFF14061F),
        text = Color(0xFFFFF0FA),
        textMuted = Color(0xFFC29BD0),
        danger = Color(0xFFFF4D4D),
        gold = Color(0xFFFFD23F),
    )
    return Design(
        id = DesignIds.SYNTHWAVE,
        name = R.string.design_synthwave,
        summary = R.string.design_synthwave_summary,
        family = DesignFamily.SYNTHWAVE,
        palette = p,
        type = DesignType(Fonts.Monoton, label = Fonts.Righteous, displayScale = 0.78f, labelScale = 1.05f, headlineSpacing = 0.5f, labelSpacing = 2f),
        shapeStyle = ShapeStyle.CUT,
        glow = 1.1f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = Color(0xFFFFA63D),
                glow = p.accent,
                line = p.accent,
                laneLine = p.partner.copy(alpha = 0.14f),
                beatLine = p.partner.copy(alpha = 0.06f),
                barLine = p.partner.copy(alpha = 0.16f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                perfect = p.gold,
                great = p.partner,
            ),
            background = BoardBackground.SUNSET,
            tile = TileStyle.GRADIENT,
            hold = HoldStyle.NEON,
            line = LineStyle.BAR,
            hit = HitStyle.RIPPLE,
            pattern = Color(0xFFFFC23D),
            pattern2 = Color(0xFFFF3EA5),
            beams = true,
        ),
    )
}

private fun vaporwave(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF1F1240),
        surface = Color(0xFF2A1A4F),
        surfaceHigh = Color(0xFF3A2766),
        accent = Color(0xFFFF8AD8),
        partner = Color(0xFF7AF7E4),
        onAccent = Color(0xFF1F1240),
        text = Color(0xFFFFF5FF),
        textMuted = Color(0xFFC1A9DB),
        danger = Color(0xFFFF5577),
        gold = Color(0xFFFFE680),
    )
    return Design(
        id = DesignIds.VAPORWAVE,
        name = R.string.design_vaporwave,
        summary = R.string.design_vaporwave_summary,
        family = DesignFamily.SYNTHWAVE,
        palette = p,
        type = DesignType(Fonts.Righteous, headlineSpacing = 3f, labelSpacing = 3f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0.6f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = p.partner,
                glow = p.accent,
                line = Color.White,
                laneLine = Color.White.copy(alpha = 0.12f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.HORIZON,
            tile = TileStyle.GRADIENT,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.SPARKLES,
            pattern = p.partner,
            pattern2 = Color(0xFFFF9BCF),
            sparks = listOf(Color.White, p.partner, p.accent),
        ),
    )
}

private fun nightDrive(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF05060F),
        surface = Color(0xFF0B0E1F),
        surfaceHigh = Color(0xFF161B35),
        accent = Color(0xFFFF7A18),
        partner = Color(0xFF18E0FF),
        onAccent = Color(0xFF05060F),
        text = Color(0xFFF2F5FF),
        textMuted = Color(0xFF8E96C2),
        danger = Color(0xFFFF3B5C),
        gold = Color(0xFFFFD24A),
    )
    return Design(
        id = DesignIds.NIGHT_DRIVE,
        name = R.string.design_night_drive,
        summary = R.string.design_night_drive_summary,
        family = DesignFamily.SYNTHWAVE,
        palette = p,
        type = DesignType(Fonts.RussoOne, headlineSpacing = 1f, labelSpacing = 2f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.9f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = Color(0xFFFFE3C2),
                glow = p.accent,
                line = p.accent,
                laneLine = p.partner.copy(alpha = 0.12f),
                beatLine = p.partner.copy(alpha = 0.06f),
                barLine = p.partner.copy(alpha = 0.16f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.HORIZON,
            tile = TileStyle.METAL,
            hold = HoldStyle.SOLID,
            line = LineStyle.BAR,
            hit = HitStyle.SHARDS,
            pattern = p.partner,
            pattern2 = Color(0xFFFF4F7A),
            beams = true,
        ),
    )
}

private fun arcade(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF000000),
        surface = Color(0xFF0B0B1E),
        surfaceHigh = Color(0xFF16163C),
        accent = Color(0xFFFFD800),
        partner = Color(0xFF00B7FF),
        onAccent = Color(0xFF000000),
        text = Color(0xFFFFFFFF),
        textMuted = Color(0xFF9C9CD0),
        danger = Color(0xFFFF2D2D),
        gold = Color(0xFFFFD800),
    )
    val lanes = listOf(Color(0xFFFF3B3B), Color(0xFFFFD800), Color(0xFF3BD16F), Color(0xFF3B8BFF))
    return Design(
        id = DesignIds.ARCADE,
        name = R.string.design_arcade,
        summary = R.string.design_arcade_summary,
        family = DesignFamily.ARCADE,
        palette = p,
        type = DesignType(Fonts.PressStart, displayScale = 0.62f, labelScale = 0.72f, headlineSpacing = 0f, labelSpacing = 0.5f),
        shapeStyle = ShapeStyle.PIXEL,
        glow = 0.35f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = lanes[0],
                tileTop = Color.White,
                line = Color.White,
                laneLine = Color(0xFF2A2A5A),
                beatLine = Color.White.copy(alpha = 0.05f),
                barLine = Color.White.copy(alpha = 0.12f),
                tileHit = Color.White.copy(alpha = 0.12f),
                holdBody = Color.White.copy(alpha = 0.3f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = Color.White,
                perfect = p.accent,
                great = p.partner,
            ),
            background = BoardBackground.STARS,
            tile = TileStyle.PIXEL,
            hold = HoldStyle.BEADS,
            line = LineStyle.PIXEL,
            hit = HitStyle.PIXELS,
            pattern = Color.White,
            pattern2 = p.partner,
            laneColors = lanes,
            sparks = lanes,
        ),
    )
}

private fun handheld(): Design {
    val darkest = Color(0xFF0F380F)
    val dark = Color(0xFF306230)
    val light = Color(0xFF8BAC0F)
    val lightest = Color(0xFF9BBC0F)
    val p = DesignPalette(
        dark = false,
        background = lightest,
        surface = light,
        surfaceHigh = Color(0xFF7E9F0E),
        accent = darkest,
        partner = dark,
        onAccent = lightest,
        text = darkest,
        textMuted = dark,
        danger = Color(0xFF6B1D0F),
        gold = darkest,
    )
    return Design(
        id = DesignIds.HANDHELD,
        name = R.string.design_handheld,
        summary = R.string.design_handheld_summary,
        family = DesignFamily.ARCADE,
        palette = p,
        type = DesignType(Fonts.Silkscreen, displayScale = 0.9f, labelScale = 0.95f, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.PIXEL,
        glow = 0f,
        songAccents = false,
        board = BoardSkin(
            colors = skinColors(
                board = lightest,
                tile = darkest,
                tileTop = dark,
                line = dark,
                laneLine = light,
                beatLine = darkest.copy(alpha = 0.08f),
                barLine = darkest.copy(alpha = 0.16f),
                holdBody = dark,
                holdLine = lightest,
                text = darkest,
                textMuted = dark,
                miss = p.danger,
                onTile = lightest,
                great = dark,
                good = Color(0xFF4F7A28),
            ),
            background = BoardBackground.LCD,
            tile = TileStyle.PIXEL,
            hold = HoldStyle.BEADS,
            line = LineStyle.PIXEL,
            hit = HitStyle.PIXELS,
            pattern = darkest,
            pattern2 = light,
            sparks = listOf(darkest, dark),
        ),
    )
}

private fun grandPiano(): Design {
    val ivory = Color(0xFFEDE5D1)
    val brass = Color(0xFFD4AF5A)
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF0A0A0C),
        surface = Color(0xFF141417),
        surfaceHigh = Color(0xFF1F1F24),
        accent = Color(0xFFF3EBD7),
        partner = brass,
        onAccent = Color(0xFF0A0A0C),
        text = Color(0xFFF3EBD7),
        textMuted = Color(0xFFA39C8C),
        danger = Color(0xFFE05252),
        gold = Color(0xFFD9B45A),
    )
    return Design(
        id = DesignIds.GRAND_PIANO,
        name = R.string.design_grand_piano,
        summary = R.string.design_grand_piano_summary,
        family = DesignFamily.PIANO,
        palette = p,
        type = DesignType(Fonts.DmSerif, displayScale = 1.05f, labelScale = 1.05f, headlineSpacing = 0.5f, labelSpacing = 1.5f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0.15f,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFF0B0B0E),
                tile = ivory,
                tileTop = Color(0xFFFFFDF6),
                line = Color(0xFF9E1B1B),
                laneLine = Color(0xFF26262C),
                beatLine = Color.White.copy(alpha = 0.035f),
                barLine = Color.White.copy(alpha = 0.08f),
                tileHit = ivory.copy(alpha = 0.12f),
                holdBody = ivory.copy(alpha = 0.55f),
                holdLine = brass,
                pressed = Color.White.copy(alpha = 0.04f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = brass,
                great = ivory,
                good = p.textMuted,
            ),
            background = BoardBackground.LACQUER,
            tile = TileStyle.KEY,
            hold = HoldStyle.SOLID,
            line = LineStyle.FELT,
            hit = HitStyle.RIPPLE,
            pattern = Color.White,
            pattern2 = brass,
            sparks = listOf(brass, ivory),
        ),
    )
}

private fun ivory(): Design {
    val ebony = Color(0xFF16130F)
    val felt = Color(0xFF9E1B1B)
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFF6F1E4),
        surface = Color(0xFFFFFBF1),
        surfaceHigh = Color(0xFFEDE4CF),
        accent = Color(0xFF1A1714),
        partner = felt,
        onAccent = Color(0xFFF6F1E4),
        text = Color(0xFF1A1714),
        textMuted = Color(0xFF6E6658),
        danger = Color(0xFFB3261E),
        gold = Color(0xFFB8860B),
    )
    return Design(
        id = DesignIds.IVORY,
        name = R.string.design_ivory,
        summary = R.string.design_ivory_summary,
        family = DesignFamily.PIANO,
        palette = p,
        type = DesignType(Fonts.SuezOne, headlineSpacing = 0.5f, labelSpacing = 1.5f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = ebony,
                tileTop = Color(0xFF3D362E),
                line = felt,
                laneLine = Color(0xFFDCD3BE),
                beatLine = Color.Black.copy(alpha = 0.05f),
                barLine = Color.Black.copy(alpha = 0.1f),
                tileHit = Color.Black.copy(alpha = 0.1f),
                holdBody = ebony.copy(alpha = 0.8f),
                holdLine = p.gold,
                pressed = Color.Black.copy(alpha = 0.04f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = p.accent,
                great = felt,
                good = p.textMuted,
            ),
            background = BoardBackground.SOLID,
            tile = TileStyle.KEY,
            hold = HoldStyle.SOLID,
            line = LineStyle.FELT,
            hit = HitStyle.FLASH,
            pattern = Color.Black,
            pattern2 = felt,
        ),
    )
}

private fun mono(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF111111),
        surface = Color(0xFF1B1B1B),
        surfaceHigh = Color(0xFF272727),
        accent = Color.White,
        partner = Color(0xFF9E9E9E),
        onAccent = Color(0xFF111111),
        text = Color(0xFFF5F5F5),
        textMuted = Color(0xFF9A9A9A),
        danger = Color(0xFFFF5252),
        gold = Color.White,
    )
    return Design(
        id = DesignIds.MONO,
        name = R.string.design_mono,
        summary = R.string.design_mono_summary,
        family = DesignFamily.MINIMAL,
        palette = p,
        type = DesignType(Fonts.SpaceGrotesk, headlineSpacing = 0f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        songAccents = false,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = Color.White,
                line = Color.White,
                laneLine = Color.White.copy(alpha = 0.1f),
                beatLine = Color.White.copy(alpha = 0.04f),
                barLine = Color.White.copy(alpha = 0.1f),
                tileHit = Color.White.copy(alpha = 0.12f),
                holdBody = Color.White.copy(alpha = 0.35f),
                holdLine = p.background,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = Color(0xFFBDBDBD),
                good = Color(0xFF8A8A8A),
            ),
            background = BoardBackground.SOLID,
            tile = TileStyle.SOLID,
            hold = HoldStyle.SOLID,
            line = LineStyle.SOLID,
            hit = HitStyle.FLASH,
            pattern = Color.White,
            pattern2 = p.partner,
        ),
    )
}

private fun swiss(): Design {
    val red = Color(0xFFE30613)
    val black = Color(0xFF111111)
    val p = DesignPalette(
        dark = false,
        background = Color.White,
        surface = Color(0xFFF3F3F3),
        surfaceHigh = Color(0xFFE6E6E6),
        accent = red,
        partner = black,
        onAccent = Color.White,
        text = black,
        textMuted = Color(0xFF6B6B6B),
        danger = Color(0xFFA00010),
        gold = red,
    )
    return Design(
        id = DesignIds.SWISS,
        name = R.string.design_swiss,
        summary = R.string.design_swiss_summary,
        family = DesignFamily.MINIMAL,
        palette = p,
        type = DesignType(FontFamily.SansSerif, headlineSpacing = 0f, labelSpacing = 1f, weight = FontWeight.Black),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        songAccents = false,
        board = BoardSkin(
            colors = skinColors(
                board = Color.White,
                tile = black,
                line = red,
                laneLine = black.copy(alpha = 0.1f),
                beatLine = black.copy(alpha = 0.05f),
                barLine = black.copy(alpha = 0.12f),
                tileHit = black.copy(alpha = 0.08f),
                holdBody = black.copy(alpha = 0.85f),
                pressed = black.copy(alpha = 0.04f),
                text = black,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                flash = red,
                great = black,
                good = p.textMuted,
            ),
            background = BoardBackground.GRID,
            tile = TileStyle.SOLID,
            hold = HoldStyle.SOLID,
            line = LineStyle.SOLID,
            hit = HitStyle.FLASH,
            pattern = black,
            pattern2 = red,
        ),
    )
}

private fun flat(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF1E2A38),
        surface = Color(0xFF263546),
        surfaceHigh = Color(0xFF314459),
        accent = Color(0xFF1ABC9C),
        partner = Color(0xFFF1C40F),
        onAccent = Color.White,
        text = Color(0xFFECF0F1),
        textMuted = Color(0xFF95A5A6),
        danger = Color(0xFFE74C3C),
        gold = Color(0xFFF1C40F),
    )
    val lanes = listOf(Color(0xFFE74C3C), Color(0xFFF1C40F), Color(0xFF2ECC71), Color(0xFF3498DB))
    return Design(
        id = DesignIds.FLAT,
        name = R.string.design_flat,
        summary = R.string.design_flat_summary,
        family = DesignFamily.MINIMAL,
        palette = p,
        type = DesignType(Fonts.SecularOne, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                line = Color.White,
                laneLine = Color.White.copy(alpha = 0.07f),
                beatLine = Color.White.copy(alpha = 0.04f),
                barLine = Color.White.copy(alpha = 0.09f),
                tileHit = Color.White.copy(alpha = 0.1f),
                holdBody = Color.White.copy(alpha = 0.2f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                flash = Color.White,
                perfect = p.accent,
                great = p.partner,
            ),
            background = BoardBackground.SOLID,
            tile = TileStyle.SOLID,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.RIPPLE,
            pattern = Color.White,
            pattern2 = p.accent,
            laneColors = lanes,
            sparks = lanes,
        ),
    )
}

private fun paper(): Design {
    val ink = Color(0xFF1D3557)
    val rule = Color(0xFF7FA7D9)
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFF7F3E8),
        surface = Color(0xFFFFFDF7),
        surfaceHigh = Color(0xFFEFE8D6),
        accent = ink,
        partner = Color(0xFFE63946),
        onAccent = Color(0xFFFFFDF7),
        text = Color(0xFF22223B),
        textMuted = Color(0xFF6B6B80),
        danger = Color(0xFFD62839),
        gold = Color(0xFFE9A23B),
    )
    return Design(
        id = DesignIds.PAPER,
        name = R.string.design_paper,
        summary = R.string.design_paper_summary,
        family = DesignFamily.LIGHT,
        palette = p,
        type = DesignType(Fonts.AmaticSc, displayScale = 1.45f, labelScale = 1.5f, headlineSpacing = 1f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = ink,
                tileTop = Color(0xFF2D4B78),
                line = ink,
                laneLine = ink.copy(alpha = 0.12f),
                beatLine = rule.copy(alpha = 0.45f),
                barLine = rule.copy(alpha = 0.75f),
                tileHit = ink.copy(alpha = 0.1f),
                holdBody = ink.copy(alpha = 0.15f),
                holdLine = ink,
                pressed = ink.copy(alpha = 0.05f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.surface,
                great = p.partner,
                good = p.textMuted,
            ),
            background = BoardBackground.PAPER,
            tile = TileStyle.INK,
            hold = HoldStyle.OUTLINE,
            line = LineStyle.DASHED,
            hit = HitStyle.INK,
            pattern = rule,
            pattern2 = Color(0xFFE8A0A0),
            sparks = listOf(ink, p.partner),
        ),
    )
}

private fun daylight(): Design {
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFF2F8FF),
        surface = Color.White,
        surfaceHigh = Color(0xFFE1EFFB),
        accent = Color(0xFF1E88E5),
        partner = Color(0xFFFF9F1C),
        onAccent = Color.White,
        text = Color(0xFF0D2B45),
        textMuted = Color(0xFF5B7A94),
        danger = Color(0xFFE53935),
        gold = Color(0xFFFFB300),
    )
    return Design(
        id = DesignIds.DAYLIGHT,
        name = R.string.design_daylight,
        summary = R.string.design_daylight_summary,
        family = DesignFamily.LIGHT,
        palette = p,
        type = DesignType(Fonts.Rubik, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFFDDEFFF),
                tile = p.accent,
                tileTop = Color(0xFF64B5F6),
                line = Color(0xFF1565C0),
                laneLine = Color.White.copy(alpha = 0.7f),
                beatLine = Color.White.copy(alpha = 0.35f),
                barLine = Color.White.copy(alpha = 0.6f),
                tileHit = p.accent.copy(alpha = 0.15f),
                holdBody = p.accent.copy(alpha = 0.35f),
                pressed = Color.White.copy(alpha = 0.25f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                great = p.partner,
                good = p.textMuted,
            ),
            background = BoardBackground.CLOUDS,
            tile = TileStyle.SOLID,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.RIPPLE,
            pattern = Color.White,
            pattern2 = Color(0xFF9FD3FF),
        ),
    )
}

private fun gilded(): Design {
    val gold = Color(0xFFD4AF37)
    val champagne = Color(0xFFF5E6B8)
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF080705),
        surface = Color(0xFF12100C),
        surfaceHigh = Color(0xFF1D1A13),
        accent = gold,
        partner = champagne,
        onAccent = Color(0xFF080705),
        text = Color(0xFFF5ECD7),
        textMuted = Color(0xFFA8977A),
        danger = Color(0xFFD9534F),
        gold = gold,
    )
    return Design(
        id = DesignIds.GILDED,
        name = R.string.design_gilded,
        summary = R.string.design_gilded_summary,
        family = DesignFamily.LUXURY,
        palette = p,
        type = DesignType(
            Fonts.Cinzel,
            body = Fonts.Bellefair,
            displayScale = 0.9f,
            labelScale = 0.85f,
            bodyScale = 1.12f,
            headlineSpacing = 2.5f,
            labelSpacing = 2.5f,
        ),
        shapeStyle = ShapeStyle.CHAMFER,
        glow = 0.35f,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = gold,
                tileTop = Color(0xFFFFF1B8),
                line = gold,
                laneLine = gold.copy(alpha = 0.12f),
                beatLine = gold.copy(alpha = 0.05f),
                barLine = gold.copy(alpha = 0.14f),
                tileHit = gold.copy(alpha = 0.15f),
                holdLine = Color(0xFFFFF1B8),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = Color(0xFFFFE9A0),
                perfect = gold,
                great = champagne,
                good = p.textMuted,
            ),
            background = BoardBackground.STARS,
            tile = TileStyle.METAL,
            hold = HoldStyle.SOLID,
            line = LineStyle.DOUBLE,
            hit = HitStyle.SPARKLES,
            pattern = gold,
            pattern2 = champagne,
            sparks = listOf(gold, champagne, Color.White),
        ),
    )
}

private fun velvet(): Design {
    val rose = Color(0xFFEBB7BC)
    val gold = Color(0xFFD4AF37)
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF1C0612),
        surface = Color(0xFF2A0A1B),
        surfaceHigh = Color(0xFF3B1028),
        accent = rose,
        partner = gold,
        onAccent = Color(0xFF1C0612),
        text = Color(0xFFFBEAEC),
        textMuted = Color(0xFFC395A1),
        danger = Color(0xFFFF6B6B),
        gold = gold,
    )
    return Design(
        id = DesignIds.VELVET,
        name = R.string.design_velvet,
        summary = R.string.design_velvet_summary,
        family = DesignFamily.LUXURY,
        palette = p,
        type = DesignType(
            Fonts.Bellefair,
            label = Fonts.Cinzel,
            body = Fonts.Bellefair,
            displayScale = 1.15f,
            labelScale = 0.85f,
            bodyScale = 1.12f,
            headlineSpacing = 1f,
            labelSpacing = 2.5f,
        ),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.5f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = Color(0xFFB76E79),
                tileTop = Color(0xFFF7CAC9),
                glow = rose,
                line = gold,
                laneLine = rose.copy(alpha = 0.12f),
                beatLine = rose.copy(alpha = 0.05f),
                barLine = rose.copy(alpha = 0.14f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = rose,
                perfect = gold,
                great = rose,
            ),
            background = BoardBackground.BOKEH,
            tile = TileStyle.GRADIENT,
            hold = HoldStyle.NEON,
            line = LineStyle.DOUBLE,
            hit = HitStyle.CONFETTI,
            pattern = Color(0xFFB76E79),
            pattern2 = gold,
            sparks = listOf(gold, rose, Color.White, Color(0xFFB76E79)),
        ),
    )
}

private fun forest(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF0A1C11),
        surface = Color(0xFF10281A),
        surfaceHigh = Color(0xFF193824),
        accent = Color(0xFF8BD450),
        partner = Color(0xFFF2E55C),
        onAccent = Color(0xFF0A1C11),
        text = Color(0xFFEAF5E1),
        textMuted = Color(0xFF9DBA94),
        danger = Color(0xFFFF7059),
        gold = Color(0xFFF2E55C),
    )
    return Design(
        id = DesignIds.FOREST,
        name = R.string.design_forest,
        summary = R.string.design_forest_summary,
        family = DesignFamily.NATURE,
        palette = p,
        type = DesignType(Fonts.Rubik, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.5f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = Color(0xFF4FA34A),
                tileTop = Color(0xFFA6E36B),
                glow = p.accent,
                line = p.accent,
                holdLine = p.partner,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = p.accent,
                perfect = p.partner,
                great = p.accent,
            ),
            background = BoardBackground.FIREFLIES,
            tile = TileStyle.GRADIENT,
            hold = HoldStyle.RIBBON,
            line = LineStyle.GLOW,
            hit = HitStyle.SPARKLES,
            pattern = p.partner,
            pattern2 = Color(0xFF04110A),
            sparks = listOf(p.partner, p.accent, Color.White),
        ),
    )
}

private fun ocean(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF031B2E),
        surface = Color(0xFF062A45),
        surfaceHigh = Color(0xFF0B3A5E),
        accent = Color(0xFF3FE0D0),
        partner = Color(0xFFFFD166),
        onAccent = Color(0xFF031B2E),
        text = Color(0xFFE6FAFF),
        textMuted = Color(0xFF8DB8CC),
        danger = Color(0xFFFF6B6B),
        gold = Color(0xFFFFD166),
    )
    return Design(
        id = DesignIds.OCEAN,
        name = R.string.design_ocean,
        summary = R.string.design_ocean_summary,
        family = DesignFamily.NATURE,
        palette = p,
        type = DesignType(Fonts.VarelaRound, body = Fonts.VarelaRound, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.6f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFF06314F),
                tile = p.accent,
                tileTop = Color.White,
                glow = p.accent,
                line = p.accent,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.BUBBLES,
            tile = TileStyle.GLASS,
            hold = HoldStyle.RIBBON,
            line = LineStyle.GLOW,
            hit = HitStyle.BUBBLES,
            pattern = Color.White,
            pattern2 = Color(0xFF020E1A),
            sparks = listOf(Color.White, p.accent),
        ),
    )
}

private fun pastel(): Design {
    val pink = Color(0xFFD9578E)
    val lanes = listOf(Color(0xFFF7A8C4), Color(0xFFA8D8F0), Color(0xFFB5E6C8), Color(0xFFFFD59E))
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFFFF5F9),
        surface = Color.White,
        surfaceHigh = Color(0xFFFBE4EE),
        accent = pink,
        partner = Color(0xFF3FA88F),
        onAccent = Color.White,
        text = Color(0xFF4A2C3A),
        textMuted = Color(0xFF9A7D8A),
        danger = Color(0xFFD32F5B),
        gold = Color(0xFFF2B33D),
    )
    return Design(
        id = DesignIds.PASTEL,
        name = R.string.design_pastel,
        summary = R.string.design_pastel_summary,
        family = DesignFamily.NATURE,
        palette = p,
        type = DesignType(Fonts.VarelaRound, body = Fonts.VarelaRound, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.CHAMFER,
        glow = 0.2f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFFFFE6F0),
                tile = lanes[0],
                tileTop = Color.White,
                line = pink,
                laneLine = pink.copy(alpha = 0.12f),
                beatLine = pink.copy(alpha = 0.06f),
                barLine = pink.copy(alpha = 0.12f),
                tileHit = pink.copy(alpha = 0.1f),
                holdBody = pink.copy(alpha = 0.25f),
                pressed = pink.copy(alpha = 0.05f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.text,
                flash = pink,
                great = p.partner,
                good = p.textMuted,
            ),
            background = BoardBackground.GRADIENT,
            tile = TileStyle.SOLID,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.CONFETTI,
            pattern = Color.White,
            pattern2 = Color(0xFFDDF4EC),
            laneColors = lanes,
            sparks = lanes + pink,
        ),
    )
}

private fun terminal(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF000A02),
        surface = Color(0xFF00160A),
        surfaceHigh = Color(0xFF00240F),
        accent = Color(0xFF33FF66),
        partner = Color(0xFFB8FF5C),
        onAccent = Color(0xFF000A02),
        text = Color(0xFFB8FFC8),
        textMuted = Color(0xFF4FA864),
        danger = Color(0xFFFF4040),
        gold = Color(0xFFE6FF4D),
    )
    return Design(
        id = DesignIds.TERMINAL,
        name = R.string.design_terminal,
        summary = R.string.design_terminal_summary,
        family = DesignFamily.TERMINAL,
        palette = p,
        type = DesignType(Fonts.Vt323, body = Fonts.ShareTechMono, displayScale = 1.35f, labelScale = 1.35f, headlineSpacing = 1f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0.8f,
        songAccents = false,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = p.partner,
                glow = p.accent,
                line = p.accent,
                holdLine = p.text,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.MATRIX,
            tile = TileStyle.SCANLINE,
            hold = HoldStyle.OUTLINE,
            line = LineStyle.DASHED,
            hit = HitStyle.GLITCH,
            pattern = p.accent,
            pattern2 = p.partner,
            scanlines = true,
        ),
    )
}

private fun amber(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF0F0900),
        surface = Color(0xFF1B1100),
        surfaceHigh = Color(0xFF2B1B00),
        accent = Color(0xFFFFB000),
        partner = Color(0xFFFF6A00),
        onAccent = Color(0xFF0F0900),
        text = Color(0xFFFFD27A),
        textMuted = Color(0xFFB07A2A),
        danger = Color(0xFFFF4D2E),
        gold = Color(0xFFFFB000),
    )
    return Design(
        id = DesignIds.AMBER,
        name = R.string.design_amber,
        summary = R.string.design_amber_summary,
        family = DesignFamily.TERMINAL,
        palette = p,
        type = DesignType(
            Fonts.Vt323,
            body = Fonts.Vt323,
            displayScale = 1.35f,
            labelScale = 1.35f,
            bodyScale = 1.3f,
            headlineSpacing = 1f,
            labelSpacing = 1f,
        ),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0.9f,
        songAccents = false,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = p.accent,
                tileTop = p.text,
                glow = p.accent,
                line = p.accent,
                holdLine = p.text,
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                great = p.partner,
            ),
            background = BoardBackground.CRT,
            tile = TileStyle.SCANLINE,
            hold = HoldStyle.BEADS,
            line = LineStyle.GLOW,
            hit = HitStyle.PIXELS,
            pattern = p.accent,
            pattern2 = Color.Black,
            sparks = listOf(p.accent, p.text, p.partner),
            scanlines = true,
        ),
    )
}

private fun glass(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF0E1024),
        surface = Color(0x1FFFFFFF),
        surfaceHigh = Color(0x33FFFFFF),
        accent = Color(0xFF9FD8FF),
        partner = Color(0xFFFF9AD5),
        onAccent = Color(0xFF0E1024),
        text = Color.White,
        textMuted = Color(0xFFC9CCE8),
        danger = Color(0xFFFF6B81),
        gold = Color(0xFFFFE38A),
    )
    return Design(
        id = DesignIds.GLASS,
        name = R.string.design_glass,
        summary = R.string.design_glass_summary,
        family = DesignFamily.GLASS,
        palette = p,
        type = DesignType(Fonts.SpaceGrotesk, headlineSpacing = 0.5f, labelSpacing = 1.5f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.4f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = Color.White,
                line = Color.White,
                laneLine = Color.White.copy(alpha = 0.1f),
                beatLine = Color.White.copy(alpha = 0.05f),
                barLine = Color.White.copy(alpha = 0.12f),
                tileHit = Color.White.copy(alpha = 0.1f),
                holdBody = Color.White.copy(alpha = 0.18f),
                pressed = Color.White.copy(alpha = 0.06f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = Color.White,
                perfect = p.accent,
                great = p.partner,
            ),
            background = BoardBackground.BOKEH,
            tile = TileStyle.GLASS,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.RIPPLE,
            pattern = Color(0xFF6C5CE7),
            pattern2 = Color(0xFF00B8D9),
            sparks = listOf(p.accent, p.partner, Color.White),
        ),
    )
}

private fun aurora(): Design {
    val p = DesignPalette(
        dark = true,
        background = Color(0xFF050B1A),
        surface = Color(0x17FFFFFF),
        surfaceHigh = Color(0x29FFFFFF),
        accent = Color(0xFF5CFFB0),
        partner = Color(0xFFB07CFF),
        onAccent = Color(0xFF050B1A),
        text = Color(0xFFEAFBFF),
        textMuted = Color(0xFFA2B4CC),
        danger = Color(0xFFFF6B8B),
        gold = Color(0xFFFFE07A),
    )
    return Design(
        id = DesignIds.AURORA,
        name = R.string.design_aurora,
        summary = R.string.design_aurora_summary,
        family = DesignFamily.GLASS,
        palette = p,
        type = DesignType(Fonts.Rubik, headlineSpacing = 1f, labelSpacing = 1.5f),
        shapeStyle = ShapeStyle.CUT,
        glow = 0.7f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = p.background,
                tile = Color(0xFFB8FFE0),
                tileTop = Color.White,
                glow = p.accent,
                line = p.accent,
                laneLine = Color.White.copy(alpha = 0.08f),
                beatLine = Color.White.copy(alpha = 0.04f),
                barLine = Color.White.copy(alpha = 0.1f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = p.background,
                flash = p.accent,
                great = p.partner,
            ),
            background = BoardBackground.AURORA,
            tile = TileStyle.GLASS,
            hold = HoldStyle.RIBBON,
            line = LineStyle.GLOW,
            hit = HitStyle.SPARKLES,
            pattern = p.accent,
            pattern2 = p.partner,
            sparks = listOf(p.accent, p.partner, Color.White),
        ),
    )
}

private fun bubblegum(): Design {
    val pink = Color(0xFFFF3D9A)
    val purple = Color(0xFF8E5CFF)
    val lanes = listOf(pink, purple, Color(0xFF26C6DA), Color(0xFFFFB52E))
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFFFE3F1),
        surface = Color.White,
        surfaceHigh = Color(0xFFFFD0E8),
        accent = pink,
        partner = purple,
        onAccent = Color.White,
        text = Color(0xFF4B1C3A),
        textMuted = Color(0xFF9C6A88),
        danger = Color(0xFFE0283F),
        gold = Color(0xFFFFB52E),
    )
    return Design(
        id = DesignIds.BUBBLEGUM,
        name = R.string.design_bubblegum,
        summary = R.string.design_bubblegum_summary,
        family = DesignFamily.ROUNDED,
        palette = p,
        type = DesignType(Fonts.Fredoka, body = Fonts.VarelaRound, headlineSpacing = 0.5f, labelSpacing = 0.8f),
        shapeStyle = ShapeStyle.PILL,
        glow = 0.25f,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFFFFD6EA),
                tile = pink,
                tileTop = Color(0xFFFF9ACB),
                line = purple,
                laneLine = Color.White.copy(alpha = 0.7f),
                beatLine = Color.White.copy(alpha = 0.4f),
                barLine = Color.White.copy(alpha = 0.7f),
                tileHit = pink.copy(alpha = 0.15f),
                holdBody = pink.copy(alpha = 0.35f),
                pressed = Color.White.copy(alpha = 0.3f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                great = purple,
                good = p.textMuted,
            ),
            background = BoardBackground.HALFTONE,
            tile = TileStyle.BUBBLE,
            hold = HoldStyle.RIBBON,
            line = LineStyle.SOLID,
            hit = HitStyle.CONFETTI,
            pattern = Color.White,
            pattern2 = Color(0xFFFFC2E0),
            laneColors = lanes,
            sparks = lanes,
        ),
    )
}

private fun soda(): Design {
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFE4FAFF),
        surface = Color.White,
        surfaceHigh = Color(0xFFCCF4FF),
        accent = Color(0xFF009DCC),
        partner = Color(0xFFF28C00),
        onAccent = Color.White,
        text = Color(0xFF063A4A),
        textMuted = Color(0xFF4F8091),
        danger = Color(0xFFE5304F),
        gold = Color(0xFFF2A900),
    )
    return Design(
        id = DesignIds.SODA,
        name = R.string.design_soda,
        summary = R.string.design_soda_summary,
        family = DesignFamily.ROUNDED,
        palette = p,
        type = DesignType(Fonts.Fredoka, body = Fonts.VarelaRound, headlineSpacing = 0.5f, labelSpacing = 0.8f),
        shapeStyle = ShapeStyle.ROUNDED,
        glow = 0f,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFFBDEFFF),
                tile = Color(0xFF00B4E6),
                tileTop = Color(0xFF8AE6FF),
                line = p.partner,
                laneLine = Color.White.copy(alpha = 0.6f),
                beatLine = Color.White.copy(alpha = 0.35f),
                barLine = Color.White.copy(alpha = 0.6f),
                tileHit = p.accent.copy(alpha = 0.15f),
                pressed = Color.White.copy(alpha = 0.3f),
                text = p.text,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                flash = p.accent,
                great = p.partner,
                good = p.textMuted,
            ),
            background = BoardBackground.BUBBLES,
            tile = TileStyle.BUBBLE,
            hold = HoldStyle.BEADS,
            line = LineStyle.SOLID,
            hit = HitStyle.BUBBLES,
            pattern = Color.White,
            pattern2 = Color(0xFFF2FCFF),
            sparks = listOf(Color.White, p.partner, p.accent),
        ),
    )
}

private fun comic(): Design {
    val red = Color(0xFFE8202A)
    val blue = Color(0xFF1E5BD8)
    val ink = Color(0xFF111111)
    val p = DesignPalette(
        dark = false,
        background = Color(0xFFFFF6D6),
        surface = Color.White,
        surfaceHigh = Color(0xFFFFEDA8),
        accent = red,
        partner = blue,
        onAccent = Color.White,
        text = ink,
        textMuted = Color(0xFF4A4A4A),
        danger = Color(0xFFB71C1C),
        gold = Color(0xFFFFC400),
        ink = ink,
    )
    return Design(
        id = DesignIds.COMIC,
        name = R.string.design_comic,
        summary = R.string.design_comic_summary,
        family = DesignFamily.COMIC,
        palette = p,
        type = DesignType(
            Fonts.Bangers,
            body = Fonts.ComicNeue,
            displayScale = 1.3f,
            labelScale = 1.25f,
            bodyScale = 1.05f,
            headlineSpacing = 1.5f,
            labelSpacing = 1.5f,
        ),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        shadow = 4.dp,
        backdrop = true,
        board = BoardSkin(
            colors = skinColors(
                board = Color(0xFFFFE97A),
                tile = red,
                tileTop = Color(0xFFFF6B6B),
                line = ink,
                laneLine = ink.copy(alpha = 0.35f),
                beatLine = ink.copy(alpha = 0.08f),
                barLine = ink.copy(alpha = 0.15f),
                tileHit = ink.copy(alpha = 0.1f),
                holdBody = red.copy(alpha = 0.5f),
                holdLine = ink,
                pressed = Color.White.copy(alpha = 0.2f),
                text = ink,
                textMuted = p.textMuted,
                miss = ink,
                onTile = Color.White,
                flash = Color(0xFFFFD600),
                perfect = red,
                great = blue,
                good = ink,
            ),
            background = BoardBackground.SUNBURST,
            tile = TileStyle.COMIC,
            hold = HoldStyle.SOLID,
            line = LineStyle.SOLID,
            hit = HitStyle.POW,
            pattern = Color(0xFFFFF7C2),
            pattern2 = red,
            laneColors = listOf(red, blue, red, blue),
            sparks = listOf(Color(0xFFFFD600), red, Color.White),
        ),
    )
}

private fun popArt(): Design {
    val blue = Color(0xFF0057FF)
    val pink = Color(0xFFFF1F5A)
    val yellow = Color(0xFFFFD600)
    val ink = Color(0xFF111111)
    val p = DesignPalette(
        dark = false,
        background = Color.White,
        surface = Color.White,
        surfaceHigh = Color(0xFFFFF1A6),
        accent = blue,
        partner = pink,
        onAccent = Color.White,
        text = ink,
        textMuted = Color(0xFF555555),
        danger = Color(0xFFD50000),
        gold = yellow,
        ink = ink,
    )
    return Design(
        id = DesignIds.POP_ART,
        name = R.string.design_pop_art,
        summary = R.string.design_pop_art_summary,
        family = DesignFamily.COMIC,
        palette = p,
        type = DesignType(Fonts.Bungee, displayScale = 0.85f, labelScale = 0.85f, headlineSpacing = 0.5f, labelSpacing = 1f),
        shapeStyle = ShapeStyle.SHARP,
        glow = 0f,
        shadow = 3.dp,
        board = BoardSkin(
            colors = skinColors(
                board = Color.White,
                tile = blue,
                tileTop = Color(0xFF5C93FF),
                line = ink,
                laneLine = ink.copy(alpha = 0.25f),
                beatLine = ink.copy(alpha = 0.06f),
                barLine = ink.copy(alpha = 0.12f),
                tileHit = ink.copy(alpha = 0.08f),
                holdBody = blue.copy(alpha = 0.5f),
                holdLine = ink,
                pressed = ink.copy(alpha = 0.04f),
                text = ink,
                textMuted = p.textMuted,
                miss = p.danger,
                onTile = Color.White,
                flash = pink,
                perfect = blue,
                great = pink,
                good = ink,
            ),
            background = BoardBackground.HALFTONE,
            tile = TileStyle.COMIC,
            hold = HoldStyle.SOLID,
            line = LineStyle.SOLID,
            hit = HitStyle.INK,
            pattern = pink,
            pattern2 = yellow,
            laneColors = listOf(blue, yellow, pink, Color(0xFF00C853)),
            sparks = listOf(pink, blue, yellow),
        ),
    )
}
