package com.sxvuj.streaksaver.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/*
 * Popups.
 *
 * Every popup in the app (dialogs, menus, the live log) is a PopupPanel. A panel does not open a
 * system window: it hands its content to the PopupHost at the app root, which draws it above the
 * screens. That is what makes the animation of the Android 16 quick settings and of AZenith
 * possible: a container transform out of the element that was tapped.
 *
 * The popup is one thing, surface and content together. It starts as a smaller copy of itself
 * sitting on the tapped element and grows to its own place on a spring, content scaling with it
 * (never a surface growing under text that already has its final size). It fades in over the
 * first third, so the tapped tile seems to turn into the popup, and closing plays the same thing
 * backwards into the tile. While it opens, the page behind it dims and blurs.
 *
 * Which element was tapped is tracked by PopupOrigin. Buttons and rows mark themselves with
 * Modifier.popupSource(); a popup that was not opened by such an element grows out of the last
 * touch point, and one opened without a recent touch grows out of its own center.
 */

// --- Where a popup grows from --------------------------------------------------------------------

object PopupOrigin {
    internal var touch: Offset? = null
    internal var bounds: Rect? = null
    internal var stampMs: Long = 0L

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
                    PopupOrigin.stampMs = SystemClock.uptimeMillis()
                }
            }
        }
    }
}

private class CoordinatesHolder {
    var coordinates: LayoutCoordinates? = null
}

/** Marks an element that can open a popup: the popup then grows out of exactly this element. */
fun Modifier.popupSource(): Modifier = composed {
    val holder = remember { CoordinatesHolder() }
    Modifier
        .onGloballyPositioned { holder.coordinates = it }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press) {
                        val coordinates = holder.coordinates
                        if (coordinates != null && coordinates.isAttached) {
                            PopupOrigin.bounds = coordinates.boundsInRoot()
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
    val anchored: Boolean,
    val corner: Dp,
    val scrim: Float,
    /** How far the page behind is blurred while this popup is fully open. */
    val blur: Dp,
    val padding: Dp,
) {
    /** 0 is closed (the tapped element), 1 is open. Springs a little past 1 when opening. */
    val progress = Animatable(0f)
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
        entries.remove(entry)
    }

    /** How far the page behind the popups is blurred right now, in pixels. Read in the draw phase. */
    internal fun pageBlurPx(density: Density): Float {
        var best = 0f
        for (entry in entries) {
            val reach = (entry.progress.value / 0.6f).coerceIn(0f, 1f)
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

/** A rounded rectangle the size of the layer it clips, with a radius that can change every frame. */
private class CornerShape(private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = radius.coerceAtMost(minOf(size.width, size.height) / 2f).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
    }
}

/**
 * How big the popup is when it starts, as a share of its final size. This is the value AZenith
 * uses (Apache 2.0, see the README credits): the popup begins as a small copy of itself on top of
 * the tapped element and scales up around that point, instead of sliding or bouncing in.
 */
private const val OPEN_START_SCALE = 0.1f

/** Opening takes 300 ms on the emphasized decelerate curve, closing 200 ms on the accelerate one. */
private const val OPEN_MS = 300
private const val CLOSE_MS = 200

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

    LaunchedEffect(ready, entry.leaving) {
        when {
            entry.leaving && !ready -> host.remove(entry)
            entry.leaving -> {
                progress.animateTo(0f, tween(durationMillis = CLOSE_MS, easing = Motion.EmphasizedAccelerate))
                host.remove(entry)
            }
            ready -> progress.animateTo(1f, tween(durationMillis = OPEN_MS, easing = Motion.EmphasizedDecelerate))
        }
    }

    BackHandler(enabled = !entry.leaving) { entry.onDismiss() }

    Box(Modifier.fillMaxSize()) {
        // The dimming scrim comes up fast, before the popup is half open, like AZenith's. A tap
        // outside the popup closes it, like a dialog.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val reach = (progress.value / 0.5f).coerceIn(0f, 1f)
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
 * The popup itself: surface and content as one layer that already sits in its final place. It is
 * scaled up from [OPEN_START_SCALE] around the point that was tapped, with the content scaling with
 * it, and fades in over the first part of the motion. It never slides and never overshoots, so the
 * result is the same calm "grow out of the button" motion AZenith has.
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
    val lift = with(density) { 18.dp.toPx() }
    val hairline = with(density) { border.width.toPx() }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            entry.modifier
                .then(modifier)
                .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                .graphicsLayer {
                    val t = entry.progress.value
                    val to = target()
                    val from = entry.origin
                    val s = lerp(OPEN_START_SCALE, 1f, t)
                    scaleX = s
                    scaleY = s
                    // The pivot is the tapped element's center, in the popup's own 0..1 space.
                    transformOrigin = if (from != null && to.width > 1f && to.height > 1f) {
                        TransformOrigin(
                            ((from.center.x - to.left) / to.width).coerceIn(-2f, 3f),
                            ((from.center.y - to.top) / to.height).coerceIn(-2f, 3f),
                        )
                    } else {
                        TransformOrigin.Center
                    }
                    alpha = (t / 0.45f).coerceIn(0f, 1f)
                    shadowElevation = lift * alpha
                    shape = CornerShape(endCorner)
                    clip = true
                }
                .drawWithContent {
                    val t = entry.progress.value
                    drawRect(surface)
                    drawContent()
                    val r = endCorner.coerceAtMost(minOf(size.width, size.height) / 2f)
                    val half = hairline / 2f
                    drawRoundRect(
                        brush = border.brush,
                        topLeft = Offset(half, half),
                        size = Size(size.width - hairline, size.height - hairline),
                        cornerRadius = CornerRadius(r, r),
                        alpha = (t * 2f).coerceIn(0f, 1f),
                        style = Stroke(width = hairline),
                    )
                }
                // Swallows taps on the popup itself, so they do not reach the scrim and close it.
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(entry.padding),
            content = entry.content,
        )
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
        PopupEntry(
            origin = PopupOrigin.capture(with(density) { 28.dp.toPx() }),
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
    val color = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        danger -> colors.error
        else -> colors.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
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
        modifier = modifier.pressScale(source),
        enabled = enabled,
        shape = CircleShape,
        colors = buttonColors,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
        interactionSource = source,
    ) {
        Text(text, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}
