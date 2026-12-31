package io.github.eyalshimshi.opentiles.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import io.github.eyalshimshi.opentiles.ui.theme.ShapeStyle
import kotlin.math.roundToInt

/**
 * Strokes around a shape that fade outward, like the light around a neon tube, as strong as the
 * current design glows (not at all in flat designs).
 */
fun Modifier.neonGlow(color: Color, shape: Shape = RectangleShape, strength: Float = 1f): Modifier =
    if (color.alpha == 0f || strength <= 0f) this else this then NeonGlowElement(color, shape, strength)

private data class NeonGlowElement(val color: Color, val shape: Shape, val strength: Float) : ModifierNodeElement<NeonGlowNode>() {
    override fun create() = NeonGlowNode(color, shape, strength)

    override fun update(node: NeonGlowNode) {
        node.color = color
        node.shape = shape
        node.strength = strength
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "neonGlow"
    }
}

private class NeonGlowNode(var color: Color, var shape: Shape, var strength: Float) :
    Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {

    override fun ContentDrawScope.draw() {
        val glow = currentValueOf(LocalDesign).glow * strength
        if (glow > 0f) {
            val outline = shape.createOutline(size, layoutDirection, this)
            for (layer in GLOW_LAYERS) {
                drawOutline(
                    outline = outline,
                    color = color.copy(alpha = (color.alpha * layer.alpha * glow).coerceAtMost(1f)),
                    style = Stroke(width = layer.width.dp.toPx()),
                )
            }
        }
        drawContent()
    }
}

private class GlowLayer(val width: Float, val alpha: Float)

private val GLOW_LAYERS = listOf(GlowLayer(16f, 0.05f), GlowLayer(10f, 0.09f), GlowLayer(6f, 0.16f), GlowLayer(3f, 0.35f))

/** A hard drop shadow [offset] down and to the side behind [shape] (comic designs), or nothing for 0. */
private fun Modifier.hardShadow(shape: Shape, offset: Dp, color: Color): Modifier =
    if (offset <= 0.dp) {
        this
    } else {
        drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val shift = offset.toPx()
            translate(shift, shift) { drawOutline(outline, color) }
        }
    }

/** Text with a glow of its own color (or [glow]), as strong as the design glows. */
@Composable
fun GlowText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall,
    color: Color = LocalNeon.current.accent,
    glow: Color = color,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign? = null,
) {
    val strength = LocalDesign.current.glow.coerceAtMost(1.5f)
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = if (strength > 0f) {
            style.copy(shadow = Shadow(color = glow.copy(alpha = 0.85f * strength.coerceAtMost(1f)), offset = Offset.Zero, blurRadius = 22f * strength))
        } else {
            style
        },
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

/** The main button: filled with the accent, or an outline of it, in the design's shape. [compact] for tight spots. */
@Composable
fun NeonButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = LocalNeon.current.accent,
    filled: Boolean = true,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val design = LocalDesign.current
    val shape = NeonShapes.Button
    val tint = if (enabled) color else color.copy(alpha = 0.3f)
    val fill = when {
        filled && pressed -> lerp(tint, Color.White, 0.3f)
        filled -> tint
        pressed -> tint.copy(alpha = 0.2f)
        else -> Color.Transparent
    }
    val content = if (filled) Neon.OnAccent else tint
    val inked = design.palette.ink.alpha > 0f
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = if (compact) 36.dp else 52.dp)
            .neonGlow(if (enabled) tint else Color.Transparent, shape, if (pressed) 1.8f else 1f)
            .hardShadow(shape, if (enabled && !pressed) design.shadow else 0.dp, design.palette.ink)
            .clip(shape)
            .background(if (inked && !filled) Neon.Surface else Color.Transparent)
            .background(fill)
            .border(if (inked) 2.5.dp else 1.5.dp, if (inked) design.palette.ink else tint, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 6.dp else 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (compact) 16.dp else 20.dp))
            Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
        }
        Text(text.uppercase(), color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A square icon button (round, stepped or cut in other designs). */
@Composable
fun NeonIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalNeon.current.accent,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val tint = if (enabled) color else color.copy(alpha = 0.3f)
    val shape = NeonShapes.Small
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(4.dp)
            .clip(shape)
            .background(if (pressed) tint.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, tint.copy(alpha = if (pressed) 1f else 0.55f), shape),
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** An on/off switch: a track with a knob, sharp, round or stepped as the design is. Put it in a row that handles the toggling. */
@Composable
fun NeonSwitch(checked: Boolean, modifier: Modifier = Modifier, color: Color = LocalNeon.current.accent) {
    val position by animateFloatAsState(if (checked) 1f else 0f, label = "switch")
    val muted = Neon.TextMuted
    val style = LocalDesign.current.shapes.style
    val round = style == ShapeStyle.ROUNDED || style == ShapeStyle.PILL
    Canvas(
        modifier
            .size(width = 48.dp, height = 26.dp)
            .neonGlow(color, if (round) RoundedCornerShape(50) else RectangleShape, strength = position * 0.8f),
    ) {
        val stroke = 1.5.dp.toPx()
        val gap = 4.dp.toPx()
        val tint = lerp(muted, color, position)
        val side = size.height - 2 * gap
        val x = gap + position * (size.width - side - 2 * gap)
        if (round) {
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(color.copy(alpha = 0.22f * position), cornerRadius = radius)
            drawRoundRect(tint, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), cornerRadius = radius, style = Stroke(stroke))
            drawCircle(tint, radius = side / 2, center = Offset(x + side / 2, size.height / 2))
        } else {
            drawRect(color.copy(alpha = 0.22f * position))
            drawRect(tint, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
            if (style == ShapeStyle.PIXEL) {
                val notch = (side / 4).coerceAtLeast(1f)
                drawRect(tint, topLeft = Offset(x + notch, gap), size = Size(side - 2 * notch, side))
                drawRect(tint, topLeft = Offset(x, gap + notch), size = Size(side, side - 2 * notch))
            } else {
                drawRect(tint, topLeft = Offset(x, gap), size = Size(side, side))
            }
        }
    }
}

/** A row of options with one selected (a segmented control). */
@Composable
fun NeonChoice(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalNeon.current.accent,
) {
    val shape = NeonShapes.Small
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .border(1.dp, color.copy(alpha = 0.7f), shape)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (on) color else Color.Transparent)
                    .selectable(selected = on, interactionSource = null, indication = null, role = Role.RadioButton, onClick = { onSelect(index) })
                    .padding(horizontal = 4.dp),
            ) {
                Text(
                    text = label.uppercase(),
                    color = if (on) Neon.OnAccent else Neon.Text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (index < options.size - 1) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(color.copy(alpha = 0.5f)),
                )
            }
        }
    }
}

