package com.synrg.pierr.ui.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.synrg.pierr.R
import com.synrg.pierr.data.SavedStream
import com.synrg.pierr.downloads.DownloadItem
import com.synrg.pierr.graph
import com.synrg.pierr.stremio.AddonStreams
import com.synrg.pierr.stremio.Device
import com.synrg.pierr.stremio.Quality
import com.synrg.pierr.stremio.StreamKind
import com.synrg.pierr.stremio.StreamOption
import com.synrg.pierr.torrent.Swarm
import com.synrg.pierr.ui.components.Badge
import com.synrg.pierr.ui.components.pressScale
import com.synrg.pierr.ui.theme.HIcons
import com.synrg.pierr.ui.theme.PierrColors

/** The chips over the list: a translated label ([labelRes]) or a quality tag shown as it is ([tag]). */
private enum class QualityFilter(@StringRes val labelRes: Int?, val tag: String?, val match: (Quality) -> Boolean) {
    All(R.string.streams_filter_all, null, { true }),
    UHD(null, "4K", { it == Quality.UHD }),
    FHD(null, "1080p", { it == Quality.FHD }),
    HD(null, "720p", { it == Quality.HD }),
    Other(R.string.streams_filter_other, null, { it == Quality.SD || it == Quality.Unknown }),
}

