package com.sxvuj.streaksaver.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sqrt

/*
 * The springs of the button motion, modelled on the buttons of the Android 17 quick settings.
 *
 * They are underdamped, so they overshoot a little, and they are interruptible: retargeting one in
 * flight keeps its velocity.
 *
 * These are separate from Motion (the rest of the app) on purpose: popups opening and closing keep
 * the motion they already have.
 *
 * All springs have a mass of 1, which is what Compose assumes.
 */

@Immutable
class Android17Motion(
    /** The phone has "Remove animations" on: no overshoot and no kicks. */
    val reduced: Boolean,
) {
    private fun damping(value: Float) = if (reduced) 1f else value

    /** How a button goes down: quick and without bounce, the way AZenith does it. */
    fun <T> pressIn(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(1f, PRESS_IN_STIFFNESS, visibilityThreshold)

    /** SPATIAL_TILE_BOUNCE: release, corner morph, icon pop and neighbour nudge. */
    fun <T> bounce(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(damping(BOUNCE_DAMPING), BOUNCE_STIFFNESS, visibilityThreshold)

    /** SPATIAL_CONTAINER: a popup that is being pushed away with the back gesture. */
    fun <T> container(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(damping(CONTAINER_DAMPING), CONTAINER_STIFFNESS, visibilityThreshold)

    /** Starting velocity that makes a resting bounce spring swing out to [peak] and come back. */
    fun bounceKick(peak: Float): Float =
        if (reduced) 0f else kickVelocity(peak, BOUNCE_STIFFNESS, BOUNCE_DAMPING)

    companion object {
        private const val BOUNCE_STIFFNESS = 420f
        private const val BOUNCE_DAMPING = 0.64f
        private const val CONTAINER_STIFFNESS = 310f
        private const val CONTAINER_DAMPING = 0.78f
        private const val PRESS_IN_STIFFNESS = 1500f

        fun from(context: Context): Android17Motion = Android17Motion(
            reduced = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f,
        )
    }
}

/**
 * The starting velocity v0 for which an underdamped spring that starts at rest on its target moves
 * [peak] away from it at most. With x(t) = v0 / wd * exp(-z w t) * sin(wd t) the first maximum is
 * at tan(wd t) = wd / (z w), where x = v0 / w * exp(-z w t).
 */
internal fun kickVelocity(peak: Float, stiffness: Float, dampingRatio: Float): Float {
    val natural = sqrt(stiffness)
    val damped = natural * sqrt(1f - dampingRatio * dampingRatio)
    val peakTime = atan2(damped, dampingRatio * natural) / damped
    return peak * natural / exp(-dampingRatio * natural * peakTime)
}
