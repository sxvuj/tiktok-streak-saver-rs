package com.sxvuj.streaksaver.ui

import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/*
 * Frosted glass.
 *
 * Frosted glass is not liquid glass. Liquid glass is clear: you see through it and its edge bends
 * the light. Frosted glass (the Google / Android 16 and 17 kind) is a heavy blur under a tint that is
 * almost opaque, so what is behind it only shows as a soft wash of color. It is used in exactly two
 * places: the floating bottom bar and the popups. Cards, rows and buttons are plain Material 3
 * containers.
 *
 * Two different tricks, because the two places have different needs:
 *
 *  - Popups cover the whole screen with a scrim, so the page behind them is simply blurred as a
 *    whole (see popupPageBlur in Popup.kt) and the popup is a nearly opaque surface on top of it.
 *
 *  - The bottom bar floats over content that keeps scrolling, so only the strip behind it is
 *    blurred. That strip is made by the page itself, in the same draw pass that draws the page
 *    (glassSource below): the page is recorded into a layer, drawn normally, and then a cropped
 *    copy of that layer is drawn again under the bar with a blur effect on it. Because the blurred
 *    copy is produced by the same code that draws the page, it can never be a frame behind the
 *    page, which is what a separate blurred layer inside the bar kept being.
 *
 * Before Android 12 there is no RenderEffect blur, so glass surfaces fall back to a solid color.
 */

/** True where RenderEffect blur exists (Android 12+). */
val blurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Where a frosted surface sits, in the coordinates of the page that is blurred behind it. */
@Stable
class GlassRegion(
    val topLeft: Offset,
    val size: Size,
    /** The shape of the surface, from (0, 0). The blurred strip is clipped to it. */
    val outline: Path,
    val blurPx: Float,
)

/** The page contents, recorded so a blurred copy of the part behind a glass surface can be drawn. */
@Stable
class GlassBackdrop(
    internal val content: GraphicsLayer,
    internal val frosted: GraphicsLayer,
) {
    /** Where the page sits in the window. */
    var origin: Offset by mutableStateOf(Offset.Zero)

    /** The glass surface that is on screen right now, or null when there is none. */
    var region: GlassRegion? by mutableStateOf(null)

    /** Read while the page draws; bumping it makes the page draw again (and refresh the strip). */
    private var redraw by mutableIntStateOf(0)

    /** True when the page was drawn, and so the strip refreshed, since the last pass began. */
    private var refreshed = false

    private var view: View? = null
    private val check = Runnable {
        // The pass is over. If it did not draw the page (only some layer inside it moved, such as a
        // switch, a card sliding in or a ripple), the strip behind the glass is one frame old: ask for
        // one more pass that does. That pass refreshes the strip, so this settles on its own.
        if (!refreshed && region != null) redraw++
    }
    private val passListener = ViewTreeObserver.OnDrawListener {
        refreshed = false
        view?.let {
            it.removeCallbacks(check)
            it.post(check)
        }
    }

    internal fun attach(target: View) {
        view = target
        target.viewTreeObserver.addOnDrawListener(passListener)
    }

    internal fun detach(target: View) {
        target.removeCallbacks(check)
        if (target.viewTreeObserver.isAlive) target.viewTreeObserver.removeOnDrawListener(passListener)
        view = null
    }

    /** Called by the page's draw: it subscribes to [redraw] and records that this pass refreshed the strip. */
    internal fun onPageDrawn() {
        @Suppress("UNUSED_VARIABLE")
        val subscribe = redraw
        refreshed = true
    }

    private var effectRadius = -1f
    private var effect: BlurEffect? = null

    internal fun effectFor(radius: Float): BlurEffect {
        val cached = effect
        if (cached != null && radius == effectRadius) return cached
        return BlurEffect(radius, radius, TileMode.Clamp).also {
            effect = it
            effectRadius = radius
        }
    }
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * Space the floating bottom bar takes (plus the system navigation bar), so scrolling screens can
 * end above it. Screens add it to the bottom of their content padding.
 */
val LocalContentBottomPadding = compositionLocalOf { 0.dp }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val content = rememberGraphicsLayer()
    val frosted = rememberGraphicsLayer()
    val backdrop = remember(content, frosted) { GlassBackdrop(content, frosted) }
    val view = LocalView.current
    DisposableEffect(view, backdrop) {
        backdrop.attach(view)
        onDispose { backdrop.detach(view) }
    }
    return backdrop
}

