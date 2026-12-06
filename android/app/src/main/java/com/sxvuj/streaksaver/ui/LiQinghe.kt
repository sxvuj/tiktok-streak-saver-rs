package com.sxvuj.streaksaver.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sxvuj.streaksaver.R

/*
 * The layout language of the Li Qinghe module (an AxManager WebUI), on top of the Fitbit look this
 * app already has. What is taken from it:
 *
 *  - a small scalloped avatar above every screen title,
 *  - a section label that is a small tonal pill sitting above its card, not a title inside it,
 *  - rows that start with a rounded-square icon tile,
 *  - cards that collapse behind a chevron, with small label-and-value tiles inside,
 *  - filter chips that are round icons and open into a labeled pill when selected.
 *
 * What stays Fitbit: the gauge, the heavy rounded type, and colors from the theme, so Monet and the
 * accent palettes still apply everywhere. Nothing here has a color of its own.
 */

/** The scalloped badge above a screen title: the app's bolt on a Fitbit-style achievement shape. */
@Composable
fun AppBadge(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .size(size)
            .clip(ScallopShape(lobes = 10, depth = 0.06f))
            .background(colors.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_stat_streak),
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}

/** A small tonal pill that names the card under it ("Automation", "Reliability"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/** A rounded-square tile with an icon in it, colored by [tone] like every other tappable thing. */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Secondary,
    size: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(16.dp),
) {
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(toneContainer(tone)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = toneContent(tone), modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * A card that opens and closes behind a chevron, like "Device Info" in Li Qinghe. The header is an
 * icon tile and a title; the body is whatever [content] puts in the card.
 */
@Composable
fun CollapsibleCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Primary,
    startExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(startExpanded) }
    val source = remember { MutableInteractionSource() }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, azChevron(), label = "collapseChevron")
    SectionCard(modifier = modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .bleedX(RowBleed)
                .pressScale(source, 0.98f)
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = source,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) { expanded = !expanded }
                .padding(horizontal = RowBleed, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(icon, tone = tone, size = 44.dp)
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(AzExpandSize, expandFrom = Alignment.Top) + fadeIn(tween(220, delayMillis = 60)),
            exit = shrinkVertically(AzExpandSize, shrinkTowards = Alignment.Top) + fadeOut(tween(90)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

/** A small tile with a muted label, a bold value and an optional muted line under it. */
@Composable
fun InfoTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        BlurCrossfadeText(value, style = MaterialTheme.typography.titleMedium)
        if (detail != null) {
            BlurCrossfadeText(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** One option of [ExpandingChips]. */
class ChipOption(val label: String, val icon: ImageVector)

/**
 * A row of filter chips. Every chip is a round icon; the selected one opens into a pill that also
 * shows its name, the way the filters in Li Qinghe's Apps screen do.
 */
@Composable
fun ExpandingChips(
    options: List<ChipOption>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    NudgeGroup {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, option ->
                ExpandingChip(option, on = index == selected, onClick = { onSelect(index) })
            }
        }
    }
}

@Composable
private fun ExpandingChip(option: ChipOption, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source, 0.94f)
    val container by animateColorAsState(
        if (on) colors.primaryContainer else colors.surfaceContainerHigh,
        Motion.defaultEffects(),
        label = "chipContainer",
    )
    val content by animateColorAsState(
        if (on) colors.onPrimaryContainer else colors.onSurfaceVariant,
        Motion.defaultEffects(),
        label = "chipContent",
    )
    Row(
        Modifier
            .pressScale(press)
            .height(48.dp)
            .defaultMinSize(minWidth = 48.dp)
            .clip(press.pillShape())
            // Read in the draw phase, so the color glide never recomposes the row.
            .drawBehind { drawRect(container) }
            .selectable(
                selected = on,
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(option.icon, contentDescription = option.label, tint = content, modifier = Modifier.size(22.dp))
        AnimatedVisibility(
            visible = on,
            enter = expandHorizontally(Motion.sizeSpec, expandFrom = Alignment.Start) + fadeIn(tween(200, delayMillis = 60)),
            exit = shrinkHorizontally(Motion.sizeSpec, shrinkTowards = Alignment.Start) + fadeOut(tween(90)),
        ) {
            Text(
                option.label,
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = content,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Two people, the Material "group" icon. It lives in the extended icon set, which the app does not include. */
val GroupIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Group",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(
            "M16,11c1.66,0 2.99,-1.34 2.99,-3S17.66,5 16,5c-1.66,0 -3,1.34 -3,3s1.34,3 3,3z" +
                "M8,11c1.66,0 2.99,-1.34 2.99,-3S9.66,5 8,5C6.34,5 5,6.34 5,8s1.34,3 3,3z" +
                "M8,13c-2.33,0 -7,1.17 -7,3.5L1,19h14v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z" +
                "M16,13c-0.29,0 -0.62,0.02 -0.97,0.05 1.16,0.84 1.97,1.97 1.97,3.45L17,19h6v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z",
        ).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}