/** A small label, filled when [selected]: a chip in the design's shape. */
@Composable
fun NeonChip(text: String, selected: Boolean, modifier: Modifier = Modifier, color: Color = LocalNeon.current.accent) {
    val shape = NeonShapes.Small
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Neon.OnAccent else color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .background(if (selected) color else Color.Transparent)
            .border(1.dp, color, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/**
 * A slider with a thin glowing track and a knob (a diamond, a circle or a square, as the design
 * is); [step] rounds the value. A tap sets the value, and so does a sideways drag; an up or down
 * drag is left to the screen, so a page of sliders scrolls without changing them.
 */
@Composable
fun NeonSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    description: String,
    modifier: Modifier = Modifier,
    color: Color = LocalNeon.current.accent,
) {
    val latest by rememberUpdatedState(onValueChange)
    val span = valueRange.endInclusive - valueRange.start
    val muted = Neon.TextMuted
    val style = LocalDesign.current.shapes.style
    val diamond = remember { Path() }
    fun snap(raw: Float): Float = (valueRange.start + ((raw - valueRange.start) / step).roundToInt() * step).coerceIn(valueRange)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .semantics {
                stateDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps = (span / step).roundToInt() - 1)
                setProgress { target ->
                    latest(snap(target))
                    true
                }
            }
            .pointerInput(valueRange, step) {
                val inset = 12.dp.toPx()
                detectTapGestures { offset ->
                    latest(snap(valueRange.start + ((offset.x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f) * span))
                }
            }
            .pointerInput(valueRange, step) {
                val inset = 12.dp.toPx()
                fun valueAt(x: Float): Float {
                    val fraction = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                    return snap(valueRange.start + fraction * span)
                }
                detectHorizontalDragGestures(
                    onDragStart = { offset -> latest(valueAt(offset.x)) },
                ) { change, _ ->
                    change.consume()
                    latest(valueAt(change.position.x))
                }
            },
    ) {
        val inset = 12.dp.toPx()
        val y = size.height / 2
        val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
        val x = inset + fraction * (size.width - 2 * inset)
        val middle = inset + ((0f - valueRange.start) / span).coerceIn(0f, 1f) * (size.width - 2 * inset)
        drawRect(muted.copy(alpha = 0.35f), topLeft = Offset(inset, y - 1.dp.toPx()), size = Size(size.width - 2 * inset, 2.dp.toPx()))
        val from = minOf(middle, x)
        val to = maxOf(middle, x)
        drawRect(color.copy(alpha = 0.3f), topLeft = Offset(from, y - 4.dp.toPx()), size = Size(to - from, 8.dp.toPx()))
        drawRect(color, topLeft = Offset(from, y - 1.5.dp.toPx()), size = Size(to - from, 3.dp.toPx()))
        val knob = 9.dp.toPx()
        when (style) {
            ShapeStyle.ROUNDED, ShapeStyle.PILL -> {
                drawCircle(color.copy(alpha = 0.3f), radius = knob + 3.dp.toPx(), center = Offset(x, y))
                drawCircle(color, radius = knob, center = Offset(x, y))
            }
            ShapeStyle.PIXEL -> {
                drawRect(color.copy(alpha = 0.3f), topLeft = Offset(x - knob - 3.dp.toPx(), y - knob - 3.dp.toPx()), size = Size(2 * knob + 6.dp.toPx(), 2 * knob + 6.dp.toPx()))
                drawRect(color, topLeft = Offset(x - knob, y - knob), size = Size(2 * knob, 2 * knob))
            }
            else -> {
                diamond.reset()
                diamond.moveTo(x, y - knob)
                diamond.lineTo(x + knob, y)
                diamond.lineTo(x, y + knob)
                diamond.lineTo(x - knob, y)
                diamond.close()
                drawPath(diamond, color.copy(alpha = 0.3f), style = Stroke(6.dp.toPx()))
                drawPath(diamond, color)
            }
        }
    }
}

