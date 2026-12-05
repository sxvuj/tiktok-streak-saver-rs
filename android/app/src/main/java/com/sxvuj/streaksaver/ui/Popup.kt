package com.sxvuj.streaksaver.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.LocalIndication
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext

/*
 * Popups.
 *
 * Every popup in the app (dialogs, menus, the live log) is a PopupPanel. A panel does not open a
 * system window: it hands its content to the PopupHost at the app root, which draws it above the
 * screens. That is what makes the container transform of AZenith and of the Android 16 quick
 * settings possible: the tapped element itself turns into the popup and, when the popup closes,
 * turns back into the element.
 *
 * How it works, the same way AZenith's sharedBounds does it:
 *  - An element that can open a popup marks itself with Modifier.popupSource(). It records how it
 *    looks into a GraphicsLayer and is hidden while its popup is open.
 *  - The popup starts exactly on that element (same bounds, same corner radius, the recorded
 *    picture of the element) and its bounds move to the popup's own place on a slow, critically
 *    damped spring (stiffness 400, no bounce). Along the way the picture of the element fades out
 *    while the popup surface and its content fade in. The content is laid out once at its final
 *    size and scaled to the width of the moving bounds, so text never re-wraps while it moves.
 *  - Closing plays the same motion backwards, ends exactly on the element, and only then is the
 *    element shown again.
 *  - While it opens, the page behind the popup dims and blurs.
 *  - The back gesture previews the close: while it is held the popup shrinks and rounds and the
 *    page behind clears a little. Letting go either closes it or lets it spring back.
 *
 * A popup that was not opened by a marked element grows out of the last touch point, and one
 * opened without a recent touch grows out of its own center.
 */

// --- Where a popup grows from --------------------------------------------------------------------

object PopupOrigin {
    internal var touch: Offset? = null
    internal var bounds: Rect? = null
    internal var source: PopupSource? = null
    internal var stampMs: Long = 0L

    /** The marked element that was pressed last, if a popup is being opened right after it. */
    internal fun takeSource(): PopupSource? {
        val found = source
        source = null
        if (SystemClock.uptimeMillis() - stampMs > 1500L || bounds == null) return null
        return found
    }

    /** The area to grow out of, in root coordinates, or null when nothing was touched lately. */
    internal fun capture(halfTouchPx: Float): Rect? {
        if (SystemClock.uptimeMillis() - stampMs > 1500L) return null
        bounds?.let { return it }
        val t = touch ?: return null
        return Rect(t.x - halfTouchPx, t.y - halfTouchPx, t.x + halfTouchPx, t.y + halfTouchPx)
    }
}

/** At the app root: remembers where the finger last went down. Does not consume anything. */
fun Modifier.trackPopupOrigin(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) {
                val change = event.changes.firstOrNull()
                if (change != null) {
                    PopupOrigin.touch = change.position
                    PopupOrigin.bounds = null
                    PopupOrigin.source = null
                    PopupOrigin.stampMs = SystemClock.uptimeMillis()
                }
            }
        }
    }
}

private class CoordinatesHolder {
    var coordinates: LayoutCoordinates? = null
}

/** What a marked element keeps so its popup can start as that element: a picture of it. */
@Stable
internal class PopupSource(val layer: GraphicsLayer) {
    /** True while the element's popup is open: the element is not drawn, the popup is it. */
    var hidden by mutableStateOf(false)
    var attached = false
    var size = IntSize.Zero
}

/**
 * Marks an element that can open a popup: the popup then grows out of exactly this element, and
 * closes back into it. The element draws as usual, except that it is hidden while its popup is open.
 */
fun Modifier.popupSource(): Modifier = composed {
    val holder = remember { CoordinatesHolder() }
    val layer = rememberGraphicsLayer()
    val source = remember(layer) { PopupSource(layer) }
    DisposableEffect(source) {
        source.attached = true
        onDispose {
            source.attached = false
            source.hidden = false
        }
    }
    Modifier
        .onGloballyPositioned { holder.coordinates = it }
        .drawWithContent {
            source.size = IntSize(size.width.toInt(), size.height.toInt())
            layer.record(this, layoutDirection, source.size) {
                this@drawWithContent.drawContent()
            }
            if (!source.hidden) {
                layer.alpha = 1f
                drawLayer(layer)
            }
        }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press) {
                        val coordinates = holder.coordinates
                        if (coordinates != null && coordinates.isAttached) {
                            PopupOrigin.bounds = coordinates.boundsInRoot()
                            PopupOrigin.source = source
                        }
                    }
                }
            }
        }
}

