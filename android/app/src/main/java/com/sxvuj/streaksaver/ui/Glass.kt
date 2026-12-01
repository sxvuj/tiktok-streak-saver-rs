package com.sxvuj.streaksaver.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Brush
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
 * The app root draws every screen into one GraphicsLayer (the "backdrop"). A glass surface draws
 * that same layer again behind itself, shifted so it lines up with what is really behind it, with a
 * blur on top (RenderEffect, Android 12+), then a translucent tint and a thin light border. That is
 * a real backdrop blur: whatever scrolls under the bottom bar or a popup is blurred, not just dimmed.
 *
 * Before Android 12 there is no blur, so glass surfaces fall back to a mostly opaque tint.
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

/** Marks the content that glass surfaces blur: it is drawn normally and also recorded into [backdrop]. */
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

/** A container color made translucent, so the aurora behind a card shows through it. */
@Composable
fun glassFill(base: Color): Color = base.copy(alpha = if (isDarkSurface()) 0.66f else 0.78f)

/** A hairline that is bright where light would hit the top left edge and fades toward the bottom right. */
@Composable
fun glassBorder(): BorderStroke {
    val dark = isDarkSurface()
    val high = Color.White.copy(alpha = if (dark) 0.24f else 0.9f)
    val low = if (dark) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    return BorderStroke(1.dp, Brush.linearGradient(listOf(high, low)))
}

/**
 * A pane of frosted glass: the backdrop blurred by [blur], a [tint] over it and a light border.
 * Without a backdrop or without blur support it is a plain [fallback] colored surface.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    tint: Color,
    fallback: Color,
    blur: Dp = 24.dp,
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

/**
 * The soft colored glow behind every screen: three large radial gradients of the theme's container
 * colors. Cards are translucent, so this is what shows through them, and it gives the glass bar and
 * the popups something colorful to blur.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val strength = if (isDarkSurface()) 0.36f else 0.55f
    val first = colors.primaryContainer
    val second = colors.tertiaryContainer
    val third = colors.secondaryContainer
    val base = colors.background
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(base)
                val w = size.width
                val h = size.height
                val reach = maxOf(w, h)
                drawRect(
                    Brush.radialGradient(
                        listOf(first.copy(alpha = strength), Color.Transparent),
                        center = Offset(w * 0.05f, h * 0.05f),
                        radius = reach * 0.8f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(second.copy(alpha = strength * 0.9f), Color.Transparent),
                        center = Offset(w, h * 0.4f),
                        radius = reach * 0.7f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(third.copy(alpha = strength * 0.9f), Color.Transparent),
                        center = Offset(w * 0.1f, h * 0.95f),
                        radius = reach * 0.8f,
                    ),
                )
            },
    )
}
