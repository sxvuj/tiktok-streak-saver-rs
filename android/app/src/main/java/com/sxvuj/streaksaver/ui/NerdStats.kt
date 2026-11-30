@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.sxvuj.streaksaver.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Debug
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.max
import kotlin.math.roundToInt

private const val ISSUES_URL = "https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new"

// The panel keeps the look of a terminal in both themes, like the "Stats for nerds" overlays it is named after.
private val PanelBg = Color(0xE6111418)
private val PanelText = Color(0xFFE6EAF2)
private val PanelDim = Color(0xFF9AA3B2)
private val PanelGood = Color(0xFF7EE787)
private val PanelWarn = Color(0xFFF5BE58)
private val PanelBad = Color(0xFFFF8A80)
private val PanelAccent = Color(0xFF8AB4F8)

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)

// --- Live readings -------------------------------------------------------------------------------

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

/** Frames per second, the slowest frame and the share of janky frames, over the last second. */
data class FrameStats(val fps: Int = 0, val worstMs: Int = 0, val jankPct: Int = 0)

@Composable
private fun rememberFrameStats(): State<FrameStats> {
    val refreshRate = LocalView.current.display?.refreshRate?.takeIf { it > 1f } ?: 60f
    // A frame that takes longer than 1.5 refresh periods was visibly late (dropped at least one).
    val jankNs = (1_500_000_000L / refreshRate).toLong()
    return produceState(FrameStats(), jankNs) {
        var windowStart = 0L
        var last = 0L
        var frames = 0
        var janky = 0
        var worst = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val d = t - last
                    frames++
                    if (d > worst) worst = d
                    if (d > jankNs) janky++
                }
                if (windowStart == 0L) windowStart = t
                last = t
                val span = t - windowStart
                if (span >= 1_000_000_000L) {
                    value = FrameStats(
                        fps = (frames * 1_000_000_000.0 / span).roundToInt(),
                        worstMs = (worst / 1_000_000L).toInt(),
                        jankPct = if (frames > 0) janky * 100 / frames else 0,
                    )
                    windowStart = t
                    frames = 0
                    janky = 0
                    worst = 0L
                }
            }
        }
    }
}

private data class MemStats(val heapMb: Int, val heapMaxMb: Int, val nativeMb: Int, val threads: Int)

private fun readMem(): MemStats {
    val rt = Runtime.getRuntime()
    val mb = 1024 * 1024
    return MemStats(
        heapMb = ((rt.totalMemory() - rt.freeMemory()) / mb).toInt(),
        heapMaxMb = (rt.maxMemory() / mb).toInt(),
        nativeMb = (Debug.getNativeHeapAllocatedSize() / mb).toInt(),
        threads = Thread.activeCount(),
    )
}

@Composable
private fun rememberMemStats(): State<MemStats> = produceState(readMem()) {
    while (true) {
        delay(1_000L)
        value = withContext(Dispatchers.Default) { readMem() }
    }
}

private fun levelColor(level: DebugLog.Level): Color = when (level) {
    DebugLog.Level.E -> PanelBad
    DebugLog.Level.W -> PanelWarn
    DebugLog.Level.I -> PanelGood
    else -> PanelDim
}

// --- Floating panel ------------------------------------------------------------------------------

/**
 * The floating "Stats for nerds" panel. [modifier] should fill the screen (inside the safe area);
 * the panel starts in the top right corner and can be dragged anywhere inside it.
 */
