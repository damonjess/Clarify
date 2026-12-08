package com.clarify.evidence.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The small line icons used by the ribbon and panels. Drawn locally so no icon pack is needed. */
enum class WbGlyph {
    IMPORT, EXPORT, SHARE, REPORT, VERIFY, EYE, FIT, ZOOM_IN, ZOOM_OUT,
    FILTER, HISTORY, INFO, BACK, IMAGE, VIDEO, SEARCH, CLOSE,
    SPLIT, ANNOTATE, UP, DOWN, TRASH, COPY, UNDO, RESET
}

@Composable
fun WbIcon(
    glyph: WbGlyph,
    size: Dp = 18.dp,
    tint: Color = Workbench.Text,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.7f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, Offset(x1 * unit, y1 * unit), Offset(x2 * unit, y2 * unit), stroke.width, stroke.cap)
        }

        fun rect(left: Float, top: Float, right: Float, bottom: Float, radius: Float = 1f) {
            drawRoundRect(
                color = tint,
                topLeft = Offset(left * unit, top * unit),
                size = Size((right - left) * unit, (bottom - top) * unit),
                cornerRadius = CornerRadius(radius * unit),
                style = stroke
            )
        }

        fun circle(centerX: Float, centerY: Float, radius: Float, filled: Boolean = false) {
            drawCircle(
                color = tint,
                radius = radius * unit,
                center = Offset(centerX * unit, centerY * unit),
                style = if (filled) Fill else stroke
            )
        }

        fun path(block: Path.() -> Unit) {
            val path = Path().apply(block)
            drawPath(path, tint, style = stroke)
        }

        when (glyph) {
            WbGlyph.IMPORT -> {
                line(4f, 15f, 4f, 20f)
                line(4f, 20f, 20f, 20f)
                line(20f, 20f, 20f, 15f)
                line(12f, 3f, 12f, 14f)
                path {
                    moveTo(7.5f * unit, 10f * unit)
                    lineTo(12f * unit, 14.5f * unit)
                    lineTo(16.5f * unit, 10f * unit)
                }
            }

            WbGlyph.EXPORT -> {
                line(4f, 15f, 4f, 20f)
                line(4f, 20f, 20f, 20f)
                line(20f, 20f, 20f, 15f)
                line(12f, 16f, 12f, 4f)
                path {
                    moveTo(7.5f * unit, 8.5f * unit)
                    lineTo(12f * unit, 4f * unit)
                    lineTo(16.5f * unit, 8.5f * unit)
                }
            }

            WbGlyph.SHARE -> {
                circle(6f, 12f, 2.5f, filled = true)
                circle(18f, 6f, 2.5f, filled = true)
                circle(18f, 18f, 2.5f, filled = true)
                line(8.2f, 10.8f, 15.8f, 7.2f)
                line(8.2f, 13.2f, 15.8f, 16.8f)
            }

            WbGlyph.REPORT -> {
                rect(5f, 3f, 19f, 21f)
                line(14f, 3f, 14f, 8f)
                line(14f, 8f, 19f, 8f)
                line(8f, 12f, 16f, 12f)
                line(8f, 15.5f, 16f, 15.5f)
                line(8f, 19f, 13f, 19f)
            }

            WbGlyph.VERIFY -> {
                path {
                    moveTo(12f * unit, 2.5f * unit)
                    lineTo(20f * unit, 5.5f * unit)
                    lineTo(20f * unit, 11.5f * unit)
                    lineTo(12f * unit, 21f * unit)
                    lineTo(4f * unit, 11.5f * unit)
                    lineTo(4f * unit, 5.5f * unit)
                    close()
                }
                path {
                    moveTo(8f * unit, 12f * unit)
                    lineTo(11f * unit, 15f * unit)
                    lineTo(16.5f * unit, 8.5f * unit)
                }
            }

            WbGlyph.EYE -> {
                path {
                    moveTo(2f * unit, 12f * unit)
                    cubicTo(8f * unit, 4f * unit, 16f * unit, 4f * unit, 22f * unit, 12f * unit)
                    cubicTo(16f * unit, 20f * unit, 8f * unit, 20f * unit, 2f * unit, 12f * unit)
                    close()
                }
                circle(12f, 12f, 3.2f)
                circle(12f, 12f, 1.1f, filled = true)
            }

            WbGlyph.FIT -> {
                line(4f, 9f, 4f, 4f)
                line(4f, 4f, 9f, 4f)
                line(15f, 4f, 20f, 4f)
                line(20f, 4f, 20f, 9f)
                line(20f, 15f, 20f, 20f)
                line(20f, 20f, 15f, 20f)
                line(9f, 20f, 4f, 20f)
                line(4f, 20f, 4f, 15f)
            }

            WbGlyph.ZOOM_IN -> {
                circle(10f, 10f, 6.5f)
                line(15f, 15f, 21f, 21f)
                line(7f, 10f, 13f, 10f)
                line(10f, 7f, 10f, 13f)
            }

            WbGlyph.ZOOM_OUT -> {
                circle(10f, 10f, 6.5f)
                line(15f, 15f, 21f, 21f)
                line(7f, 10f, 13f, 10f)
            }

            WbGlyph.FILTER -> {
                line(3f, 6f, 21f, 6f)
                line(3f, 12f, 21f, 12f)
                line(3f, 18f, 21f, 18f)
                circle(9f, 6f, 2.4f, filled = true)
                circle(15f, 12f, 2.4f, filled = true)
                circle(7f, 18f, 2.4f, filled = true)
            }

            WbGlyph.HISTORY -> {
                circle(12f, 12f, 8.5f)
                line(12f, 12f, 12f, 6.5f)
                line(12f, 12f, 16f, 14.5f)
            }

            WbGlyph.INFO -> {
                circle(12f, 12f, 8.5f)
                circle(12f, 7.5f, 1f, filled = true)
                line(12f, 11f, 12f, 17f)
            }

            WbGlyph.BACK -> {
                path {
                    moveTo(15f * unit, 4f * unit)
                    lineTo(7f * unit, 12f * unit)
                    lineTo(15f * unit, 20f * unit)
                }
            }

            WbGlyph.IMAGE -> {
                rect(3f, 5f, 21f, 19f, radius = 1.5f)
                circle(8f, 10f, 1.6f, filled = true)
                path {
                    moveTo(5f * unit, 17f * unit)
                    lineTo(10f * unit, 12f * unit)
                    lineTo(14f * unit, 16f * unit)
                    lineTo(17f * unit, 13f * unit)
                    lineTo(20f * unit, 16.5f * unit)
                }
            }

            WbGlyph.VIDEO -> {
                rect(3f, 6f, 21f, 18f, radius = 1.5f)
                path {
                    moveTo(10f * unit, 9f * unit)
                    lineTo(16f * unit, 12f * unit)
                    lineTo(10f * unit, 15f * unit)
                    close()
                }
            }

            WbGlyph.SPLIT -> {
                rect(3f, 5f, 21f, 19f, radius = 1.5f)
                line(12f, 5f, 12f, 19f)
                line(6.5f, 9f, 9f, 12f)
                line(9f, 12f, 6.5f, 15f)
                line(17.5f, 9f, 15f, 12f)
                line(15f, 12f, 17.5f, 15f)
            }

            WbGlyph.ANNOTATE -> {
                rect(3f, 5f, 19f, 21f, radius = 1.5f)
                path {
                    moveTo(13f * unit, 17f * unit)
                    lineTo(19.5f * unit, 10.5f * unit)
                    lineTo(22f * unit, 13f * unit)
                    lineTo(15.5f * unit, 19.5f * unit)
                    lineTo(12.5f * unit, 20f * unit)
                    close()
                }
                line(13.5f, 17.5f, 16f, 20f)
            }

            WbGlyph.SEARCH -> {
                circle(10.5f, 10.5f, 6f)
                line(15f, 15f, 21f, 21f)
            }

            WbGlyph.CLOSE -> {
                line(6f, 6f, 18f, 18f)
                line(18f, 6f, 6f, 18f)
            }

            WbGlyph.UP -> path {
                moveTo(5f * unit, 15f * unit)
                lineTo(12f * unit, 8f * unit)
                lineTo(19f * unit, 15f * unit)
            }

            WbGlyph.DOWN -> path {
                moveTo(5f * unit, 9f * unit)
                lineTo(12f * unit, 16f * unit)
                lineTo(19f * unit, 9f * unit)
            }

            WbGlyph.TRASH -> {
                line(4f, 7f, 20f, 7f)
                line(9f, 7f, 9f, 4f)
                line(9f, 4f, 15f, 4f)
                line(15f, 4f, 15f, 7f)
                path {
                    moveTo(6f * unit, 7f * unit)
                    lineTo(7.5f * unit, 21f * unit)
                    lineTo(16.5f * unit, 21f * unit)
                    lineTo(18f * unit, 7f * unit)
                }
                line(10f, 11f, 10f, 17f)
                line(14f, 11f, 14f, 17f)
            }

            WbGlyph.COPY -> {
                rect(8f, 8f, 21f, 21f, radius = 1.5f)
                path {
                    moveTo(6f * unit, 16f * unit)
                    lineTo(3f * unit, 16f * unit)
                    lineTo(3f * unit, 3f * unit)
                    lineTo(16f * unit, 3f * unit)
                    lineTo(16f * unit, 6f * unit)
                }
            }

            WbGlyph.UNDO, WbGlyph.RESET -> {
                drawArc(
                    color = tint,
                    startAngle = 210f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(4f * unit, 5f * unit),
                    size = Size(16f * unit, 16f * unit),
                    style = stroke
                )
                path {
                    moveTo(3f * unit, 8f * unit)
                    lineTo(6.5f * unit, 3.5f * unit)
                    lineTo(9f * unit, 8.5f * unit)
                }
            }
        }
    }
}
