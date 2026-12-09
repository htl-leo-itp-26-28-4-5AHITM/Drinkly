package at.drinkly.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.unit.dp
import at.drinkly.app.ui.theme.DrinklyColors
import kotlin.math.PI
import kotlin.math.sin

/**
 * The water of [HydrationScene]: how high it stands and where the wave is right now. Shared with
 * [underwater], so text can change color where the water covers it.
 *
 * [fill] is today's intake divided by the goal.
 */
@Composable
fun rememberWaterSurface(fill: () -> Float): WaterSurface {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing)),
        label = "phase",
    )
    val currentFill = rememberUpdatedState(fill)
    return remember { WaterSurface(currentFill, phase) }
}

@Stable
class WaterSurface internal constructor(private val fill: State<() -> Float>, private val phase: State<Float>) {
    // Set by the scene: where it lies on screen and its levels in px
    internal var scene: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    internal var full by mutableFloatStateOf(0f)
    internal var spare by mutableFloatStateOf(0f)
    internal var amplitude by mutableFloatStateOf(0f)

    /** Maps a share of the goal to a height: 0 hides [spare] below the scene, the goal (and anything above it) sits at [full]. */
    private fun top(sceneHeight: Float): Float {
        val zero = sceneHeight + spare
        return zero - (zero - full) * fill.value().coerceIn(0f, 1f)
    }

    /**
     * Everything below the surface as a path of [width] × [height], placed at [offset] inside the scene.
     * [shift] moves the wave sideways and [amp] sets its height (for the paler wave behind).
     */
    internal fun path(offset: Offset, width: Float, height: Float, shift: Float = 0f, amp: Float = amplitude): Path {
        val scene = scene ?: return Path()
        val sceneWidth = scene.size.width.toFloat().coerceAtLeast(1f)
        val top = top(scene.size.height.toFloat())
        val phase = phase.value + shift
        fun y(x: Float) = top + amp * sin((x + offset.x) / sceneWidth * 2f * PI.toFloat() + phase) - offset.y
        return Path().apply {
            moveTo(0f, height)
            var x = 0f
            while (x <= width) {
                lineTo(x, y(x))
                x += 6f
            }
            lineTo(width, y(width))
            lineTo(width, height)
            close()
        }
    }
}

/**
 * The Today background: water rising from the bottom edge (empty = nothing drunk yet) to just below
 * the status bar once the goal is reached, so the wave stays visible.
 */
@Composable
fun HydrationScene(surface: WaterSurface, water: Color, modifier: Modifier = Modifier) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Canvas(modifier.onGloballyPositioned { surface.scene = it }) {
        surface.spare = 12.dp.toPx() // empty water hides below the screen
        surface.full = statusBar.toPx() + 24.dp.toPx() // at the goal the wave still shows just below the status bar
        surface.amplitude = 10.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(DrinklyColors.Card, DrinklyColors.Sky)))

        val front = surface.path(Offset.Zero, size.width, size.height)
        val top = front.getBounds().top + surface.amplitude
        drawPath(
            surface.path(Offset.Zero, size.width, size.height, shift = PI.toFloat() * 0.8f, amp = 8.dp.toPx()),
            water.copy(alpha = 0.55f),
        )
        // Clear at the surface, a little deeper towards the bottom
        drawPath(
            front,
            Brush.verticalGradient(listOf(water, lerp(water, DrinklyColors.Blue, 0.22f)), startY = top, endY = size.height),
        )
    }
}

/**
 * Draws the content in [color] wherever the water of [surface] covers it, and unchanged above the
 * surface, so text on top of the scene keeps its contrast on both sides of the wave.
 */
fun Modifier.underwater(surface: WaterSurface, color: Color): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .then(UnderwaterElement(surface, color))

private data class UnderwaterElement(val surface: WaterSurface, val color: Color) : ModifierNodeElement<UnderwaterNode>() {
    override fun create() = UnderwaterNode(surface, color)

    override fun update(node: UnderwaterNode) {
        node.surface = surface
        node.color = color
        node.invalidateDraw()
    }
}

private class UnderwaterNode(var surface: WaterSurface, var color: Color) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    override fun ContentDrawScope.draw() {
        drawContent()
        val scene = surface.scene ?: return
        val offset = scene.localPositionOf(requireLayoutCoordinates(), Offset.Zero)
        // SrcAtop only recolors pixels the content has already drawn
        drawPath(surface.path(offset, size.width, size.height), color, blendMode = BlendMode.SrcAtop)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = invalidateDraw()
}
