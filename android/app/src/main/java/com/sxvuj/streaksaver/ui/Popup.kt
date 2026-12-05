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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp as blend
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
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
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
 *  - An element that can open a popup marks itself with Modifier.popupSource(). It draws itself
 *    through a GraphicsLayer, so the popup has a live picture of it, and it is not shown while its
 *    popup stands in for it.
 *  - The popup starts exactly as that element (same bounds, corner radius, color and picture) and
 *    its bounds move to the popup's own place on a slow, critically damped spring (stiffness 400,
 *    no bounce). Along the way the element's color turns into the popup surface, its picture fades
 *    out and the popup content fades in. The content is laid out once at its final size and scaled
 *    to the width of the moving bounds, so text never re-wraps while it moves.
 *  - Closing plays the same motion backwards, ends exactly on the element (wherever it is by
 *    then), and only then is the element shown again.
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

    /** A popup item is about to open another popup: that one belongs to the same element. */
    internal fun handOver(to: PopupSource?) {
        if (to == null || !to.attached) return
        source = to
        bounds = to.bounds
        stampMs = SystemClock.uptimeMillis()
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
        var down = Offset.Zero
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) {
                val change = event.changes.firstOrNull()
                if (change != null) {
                    down = change.position
                    PopupOrigin.touch = change.position
                    PopupOrigin.bounds = null
                    PopupOrigin.source = null
                    PopupOrigin.stampMs = SystemClock.uptimeMillis()
                }
            }
            if (event.type == PointerEventType.Release) {
                val up = event.changes.firstOrNull() ?: continue
                // A popup opens when the finger lifts, so a long hold still counts as just touched.
                // A drag does not: a popup that appears after a scroll belongs to nothing there.
                val tapped = (up.position - down).getDistance() <= viewConfiguration.touchSlop
                PopupOrigin.stampMs = if (tapped) SystemClock.uptimeMillis() else 0L
            }
        }
    }
}

private class CoordinatesHolder {
    var coordinates: LayoutCoordinates? = null
}

/** What a marked element keeps so a popup can be it: a picture of it, and where and what it is. */
@Stable
internal class PopupSource(val layer: GraphicsLayer) {
    /** How many popups are standing in for this element right now. */
    private var holders by mutableIntStateOf(0)

    /** True while a popup stands in for the element: the element is not drawn, the popup is it. */
    val hidden: Boolean get() = holders > 0

    var attached = false
    var size = IntSize.Zero

    /** Where the element is now, in root coordinates, so a popup closes into it even if it moved. */
    var bounds by mutableStateOf(Rect.Zero)

    /** True only while the element's own draw is recording its picture into [layer]. */
    var recording = false

    /** Bumped when the picture was lost, so the element draws and records it again. */
    var redraw by mutableIntStateOf(0)

    /** The element's own corner radius (anything over half its height means a pill) and fill. */
    var corner: Dp = 100.dp
    var color: Color = Color.Unspecified

    fun hold() {
        holders++
    }

    fun release() {
        if (holders > 0) holders--
    }

    fun reset() {
        holders = 0
    }
}

private fun LayoutCoordinates.rectInRoot(): Rect = Rect(positionInRoot(), size.toSize())

/**
 * Marks an element that can open a popup: the element then turns into the popup and, on close, the
 * popup turns back into it. The element draws as usual, except that it is not shown while a popup
 * stands in for it.
 *
 * [corner] is the element's corner radius (leave it for pills and circles) and [color] its own fill.
 * Leave [color] unset for a row that has no background of its own.
 */