@Composable
fun StreamsSheet(
    ui: StreamsUi,
    title: String,
    downloaded: DownloadItem?,
    onPlayDownloaded: (DownloadItem) -> Unit,
    onDownload: (SavedStream) -> Unit,
    onDismiss: () -> Unit,
    onCancelAuto: () -> Unit,
    onPick: (SavedStream) -> Unit,
    /** The account's other devices: with any, the download button asks where ("Download on…"). */
    devices: List<Device> = emptyList(),
    onSend: (Device, SavedStream) -> Unit = { _, _ -> },
    /** Signed in: the button always asks, so a download never starts here without asking. */
    askWhere: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val torrentsReady = LocalContext.current.graph.torrents.available
    var filter by remember { mutableStateOf(QualityFilter.All) }

    // The sheet's height must not depend on where the sheet is. Inset padding only counts the part
    // of the bars a layout overlaps, so the default status bar padding grew as a fast fling pushed the
    // sheet under the status bar; the sheet changed size, its stops moved mid-animation and it bounced
    // up and down without end. So the insets are read once, here, and the sheet gets a fixed height.
    val density = LocalDensity.current
    val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val navBar = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    // A fling up that the list can't use (it's at its end) comes back to the sheet, which, already at
    // its top, springs past it at that speed and back. There's nowhere higher to go: keep that speed.
    val noFlingPastTop = remember {
        object : NestedScrollConnection {
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
                if (available.y < 0) available else Velocity.Zero
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PierrColors.Surface,
        scrimColor = Color(0x99000000),
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeightBelow(statusBar + SheetTopGap).nestedScroll(noFlingPastTop)) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = ui.target.season?.let { s ->
                    stringResource(R.string.common_season_n, s) + " · " + stringResource(R.string.common_episode_n, ui.target.episode ?: 0) +
                        (ui.target.episodeTitle?.let { " — $it" } ?: "")
                }
                Text(sub ?: stringResource(R.string.streams_pick), style = MaterialTheme.typography.bodyMedium, color = PierrColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QualityFilter.entries.toList()) { f ->
                    val active = f == filter
                    Text(
                        f.labelRes?.let { stringResource(it) } ?: f.tag.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) PierrColors.OnAccent else PierrColors.Text,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) PierrColors.Accent else PierrColors.SurfaceHigh)
                            .clickable { filter = f }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + navBar),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (downloaded?.localFile != null && filter == QualityFilter.All) {
                    item(key = "downloaded") { DownloadedCard(onClick = { onPlayDownloaded(downloaded) }) }
                }
                val saved = ui.resume?.lastStream?.takeIf { !it.url.orEmpty().startsWith("file://") }
                if (saved != null && filter == QualityFilter.All) {
                    item(key = "resume") {
                        ResumeCard(saved, ui.resume?.positionMs ?: 0L, torrentsReady, onClick = { onPick(saved) })
                    }
                }
                if (ui.auto) {
                    item(key = "auto") { AutoCard(onCancelAuto) }
                }
                ui.error?.let { msg ->
                    item(key = "error") {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = PierrColors.TextDim, modifier = Modifier.padding(8.dp))
                    }
                }
                ui.groups.forEach { group ->
                    item(key = "h-" + group.addon.transportUrl, contentType = "header") { AddonHeader(group, filter) }
                    if (group is AddonStreams.Loaded) {
                        val visible = group.streams.filter { filter.match(it.quality) }
                        items(visible, key = { it.key }, contentType = { "stream" }) { option ->
                            val enabled = option.kind == StreamKind.Direct || (option.kind == StreamKind.Torrent && torrentsReady)
                            StreamCard(
                                option, live = option.saved.infoHash?.let { ui.swarms[it] }, enabled = enabled, onClick = { onPick(option.saved) },
                                // Here needs the torrent engine; another device only needs a source it can use.
                                onDownload = if (enabled) ({ onDownload(option.saved) }) else null,
                                devices = if (option.kind == StreamKind.External) emptyList() else devices,
                                onSend = { device -> onSend(device, option.saved) },
                                askWhere = askWhere,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Space between the status bar and the expanded sheet. */
private val SheetTopGap = 16.dp

/** The height left under the drag handle, minus [top]: a fixed size, unlike fillMaxHeight under inset padding. */
private fun Modifier.fillMaxHeightBelow(top: Dp) = layout { measurable, constraints ->
    val height = (constraints.maxHeight - top.roundToPx()).coerceAtLeast(constraints.minHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun AddonHeader(group: AddonStreams, filter: QualityFilter) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(group.addon.name, style = MaterialTheme.typography.labelLarge, color = PierrColors.Text, modifier = Modifier.weight(1f))
        when (group) {
            is AddonStreams.Loading -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            is AddonStreams.Failed -> Text(stringResource(R.string.streams_no_response), style = MaterialTheme.typography.labelSmall, color = PierrColors.Warn)
            is AddonStreams.Loaded -> {
                val n = group.streams.count { filter.match(it.quality) }
                Text(pluralStringResource(R.plurals.streams_count, n, n), style = MaterialTheme.typography.labelSmall, color = PierrColors.TextFaint)
            }
        }
    }
}

@Composable
private fun ResumeCard(saved: SavedStream, positionMs: Long, torrentsReady: Boolean, onClick: () -> Unit) {
    val enabled = saved.url != null || torrentsReady
    val min = positionMs / 60_000
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0C3A52), Color(0xFF102536))))
            .border(1.dp, PierrColors.Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(HIcons.Play, null, tint = PierrColors.Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.streams_resume_same), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(saved.label?.takeIf { it.isNotBlank() }, saved.addonName, if (min > 0) stringResource(R.string.streams_from_min, min) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = PierrColors.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Choosing the best stream…", with a way to pick by hand instead. */
@Composable
private fun AutoCard(onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0C3A52), Color(0xFF102536))))
            .border(1.dp, PierrColors.Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = PierrColors.Accent, strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.streams_auto_choosing), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(
            stringResource(R.string.streams_auto_cancel),
            style = MaterialTheme.typography.labelLarge,
            color = PierrColors.Accent,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onCancel).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun DownloadedCard(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0C3A52), Color(0xFF102536))))
            .border(1.dp, PierrColors.Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(HIcons.DownloadDone, null, tint = PierrColors.Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.streams_play_download), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.streams_download_offline), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextDim)
        }
    }
}

