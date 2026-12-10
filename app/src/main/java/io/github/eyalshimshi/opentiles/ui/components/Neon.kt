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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlin.math.roundToInt

/** Strokes around a shape that fade outward, like the light around a neon tube. */
fun Modifier.neonGlow(color: Color, shape: Shape = RectangleShape, strength: Float = 1f): Modifier =
    if (color.alpha == 0f || strength <= 0f) {
        this
    } else {
        drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            for (layer in GLOW_LAYERS) {
                drawOutline(
                    outline = outline,
                    color = color.copy(alpha = (color.alpha * layer.alpha * strength).coerceAtMost(1f)),
                    style = Stroke(width = layer.width.dp.toPx()),
                )
            }
        }
    }

private class GlowLayer(val width: Float, val alpha: Float)

private val GLOW_LAYERS = listOf(GlowLayer(16f, 0.05f), GlowLayer(10f, 0.09f), GlowLayer(6f, 0.16f), GlowLayer(3f, 0.35f))

/** Text with a glow of its own color (or [glow]). */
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
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = style.copy(shadow = Shadow(color = glow.copy(alpha = 0.85f), offset = Offset.Zero, blurRadius = 22f)),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

/** The main button: filled with the neon color, or an outline of it. */
@Composable
fun NeonButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = LocalNeon.current.accent,
    filled: Boolean = true,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = NeonShapes.Button
    val tint = if (enabled) color else color.copy(alpha = 0.3f)
    val fill = when {
        filled && pressed -> lerp(tint, Color.White, 0.3f)
        filled -> tint
        pressed -> tint.copy(alpha = 0.2f)
        else -> Color.Transparent
    }
    val content = if (filled) Neon.Background else tint
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 52.dp)
            .neonGlow(if (enabled) tint else Color.Transparent, shape, if (pressed) 1.8f else 1f)
            .clip(shape)
            .background(fill)
            .border(1.5.dp, tint, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text.uppercase(), color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A square icon button. */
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(4.dp)
            .background(if (pressed) tint.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, tint.copy(alpha = if (pressed) 1f else 0.55f)),
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** An on/off switch: a sharp track with a square knob. Put it in a row that handles the toggling. */
@Composable
fun NeonSwitch(checked: Boolean, modifier: Modifier = Modifier, color: Color = LocalNeon.current.accent) {
    val position by animateFloatAsState(if (checked) 1f else 0f, label = "switch")
    Canvas(
        modifier
            .size(width = 48.dp, height = 26.dp)
            .neonGlow(color, strength = position * 0.8f),
    ) {
        val stroke = 1.5.dp.toPx()
        val gap = 4.dp.toPx()
        val tint = lerp(Neon.TextMuted, color, position)
        drawRect(color.copy(alpha = 0.22f * position))
        drawRect(tint, topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
        val side = size.height - 2 * gap
        val x = gap + position * (size.width - side - 2 * gap)
        drawRect(tint, topLeft = Offset(x, gap), size = Size(side, side))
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
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .border(1.dp, color.copy(alpha = 0.7f))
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
                    color = if (on) Neon.Background else Neon.Text,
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

/**
 * A slider with a thin glowing track and a diamond knob; [step] rounds the value. A tap sets the
 * value, and so does a sideways drag; an up or down drag is left to the screen, so a page of
 * sliders scrolls without changing them.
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
        drawRect(Neon.TextMuted.copy(alpha = 0.35f), topLeft = Offset(inset, y - 1.dp.toPx()), size = Size(size.width - 2 * inset, 2.dp.toPx()))
        val from = minOf(middle, x)
        val to = maxOf(middle, x)
        drawRect(color.copy(alpha = 0.3f), topLeft = Offset(from, y - 4.dp.toPx()), size = Size(to - from, 8.dp.toPx()))
        drawRect(color, topLeft = Offset(from, y - 1.5.dp.toPx()), size = Size(to - from, 3.dp.toPx()))
        val knob = 9.dp.toPx()
        val diamond = Path().apply {
            moveTo(x, y - knob)
            lineTo(x + knob, y)
            lineTo(x, y + knob)
            lineTo(x - knob, y)
            close()
        }
        drawPath(diamond, color.copy(alpha = 0.3f), style = Stroke(6.dp.toPx()))
        drawPath(diamond, color)
    }
}

/** A thin bar that fills with the neon color. */
@Composable
fun NeonProgress(progress: () -> Float, modifier: Modifier = Modifier, color: Color = LocalNeon.current.accent) {
    Canvas(
        modifier
            .fillMaxWidth()
            .height(4.dp),
    ) {
        drawRect(color.copy(alpha = 0.15f))
        val width = size.width * progress().coerceIn(0f, 1f)
        drawRect(color.copy(alpha = 0.3f), topLeft = Offset(0f, -2.dp.toPx()), size = Size(width, size.height + 4.dp.toPx()))
        drawRect(color, size = Size(width, size.height))
    }
}

/** A dark panel with a neon edge and two cut corners. */
@Composable
fun NeonPanel(
    modifier: Modifier = Modifier,
    color: Color = LocalNeon.current.accent,
    glow: Boolean = false,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .neonGlow(if (glow) color else Color.Transparent, NeonShapes.Panel, 0.7f)
            .clip(NeonShapes.Panel)
            .background(Neon.Surface)
            .border(1.dp, color.copy(alpha = if (glow) 0.9f else 0.4f), NeonShapes.Panel)
            .padding(padding),
        content = content,
    )
}

/** A dialog in a glowing panel; its content scrolls when it is taller than the screen. */
@Composable
fun NeonDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        NeonPanel(Modifier.fillMaxWidth(), glow = true, padding = 20.dp) {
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
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.padding(top = 24.dp, bottom = 10.dp)) {
        Box(
            Modifier
                .size(width = 14.dp, height = 3.dp)
                .background(color),
        )
        Spacer(Modifier.width(10.dp))
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = color)
    }
}
