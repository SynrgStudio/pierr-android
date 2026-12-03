package com.synrg.pierr.ui.library

import androidx.compose.foundation.layout.width

import androidx.compose.foundation.layout.Spacer

import com.synrg.pierr.ui.components.RoundIconButton

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.synrg.pierr.R
import com.synrg.pierr.data.MediaItem
import com.synrg.pierr.downloads.DownloadStatus
import com.synrg.pierr.graph
import com.synrg.pierr.ui.components.GlassButton
import com.synrg.pierr.ui.theme.HIcons
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import com.synrg.pierr.ui.components.MessageBlock
import com.synrg.pierr.ui.components.PosterCard
import com.synrg.pierr.ui.theme.PierrColors

@Composable
fun LibraryScreen(bottomPadding: Dp, onOpen: (MediaItem) -> Unit, onDownloads: () -> Unit, onStats: () -> Unit) {
    val graph = LocalContext.current.graph
    val items by remember { graph.watchlist.items }.collectAsState(initial = emptyList())
    val downloads by graph.downloads.items.collectAsState()

    Column(Modifier.fillMaxSize().background(PierrColors.Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.library_title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            RoundIconButton(HIcons.Chart, stringResource(R.string.stats_title), onStats, size = 46.dp)
            Spacer(Modifier.width(8.dp))
            val active = downloads.items.count { it.active }
            val done = downloads.items.count { it.status == DownloadStatus.Done }
            GlassButton(
                when {
                    active > 0 -> stringResource(R.string.library_downloads_count, active)
                    done > 0 -> stringResource(R.string.library_downloads_count, done)
                    else -> stringResource(R.string.library_downloads)
                },
                HIcons.Download,
                onDownloads,
            )
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                MessageBlock(
                    stringResource(R.string.library_empty_title),
                    stringResource(R.string.library_empty_body),
                    modifier = Modifier.padding(top = 60.dp),
                )
            }
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items, key = { "${it.type}:${it.id}" }) { item ->
                PosterCard(item, onClick = { onOpen(item) }, width = Dp.Unspecified, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
