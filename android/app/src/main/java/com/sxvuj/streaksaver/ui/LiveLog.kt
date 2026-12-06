@file:OptIn(ExperimentalLayoutApi::class)

package com.sxvuj.streaksaver.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.sxvuj.streaksaver.data.DebugLog
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember

private const val ISSUES_URL = "https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new"

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)

// --- Live reading --------------------------------------------------------------------------------

/**
 * The app log, re-read only while a screen shows it. Polling a version counter keeps a chatty run
 * cheap: the list is copied at most a few times a second, not once per line.
 */
@Composable
fun rememberLogLines(periodMs: Long = 300L): State<List<DebugLog.Line>> =
    produceState(DebugLog.snapshot()) {
        var seen = DebugLog.version
        while (true) {
            delay(periodMs)
            val now = DebugLog.version
            if (now != seen) {
                seen = now
                value = DebugLog.snapshot()
            }
        }
    }

@Composable
private fun LogText(line: DebugLog.Line) {
    val colors = MaterialTheme.colorScheme
    val tagColor = when (line.level) {
        DebugLog.Level.E -> colors.error
        DebugLog.Level.W -> colors.tertiary
        DebugLog.Level.I -> colors.primary
        else -> colors.onSurfaceVariant
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(line.clock.substringAfter(' ')) }
            append(' ')
            withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Bold)) { append("${line.level.letter}/${line.tag}") }
            append(' ')
            withStyle(SpanStyle(color = colors.onSurface)) { append(line.message) }
        },
        style = Mono,
        overflow = TextOverflow.Ellipsis,
    )
}

// --- Full log ------------------------------------------------------------------------------------

/**
 * The whole log of this session as a popup, following new lines as they arrive. It grows out of the
 * button that opened it, like every other popup.
 */
@Composable
fun LiveLogPopup(model: AppModel, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
    val lines by rememberLogLines(250L)
    var follow by rememberSaveable { mutableStateOf(true) }
    var problemsOnly by rememberSaveable { mutableStateOf(false) }
    val shown = if (problemsOnly) lines.filter { it.level == DebugLog.Level.W || it.level == DebugLog.Level.E } else lines
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(shown.size, follow) {
        if (follow && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    PopupPanel(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxHeight(0.9f),
        padding = 20.dp,
    ) {
        Text("Live log", style = MaterialTheme.typography.headlineSmall)
        Text(
            "${lines.size} lines since the app started. Runs in the background are kept in the log file and included when you send logs.",
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NudgeGroup {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val followSource = remember { MutableInteractionSource() }
                val followPress = rememberPress(followSource, 0.94f)
                FilterChip(
                    selected = follow,
                    onClick = { follow = !follow },
                    label = { Text("Follow", fontWeight = FontWeight.Bold) },
                    shape = followPress.toggleShape(follow),
                    modifier = Modifier.pressScale(followPress),
                    interactionSource = followSource,
                )
                val problemsSource = remember { MutableInteractionSource() }
                val problemsPress = rememberPress(problemsSource, 0.94f)
                FilterChip(
                    selected = problemsOnly,
                    onClick = { problemsOnly = !problemsOnly },
                    label = { Text("Warnings and errors", fontWeight = FontWeight.Bold) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            modifier = Modifier.popOnChange(problemsOnly).size(FilterChipDefaults.IconSize),
                        )
                    },
                    shape = problemsPress.toggleShape(problemsOnly),
                    modifier = Modifier.pressScale(problemsPress),
                    interactionSource = problemsSource,
                )
                ActionChip(
                    "Copy",
                    tone = Tone.Secondary,
                    onClick = {
                        clipboard.setText(AnnotatedString(shown.joinToString("\n") { it.text }))
                        model.showMessage("Copied ${shown.size} lines")
                    },
                )
                ActionChip(
                    "Clear",
                    tone = Tone.Danger,
                    onClick = {
                        DebugLog.clear()
                        model.showMessage("Log cleared")
                    },
                )
            }
        }
        Box(
            Modifier
                .padding(vertical = 12.dp)
                .weight(1f)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            if (shown.isEmpty()) {
                Text(
                    if (problemsOnly) "No warnings or errors. Good." else "Nothing logged yet.",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    items(shown, key = { it.id }) { line -> LogText(line) }
                }
            }
        }
        NudgeGroup {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("Send logs", onClick = { shareLogs(context, scope, model) }, icon = Icons.Rounded.Share)
                PillTonalButton("Report a bug", onClick = { onOpenUrl(bugReportUrl(context, model)) })
            }
        }
    }
}

// --- Settings card -------------------------------------------------------------------------------

@Composable
fun DiagnosticsCard(
    model: AppModel,
    onOpenLog: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SectionCard(label = "Diagnostics", modifier = modifier) {
        ActionRow(
            icon = Icons.Rounded.Info,
            title = "Live log",
            subtitle = "Everything the app and the TikTok page script report, as it happens.",
            action = "Open",
            tone = Tone.Tertiary,
            onClick = onOpenLog,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            "Found a bug? Send logs makes a text file with your device details, settings and the app log, ready to attach to a GitHub issue or send in a chat. It never includes your TikTok login.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NudgeGroup {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("Send logs", onClick = { shareLogs(context, scope, model) }, icon = Icons.Rounded.Share)
                PillTonalButton("Report a bug", onClick = { onOpenUrl(bugReportUrl(context, model)) }, icon = Icons.Rounded.Build)
            }
        }
    }
}

// --- Sharing -------------------------------------------------------------------------------------

/** Writes the bug report and opens the share sheet with it attached. */
fun shareLogs(context: Context, scope: CoroutineScope, model: AppModel) {
    val state = model.diagnostics()
    scope.launch {
        val file = withContext(Dispatchers.IO) { DebugLog.writeReport(context.applicationContext, state) }
        if (file == null) {
            model.showMessage("Could not write the log file")
            return@launch
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.logs", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Streak Saver RS ${DebugLog.appVersion(context)} logs")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Streak Saver RS ${DebugLog.appVersion(context)} on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}. Log file attached.",
                )
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Send logs"))
        } catch (e: ActivityNotFoundException) {
            model.showMessage("No app on this phone can share files")
        } catch (e: Exception) {
            DebugLog.e("UI", "Could not share the log file", e)
            model.showMessage("Could not share the log file")
        }
    }
}

/**
 * A new GitHub issue from the bug report form, with the version, Android release and device filled
 * in. The log file itself has to be attached by hand (GitHub does not take files through a link).
 */
fun bugReportUrl(context: Context, model: AppModel): String {
    fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    DebugLog.i("UI", "Opening the GitHub bug report form")
    return ISSUES_URL +
        "?template=bug_report.yml" +
        "&version=" + enc(model.versionName) +
        "&android=" + enc("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})") +
        "&device=" + enc("${Build.MANUFACTURER} ${Build.MODEL}")
}