// --- Host ----------------------------------------------------------------------------------------

@Stable
internal class PopupEntry(
    val origin: Rect?,
    val source: PopupSource?,
    val anchored: Boolean,
    val corner: Dp,
    val scrim: Float,
    /** How far the page behind is blurred while this popup is fully open. */
    val blur: Dp,
    val padding: Dp,
) {
    /** 0 is closed (the tapped element), 1 is open. Goes a bit past only when closed by gesture. */
    val progress = Animatable(0f)

    /** How far the back gesture has been pulled, 0..1. */
    val back = Animatable(0f, 0.001f)

    /** The popup is closing because a back gesture was completed on it. */
    var closedByGesture = false
    var leaving by mutableStateOf(false)
    var onDismiss: () -> Unit = {}
    var modifier: Modifier by mutableStateOf<Modifier>(Modifier)
    var content: @Composable ColumnScope.() -> Unit by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
}

/** Holds the popups that are open or on their way out. Provided by the app root. */
@Stable
class PopupHost {
    internal val entries = mutableStateListOf<PopupEntry>()

    internal fun show(entry: PopupEntry) {
        if (entry !in entries) entries.add(entry)
    }

    internal fun remove(entry: PopupEntry) {
        entry.source?.hidden = false
        entries.remove(entry)
    }

    /** How far the page behind the popups is blurred right now, in pixels. Read in the draw phase. */
    internal fun pageBlurPx(density: Density): Float {
        var best = 0f
        for (entry in entries) {
            val reach = (entry.progress.value / 0.6f).coerceIn(0f, 1f) * backFade(entry)
            best = maxOf(best, with(density) { entry.blur.toPx() } * reach)
        }
        return best
    }
}

val LocalPopupHost = staticCompositionLocalOf<PopupHost?> { null }

/**
 * Blurs everything it is applied to while a popup is open, more as the popup opens. This is the
 * "frosted" part of a popup: the page behind it turns into a soft wash of color, and the popup is a
 * nearly opaque surface on top. Before Android 12 there is no blur and only the scrim dims the page.
 */
fun Modifier.popupPageBlur(host: PopupHost): Modifier = graphicsLayer {
    val px = host.pageBlurPx(this)
    renderEffect = if (px >= 1f && blurSupported) BlurEffect(px, px, TileMode.Clamp) else null
}

/** Draws the popups of [host]. Put it above everything else at the app root. */
@Composable
fun PopupLayers(host: PopupHost) {
    for (entry in host.entries) {
        key(entry) { PopupLayer(host, entry) }
    }
}

/**
 * A rounded rectangle that covers the full width of the layer it clips and only the band
 * [top, bottom] of its height. Used to cut the popup content to the bounds that are moving.
 */
private class BandShape(private val top: Float, private val bottom: Float, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = radius.coerceAtMost(minOf(size.width, bottom - top) / 2f).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(0f, top, size.width, bottom, CornerRadius(r, r)))
    }
}

/**
 * The motion of AZenith's sharedBounds: the default bounds transform is a spring with medium low
 * stiffness and no bounce. It is slow on purpose, and the same in both directions.
 */
private fun <T> boundsSpring() = spring<T>(dampingRatio = 1f, stiffness = 400f)

/** While the back gesture is held the popup shrinks to this much less than its size... */
private const val BACK_SHRINK = 0.10f

/** ...the blur and dimming behind it lift by this much... */
private const val BACK_LIFT = 0.35f

/** ...and its corners round by this much more. */
private val BACK_CORNER = 16.dp

private fun backAmount(entry: PopupEntry): Float = entry.back.value.coerceIn(0f, 1f)

private fun backFade(entry: PopupEntry): Float = 1f - BACK_LIFT * backAmount(entry)

private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
    val k = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

/** Where the popup begins: the element that opened it, or a small spot in its own center. */
private fun startRect(from: Rect?, to: Rect, half: Float): Rect =
    from ?: Rect(to.center.x - half, to.center.y - half, to.center.x + half, to.center.y + half)

