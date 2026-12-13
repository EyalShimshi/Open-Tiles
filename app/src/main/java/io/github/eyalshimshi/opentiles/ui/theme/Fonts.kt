package io.github.eyalshimshi.opentiles.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.eyalshimshi.opentiles.R

/**
 * The bundled fonts, all under the SIL Open Font License (texts in assets/licenses/fonts). Each is
 * one static weight; Cinzel, Space Grotesk, Fredoka and Rubik are static instances of their
 * variable fonts. Fredoka, Rubik, Secular One, Suez One, Varela Round, Bellefair and Amatic SC
 * have Hebrew letters; with the others, Hebrew falls back to the system font.
 */
object Fonts {
    val Audiowide = FontFamily(Font(R.font.audiowide))
    val ChakraPetch = FontFamily(Font(R.font.chakra_petch_bold, FontWeight.Bold))
    val SpaceGrotesk = FontFamily(Font(R.font.space_grotesk_bold, FontWeight.Bold))
    val Monoton = FontFamily(Font(R.font.monoton))
    val Righteous = FontFamily(Font(R.font.righteous))
    val RussoOne = FontFamily(Font(R.font.russo_one))
    val PressStart = FontFamily(Font(R.font.press_start_2p))
    val Silkscreen = FontFamily(Font(R.font.silkscreen))
    val DmSerif = FontFamily(Font(R.font.dm_serif_display))
    val SuezOne = FontFamily(Font(R.font.suez_one))
    val SecularOne = FontFamily(Font(R.font.secular_one))
    val AmaticSc = FontFamily(Font(R.font.amatic_sc_bold, FontWeight.Bold))
    val Rubik = FontFamily(Font(R.font.rubik_semibold, FontWeight.SemiBold))
    val Cinzel = FontFamily(Font(R.font.cinzel_bold, FontWeight.Bold))
    val Bellefair = FontFamily(Font(R.font.bellefair))
    val VarelaRound = FontFamily(Font(R.font.varela_round))
    val Vt323 = FontFamily(Font(R.font.vt323))
    val ShareTechMono = FontFamily(Font(R.font.share_tech_mono))
    val Fredoka = FontFamily(Font(R.font.fredoka_semibold, FontWeight.SemiBold))
    val Bangers = FontFamily(Font(R.font.bangers))
    val ComicNeue = FontFamily(Font(R.font.comic_neue))
    val Bungee = FontFamily(Font(R.font.bungee))
}
