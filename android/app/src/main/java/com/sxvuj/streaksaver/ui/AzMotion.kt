/*
 * Motion taken from the AZenith manager app (https://github.com/Liliya2727/AZenith),
 * Copyright 2026 Zexshia, licensed under the Apache License, Version 2.0. See
 * licenses/AZenith-Apache-2.0.txt. Adapted for Streak Saver RS: BlurCrossfadeText, the icon swap,
 * the tab switch, the push and pop screen transitions and the slow expand spring keep AZenith's
 * numbers.
 */
package com.sxvuj.streaksaver.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment

private const val BLUR_CROSSFADE_MS = 600

/**
 * Text that changes through a short blur: the old string blurs away while it fades out and the new
 * one comes into focus. The first text on screen is sharp at once. Before Android 12 there is no
 * blur and this is a plain crossfade.
 */
@Composable
fun BlurCrossfadeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    blurRadius: Dp = 6.dp,
    durationMillis: Int = BLUR_CROSSFADE_MS,
    contentAlignment: Alignment = Alignment.TopStart,
) {
    val first = remember { mutableStateOf(true) }
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        contentAlignment = contentAlignment,
        transitionSpec = {
            fadeIn(tween(durationMillis)) togetherWith fadeOut(tween(durationMillis)) using
                SizeTransform(clip = false) { _, _ -> tween<IntSize>(durationMillis) }
        },
        label = "blurCrossfade",
    ) { shown ->
        val arriving = transition.targetState != EnterExitState.PostExit
        val blur = remember {
            Animatable(
                initialValue = if (arriving && !first.value) blurRadius else 0.dp,
                typeConverter = Dp.VectorConverter,
            )
        }
        LaunchedEffect(arriving) {
            if (first.value) {
                first.value = false
                return@LaunchedEffect
            }
            blur.animateTo(if (arriving) 0.dp else blurRadius, tween(durationMillis))
        }
        Text(
            shown,
            modifier = Modifier.blur(blur.value, BlurredEdgeTreatment.Unbounded),
            color = color,
            style = style,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
        )
    }
}

/** An icon changing into another: the new one pops up from 70 percent, the old one swells away. */
fun iconSwap(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(260)) +
        scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), initialScale = 0.7f),
    initialContentExit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 1.25f),
    sizeTransform = SizeTransform(clip = false),
)

/** The slow, slightly springy motion AZenith uses for cards that expand and lists that reorder. */
val AzExpandSize = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow, IntSize.VisibilityThreshold)
val AzPlacement = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow, IntOffset.VisibilityThreshold)

fun <T> azChevron() = spring<T>(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)

private val AzEmphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val AzDecelerate = CubicBezierEasing(0.2f, 0.85f, 0.7f, 1f)
private val AzAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private const val TAB_MS = 320
private const val PAGE_MS = 450

/** Switching tabs from the bottom bar: the old page sinks back to 95 percent while the new one rises. */
fun tabSwitch(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(TAB_MS, easing = AzEmphasized)) +
        scaleIn(tween(TAB_MS, easing = AzEmphasized), initialScale = 0.95f),
    initialContentExit = fadeOut(tween(TAB_MS, easing = AzEmphasized)) +
        scaleOut(tween(TAB_MS, easing = AzEmphasized), targetScale = 0.95f),
    sizeTransform = SizeTransform(clip = false),
)

/** Going one screen deeper, and coming back. */
fun pageTransition(forward: Boolean): ContentTransform = if (forward) {
    (
        slideInHorizontally(tween(PAGE_MS, easing = AzDecelerate)) { it / 2 } +
            scaleIn(tween(PAGE_MS, easing = AzDecelerate), initialScale = 0.92f) +
            fadeIn(tween(PAGE_MS, easing = AzAccelerate))
        ) togetherWith (
        slideOutHorizontally(tween(PAGE_MS, easing = AzAccelerate)) { -it / 4 } +
            fadeOut(tween(PAGE_MS / 2, easing = AzAccelerate))
        )
} else {
    (
        slideInHorizontally(tween(PAGE_MS, easing = AzDecelerate)) { -it / 4 } +
            scaleIn(tween(PAGE_MS, easing = AzDecelerate), initialScale = 0.95f) +
            fadeIn(tween(PAGE_MS / 2, easing = AzDecelerate))
        ) togetherWith (
        slideOutHorizontally(tween(PAGE_MS, easing = AzAccelerate)) { it / 2 } +
            scaleOut(tween(PAGE_MS, easing = AzAccelerate), targetScale = 0.92f) +
            fadeOut(tween(PAGE_MS / 2, easing = AzAccelerate))
        )
}