/** The popup's bounds at progress [t], in root coordinates: each edge moves on its own. */
private fun morphRect(start: Rect, to: Rect, t: Float): Rect = Rect(
    lerp(start.left, to.left, t),
    lerp(start.top, to.top, t),
    lerp(start.right, to.right, t),
    lerp(start.bottom, to.bottom, t),
)

/** The corner radius at progress [t]: the element's own radius first, the popup's at the end. */
private fun morphCorner(start: Rect, endCorner: Float, maxStartCorner: Float, t: Float): Float =
    lerp(minOf(minOf(start.width, start.height) / 2f, maxStartCorner), endCorner, t)

@Composable
private fun PopupLayer(host: PopupHost, entry: PopupEntry) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val border = glassBorder()
    val progress = entry.progress
    var target by remember { mutableStateOf(Rect.Zero) }
    var ready by remember { mutableStateOf(false) }

    // Frosted: nearly opaque, over a page that is already blurred and dimmed. Before Android 12 the
    // surface is fully opaque, since there is no blur to make the see-through part readable.
    // A menu has no blurred page behind it, so it must not be see-through at all.
    val alpha = if (!blurSupported || entry.blur.value <= 0f) 1f else if (dark) 0.96f else 0.97f
    val surface = colors.surfaceContainerHigh.copy(alpha = alpha)

    val context = LocalContext.current
    LaunchedEffect(ready, entry.leaving) {
        when {
            entry.leaving && !ready -> host.remove(entry)
            entry.leaving -> {
                // Pushed away by the back gesture it lands with a small bounce; otherwise it closes
                // the same calm way it opened.
                val spec: AnimationSpec<Float> =
                    if (entry.closedByGesture) Android17Motion.from(context).container() else boundsSpring()
                // The gesture left the popup shrunk: undo that on the way into the element.
                launch { entry.back.animateTo(0f, spec) }
                progress.animateTo(0f, spec)
                host.remove(entry)
            }
            ready -> progress.animateTo(1f, boundsSpring())
        }
    }

    // From the moment the popup is drawn on top of its element, the element itself steps aside.
    LaunchedEffect(ready) {
        val source = entry.source
        if (ready && source != null && source.attached) source.hidden = true
    }
    DisposableEffect(entry) {
        onDispose { entry.source?.hidden = false }
    }

    // The back button closes the popup; the back gesture also previews it while it is held.
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = !entry.leaving) { events ->
        var gesture = false
        try {
            events.collect {
                gesture = true
                entry.back.snapTo(it.progress)
            }
            entry.closedByGesture = gesture
            entry.onDismiss()
        } catch (e: CancellationException) {
            // Let go early: spring back to the open popup.
            scope.launch { entry.back.animateTo(0f, Android17Motion.from(context).container(0.001f)) }
            throw e
        }
    }

    Box(Modifier.fillMaxSize()) {
        // The dimming scrim comes up fast, before the popup is half open, like AZenith's. A tap
        // outside the popup closes it, like a dialog.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val reach = (progress.value / 0.5f).coerceIn(0f, 1f) * backFade(entry)
                    drawRect(Color.Black.copy(alpha = entry.scrim * reach))
                }
                .pointerInput(entry) {
                    detectTapGestures { if (!entry.leaving) entry.onDismiss() }
                },
        )

        val body: @Composable (Modifier) -> Unit = { bodyModifier ->
            PopupBody(
                entry = entry,
                modifier = bodyModifier,
                surface = surface,
                border = border,
                target = { target },
                onBounds = {
                    target = it
                    if (!ready && it.width > 1f && it.height > 1f) ready = true
                },
            )
        }
        if (entry.anchored) {
            val insets = WindowInsets.safeDrawing
            Layout(
                content = { body(Modifier) },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, constraints ->
                val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
                val margin = 12.dp.roundToPx()
                val top = insets.getTop(this) + margin
                val bottom = insets.getBottom(this) + margin
                val from = entry.origin
                val anchorRight = from?.right?.toInt() ?: (constraints.maxWidth / 2 + placeable.width / 2)
                val x = (anchorRight - placeable.width).coerceIn(margin, maxOf(margin, constraints.maxWidth - placeable.width - margin))
                // The menu opens just below the button that opened it (8 dp apart, so it never
                // covers the button), or above it when there is no room below.
                val gap = 8.dp.roundToPx()
                val maxY = maxOf(top, constraints.maxHeight - placeable.height - bottom)
                val y = if (from == null) {
                    (constraints.maxHeight / 2 - placeable.height / 2).coerceIn(top, maxY)
                } else {
                    val below = from.bottom.toInt() + gap
                    val above = from.top.toInt() - gap - placeable.height
                    when {
                        below <= maxY -> below.coerceAtLeast(top)
                        above >= top -> above
                        else -> below.coerceIn(top, maxY)
                    }
                }
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(IntOffset(x, y)) }
            }
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                body(Modifier.widthIn(max = 460.dp).fillMaxWidth())
            }
        }
    }
}

