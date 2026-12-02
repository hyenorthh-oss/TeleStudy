package com.telestudy.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val BounceSpringSpec = spring<Float>(
    dampingRatio = 0.65f,
    stiffness = Spring.StiffnessMedium
)

fun Modifier.bouncePressScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier = this then BouncePressScaleElement(enabled = enabled, pressedScale = pressedScale)

fun Modifier.bounceClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier = this
    .bouncePressScale(enabled = enabled, pressedScale = pressedScale)
    .clickable(
        interactionSource = null,
        indication = null,
        enabled = enabled,
        onClick = onClick
    )

private data class BouncePressScaleElement(
    val enabled: Boolean,
    val pressedScale: Float
) : ModifierNodeElement<BouncePressScaleNode>() {
    override fun create(): BouncePressScaleNode = BouncePressScaleNode(enabled, pressedScale)

    override fun update(node: BouncePressScaleNode) {
        node.enabled = enabled
        node.pressedScale = pressedScale
        if (!enabled) {
            node.releaseToRest()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bouncePressScale"
        properties["enabled"] = enabled
        properties["pressedScale"] = pressedScale
    }
}

private class BouncePressScaleNode(
    var enabled: Boolean,
    var pressedScale: Float
) : Modifier.Node(), LayoutModifierNode, PointerInputModifierNode {

    private val scaleAnim = Animatable(1f)
    private var animJob: Job? = null
    private var currentlyPressed = false

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val scale = scaleAnim.value
            if (scale == 1f) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) {
        if (pass != PointerEventPass.Initial || !enabled) return
        val anyPressed = pointerEvent.changes.any { it.pressed && !it.isConsumed }
        if (anyPressed != currentlyPressed) {
            currentlyPressed = anyPressed
            animateTo(if (anyPressed) pressedScale else 1f)
        }
    }

    override fun onCancelPointerInput() {
        releaseToRest()
    }

    fun releaseToRest() {
        if (currentlyPressed || scaleAnim.targetValue != 1f) {
            currentlyPressed = false
            animateTo(1f)
        }
    }

    private fun animateTo(target: Float) {
        if (!isAttached) return
        animJob?.cancel()
        animJob = coroutineScope.launch {
            scaleAnim.animateTo(target, BounceSpringSpec)
        }
    }
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TeleStudyTheme.palette.surfaceCard,
    borderColor: Color = TeleStudyTheme.palette.border,
    cornerRadius: Dp = TeleStudyTheme.metrics.cardCornerRadius,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .clip(shape)
        .then(
            if (onClick != null) {
                Modifier.bounceClick(pressedScale = 0.985f, onClick = onClick)
            } else {
                Modifier
            }
        )

    Surface(
        modifier = baseModifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(TeleStudyTheme.metrics.hairlineBorder, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun StudioPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    containerColor: Color = TeleStudyTheme.palette.accent,
    contentColor: Color = TeleStudyTheme.palette.onAccent
) {
    val shape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.78f).dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.35f))
            .bounceClick(enabled = enabled, pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor
            )
        }
    }
}

@Composable
fun StudioSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = TeleStudyTheme.palette.textPrimary
) {
    val palette = TeleStudyTheme.palette
    val shape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.78f).dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.surfaceElevated)
            .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, shape)
            .bounceClick(enabled = enabled, pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) tint else palette.textMuted,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) tint else palette.textMuted
            )
        }
    }
}

@Composable
fun StudioIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = TeleStudyTheme.palette.surfaceCard,
    borderColor: Color = TeleStudyTheme.palette.border,
    tint: Color = TeleStudyTheme.palette.textPrimary,
    shape: Shape = CircleShape
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
            .border(TeleStudyTheme.metrics.hairlineBorder, borderColor, shape)
            .bounceClick(pressedScale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun StudioProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    trackColor: Color = TeleStudyTheme.palette.surfaceElevated,
    indicatorColor: Color = TeleStudyTheme.palette.accent
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(height)
                    .clip(CircleShape)
                    .background(indicatorColor)
            )
        }
    }
}

@Composable
fun StudioSegmentedRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val palette = TeleStudyTheme.palette
    val shape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.78f).dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(palette.surfaceCard)
            .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content
    )
}
