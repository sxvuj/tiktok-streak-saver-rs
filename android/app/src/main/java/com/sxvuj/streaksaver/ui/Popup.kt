package com.sxvuj.streaksaver.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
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
 * screens. That is what makes the animation of the Android 16 quick settings possible. The panel
 * grows out of the element that was tapped (a container transform): a rounded glass surface expands
 * from that element's bounds to the popup's own bounds while the tile color turns into glass, the
 * scrim fades in, and the content fades in once the surface is mostly open. Closing plays the same
 * thing backwards, into the element it came from.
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
    val padding: Dp,
) {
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
}

val LocalPopupHost = staticCompositionLocalOf<PopupHost?> { null }

/** Draws the popups of [host]. Put it above everything else at the app root. */
@Composable
fun PopupLayers(host: PopupHost) {
    for (entry in host.entries) {
        key(entry) { PopupLayer(host, entry) }
    }
}

private class RevealShape(private val rect: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = radius.coerceAtMost(minOf(rect.width, rect.height) / 2f).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(rect, CornerRadius(r, r)))
    }
}

private fun Rect.scaled(factor: Float): Rect {
    val halfW = width * factor / 2f
    val halfH = height * factor / 2f
    return Rect(center.x - halfW, center.y - halfH, center.x + halfW, center.y + halfH)
}

/** Corner radius of the element a popup grows from. */
private val OriginCorner = 28.dp

@Composable
private fun PopupLayer(host: PopupHost, entry: PopupEntry) {
    val colors = MaterialTheme.colorScheme
    val backdrop = LocalGlassBackdrop.current
    val dark = isDarkSurface()
    val border = glassBorder()
    val blurPx = with(LocalDensity.current) { 24.dp.toPx() }
    val progress = remember { Animatable(0f) }
    var target by remember { mutableStateOf(Rect.Zero) }
    var ready by remember { mutableStateOf(false) }
    val blurred = backdrop != null && blurSupported

    val seed = colors.primaryContainer
    // Frosted, not clear: the tint is nearly opaque, so the blur only shows as a soft wash and text
    // reads well even on phones without blur support.
    val glass = colors.surfaceContainerHigh.copy(alpha = if (dark) 0.94f else 0.96f)
    val solid = colors.surfaceContainerHigh

    fun rectAt(t: Float): Rect {
        val to = target
        val from = entry.origin ?: to.scaled(0.55f)
        return Rect(
            lerp(from.left, to.left, t),
            lerp(from.top, to.top, t),
            lerp(from.right, to.right, t),
            lerp(from.bottom, to.bottom, t),
        )
    }

    LaunchedEffect(ready, entry.leaving) {
        when {
            entry.leaving && !ready -> host.remove(entry)
            entry.leaving -> {
                progress.animateTo(0f, tween(durationMillis = 230, easing = Motion.EmphasizedAccelerate))
                host.remove(entry)
            }
            ready -> progress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f))
        }
    }

    BackHandler(enabled = !entry.leaving) { entry.onDismiss() }

    Box(Modifier.fillMaxSize()) {
        // The dimming scrim. A tap outside the popup closes it, like a dialog.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = (progress.value * entry.scrim).coerceIn(0f, entry.scrim)
                    drawRect(Color.Black.copy(alpha = alpha))
                }
                .pointerInput(entry) {
                    detectTapGestures { if (!entry.leaving) entry.onDismiss() }
                },
        )

        // The glass surface: a screen-sized layer clipped to the growing rounded rectangle.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = progress.value
                    clip = true
                    alpha = if (ready) 1f else 0f
                    shape = RevealShape(
                        rectAt(t),
                        lerp(OriginCorner.toPx(), entry.corner.toPx(), t.coerceIn(0f, 1f)),
                    )
                },
        ) {
            if (blurred && backdrop != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp) }
                        .drawBehind { drawLayer(backdrop.layer) },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // The surface starts as the color of a tile and turns into glass while it grows.
                        val mix = (progress.value / 0.45f).coerceIn(0f, 1f)
                        val end = if (blurred) glass else solid
                        drawRect(androidx.compose.ui.graphics.lerp(seed, end, mix))
                    },
            )
        }

        // Its light edge.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    if (!ready) return@drawBehind
                    val t = progress.value
                    val r = rectAt(t)
                    val radius = lerp(OriginCorner.toPx(), entry.corner.toPx(), t.coerceIn(0f, 1f))
                        .coerceAtMost(minOf(r.width, r.height) / 2f)
                        .coerceAtLeast(0f)
                    drawRoundRect(
                        brush = border.brush,
                        topLeft = Offset(r.left, r.top),
                        size = Size(r.width, r.height),
                        cornerRadius = CornerRadius(radius, radius),
                        alpha = (t * 2f).coerceIn(0f, 1f),
                        style = Stroke(width = border.width.toPx()),
                    )
                },
        )

        // The content sits at its final place from the start; it fades in as the surface opens.
        val body: @Composable (Modifier) -> Unit = { bodyModifier ->
            PopupBody(
                entry = entry,
                modifier = bodyModifier,
                progress = { progress.value },
                rectAt = ::rectAt,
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
                val anchorTop = from?.top?.toInt() ?: (constraints.maxHeight / 2 - placeable.height / 2)
                val x = (anchorRight - placeable.width).coerceIn(margin, maxOf(margin, constraints.maxWidth - placeable.width - margin))
                val y = anchorTop.coerceIn(top, maxOf(top, constraints.maxHeight - placeable.height - bottom))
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

@Composable
private fun PopupBody(
    entry: PopupEntry,
    modifier: Modifier,
    progress: () -> Float,
    rectAt: (Float) -> Rect,
    target: () -> Rect,
    onBounds: (Rect) -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            entry.modifier
                .then(modifier)
                .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                .graphicsLayer {
                    val t = progress()
                    alpha = ((t - 0.30f) / 0.50f).coerceIn(0f, 1f)
                    val to = target()
                    clip = true
                    shape = RevealShape(
                        rectAt(t).translate(-to.left, -to.top),
                        lerp(OriginCorner.toPx(), entry.corner.toPx(), t.coerceIn(0f, 1f)),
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
    scrim: Float = 0.40f,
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