/**
 * The popup itself. The box sits in its final place and size, but what it shows moves: the surface,
 * the picture of the element that opened it and the content are all drawn inside bounds that go
 * from the element's bounds (progress 0) to the popup's own (progress 1), and back.
 */
@Composable
private fun PopupBody(
    entry: PopupEntry,
    modifier: Modifier,
    surface: Color,
    border: BorderStroke,
    target: () -> Rect,
    onBounds: (Rect) -> Unit,
) {
    val density = LocalDensity.current
    val endCorner = with(density) { entry.corner.toPx() }
    val maxStartCorner = with(density) { 28.dp.toPx() }
    val touchHalf = with(density) { 28.dp.toPx() }
    val hairline = with(density) { border.width.toPx() }
    val shadowStep = with(density) { 4.dp.toPx() }
    val shadowDrop = with(density) { 6.dp.toPx() }
    val backCorner = with(density) { BACK_CORNER.toPx() }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            entry.modifier
                .then(modifier)
                .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                // After the position is read, so the shrink never feeds back into the bounds.
                .graphicsLayer {
                    val scale = 1f - BACK_SHRINK * backAmount(entry)
                    scaleX = scale
                    scaleY = scale
                }
                .drawWithContent {
                    val to = target()
                    if (to.width < 1f || to.height < 1f) return@drawWithContent
                    val t = entry.progress.value
                    val start = startRect(entry.origin, to, touchHalf)
                    val moving = morphRect(start, to, t)
                    // Everything below is drawn in this box's own coordinates.
                    val local = Rect(moving.left - to.left, moving.top - to.top, moving.right - to.left, moving.bottom - to.top)
                    val r = (morphCorner(start, endCorner, maxStartCorner, t) + backCorner * backAmount(entry))
                        .coerceAtMost(minOf(local.width, local.height) / 2f)
                        .coerceAtLeast(0f)
                    val fill = smooth(0f, 0.4f, t)

                    // A soft shadow, grown from the same bounds as the surface.
                    for (i in 1..4) {
                        val g = shadowStep * i
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.04f * fill),
                            topLeft = Offset(local.left - g, local.top - g + shadowDrop),
                            size = Size(local.width + 2f * g, local.height + 2f * g),
                            cornerRadius = CornerRadius(r + g, r + g),
                        )
                    }
                    drawRoundRect(
                        color = surface.copy(alpha = surface.alpha * fill),
                        topLeft = local.topLeft,
                        size = local.size,
                        cornerRadius = CornerRadius(r, r),
                    )

                    // The picture of the element that opened the popup, scaled to the moving bounds
                    // and fading out while the surface fades in.
                    val source = entry.source
                    val picture = 1f - fill
                    if (source != null && source.attached && picture > 0.001f && source.size.width > 0 && source.size.height > 0) {
                        val k = local.width / source.size.width
                        val shown = Path().apply { addRoundRect(RoundRect(local, CornerRadius(r, r))) }
                        clipPath(shown) {
                            withTransform({
                                translate(local.left, local.top + (local.height - source.size.height * k) / 2f)
                                scale(k, k, Offset.Zero)
                            }) {
                                source.layer.alpha = picture
                                drawLayer(source.layer)
                            }
                        }
                    }

                    drawContent()

                    val half = hairline / 2f
                    drawRoundRect(
                        brush = border.brush,
                        topLeft = Offset(local.left + half, local.top + half),
                        size = Size(local.width - hairline, local.height - hairline),
                        cornerRadius = CornerRadius((r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f)),
                        alpha = (t * 2f).coerceIn(0f, 1f),
                        style = Stroke(width = hairline),
                    )
                }
                // Swallows taps on the popup itself, so they do not reach the scrim and close it.
                .pointerInput(Unit) { detectTapGestures { } },
            propagateMinConstraints = true,
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        val to = target()
                        if (to.width < 1f || to.height < 1f) {
                            alpha = 0f
                            return@graphicsLayer
                        }
                        val t = entry.progress.value
                        val start = startRect(entry.origin, to, touchHalf)
                        val moving = morphRect(start, to, t)
                        val local = Rect(moving.left - to.left, moving.top - to.top, moving.right - to.left, moving.bottom - to.top)
                        // Content keeps its final layout and is scaled to the width of the moving
                        // bounds (centered in their height), then cut to those bounds.
                        val s = (local.width / to.width).coerceAtLeast(0.01f)
                        val contentHeight = to.height * s
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = s
                        scaleY = s
                        translationX = local.left
                        translationY = local.top + (local.height - contentHeight) / 2f
                        alpha = smooth(0.10f, 0.55f, t)
                        val corner = morphCorner(start, endCorner, maxStartCorner, t) + backCorner * backAmount(entry)
                        shape = BandShape(
                            top = (contentHeight - local.height) / (2f * s),
                            bottom = (contentHeight + local.height) / (2f * s),
                            radius = corner / s,
                        )
                        clip = true
                    }
                    .padding(entry.padding),
                content = entry.content,
            )
        }
    }
}