@Composable
fun NerdOverlay(
    model: AppModel,
    onOpenLog: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val run by model.run.collectAsState()
    val frames by rememberFrameStats()
    val mem by rememberMemStats()
    val lines by rememberLogLines()
    var expanded by rememberSaveable { mutableStateOf(true) }
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }

    BoxWithConstraints(modifier) {
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        var size by remember { mutableStateOf(IntSize.Zero) }
        // Int.MIN_VALUE means "not moved yet": stick to the top right corner.
        var pos by remember { mutableStateOf(IntOffset(Int.MIN_VALUE, margin)) }

        fun clamp(p: IntOffset): IntOffset {
            val x = if (p.x == Int.MIN_VALUE) maxW - size.width - margin else p.x
            return IntOffset(
                x.coerceIn(0, max(0, maxW - size.width)),
                p.y.coerceIn(0, max(0, maxH - size.height)),
            )
        }

        Column(
            Modifier
                .offset { clamp(pos) }
                .onSizeChanged { size = it }
                .pointerInput(maxW, maxH) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val from = clamp(pos)
                        pos = clamp(IntOffset(from.x + drag.x.roundToInt(), from.y + drag.y.roundToInt()))
                    }
                }
                .widthIn(max = 330.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(PanelBg)
                .animateContentSize(Motion.sizeSpec)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "STATS FOR NERDS",
                    style = Mono.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = PanelAccent,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${frames.fps} fps",
                    style = Mono.copy(fontWeight = FontWeight.Bold),
                    color = if (frames.jankPct > 10) PanelWarn else PanelGood,
                )
                Spacer(Modifier.weight(1f))
                PanelIcon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (expanded) "Collapse" else "Expand") {
                    expanded = !expanded
                }
                PanelIcon(Icons.AutoMirrored.Rounded.List, "Open the full log", onOpenLog)
                PanelIcon(Icons.Rounded.Close, "Turn off stats for nerds", onClose)
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    val ui = model.ui
                    StatLine("frames", "worst ${frames.worstMs} ms · jank ${frames.jankPct}%")
                    StatLine("memory", "heap ${mem.heapMb}/${mem.heapMaxMb} MB · native ${mem.nativeMb} MB · ${mem.threads} thr")
                    StatLine(
                        "run",
                        when {
                            !run.running -> "idle"
                            run.total > 0 -> "${run.index}/${run.total} ${run.current}${if (run.stopping) " (stopping)" else ""}"
                            else -> run.current
                        },
                        if (run.running) PanelGood else PanelText,
                    )
                    StatLine(
                        "session",
                        if (ui.session.valid) "logged in" else "logged out",
                        if (ui.session.valid) PanelGood else PanelBad,
                    )
                    val next = ui.settings.nextRunMs?.takeIf { it > 0 && ui.settings.scheduled }
                    StatLine("schedule", if (next != null) "next ${formatDateTime(next)}" else if (ui.settings.scheduled) "on, not armed" else "off")
                    StatLine("chats", "${ui.chats.count { it.enabled }}/${ui.chats.size} on · ${ui.stats.totalRuns} runs logged")
                    StatLine("build", "v${model.versionName} · API ${Build.VERSION.SDK_INT} · ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}")
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = PanelDim.copy(alpha = 0.3f))
                    val tail = lines.takeLast(7)
                    if (tail.isEmpty()) {
                        Text("(no log lines yet)", style = Mono, color = PanelDim)
                    }
                    tail.forEach { line -> LogText(line, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun PanelIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = description, tint = PanelText, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun StatLine(label: String, value: String, color: Color = PanelText) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = PanelDim)) { append(label.padEnd(9)) }
            withStyle(SpanStyle(color = color)) { append(value) }
        },
        style = Mono,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LogText(line: DebugLog.Line, maxLines: Int = Int.MAX_VALUE, dark: Boolean = true) {
    val dim = if (dark) PanelDim else MaterialTheme.colorScheme.onSurfaceVariant
    val body = if (dark) PanelText else MaterialTheme.colorScheme.onSurface
    val tagColor = if (dark) levelColor(line.level) else when (line.level) {
        DebugLog.Level.E -> MaterialTheme.colorScheme.error
        DebugLog.Level.W -> MaterialTheme.colorScheme.tertiary
        DebugLog.Level.I -> MaterialTheme.colorScheme.secondary
        else -> dim
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = dim)) { append(line.clock.substringAfter(' ')) }
            append(' ')
            withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Bold)) { append("${line.level.letter}/${line.tag}") }
            append(' ')
            withStyle(SpanStyle(color = body)) { append(line.message) }
        },
        style = Mono,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

// --- Full log ------------------------------------------------------------------------------------

/** The whole log of this session in a bottom sheet, following new lines as they arrive. */
@Composable
fun LogSheet(model: AppModel, onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Live log", style = MaterialTheme.typography.headlineSmall)
            Text(
                "${lines.size} lines since the app started. Runs in the background are kept in the log file and included when you send logs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = follow,
                    onClick = { follow = !follow },
                    label = { Text("Follow", fontWeight = FontWeight.Bold) },
                    shape = CircleShape,
                )
                FilterChip(
                    selected = problemsOnly,
                    onClick = { problemsOnly = !problemsOnly },
                    label = { Text("Warnings and errors", fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    shape = CircleShape,
                )
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(shown.joinToString("\n") { it.text }))
                    model.showMessage("Copied ${shown.size} lines")
                }) { Text("Copy", fontWeight = FontWeight.ExtraBold) }
                TextButton(onClick = {
                    DebugLog.clear()
                    model.showMessage("Log cleared")
                }) { Text("Clear", fontWeight = FontWeight.ExtraBold) }
            }
            Box(
                Modifier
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
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(shown, key = { it.id }) { line -> LogText(line, dark = false) }
                    }
                }
            }
            FlowRow(
                Modifier.padding(bottom = 16.dp),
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
fun NerdStatsCard(
    model: AppModel,
    onOpenLog: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SectionCard(title = "Stats for nerds", modifier = modifier) {
        SwitchRow(
            title = "Stats for nerds",
            subtitle = "A floating panel with frame rate, memory, run progress and the live app log. Drag it anywhere.",
            checked = model.nerdStats,
            onCheckedChange = { model.updateNerdStats(it) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ActionRow(
            title = "Live log",
            subtitle = "Everything the app and the TikTok page script report, as it happens.",
            action = "Open",
            onClick = onOpenLog,
        )
        Text(
            "Found a bug? Send logs makes a text file with your device details, settings and the app log, ready to attach to a GitHub issue or send in a chat. It never includes your TikTok login.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillButton("Send logs", onClick = { shareLogs(context, scope, model) }, icon = Icons.Rounded.Share)
            PillTonalButton("Report a bug", onClick = { onOpenUrl(bugReportUrl(context, model)) }, icon = Icons.Rounded.Build)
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
