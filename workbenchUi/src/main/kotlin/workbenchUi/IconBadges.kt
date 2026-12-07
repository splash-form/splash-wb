package org.splashform.workbenchUi

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter

/**
 * A mark drawn over the bottom right corner of an icon: an error (a red disc) or a warning (an
 * amber triangle), each with a `!`. In order of severity, worst first.
 */
enum class IconBadge { ERROR, WARNING }

/** [painter] with [badge] drawn over it; [painter] itself if no badge. */
@Composable
fun badged(painter: Painter, badge: IconBadge?): Painter {
    val halo = MaterialTheme.colorScheme.surface
    return when (badge) {
        null -> painter
        else -> remember(painter, badge, halo) { BadgedPainter(painter, badge, halo) }
    }
}

/** [base] with [badge] over its bottom right corner, separated from it by a [halo] of the background colour. */
private class BadgedPainter(base: Painter, badge: IconBadge, halo: Color) : Painter() {

    private val base: Painter = base

    private val badge: IconBadge = badge

    private val halo: Color = halo

    override val intrinsicSize: Size
        get() = base.intrinsicSize

    override fun DrawScope.onDraw() {
        with(base) { draw(size) }
        val side = size.minDimension * BADGE_FRACTION
        val left = size.width - side
        val top = size.height - side
        val haloWidth = size.minDimension * HALO_FRACTION
        when (badge) {
            IconBadge.ERROR -> {
                val centre = Offset(left + side / 2, top + side / 2)
                drawCircle(halo, side / 2 + haloWidth, centre)
                drawCircle(ERROR_COLOUR, side / 2, centre)
                drawExclamation(left, top, side, Color.White)
            }
            IconBadge.WARNING -> {
                drawPath(triangle(left - haloWidth, top - haloWidth * 1.5f, side + 2 * haloWidth), halo)
                drawPath(triangle(left, top, side), WARNING_COLOUR)
                drawExclamation(left, top + side * 0.12f, side, WARNING_MARK_COLOUR)
            }
        }
    }

    /** A triangle pointing up, in the square of [side] at ([left], [top]). */
    private fun triangle(left: Float, top: Float, side: Float): Path =
        Path().apply {
            moveTo(left + side / 2, top)
            lineTo(left + side, top + side)
            lineTo(left, top + side)
            close()
        }

    /** A `!` in the middle of the square of [side] at ([left], [top]). */
    private fun DrawScope.drawExclamation(left: Float, top: Float, side: Float, colour: Color) {
        val width = maxOf(1f, side * 0.16f)
        val x = left + side / 2 - width / 2
        drawRect(colour, Offset(x, top + side * 0.22f), Size(width, side * 0.38f))
        drawRect(colour, Offset(x, top + side * 0.68f), Size(width, width))
    }

    private companion object {
        const val BADGE_FRACTION: Float = 0.6f
        const val HALO_FRACTION: Float = 0.07f
        val ERROR_COLOUR: Color = Color(0xFFE5484D)
        val WARNING_COLOUR: Color = Color(0xFFF5A524)
        val WARNING_MARK_COLOUR: Color = Color(0xFF3A2A00)
    }
}