// --- API for screens -----------------------------------------------------------------------------

/**
 * A popup with free content. It grows out of the element that opened it and closes back into it.
 * [onDismissRequest] is called for Back and for a tap outside; the caller then stops composing the
 * panel (flips its flag), and the panel plays its closing animation on its own.
 *
 * [anchored] places the panel next to the element it grew from (menus) instead of in the center.
 */
@Composable
fun PopupPanel(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchored: Boolean = false,
    corner: Dp = 36.dp,
    scrim: Float = 0.42f,
    blur: Dp = 16.dp,
    padding: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalPopupHost.current ?: return
    val density = LocalDensity.current
    val entry = remember {
        val origin = PopupOrigin.capture(with(density) { 28.dp.toPx() })
        PopupEntry(
            origin = origin,
            source = PopupOrigin.takeSource(),
            anchored = anchored,
            corner = corner,
            scrim = scrim,
            blur = blur,
            padding = padding,
        ).also {
            it.onDismiss = onDismissRequest
            it.modifier = modifier
            it.content = content
        }
    }
    SideEffect {
        entry.onDismiss = onDismissRequest
        entry.modifier = modifier
        entry.content = content
    }
    DisposableEffect(host, entry) {
        host.show(entry)
        onDispose { entry.leaving = true }
    }
}

/** A dialog with the same slots as AlertDialog, drawn as a popup. */
@Composable
fun PopupDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    PopupPanel(onDismissRequest = onDismissRequest) {
        if (title != null) {
            ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
            Spacer(Modifier.height(16.dp))
        }
        if (text != null) {
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        NudgeGroup {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

/** A menu that grows out of the button that opened it. Fill it with [PopupMenuItem]s. */
@Composable
fun PopupMenu(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    PopupPanel(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.widthIn(min = 200.dp, max = 280.dp),
        anchored = true,
        corner = 28.dp,
        scrim = 0.10f,
        blur = 0.dp,
        padding = 8.dp,
        content = content,
    )
}

@Composable
fun PopupMenuItem(text: String, onClick: () -> Unit, enabled: Boolean = true, danger: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source, 0.96f)
    val color = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        danger -> colors.error
        else -> colors.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .squish(press)
            .clip(press.pillShape())
            .clickable(
                enabled = enabled,
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = color)
    }
}

enum class DialogButtonKind { Primary, Tonal, Danger }

/** A pill button for popups: filled with the primary color, tonal, or red-tinted for destructive actions. */
@Composable
fun DialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    kind: DialogButtonKind = DialogButtonKind.Primary,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source, 0.95f)
    val buttonColors = when (kind) {
        DialogButtonKind.Primary -> ButtonDefaults.buttonColors()
        DialogButtonKind.Tonal -> ButtonDefaults.buttonColors(
            containerColor = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
        )
        DialogButtonKind.Danger -> ButtonDefaults.buttonColors(
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
        )
    }
    Button(
        onClick = onClick,
        modifier = modifier.pressScale(press),
        enabled = enabled,
        shape = press.pillShape(),
        colors = buttonColors,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
        interactionSource = source,
    ) {
        Text(text, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}
