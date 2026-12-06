@file:OptIn(ExperimentalMaterial3Api::class)

package com.sxvuj.streaksaver.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sxvuj.streaksaver.data.RunWording
import com.sxvuj.streaksaver.ui.theme.Fit

@Composable
fun HomeScreen(
    model: AppModel,
    now: Long,
    onLogin: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onEditMessages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = model.ui
    val run by model.run.collectAsState()
    val dash = ui.dashboard
    val colors = MaterialTheme.colorScheme

    var pulling by remember { mutableStateOf(false) }
    val entrance = rememberEntrance()
    LaunchedEffect(ui.updateChecking) { if (!ui.updateChecking) pulling = false }

    PullToRefreshBox(
        isRefreshing = pulling,
        onRefresh = {
            pulling = true
            model.refresh()
            model.checkUpdate()
        },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalContentBottomPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeader("Today", subtitle = formatDayLong(now), modifier = Modifier.entrance(0, entrance))

            val update = ui.update
            AnimatedVisibility(visible = update != null && update.available) {
                if (update == null) return@AnimatedVisibility
                SectionCard(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Text("Version ${update.latestVersion} is available", style = MaterialTheme.typography.titleLarge)
                    Text("You have ${update.currentVersion}.", style = MaterialTheme.typography.bodyMedium)
                    PillButton("View release", onClick = { onOpenUrl(update.pageUrl) })
                }
            }

            AnimatedVisibility(visible = ui.loaded && !ui.session.valid) {
                SectionCard(
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer,
                ) {
                    Text("Not logged in to TikTok", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Streaks cannot be sent until you log in. Your login stays on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    PillButton(
                        "Log in",
                        onClick = onLogin,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError,
                        ),
                    )
                }
            }

            // The hero card: the thick gauge with today's progress and the run button under it.
            SectionCard(containerColor = colors.surfaceContainerLow, modifier = Modifier.entrance(1, entrance)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val progress = if (dash.enabledTargets > 0) dash.sentToday.toFloat() / dash.enabledTargets else 0f
                    GaugeRing(progress = progress, diameter = 220.dp, thickness = 22.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AnimatedNumberText("${dash.sentToday}", style = MaterialTheme.typography.displayLarge)
                            AnimatedContent(
                                targetState = dash.enabledTargets,
                                transitionSpec = { rollingText(up = targetState > initialState) },
                                label = "targets",
                            ) { total ->
                                Text(
                                    // Only chats that are turned on are counted here, so say so: a list
                                    // of 26 chats with one turned off reads "of 25 turned on".
                                    "of $total turned on",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                // "No message today" is not the same as "due now": after midnight and before the
                // daily run these lines say when the chats go out instead of "still to message".
                val wording = RunWording(dash, ui.settings.scheduled, now, ::formatTime, ::formatDay)
                BlurCrossfadeText(
                    wording.headline(ui.session.valid),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    contentAlignment = Alignment.Center,
                )
                wording.detail(ui.session.valid)?.let { why ->
                    Text(
                        why,
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                // The gauge counts turned-on chats only. When some are off, say how many chats there
                // really are, so the number never looks like it lost one.
                if (dash.totalTargets > dash.enabledTargets) {
                    Text(
                        "${dash.totalTargets} chats in total, ${dash.totalTargets - dash.enabledTargets} turned off. See the Friends tab.",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                // Run now <-> live progress: one block morphs into the other instead of popping.
                AnimatedContent(
                    targetState = run.running,
                    transitionSpec = { softSwap() },
                    label = "runControls",
                ) { running ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (running) {
                            val label = if (run.total > 0) "Sending ${run.index} of ${run.total}: ${run.current}" else run.current
                            AnimatedContent(targetState = label, transitionSpec = { rollingText() }, label = "runLabel") { text ->
                                Text(text, style = MaterialTheme.typography.bodyMedium)
                            }
                            val bar = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                            if (run.total > 0) {
                                val runProgress by animateFloatAsState(
                                    targetValue = (run.index - 1).coerceAtLeast(0).toFloat() / run.total,
                                    animationSpec = Motion.slowSpatial(),
                                    label = "runProgress",
                                )
                                LinearProgressIndicator(
                                    progress = { runProgress },
                                    modifier = bar,
                                    color = Fit.colors.gauge,
                                    trackColor = Fit.colors.gaugeTrack,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = bar,
                                    color = Fit.colors.gauge,
                                    trackColor = Fit.colors.gaugeTrack,
                                )
                            }
                            PillTonalButton(
                                if (run.stopping) "Stopping" else "Stop",
                                onClick = { model.stopRun() },
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Filled.Close,
                                enabled = !run.stopping,
                            )
                        } else {
                            PillButton(
                                "Run now",
                                onClick = { model.runNow() },
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Filled.PlayArrow,
                            )
                        }
                    }
                }
            }

            // IntrinsicSize.Max + fillMaxHeight: the three tiles are always the same height, even
            // when "Success today" wraps to two lines.
            Row(
                Modifier.height(IntrinsicSize.Max).entrance(2, entrance),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatTile(
                    dash.friendsTotal.toString(), "Friends", Modifier.weight(1f).fillMaxHeight(),
                    container = colors.primaryContainer, content = colors.onPrimaryContainer,
                    icon = Icons.Rounded.Person,
                )
                StatTile(
                    dash.groupsTotal.toString(), "Groups", Modifier.weight(1f).fillMaxHeight(),
                    container = Fit.colors.tealContainer, content = Fit.colors.onTealContainer,
                    icon = GroupIcon,
                )
                StatTile(
                    dash.successRateTodayPct?.let { "${it.toInt()}%" } ?: "-", "Success today", Modifier.weight(1f).fillMaxHeight(),
                    container = Fit.colors.amberContainer, content = Fit.colors.onAmberContainer,
                    icon = Icons.Rounded.CheckCircle,
                )
            }

            // Opens and closes behind a chevron, with the two run times as small label-and-value
            // tiles, the way "Device Info" does it in Li Qinghe.
            CollapsibleCard(
                title = "Schedule",
                icon = Icons.Rounded.DateRange,
                tone = Tone.Success,
                modifier = Modifier.entrance(3, entrance),
            ) {
                val settings = ui.settings
                val next = settings.nextRunMs
                val hasNext = settings.scheduled && next != null && next > 0L
                val last = dash.lastRunMs
                Row(
                    Modifier.height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InfoTile(
                        label = "Next run",
                        value = when {
                            !settings.scheduled -> "Automation is off"
                            !hasNext -> if (ui.session.valid) "Not scheduled yet" else "Waiting for login"
                            else -> formatDateTime(next ?: 0L)
                        },
                        detail = if (hasNext) relativeTime(next ?: 0L, now) else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    InfoTile(
                        label = "Last run",
                        value = if (last != null) formatDateTime(last) else "No runs yet",
                        detail = if (last != null) relativeTime(last, now) else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (settings.lastRunFailed) {
                    Text(
                        "The last attempt failed" + (settings.failureReason?.let { ": $it" } ?: "") + ". It is retried hourly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
                if (settings.scheduled && !ui.exactAlarmsAllowed) {
                    // The most common reason a scheduled run starts late: without this permission
                    // Android may hold the alarm back for many minutes. One tap opens the right screen.
                    val context = LocalContext.current
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Exact alarms are off, so Android can start runs many minutes late.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                        PillTonalButton(
                            "Allow exact alarms",
                            onClick = {
                                val uri = Uri.parse("package:${context.packageName}")
                                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, uri)
                                } else {
                                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    // No such screen on this phone: the Settings tab still has the row.
                                }
                            },
                        )
                    }
                }
            }

            MessageCard(ui, onEditMessages, Modifier.entrance(4, entrance))
        }
    }
}

/** Shows what will be sent and opens the editor. */
@Composable
private fun MessageCard(ui: UiData, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val settings = ui.settings
    val pool = ui.randomMessages.messages

    SectionCard(label = "Message", modifier = modifier) {
        if (settings.randomize) {
            StatusPill(
                if (pool.isEmpty()) "Random, list empty" else "Random, ${pool.size} messages",
                container = Fit.colors.tealContainer,
                content = Fit.colors.onTealContainer,
            )
            if (pool.isEmpty()) {
                Text(
                    "Your random list is empty, so your single message is sent instead:",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Text("\"${settings.messageText}\"", style = MaterialTheme.typography.titleMedium)
            } else {
                var sample by remember(pool) { mutableStateOf(pool.randomOrNull().orEmpty()) }
                Text(
                    "Example of what a chat can get:",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                // Each "Show another" brings the new example into focus.
                BlurCrossfadeText("\"$sample\"", style = MaterialTheme.typography.titleMedium)
                ActionChip("Show another", tone = Tone.Tertiary, onClick = { sample = pool.randomOrNull().orEmpty() })
            }
        } else {
            StatusPill(
                "Single message",
                container = colors.primaryContainer,
                content = colors.onPrimaryContainer,
            )
            Text(
                if (settings.messageText.isBlank()) "No message set" else "\"${settings.messageText}\"",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        PillTonalButton("Edit messages", onClick = onEdit, modifier = Modifier.fillMaxWidth())
    }
}
