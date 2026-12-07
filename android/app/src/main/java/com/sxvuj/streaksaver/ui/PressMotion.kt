package com.sxvuj.streaksaver.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

/*
 * The press motion every clickable thing in the app shares.
 *
 *  - Down: quick, no bounce (AZenith's springPressBounce).
 *  - Up: the Android 17 SPATIAL_TILE_BOUNCE spring, so it overshoots a little and settles.
 *  - Buttons that toggle are pills while off and squircles while on, and icons pop when they flip.
 *  - A tap that is over before the element had time to go down still dips and bounces.
 *  - A short haptic tick when the tap lands (AZenith's tapHaptic). Android's own
 *    "touch feedback" setting turns it off.
 *  - Pill buttons soften toward a squircle while held.
 *  - Inside a NudgeGroup, the neighbours in the same row lean away from the pressed one.
 */

/** One press driver. Everything that reacts to a press is derived from [value], so it stays in step. */
@Stable
class PressState internal constructor(internal val depth: Float) {
    internal val scale = Animatable(1f, 0.001f)

    /** The scale to draw with. */
    val value: Float get() = scale.value

    /** 0 at rest, 1 fully pressed, a little below 0 while it bounces back past rest. */
    val amount: Float get() = (1f - scale.value) / (1f - depth).coerceAtLeast(0.001f)
}

/** A tap shorter than this never got to show the press, so the release adds the dip itself. */
private const val QUICK_TAP_MS = 110L

/** Follows the presses of [source]. [depth] is the scale when fully pressed. */
@Composable
fun rememberPress(source: InteractionSource, depth: Float = 0.96f): PressState {
    val state = remember(depth) { PressState(depth) }
    val view = LocalView.current
    val context = LocalContext.current
    LaunchedEffect(source, state) {
        val scope = this
        var pressedAt = 0L
        source.interactions.collect { interaction ->
            val motion = Android17Motion.from(context)
            when (interaction) {
                is PressInteraction.Press -> {
                    pressedAt = SystemClock.uptimeMillis()
                    scope.launch { state.scale.animateTo(depth, motion.pressIn(0.001f)) }
                }

                is PressInteraction.Release -> {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    val quick = SystemClock.uptimeMillis() - pressedAt < QUICK_TAP_MS
                    scope.launch {
                        if (quick) {
                            state.scale.animateTo(1f, motion.bounce(0.001f), initialVelocity = -motion.bounceKick(1f - depth))
                        } else {
                            state.scale.animateTo(1f, motion.bounce(0.001f))
                        }
                    }
                }

                is PressInteraction.Cancel -> scope.launch { state.scale.animateTo(1f, motion.bounce(0.001f)) }
            }
        }
    }
    return state
}

/** Scales with the press, without telling the neighbours. */
fun Modifier.squish(press: PressState): Modifier = graphicsLayer {
    scaleX = press.value
    scaleY = press.value
}

/** Scales with the press and, inside a [NudgeGroup], pushes the neighbours in the row. */
fun Modifier.pressScale(press: PressState): Modifier = nudgeable { press.amount }.squish(press)

/**
 * The press feedback of a clickable element: pass the same interaction source that the clickable or
 * button uses.
 */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.96f): Modifier = composed {
    Modifier.pressScale(rememberPress(interactionSource, pressedScale))
}

/**
 * A rounded rectangle whose corner size (a percent of the shorter side, 50 is a pill) is read from
 * [percent] every time the outline is made. The read happens while the element is drawn, not while it
 * is composed, so a press or a bounce moves the corners without recomposing the button. A shape that
 * was rebuilt from state during composition recomposed the whole button (label, ripple and all) on
 * every frame of every tap, which is what made the buttons lag.
 */
private class MorphingPillShape(private val percent: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = size.minDimension * percent().coerceIn(0f, 50f) / 100f
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius, radius)))
    }
}

