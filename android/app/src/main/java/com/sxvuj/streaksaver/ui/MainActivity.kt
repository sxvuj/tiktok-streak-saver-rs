@file:OptIn(ExperimentalMaterial3Api::class)

package com.sxvuj.streaksaver.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sxvuj.streaksaver.ui.theme.StreakTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    private val loginLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.onLoginResult(result.resultCode == RESULT_OK)
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            StreakTheme(dynamicColor = model.dynamicColor, accent = model.accent) {
                AppRoot(
                    model = model,
                    onLogin = { loginLauncher.launch(Intent(this, LoginWebViewActivity::class.java)) },
                    onOpenUrl = { openUrl(this, it) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }
}

private class NavTab(val title: String, val selectedIcon: ImageVector, val icon: ImageVector)

// Rounded icons when selected, outlined when not, like Google's own apps.
private val TABS = listOf(
    NavTab("Today", Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab("Friends", Icons.Rounded.Person, Icons.Outlined.Person),
    NavTab("History", Icons.Rounded.DateRange, Icons.Outlined.DateRange),
    NavTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

/** Destination id for the message editor, shown over the tabs. */
private const val EDITOR = -1

/** Destination id for the Colors screen, opened from Settings. */
private const val COLORS = -2

/** Height of the floating bar (pill plus padding) and the gap below it, so screens can end above it. */
private val BAR_HEIGHT = 60.dp
private val BAR_GAP = 12.dp
private val PILL_HEIGHT = 48.dp

@Composable
private fun AppRoot(model: AppModel, onLogin: () -> Unit, onOpenUrl: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editingMessages by rememberSaveable { mutableStateOf(false) }
    var showColors by rememberSaveable { mutableStateOf(false) }
    var showLog by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000L)
            value = System.currentTimeMillis()
        }
    }

    // One entrance tracker per screen, kept here so it outlives the screen: every tab plays its
    // staggered entrance (and its count-ups) once, and is shown at once when you come back to it.
    val trackers = remember { HashMap<Int, EntranceTracker>() }
    val visited = remember { HashSet<Int>() }
    // Taps that come faster than a transition can finish switch screens without animation stacking.
    val lastSwitch = remember { longArrayOf(0L) }
    var rapid by remember { mutableStateOf(false) }

    fun go(index: Int) {
        if (index == tab) return
        val t = SystemClock.uptimeMillis()
        rapid = t - lastSwitch[0] < RAPID_TAP_MS
        lastSwitch[0] = t
        tab = index
    }

    LaunchedEffect(Unit) {
        // collectLatest: a new message replaces the one on screen right away. With collect, quick
        // taps queued snackbars that kept popping up one after another for many seconds.
        model.messages.collectLatest { text ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }
    // The message editor handles its own back press (it asks before dropping unsaved edits).
    BackHandler(enabled = showColors && !editingMessages) { showColors = false }
    BackHandler(enabled = tab != 0 && !editingMessages && !showColors) { go(0) }

    // Display cutouts (notches, punch holes) are kept clear too, not only the system bars, so no text
    // slides under a cutout in landscape or on phones whose cutout is taller than the status bar.
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val barVisible = !editingMessages && !showColors
    val density = LocalDensity.current
    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    // Screens scroll behind the floating bar and add this much room at the end of their content.
    val bottomSpace = navBottom + if (barVisible) BAR_HEIGHT + BAR_GAP + 16.dp else 0.dp
    val snackbarSpace = navBottom + if (barVisible) BAR_HEIGHT + BAR_GAP + 8.dp else 8.dp

    val backdrop = rememberGlassBackdrop()
    val popups = remember { PopupHost() }
    val colors = MaterialTheme.colorScheme

    CompositionLocalProvider(
        LocalGlassBackdrop provides backdrop,
        LocalPopupHost provides popups,
        LocalContentBottomPadding provides bottomSpace,
    ) {
        Box(Modifier.fillMaxSize().trackPopupOrigin()) {
          // The page: screens, bottom bar and snackbars. While a popup is open the whole of it is
          // blurred (popupPageBlur) and dimmed by the popup's scrim. The popups are drawn above.
          Box(Modifier.fillMaxSize().popupPageBlur(popups)) {
            // The screens. glassSource records them so the strip behind the bottom bar can be drawn
            // blurred (see Glass.kt). The background is opaque on purpose: it is part of what gets
            // blurred.
            Box(Modifier.fillMaxSize().glassSource(backdrop).background(colors.background)) {
                // On Android 15 the window no longer resizes for the keyboard, so every screen has to make room
                // for it itself.
                val content = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding()
                val destination = when {
                    editingMessages -> EDITOR
                    showColors -> COLORS
                    else -> tab
                }
                AnimatedContent(
                    targetState = destination,
                    modifier = content,
                    transitionSpec = {
                        when {
                            targetState < 0 -> pageTransition(forward = true)
                            initialState < 0 -> pageTransition(forward = false)
                            rapid -> quickSwap()
                            else -> tabSwitch()
                        }
                    },
                    label = "screen",
                ) { screen ->
                    val fill = Modifier.fillMaxSize()
                    val firstVisit = remember { visited.add(screen) }
                    CompositionLocalProvider(
                        LocalEntranceTracker provides trackers.getOrPut(screen) { EntranceTracker() },
                        LocalPlayIntro provides firstVisit,
                    ) {
                        when (screen) {
                            EDITOR -> MessagesScreen(model, onClose = { editingMessages = false }, modifier = fill)
                            COLORS -> ColorsScreen(model, onBack = { showColors = false }, modifier = fill)
                            0 -> HomeScreen(model, now, onLogin, onOpenUrl, onEditMessages = { editingMessages = true }, modifier = fill)
                            1 -> FriendsScreen(model, now, fill)
                            2 -> HistoryScreen(model, now, fill)
                            else -> SettingsScreen(
                                model, now, onLogin, onOpenUrl,
                                onEditMessages = { editingMessages = true },
                                onOpenLog = { showLog = true },
                                onOpenColors = { showColors = true },
                                modifier = fill,
                            )
                        }
                    }
                }
            }

            // A soft fade under the gap below the bar (the system navigation bar area), so page text
            // never runs into the gesture handle. It stops at the bar: a fade behind the bar itself
            // would cover the blurred strip that makes the bar frosted.
            val scrimAlpha by animateFloatAsState(if (barVisible) 1f else 0f, Motion.defaultEffects(), label = "navScrim")
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navBottom + BAR_GAP + 10.dp)
                    .graphicsLayer { alpha = scrimAlpha }
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.background.copy(alpha = 0f), colors.background.copy(alpha = 0.92f)),
                        ),
                    ),
            )

            // The bar floats on its own, like the AZenith one. It slides away while the editor or the
            // Colors screen is open and springs back afterwards. Slide only, never alpha: a faded
            // layer would fade its blur too.
            AnimatedVisibility(
                visible = barVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(Motion.offsetSpec) { it },
                exit = slideOutVertically(Motion.offsetSpec) { it },
            ) {
                FloatingNavBar(
                    selected = tab,
                    onSelect = { go(it) },
                    modifier = Modifier
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.union(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                            ),
                        )
                        .padding(start = 16.dp, end = 16.dp, bottom = BAR_GAP),
                )
            }

            SnackbarHost(
                snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = snackbarSpace),
            )
          }

            if (showLog) {
                LiveLogPopup(model = model, onOpenUrl = onOpenUrl, onDismiss = { showLog = false })
            }
            PopupLayers(popups)
        }
    }
}