@Composable
private fun QualityBadge(quality: Quality) {
    val (bg, fg) = when (quality) {
        Quality.UHD -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFFDE68A))) to Color(0xFF231400)
        Quality.FHD -> Brush.linearGradient(listOf(PierrColors.AccentDeep, PierrColors.Accent)) to PierrColors.OnAccent
        Quality.HD -> Brush.linearGradient(listOf(Color(0xFF475569), Color(0xFF64748B))) to Color.White
        else -> Brush.linearGradient(listOf(Color(0xFF2A2F38), Color(0xFF2A2F38))) to PierrColors.TextDim
    }
    Box(
        Modifier.width(54.dp).height(30.dp).clip(RoundedCornerShape(8.dp)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(quality.label.ifEmpty { "?" }, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
private fun StreamCard(
    option: StreamOption,
    live: Swarm?,
    enabled: Boolean,
    onClick: () -> Unit,
    onDownload: (() -> Unit)?,
    devices: List<Device> = emptyList(),
    onSend: (Device) -> Unit = {},
    askWhere: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(source)
            .clip(RoundedCornerShape(14.dp))
            .background(PierrColors.SurfaceHigh)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(12.dp)
            // Disabled, or a torrent nobody is seeding right now: still there, but dimmed.
            .graphicsLayer { alpha = if (!enabled) 0.45f else if (live?.seeders == 0) 0.55f else 1f },
        verticalAlignment = Alignment.Top,
    ) {
        QualityBadge(option.quality)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(option.title, style = MaterialTheme.typography.bodyMedium, color = PierrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (option.cached) Badge(stringResource(R.string.streams_cached), color = Color(0x334ADE80), textColor = PierrColors.Good)
                option.tags.forEach { tag ->
                    when (tag) {
                        "CAM" -> Badge(tag, color = Color(0x33FB923C), textColor = PierrColors.Warn)
                        "DV", "HDR" -> Badge(tag, color = Color(0x33FACC15), textColor = PierrColors.Gold)
                        else -> Badge(tag)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val kindIcon = when (option.kind) {
                    StreamKind.Torrent -> HIcons.Magnet
                    StreamKind.Direct -> if (option.cached) HIcons.Bolt else HIcons.Cloud
                    StreamKind.External -> HIcons.Link
                }
                Icon(kindIcon, null, tint = PierrColors.TextFaint, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                val listed = option.seeders
                val meta = listOfNotNull(
                    option.sizeLabel,
                    when {
                        // What the addon saw when it indexed the torrent, then what the trackers say now.
                        live != null && listed != null ->
                            pluralStringResource(R.plurals.streams_seeds_live, live.seeders, listed, live.seeders)
                        live != null -> pluralStringResource(R.plurals.streams_seeds, live.seeders, live.seeders)
                        else -> listed?.let { pluralStringResource(R.plurals.streams_seeds, it, it) }
                    },
                    option.source,
                    option.languages.joinToString(" ").takeIf { it.isNotBlank() },
                    if (option.kind == StreamKind.Torrent && !enabled) stringResource(R.string.streams_torrent_no_engine) else null,
                ).joinToString("  ·  ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = PierrColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onDownload != null || devices.isNotEmpty()) {
            var menu by remember { mutableStateOf(false) }
            Box {
                Icon(
                    HIcons.Download, stringResource(R.string.streams_download),
                    tint = PierrColors.TextDim,
                    modifier = Modifier.padding(start = 4.dp).size(40.dp).clip(RoundedCornerShape(20.dp))
                        .clickable { if (!askWhere && devices.isEmpty()) onDownload?.invoke() else menu = true }
                        .padding(9.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = PierrColors.SurfaceHigh) {
                    Text(
                        stringResource(R.string.devices_download_on),
                        style = MaterialTheme.typography.labelMedium, color = PierrColors.TextFaint,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    if (onDownload != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.devices_this_one)) },
                            leadingIcon = { Icon(HIcons.Phone, null, modifier = Modifier.size(20.dp)) },
                            onClick = { menu = false; onDownload() },
                        )
                    }
                    // No other devices yet: how they show up, instead of downloading without asking.
                    if (devices.isEmpty()) {
                        Text(
                            stringResource(R.string.devices_none_yet),
                            style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint,
                            modifier = Modifier.widthIn(max = 260.dp).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                        )
                    }
                    devices.forEach { device ->
                        DropdownMenuItem(
                            text = { Text(device.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(if (device.computer) HIcons.Computer else HIcons.Phone, null, modifier = Modifier.size(20.dp)) },
                            onClick = { menu = false; onSend(device) },
                        )
                    }
                }
            }
        }
    }
}