/** A pill that softens toward a squircle while pressed. */
@Composable
fun PressState.pillShape(pressedPercent: Int = 28): Shape =
    remember(this, pressedPercent) {
        MorphingPillShape { 50f - (50f - pressedPercent) * amount.coerceIn(0f, 1f) }
    }

// --- Toggles -------------------------------------------------------------------------------------

/** How far holding a toggle moves its corners toward the shape of the other state. */
private const val PRESS_SOFTEN = 0.35f

/**
 * 0 while off, 1 while on, moving on the bounce spring (so a little past either end as it lands),
 * and leaning toward the other state while held. Read it in a draw or layer block, or through
 * derivedStateOf.
 */
@Composable
fun PressState.rememberToggleAmount(on: Boolean): () -> Float {
    val context = LocalContext.current
    val morph = remember { Animatable(if (on) 1f else 0f, 0.001f) }
    LaunchedEffect(on) { morph.animateTo(if (on) 1f else 0f, Android17Motion.from(context).bounce(0.001f)) }
    return remember(this, morph) {
        { morph.value + amount.coerceIn(0f, 1f) * PRESS_SOFTEN * (1f - 2f * morph.value) }
    }
}

/** The shape of a button that toggles: a pill while off, a squircle while on. */
@Composable
fun PressState.toggleShape(on: Boolean, onPercent: Int = 28): Shape {
    val toggled = rememberToggleAmount(on)
    return remember(toggled, onPercent) {
        MorphingPillShape { 50f - (50f - onPercent) * toggled() }
    }
}

/** The icon pop: swells to 114 percent and settles back each time [key] changes. */
fun Modifier.popOnChange(key: Any?): Modifier = composed {
    val context = LocalContext.current
    val scale = remember { Animatable(1f, 0.001f) }
    val last = remember { arrayOf(key) }
    LaunchedEffect(key) {
        // Nothing pops when it first appears, only when it changes.
        if (last[0] == key) return@LaunchedEffect
        last[0] = key
        val motion = Android17Motion.from(context)
        scale.animateTo(1f, motion.bounce(0.001f), initialVelocity = motion.bounceKick(POP))
    }
    Modifier.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

private const val POP = 0.14f

// --- Neighbour nudge -----------------------------------------------------------------------------

private val NUDGE = 2.5.dp

internal class NudgeMember(val amount: () -> Float) {
    var bounds by mutableStateOf(Rect.Zero)
}

@Stable
class NudgeState {
    internal val members = mutableStateListOf<NudgeMember>()

    /** How far [me] is pushed, in nudge units: positive is to the right. */
    internal fun pushOn(me: NudgeMember): Float {
        var push = 0f
        val mine = me.bounds
        for (other in members) {
            if (other === me) continue
            val theirs = other.bounds
            val sameRow = abs(mine.center.y - theirs.center.y) < mine.height / 2f
            val dx = mine.center.x - theirs.center.x
            if (sameRow && abs(dx) > 1f) push += sign(dx) * other.amount().coerceIn(-0.5f, 1f)
        }
        return push.coerceIn(-1.5f, 1.5f)
    }
}

val LocalNudgeGroup = compositionLocalOf<NudgeState?> { null }

/** Elements with a press inside [content] that share a row nudge each other when pressed. */
@Composable
fun NudgeGroup(content: @Composable () -> Unit) {
    val state = remember { NudgeState() }
    CompositionLocalProvider(LocalNudgeGroup provides state, content = content)
}

/** Takes part in the surrounding [NudgeGroup]. [amount] is how pressed this element is. */
fun Modifier.nudgeable(amount: () -> Float): Modifier = composed {
    val group = LocalNudgeGroup.current
    if (group == null) {
        Modifier
    } else {
        val latest by rememberUpdatedState(amount)
        val member = remember { NudgeMember { latest() } }
        DisposableEffect(group, member) {
            group.members.add(member)
            onDispose { group.members.remove(member) }
        }
        Modifier
            .onGloballyPositioned { member.bounds = it.boundsInRoot() }
            .graphicsLayer { translationX = group.pushOn(member) * NUDGE.toPx() }
    }
}
