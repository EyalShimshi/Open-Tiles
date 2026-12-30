@file:OptIn(ExperimentalJsExport::class)

package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.game.Modifier
import io.github.eyalshimshi.opentiles.game.Modifiers
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/** A choice of modifiers (the app's Modifiers), from and to its settings text: "GHOST,SIX_LANES". Unknown names are skipped. */
@JsExport
class WebModifiers(csv: String) {

    internal val modifiers: Modifiers = Modifiers.decode(csv)

    /** As stored in the settings: the names in the app's order, comma separated. */
    val csv: String = modifiers.encode()

    fun has(name: String): Boolean = modifierOf(name)?.let { it in modifiers } ?: false

    /** [name] on or off; on, the others in its group go off (as in the app). */
    fun toggled(name: String): WebModifiers {
        val modifier = modifierOf(name) ?: return this
        return WebModifiers(modifiers.toggled(modifier).encode())
    }

    val count: Int get() = modifiers.chosen.size
    val scoreFactor: Double get() = modifiers.scoreFactor

    /** The best rank these modifiers allow ("SSS" … "E"), or null in Zen. */
    val maxRank: String? get() = modifiers.maxRank?.name
    val speed: Double get() = modifiers.speed
    val lanes: Int get() = modifiers.lanes
    val accuracy: Int get() = modifiers.accuracy
    val lives: Int get() = modifiers.lives
    val zen: Boolean get() = modifiers.zen
    val noFail: Boolean get() = modifiers.noFail
    val ghost: Boolean get() = Modifier.GHOST in modifiers
    val sudden: Boolean get() = Modifier.SUDDEN in modifiers
}
