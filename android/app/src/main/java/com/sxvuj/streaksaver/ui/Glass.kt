package com.sxvuj.streaksaver.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/*
 * Frosted glass.
 *
 * Frosted glass is not liquid glass. Liquid glass is clear: you see through it and its edge bends
 * the light. Frosted glass (the Google / Android 16 kind) is a heavy blur under a tint that is
 * almost opaque, so what is behind it only shows as a soft wash of color. That is what this file
 * builds, and it is used in exactly two places: the floating bottom bar and the popups. Cards,
 * rows and buttons are plain Material 3 containers.
 *
 * The app root draws every screen into one GraphicsLayer (the "backdrop"). A glass surface draws
 * that same layer again behind itself, shifted so it lines up with what is really behind it, with a
 * blur on top (RenderEffect, Android 12+), then a high-opacity tint and a hairline edge.
 *
 * Before Android 12 there is no blur, so glass surfaces fall back to a solid container color.
 */

/** True where RenderEffect blur exists (Android 12+). */
val blurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The captured screen contents, and where on the window that capture starts. */
@Stable
class GlassBackdrop(val layer: GraphicsLayer) {
    var origin: Offset by mutableStateOf(Offset.Zero)
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * Space the floating bottom bar takes (plus the system navigation bar), so scrolling screens can
 * end above it. Screens add it to the bottom of their content padding.
 */
val LocalContentBottomPadding = compositionLocalOf { 0.dp }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/**
 * Marks the content that glass surfaces blur: it is drawn normally and also recorded into
 * [backdrop]. Put an opaque background inside it, otherwise the blurred copy is see-through too.
 */
fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInWindow() }
    .drawWithContent {
        backdrop.layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
            this@drawWithContent.drawContent()
        }
        drawLayer(backdrop.layer)
    }

@Composable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** A single quiet hairline for a glass edge. No highlight gradient: that is the liquid glass look. */
@Composable
fun glassBorder(): BorderStroke {
    val dark = isDarkSurface()
    return BorderStroke(
        1.dp,
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.55f else 0.75f),
    )
}

/**
 * A pane of frosted glass: the backdrop blurred by [blur], a [tint] over it and a hairline edge.
 * Give [tint] a high alpha (0.85 and up) so the pane stays frosted rather than clear. Without a
 * backdrop or without blur support it is a plain [fallback] colored surface.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    tint: Color,
    fallback: Color,
    blur: Dp = 32.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    val blurPx = with(LocalDensity.current) { blur.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val border = glassBorder()

    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .clip(shape)
            .border(border, shape),
    ) {
        if (backdrop != null && blurSupported) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp) }
                    .drawBehind {
                        translate(left = backdrop.origin.x - origin.x, top = backdrop.origin.y - origin.y) {
                            drawLayer(backdrop.layer)
                        }
                    },
            )
            Box(Modifier.matchParentSize().background(tint))
        } else {
            Box(Modifier.matchParentSize().background(fallback))
        }
        content()
    }
}
