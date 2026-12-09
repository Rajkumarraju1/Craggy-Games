package com.rkdevstudios.craggygames.ui.theme

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp

/**
 * Reusable neon glow effects for the reference design.
 *
 * Visual rule: ONE crisp border + ONE soft, CONTINUOUS diffuse halo that
 * radiates from the border and melts into the background. No thick tube,
 * no bright slab at the edge, and above all no visible concentric rings -
 * the falloff must be perceptually smooth.
 *
 * How the halo is rendered:
 *  - API 28+ (the production devices): a TRUE Gaussian blur. One filled
 *    rounded rect is blurred with a cached BlurMaskFilter on the hardware
 *    canvas. That is a mathematically smooth falloff - there are no bands
 *    at all. The filter is allocated once per component and reused.
 *  - Older APIs: a 22-band Gaussian COMPOSITE: band alphas follow an exact
 *    exp(-(d/sigma)^2) curve with 1dp steps, so adjacent bands differ by
 *    only ~2 luminance points - below ring-perception threshold, reading
 *    as one continuous glow.
 *
 * The glow hue is pulled slightly from cyan toward neon blue so it reads
 * as refined blue light, never as a green/turquoise tube.
 *
 * Applied ONLY to the few chrome components (search bar, hero card, chips,
 * Play Now, active nav) - never to game-grid cards. Static: drawn only when
 * the component redraws; no animations, no per-frame work.
 */

/**
 * The ONE soft halo for [drawHalo] intensity tuning: apparent brightness at
 * the border for a given paint alpha after blurring.
 */
private const val BlurPeakAlpha = 0.55f

/** Cached blur resources for one component (allocated once per composition). */
private class GlowBlurState {
    var paint: android.graphics.Paint? = null
    var maskFilter: BlurMaskFilter? = null
    var sigmaPx: Float = -1f
}

/** Glow tint: pulled from the component color toward neon blue (subtle). */
private fun glowTint(color: Color): Color = lerp(color, Color(0xFF2F80FF), 0.45f)

/**
 * The one soft halo, radiating from the component edge over ~[spreadPx].
 * Peak brightness sits just outside the border and decays smoothly -
 * continuously on API 28+ (true blur), via a 22-band Gaussian composite
 * below that.
 */
private fun DrawScope.drawHalo(
    color: Color,
    cornerRadiusPx: Float,
    spreadPx: Float,
    intensity: Float,
    state: GlowBlurState,
) {
    val tint = glowTint(color)
    if (Build.VERSION.SDK_INT >= 28) {
        // True Gaussian blur: one rounded rect, feathered by the mask filter.
        val sigma = spreadPx * 0.55f
        val paint = state.paint ?: android.graphics.Paint().also { state.paint = it }
        paint.color = tint.copy(alpha = BlurPeakAlpha * intensity).toArgb()
        @Suppress("InlinedApi")
        if (state.sigmaPx != sigma) {
            state.maskFilter = BlurMaskFilter(sigma, BlurMaskFilter.Blur.NORMAL)
            state.sigmaPx = sigma
        }
        paint.maskFilter = state.maskFilter
        val gap = 2.dp.toPx()
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(
                -gap,
                -gap,
                size.width + gap,
                size.height + gap,
                cornerRadiusPx + gap,
                cornerRadiusPx + gap,
                paint,
            )
        }
    } else {
        // Continuous Gaussian composite: 1dp steps, exact exp curve.
        val step = 1.dp.toPx()
        val sigma = spreadPx * 0.45f
        val peak = BlurPeakAlpha * 0.6f * intensity
        var d = 21 * step
        val w = size.width
        val h = size.height
        while (d >= 0f) {
            val a = peak * exp(-(d * d) / (2f * sigma * sigma))
            drawRoundRect(
                color = tint.copy(alpha = a),
                topLeft = Offset(-d, -d),
                size = Size(w + 2 * d, h + 2 * d),
                cornerRadius = CornerRadius(cornerRadiusPx + d, cornerRadiusPx + d),
            )
            d -= step
        }
    }
}

/**
 * The signature neon treatment (search bar, Featured hero card, logo):
 *  1. ONE soft, continuous outer glow - the diffuse halo
 *  2. ONE clean border stroke at the edge
 *
 * Pass [strokeWidth] = 0.dp to draw the glow only (the search bar does this:
 * the text field's own outline is its single border). [borderColors] tints
 * the one border with a gradient (the logo ring); default is solid [color].
 */
fun Modifier.neonGlow(
    cornerRadius: Dp,
    color: Color = Palette.PrimaryBlue,
    intensity: Float = 1f,
    strokeWidth: Dp = 1.5.dp,
    borderColors: List<Color>? = null,
    spread: Dp = 12.dp,
): Modifier {
    val blurState = GlowBlurState()
    return drawBehind {
        drawHalo(
            color = color,
            cornerRadiusPx = cornerRadius.toPx(),
            spreadPx = spread.toPx(),
            intensity = intensity,
            state = blurState,
        )

        // The ONE border (optional).
        if (strokeWidth > 0.dp) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = borderColors ?: listOf(color, color),
                    start = Offset.Zero,
                    end = Offset(w, h),
                ),
                topLeft = Offset(-strokeWidth.toPx() / 2, -strokeWidth.toPx() / 2),
                size = Size(w + strokeWidth.toPx(), h + strokeWidth.toPx()),
                cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
                style = Stroke(width = strokeWidth.toPx()),
            )
        }
    }
}

/**
 * Soft single-color glow (selected chips, Play Now button, active nav item):
 * the same ONE continuous halo, tighter by default. The component's own
 * surface/gradient is its edge.
 */
fun Modifier.softGlow(
    cornerRadius: Dp,
    color: Color,
    intensity: Float = 1f,
    spread: Dp = 5.dp,
): Modifier {
    val blurState = GlowBlurState()
    return drawBehind {
        drawHalo(
            color = color,
            cornerRadiusPx = cornerRadius.toPx(),
            spreadPx = spread.toPx(),
            intensity = intensity,
            state = blurState,
        )
    }
}

/** Thin gradient border, no glow - unselected chips, subtle edges. */
fun Modifier.gradientBorder(
    cornerRadius: Dp,
    colors: List<Color>,
    strokeWidth: Dp = 1.dp,
): Modifier = drawBehind {
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = colors,
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        style = Stroke(width = strokeWidth.toPx()),
        cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
    )
}

/** Chip/pill surface: the exact dark chip color from the palette. */
fun Modifier.chipSurface(cornerRadius: Dp = 50.dp): Modifier =
    background(Palette.ChipDark, RoundedCornerShape(cornerRadius))