fun Modifier.popupSource(corner: Dp = 100.dp, color: Color = Color.Unspecified): Modifier = composed {
    val holder = remember { CoordinatesHolder() }
    val layer = rememberGraphicsLayer()
    val source = remember(layer) { PopupSource(layer) }
    source.corner = corner
    source.color = color
    DisposableEffect(source) {
        source.attached = true
        onDispose {
            source.attached = false
            source.reset()
        }
    }
    Modifier
        .onGloballyPositioned {
            holder.coordinates = it
            source.bounds = it.rectInRoot()
        }
        .drawWithContent {
            val own = IntSize(size.width.toInt(), size.height.toInt())
            source.size = own
            if (own.width <= 0 || own.height <= 0) {
                drawContent()
                return@drawWithContent
            }
            // Read here so that losing the picture (see below) runs this draw again.
            source.redraw
            // This is record() of the draw scope, which points the scope's canvas at the layer while
            // the block runs. GraphicsLayer's own record(density, ...) does not: drawContent() would
            // go straight to the screen, leaving the element visible under its popup and the
            // popup with an empty picture of it.
            source.recording = true
            try {
                layer.record(size = own) {
                    // Compose keeps this block and runs it again when Android has thrown the picture
                    // away. That happens while some other node is drawing (the popup), and
                    // drawContent() would then record that node as the element's picture. So record
                    // nothing then, and ask the element to draw itself again.
                    if (source.recording) {
                        this@drawWithContent.drawContent()
                    } else {
                        source.redraw++
                    }
                }
            } finally {
                source.recording = false
            }
            if (source.hidden) {
                // Nothing is shown, but the layer stays referenced: Android throws away the picture
                // of a layer that nothing on screen draws, and the popup needs it again to close.
                clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
            } else {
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
                            source.bounds = coordinates.rectInRoot()
                            PopupOrigin.bounds = source.bounds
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

    /** A newer popup stands in for the same element (a menu that opened a dialog): it draws it. */
    var replaced by mutableStateOf(false)

    private var holding = false

    /** The element this popup stands in for, if it is still on screen. */
    fun element(): PopupSource? = source?.takeIf { it.attached }

    /** Where the popup comes from and goes back to: the element as it is now, else the old spot. */
    fun from(): Rect? = element()?.bounds?.takeIf { it.width > 0f && it.height > 0f } ?: origin

    fun standIn() {
        val element = element() ?: return
        if (!holding) {
            holding = true
            element.hold()
        }
    }

    fun stepAside() {
        if (holding) {
            holding = false
            source?.release()
        }
    }
}

/** Inside a popup: the element that popup stands in for. */
private val LocalPopupElement = compositionLocalOf<PopupSource?> { null }

/** Holds the popups that are open or on their way out. Provided by the app root. */
@Stable
class PopupHost {
    internal val entries = mutableStateListOf<PopupEntry>()

    internal fun show(entry: PopupEntry) {
        if (entry in entries) return
        if (entry.source != null) entries.forEach { if (it.source === entry.source) it.replaced = true }
        entries.add(entry)
    }

    internal fun remove(entry: PopupEntry) {
        entry.stepAside()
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

/** How far the element's picture has turned into the popup's content, 0..1, at progress [t]. */
private fun dissolve(t: Float): Float = smooth(0.08f, 0.55f, t)

/** An element's picture grows with the popup, but a small icon button is not blown up past this. */
private const val PICTURE_MAX_SCALE = 2.5f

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
        if (ready) entry.standIn()
    }
    DisposableEffect(entry) {
        onDispose { entry.stepAside() }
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
                // The button turns into the menu, so the menu takes its place: top corners shared,
                // or bottom corners when there is no room to grow downwards.
                val maxY = maxOf(top, constraints.maxHeight - placeable.height - bottom)
                val y = if (from == null) {
                    (constraints.maxHeight / 2 - placeable.height / 2).coerceIn(top, maxY)
                } else {
                    val downwards = from.top.toInt()
                    val upwards = from.bottom.toInt() - placeable.height
                    if (downwards <= maxY) downwards.coerceAtLeast(top) else upwards.coerceIn(top, maxY)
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

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        LocalPopupElement provides entry.source,
    ) {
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
                    val element = entry.element()
                    val start = startRect(entry.from(), to, touchHalf)
                    val moving = morphRect(start, to, t)
                    // Everything below is drawn in this box's own coordinates.
                    val local = Rect(moving.left - to.left, moving.top - to.top, moving.right - to.left, moving.bottom - to.top)
                    val startCorner = element?.corner?.toPx() ?: maxStartCorner
                    val r = (morphCorner(start, endCorner, startCorner, t) + backCorner * backAmount(entry))
                        .coerceAtMost(minOf(local.width, local.height) / 2f)
                        .coerceAtLeast(0f)
                    val rise = smooth(0f, 0.4f, t)
                    // An element with its own color turns that color into the popup surface and is
                    // solid all the way. For a bare row the surface comes up underneath it.
                    val own = element?.color ?: Color.Unspecified
                    val body = if (own.isSpecified) {
                        blend(own, surface, smooth(0f, 0.5f, t))
                    } else {
                        surface.copy(alpha = surface.alpha * rise)
                    }

                    // A soft shadow, grown from the same bounds as the surface.
                    for (i in 1..4) {
                        val g = shadowStep * i
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.04f * rise),
                            topLeft = Offset(local.left - g, local.top - g + shadowDrop),
                            size = Size(local.width + 2f * g, local.height + 2f * g),
                            cornerRadius = CornerRadius(r + g, r + g),
                        )
                    }
                    drawRoundRect(
                        color = body,
                        topLeft = local.topLeft,
                        size = local.size,
                        cornerRadius = CornerRadius(r, r),
                    )

                    // The picture of the element itself, scaled to the moving bounds. It is what the
                    // popup looks like at the start and the end, and cross-fades with the content,
                    // so the shape is never blank on the way.
                    val picture = 1f - dissolve(t)
                    if (element != null && !entry.replaced && picture > 0.001f && element.size.width > 0 && element.size.height > 0) {
                        val k = (local.width / element.size.width).coerceAtMost(PICTURE_MAX_SCALE)
                        val shown = Path().apply { addRoundRect(RoundRect(local, CornerRadius(r, r))) }
                        clipPath(shown) {
                            withTransform({
                                translate(
                                    local.left + (local.width - element.size.width * k) / 2f,
                                    local.top + (local.height - element.size.height * k) / 2f,
                                )
                                scale(k, k, Offset.Zero)
                            }) {
                                element.layer.alpha = picture
                                drawLayer(element.layer)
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
                        val start = startRect(entry.from(), to, touchHalf)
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
                        alpha = dissolve(t)
                        val startCorner = entry.element()?.corner?.toPx() ?: maxStartCorner
                        val corner = morphCorner(start, endCorner, startCorner, t) + backCorner * backAmount(entry)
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
    val opener = LocalPopupElement.current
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
                onClick = {
                    // Whatever this item opens belongs to the button the menu grew from.
                    PopupOrigin.handOver(opener)
                    onClick()
                },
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