/**
 * Marks the page that glass surfaces blur. It is drawn normally and recorded into [backdrop], and
 * when a glass surface is on screen the blurred strip behind it is drawn on top of the page, right
 * here. Put an opaque background inside it, otherwise the blurred strip is see-through too.
 */
fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInWindow() }
    .drawWithContent {
        backdrop.onPageDrawn()
        val full = IntSize(size.width.toInt(), size.height.toInt())
        backdrop.content.record(this, layoutDirection, full) {
            this@drawWithContent.drawContent()
        }
        drawLayer(backdrop.content)
        val region = backdrop.region
        if (region != null && blurSupported) drawFrostedStrip(backdrop, region, full)
    }

/**
 * Draws a blurred copy of the page behind [region]. The copy is cropped to the region plus a margin
 * (so the blur has real page pixels to mix at the region's edges instead of fading to nothing), and
 * the margin stops at the page edge so the blur can repeat the last row of pixels there.
 */
private fun DrawScope.drawFrostedStrip(backdrop: GlassBackdrop, region: GlassRegion, full: IntSize) {
    val margin = region.blurPx * 1.5f
    val x0 = (region.topLeft.x - margin).coerceAtLeast(0f)
    val y0 = (region.topLeft.y - margin).coerceAtLeast(0f)
    val x1 = (region.topLeft.x + region.size.width + margin).coerceAtMost(full.width.toFloat())
    val y1 = (region.topLeft.y + region.size.height + margin).coerceAtMost(full.height.toFloat())
    val w = (x1 - x0).toInt()
    val h = (y1 - y0).toInt()
    if (w <= 0 || h <= 0) return

    val layer = backdrop.frosted
    layer.renderEffect = backdrop.effectFor(region.blurPx)
    layer.record(this, layoutDirection, IntSize(w, h)) {
        translate(left = -x0, top = -y0) { drawLayer(backdrop.content) }
    }
    translate(left = region.topLeft.x, top = region.topLeft.y) {
        clipPath(region.outline) {
            translate(left = x0 - region.topLeft.x, top = y0 - region.topLeft.y) { drawLayer(layer) }
            // DIAGNOSTIC (temporary): a red wash proves the strip is drawn.
            drawRect(Color.Red.copy(alpha = 0.25f), size = region.size)
        }
    }
    if (diagCount++ < 400) {
        Log.d("GlassDiag", "strip#$diagCount region=${region.topLeft} ${region.size} blur=${region.blurPx} " +
            "crop=($x0,$y0 ${w}x$h) page=$full origin=${backdrop.origin} effect=${layer.renderEffect} " +
            "layerSize=${layer.size} contentSize=${backdrop.content.size}")
    }
}

private var diagCount = 0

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

private fun Outline.toPath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}

