package io.github.eyalshimshi.opentiles

import androidx.compose.ui.graphics.Color
import io.github.eyalshimshi.opentiles.data.DesignIds
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.ui.theme.DesignFamily
import io.github.eyalshimshi.opentiles.ui.theme.Designs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignsTest {

    @Test
    fun oldBoardSettingBecomesTheDesignThatLooksTheSame() {
        assertEquals(DesignIds.NEON, DesignIds.resolve(null, null))
        assertEquals(DesignIds.NEON, DesignIds.resolve(null, "NEON"))
        assertEquals(DesignIds.CLASSIC, DesignIds.resolve(null, "CLASSIC"))
        assertEquals(DesignIds.ALBUM_ART, DesignIds.resolve(null, "SONG"))
        assertEquals(DesignIds.NEON, DesignIds.resolve(null, "SOMETHING_ELSE"))
    }

    @Test
    fun aChosenDesignWinsOverTheOldBoardSetting() {
        assertEquals(DesignIds.VAPORWAVE, DesignIds.resolve(DesignIds.VAPORWAVE, "CLASSIC"))
        // A design that no longer exists falls back to Neon, not to the old board.
        assertEquals(DesignIds.NEON, DesignIds.resolve("gone", "SONG"))
    }

    @Test
    fun everyIdHasItsDesignAndUnknownIdsGetNeon() {
        val designs = Designs.all(NeonColor.CYAN)
        assertEquals(DesignIds.ALL, designs.map { it.id })
        assertEquals(DesignIds.ALL.size, DesignIds.ALL.toSet().size)
        assertEquals(DesignIds.NEON, Designs.resolve("nope", NeonColor.CYAN).id)
        for (family in DesignFamily.entries) {
            assertTrue("$family has no design", designs.any { it.family == family })
        }
    }

    @Test
    fun theDefaultIsTodaysNeonInCyan() {
        val design = Designs.Default
        assertEquals(DesignIds.NEON, design.id)
        assertEquals(Color(0xFF00F0FF), design.palette.accent)
        assertEquals(Color(0xFFFF2BD6), design.palette.partner)
        assertTrue(design.palette.dark)
    }

    @Test
    fun neonColorsChangeOnlyTheDesignsThatHaveThem() {
        for (id in DesignIds.BOARDS) {
            assertEquals(Color(NeonColor.LIME.argb), Designs.resolve(id, NeonColor.LIME).palette.accent)
        }
        assertSame(Designs.resolve(DesignIds.PAPER, NeonColor.CYAN), Designs.resolve(DesignIds.PAPER, NeonColor.LIME))
    }
}
