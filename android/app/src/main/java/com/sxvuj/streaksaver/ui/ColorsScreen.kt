package com.sxvuj.streaksaver.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.LocalIndication
import com.sxvuj.streaksaver.ui.theme.Accent
import com.sxvuj.streaksaver.ui.theme.supportsDynamicColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut

/**
 * The Colors screen: "System (Dynamic)" takes the colors from the wallpaper (Android 12+), and the
 * nine basic colors apply one uniform Material 3 palette. Tapping a basic color while the wallpaper
 * colors are on turns them off and picks that color in one go.
 */
@Composable
fun ColorsScreen(model: AppModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val entrance = rememberEntrance()
    val wallpaper = model.dynamicColor && supportsDynamicColor

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalContentBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .entrance(0, entrance),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val backSource = remember { MutableInteractionSource() }
            val backPress = rememberPress(backSource, 0.88f)
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier.pressScale(backPress).size(48.dp),
                shape = backPress.pillShape(30),
                interactionSource = backSource,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Colors", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Accent palette & Monet dynamic theme",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        // The preview is made of the live theme, so it changes the moment a color is picked.
        SectionCard(modifier = Modifier.entrance(1, entrance), containerColor = colors.surfaceContainerHigh) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(colors.primary, colors.secondary, colors.tertiary, colors.primaryContainer).forEach {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(it))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (wallpaper) "System (Dynamic)" else model.accent.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewPill("Primary", colors.primary, colors.onPrimary, Modifier.weight(1f))
                PreviewPill("Secondary", colors.secondaryContainer, colors.onSecondaryContainer, Modifier.weight(1f))
                PreviewPill("Tertiary", colors.tertiaryContainer, colors.onTertiaryContainer, Modifier.weight(1f))
            }
        }

        SectionCard(modifier = Modifier.entrance(2, entrance)) {
            SwitchRow(
                title = "System (Dynamic)",
                subtitle = if (supportsDynamicColor) {
                    "Colors from your wallpaper"
                } else {
                    "Needs Android 12 or newer"
                },
                checked = wallpaper,
                onCheckedChange = { model.updateDynamicColor(it) },
                enabled = supportsDynamicColor,
            )
        }

        Text(
            "Basic colors",
            modifier = Modifier
                .padding(start = 8.dp, top = 4.dp)
                .entrance(3, entrance),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
        )
        NudgeGroup {
            Column(
                Modifier.entrance(4, entrance),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Accent.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { accent ->
                            ColorTile(
                                accent = accent,
                                selected = !wallpaper && model.accent == accent,
                                dimmed = wallpaper,
                                onClick = {
                                    model.updateAccent(accent)
                                    if (model.dynamicColor) model.updateDynamicColor(false)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .entrance(5, entrance),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                PaletteIcon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = colors.onSurfaceVariant,
            )
            Text(
                "Dynamic colors extract accent tones from your wallpaper on Android 12+. Basic colors apply a uniform Material Design 3 palette.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PreviewPill(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = content, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun ColorTile(
    accent: Accent,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source, 0.93f)
    val toggled = press.rememberToggleAmount(selected)
    val fade by animateFloatAsState(if (dimmed) 0.45f else 1f, label = "tileFade")
    val ink = if (accent.swatch.luminance() > 0.45f) Color(0xFF1B1B1F) else Color.White
    Box(
        modifier
            .height(84.dp)
            .graphicsLayer { alpha = fade }
            .pressScale(press)
            // Round while not picked, a squircle once picked, and halfway there while held.
            .graphicsLayer {
                clip = true
                shape = RoundedCornerShape((28f - 12f * toggled()).coerceAtLeast(0f).dp)
            }
            .background(accent.swatch)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            accent.label,
            color = ink,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        AnimatedVisibility(
            visible = selected,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            enter = fadeIn(tween(160)) +
                scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), initialScale = 0.5f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100)),
        ) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(ink),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = accent.swatch, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** The Material "palette" icon. It lives in the extended icon set, which the app does not include. */
internal val PaletteIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Palette",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(
            "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 " +
                "-0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5L16,16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8z" +
                "M6.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,9 6.5,9 8,9.67 8,10.5 7.33,12 6.5,12z" +
                "M9.5,8C8.67,8 8,7.33 8,6.5S8.67,5 9.5,5s1.5,0.67 1.5,1.5S10.33,8 9.5,8z" +
                "M14.5,8c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,5 14.5,5s1.5,0.67 1.5,1.5S15.33,8 14.5,8z" +
                "M17.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S16.67,9 17.5,9s1.5,0.67 1.5,1.5S18.33,12 17.5,12z",
        ).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}