/**
 * A pane of frosted glass. It tells the page where it is, the page draws a blurred copy of what is
 * behind it (see [glassSource]), and the pane adds a [tint] over that and a hairline edge. Give
 * [tint] a high alpha (0.85 and up) so the pane stays frosted rather than clear. Without a backdrop
 * or without blur support it is a plain [fallback] colored surface.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    tint: Color,
    fallback: Color,
    blur: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val frosted = backdrop != null && blurSupported
    val blurPx = with(density) { blur.toPx() }
    val border = glassBorder()

    if (backdrop != null) {
        // A surface that leaves the screen must not leave a blurred strip behind.
        DisposableEffect(backdrop) { onDispose { backdrop.region = null } }
    }

    Box(
        modifier
            .onGloballyPositioned { coordinates ->
                if (frosted && backdrop != null && coordinates.isAttached) {
                    val size = Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat())
                    backdrop.region = GlassRegion(
                        topLeft = coordinates.positionInWindow() - backdrop.origin,
                        size = size,
                        outline = shape.createOutline(size, direction, density).toPath(),
                        blurPx = blurPx,
                    )
                }
            }
            .clip(shape)
            .border(border, shape),
    ) {
        Box(Modifier.matchParentSize().background(if (frosted) tint else fallback))
        content()
    }
}

// DIAGNOSTIC (temporary): ways to blur a copy of the page, side by side, to see which one works.
@Composable
fun GlassDiagnostics(backdrop: GlassBackdrop, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val r = with(density) { 14.dp.toPx() }
    val frame = Modifier.size(80.dp).border(2.dp, Color.Magenta)
    androidx.compose.foundation.layout.Column(modifier) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        // A: a recorded layer that carries the blur effect.
        run {
            val layer = rememberGraphicsLayer()
            var pos by remember { mutableStateOf(Offset.Zero) }
            Box(
                frame
                    .onGloballyPositioned { pos = it.positionInWindow() - backdrop.origin }
                    .drawWithContent {
                        layer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                        layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                            translate(left = -pos.x, top = -pos.y) { drawLayer(backdrop.content) }
                        }
                        drawLayer(layer)
                    },
            )
        }
        // B: graphicsLayer modifier with the effect, draws the page layer behind its content.
        run {
            var pos by remember { mutableStateOf(Offset.Zero) }
            Box(
                frame
                    .onGloballyPositioned { pos = it.positionInWindow() - backdrop.origin }
                    .graphicsLayer { renderEffect = BlurEffect(r, r, TileMode.Clamp); clip = true }
                    .drawBehind { translate(left = -pos.x, top = -pos.y) { drawLayer(backdrop.content) } },
            )
        }
        // C: like B with an offscreen compositing strategy.
        run {
            var pos by remember { mutableStateOf(Offset.Zero) }
            Box(
                frame
                    .onGloballyPositioned { pos = it.positionInWindow() - backdrop.origin }
                    .graphicsLayer {
                        renderEffect = BlurEffect(r, r, TileMode.Clamp)
                        clip = true
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }
                    .drawBehind { translate(left = -pos.x, top = -pos.y) { drawLayer(backdrop.content) } },
            )
        }
        // D: control. The same blur on a node whose content is ordinary composables.
        Box(frame.graphicsLayer { renderEffect = BlurEffect(r, r, TileMode.Clamp); clip = true }.background(Color.White)) {
            androidx.compose.material3.Text("CONTROL TEXT", color = Color.Black)
        }
        // E: blur on a node that draws an unrelated small recorded layer (not the page).
        run {
            val small = rememberGraphicsLayer()
            Box(
                frame
                    .graphicsLayer { renderEffect = BlurEffect(r, r, TileMode.Clamp); clip = true }
                    .drawWithContent {
                        small.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                            drawRect(Color.White)
                            drawCircle(Color.Black, radius = size.minDimension / 4)
                        }
                        drawLayer(small)
                    },
            )
        }
    }
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        // F: A, but the page layer is made an offscreen (hardware) layer first.
        run {
            val layer = rememberGraphicsLayer()
            var pos by remember { mutableStateOf(Offset.Zero) }
            Box(
                frame
                    .onGloballyPositioned { pos = it.positionInWindow() - backdrop.origin }
                    .drawWithContent {
                        backdrop.content.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        layer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                        layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                            translate(left = -pos.x, top = -pos.y) { drawLayer(backdrop.content) }
                        }
                        drawLayer(layer)
                    },
            )
        }
    }
    }
}