/** How far the selected tab pill grows. AZenith uses 1.10 on a wider bar; this one has less room. */
private const val SELECTED_PILL_SCALE = 1.05f

/** Two tab taps closer together than this count as "hopping": the second one skips the transition. */
private const val RAPID_TAP_MS = 350L

/**
 * The bottom bar: one floating frosted glass capsule that holds the four tabs, the way the AZenith
 * bar does. The glass is a real backdrop blur under a high-opacity tint (frosted, not liquid: what
 * scrolls underneath only shows as a soft wash of color). The selected tab is a solid primary pill
 * that opens to show its name; the other tabs are quiet tonal tiles.
 */
@Composable
private fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    GlassSurface(
        modifier = modifier,
        shape = CircleShape,
        tint = colors.surfaceContainer.copy(alpha = if (dark) 0.88f else 0.90f),
        fallback = colors.surfaceContainer,
        blur = 28.dp,
    ) {
        NudgeGroup {
            Row(
                Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TABS.forEachIndexed { index, item ->
                    NavPill(item, selected = index == selected, onClick = { onSelect(index) })
                }
            }
        }
    }
}

@Composable
private fun NavPill(item: NavTab, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val press = rememberPress(source, 0.92f)
    // AZenith: as the highlight arrives the pill settles past its size and eases back.
    val arrive by animateFloatAsState(
        targetValue = if (selected) SELECTED_PILL_SCALE else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
        label = "navPillArrive",
    )
    val container by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surfaceContainerHighest.copy(alpha = 0.8f),
        animationSpec = Motion.defaultEffects(),
        label = "navPillContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = Motion.defaultEffects(),
        label = "navPillContent",
    )
    Row(
        Modifier
            .pressScale(press)
            .graphicsLayer {
                scaleX = arrive
                scaleY = arrive
            }
            .height(PILL_HEIGHT)
            .defaultMinSize(minWidth = 52.dp)
            .clip(press.pillShape())
            // Read in the draw phase, so the color glide never recomposes the bar.
            .drawBehind { drawRect(container) }
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavIcon(item, selected, content)
        // The name opens sideways, so the pill grows and the bar follows it on one spring instead
        // of the label popping in.
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally(Motion.sizeSpec, expandFrom = Alignment.Start) + fadeIn(tween(200, delayMillis = 60)),
            exit = shrinkHorizontally(Motion.sizeSpec, shrinkTowards = Alignment.Start) + fadeOut(tween(90)),
        ) {
            Text(
                item.title,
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

/** Swaps outlined for rounded when selected, popping the new icon in the way AZenith does. */
@Composable
private fun NavIcon(item: NavTab, selected: Boolean, tint: Color) {
    AnimatedContent(targetState = selected, transitionSpec = { iconSwap() }, label = "navIcon") { on ->
        Icon(if (on) item.selectedIcon else item.icon, contentDescription = item.title, tint = tint)
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        // No browser installed.
    }
}