/** A thin bar that fills with the accent (rounded in round designs). */
@Composable
fun NeonProgress(progress: () -> Float, modifier: Modifier = Modifier, color: Color = LocalNeon.current.accent) {
    val round = LocalDesign.current.shapes.round
    Canvas(
        modifier
            .fillMaxWidth()
            .height(4.dp),
    ) {
        val width = size.width * progress().coerceIn(0f, 1f)
        if (round) {
            drawLine(color.copy(alpha = 0.15f), Offset(size.height / 2, size.height / 2), Offset(size.width - size.height / 2, size.height / 2), strokeWidth = size.height, cap = StrokeCap.Round)
            if (width > 0f) {
                drawLine(color, Offset(size.height / 2, size.height / 2), Offset(maxOf(size.height / 2, width - size.height / 2), size.height / 2), strokeWidth = size.height, cap = StrokeCap.Round)
            }
        } else {
            drawRect(color.copy(alpha = 0.15f))
            drawRect(color.copy(alpha = 0.3f), topLeft = Offset(0f, -2.dp.toPx()), size = Size(width, size.height + 4.dp.toPx()))
            drawRect(color, size = Size(width, size.height))
        }
    }
}

/**
 * A panel in the design's surface color and shape, with an edge in [color] (or the design's ink).
 * A [raised] one floats over other things (a dialog, a menu over the game, a message): it is
 * opaque even in the glass designs, so its words stay readable.
 */
@Composable
fun NeonPanel(
    modifier: Modifier = Modifier,
    color: Color = LocalNeon.current.accent,
    glow: Boolean = false,
    padding: Dp = 16.dp,
    raised: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = NeonShapes.Panel
    val design = LocalDesign.current
    val ink = design.palette.ink
    val inked = ink.alpha > 0f
    Column(
        modifier = modifier
            .neonGlow(if (glow) color else Color.Transparent, shape, 0.7f)
            .hardShadow(shape, design.shadow, ink)
            .clip(shape)
            .background(if (raised) Neon.Raised else Neon.Surface)
            .border(if (inked) 2.5.dp else 1.dp, if (inked) ink else color.copy(alpha = if (glow) 0.9f else 0.4f), shape)
            .padding(padding),
        content = content,
    )
}

/** A dialog in a glowing panel; its content scrolls when it is taller than the screen. */
@Composable
fun NeonDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        NeonPanel(Modifier.fillMaxWidth(), glow = true, padding = 20.dp, raised = true) {
            GlowText(title.uppercase(), style = MaterialTheme.typography.titleLarge, maxLines = 2)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.verticalScroll(rememberScrollState()), content = content)
        }
    }
}

/** The screen title, with an optional back button and actions. */
@Composable
fun NeonTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (onBack != null) {
            NeonIconButton(AppIcons.ArrowBack, stringResource(R.string.action_back), onBack)
            Spacer(Modifier.width(12.dp))
        }
        GlowText(
            text = title.uppercase(),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/** A small heading over a group of settings or songs. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val color = LocalNeon.current.accent
    val round = LocalDesign.current.shapes.round
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.padding(top = 24.dp, bottom = 10.dp)) {
        Box(
            Modifier
                .size(width = 14.dp, height = 3.dp)
                .background(color, if (round) RoundedCornerShape(50) else RectangleShape),
        )
        Spacer(Modifier.width(10.dp))
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = color)
    }
}
