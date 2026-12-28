package com.vincentb.fidely.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Rectangle arrondi avec deux encoches opposées, comme un ticket à détacher. */
class TicketShape(private val corner: Dp, private val notches: Notches) : Shape {

    sealed interface Notches {
        /** À gauche et à droite, à cette fraction de la hauteur. */
        data class Sides(val fraction: Float) : Notches

        /** En haut et en bas, à cette distance du début de la ligne. */
        data class TopBottom(val fromStart: Dp) : Notches
    }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        with(density) {
            val centers = when (notches) {
                is Notches.Sides -> (size.height * notches.fraction).let { y ->
                    listOf(Offset(0f, y), Offset(size.width, y))
                }

                is Notches.TopBottom -> {
                    val start = notches.fromStart.toPx()
                    val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start
                    listOf(Offset(x, 0f), Offset(x, size.height))
                }
            }
            val body = Path().apply {
                addRoundRect(
                    RoundRect(
                        Rect(Offset.Zero, size),
                        CornerRadius(corner.toPx())
                    )
                )
            }
            val holes = Path().apply { centers.forEach { addOval(Rect(it, NOTCH_RADIUS.toPx())) } }
            Outline.Generic(Path.combine(PathOperation.Difference, body, holes))
        }

    private companion object {
        val NOTCH_RADIUS = 7.dp
    }
}
