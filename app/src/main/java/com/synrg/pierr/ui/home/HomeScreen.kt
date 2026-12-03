package com.synrg.pierr.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.synrg.pierr.R
import com.synrg.pierr.data.HeroItem
import com.synrg.pierr.data.Img
import com.synrg.pierr.data.MediaItem
import com.synrg.pierr.data.MediaType
import com.synrg.pierr.data.ProgressEntry
import com.synrg.pierr.ui.components.ContinueCard
import com.synrg.pierr.ui.components.GlassButton
import com.synrg.pierr.ui.components.MessageBlock
import com.synrg.pierr.ui.components.PosterRow
import com.synrg.pierr.ui.components.PosterRowPlaceholder
import com.synrg.pierr.ui.components.PrimaryButton
import com.synrg.pierr.ui.components.SectionTitle
import com.synrg.pierr.ui.theme.HIcons
import com.synrg.pierr.ui.theme.PierrColors
import com.synrg.pierr.handoff.Handoff
import com.synrg.pierr.update.UpdateCard
import com.synrg.pierr.update.UpdateState
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue

@Composable
private fun ConnectStremioCard(onConnect: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp).fillMaxWidth().clip(shape)
            .background(PierrColors.Surface).border(1.dp, PierrColors.Outline, shape).padding(16.dp),
    ) {
        Text(stringResource(R.string.home_connect_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.home_connect_body),
            style = MaterialTheme.typography.bodySmall,
            color = PierrColors.TextDim,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(stringResource(R.string.home_connect_action), null, onClick = onConnect, modifier = Modifier.weight(1f))
            GlassButton(stringResource(R.string.common_not_now), null, onClick = onDismiss)
        }
    }
}

@Composable
private fun HandoffCard(entry: ProgressEntry, onResume: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp).fillMaxWidth().clip(shape)
            .background(PierrColors.Surface).border(1.dp, PierrColors.Outline, shape).padding(16.dp),
    ) {
        Text(stringResource(R.string.home_handoff_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.home_handoff_body, Handoff.label(entry)),
            style = MaterialTheme.typography.bodySmall,
            color = PierrColors.TextDim,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(stringResource(R.string.home_handoff_action), HIcons.Play, onClick = onResume, modifier = Modifier.weight(1f))
            GlassButton(stringResource(R.string.common_not_now), null, onClick = onDismiss)
        }
    }
}

/** The Windows section of the project page. */
private const val WINDOWS_PAGE = "https://pierr.synrgs.tech/#windows"

@Composable
private fun TryWindowsCard(onDone: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp).fillMaxWidth().clip(shape)
            .background(PierrColors.Surface).border(1.dp, PierrColors.Outline, shape).padding(16.dp),
    ) {
        Text(stringResource(R.string.home_windows_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.home_windows_body),
            style = MaterialTheme.typography.bodySmall,
            color = PierrColors.TextDim,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                stringResource(R.string.home_windows_action),
                null,
                onClick = {
                    runCatching { uriHandler.openUri(WINDOWS_PAGE) }
                    onDone()
                },
                modifier = Modifier.weight(1f),
            )
            GlassButton(stringResource(R.string.common_not_now), null, onClick = onDone)
        }
    }
}

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    bottomPadding: Dp,
    onOpen: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
    onResume: (ProgressEntry) -> Unit,
    onConnectStremio: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val continueWatching by vm.continueWatching.collectAsStateWithLifecycle()
    val offerStremio by vm.offerStremio.collectAsStateWithLifecycle()
    val offerWindows by vm.offerWindows.collectAsStateWithLifecycle()
    val handoff by vm.handoff.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    Box(Modifier.fillMaxSize().background(PierrColors.Bg)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "hero", contentType = "hero") {
                Hero(state.hero, onOpen = onOpen, onPlay = onPlay)
            }
            if (update !is UpdateState.Idle) {
                item(key = "update", contentType = "update") {
                    UpdateCard(update, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp))
                }
            }
            handoff?.let { entry ->
                item(key = "handoff", contentType = "handoff") {
                    val context = LocalContext.current
                    HandoffCard(
                        entry,
                        onResume = { Handoff.cancel(context); onResume(entry) },
                        onDismiss = { Handoff.cancel(context); vm.dismissHandoff(entry) },
                    )
                }
            }
            if (offerStremio) {
                item(key = "stremio", contentType = "stremio") {
                    ConnectStremioCard(onConnect = onConnectStremio, onDismiss = vm::dismissStremioOffer)
                }
            }
            if (offerWindows) {
                item(key = "windows", contentType = "windows") {
                    TryWindowsCard(onDone = vm::windowsPromptDone)
                }
            }
            if (continueWatching.isNotEmpty()) {
                item(key = "continue", contentType = "continue") {
                    Column(Modifier.padding(top = 18.dp)) {
                        SectionTitle(stringResource(R.string.home_continue_watching))
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(continueWatching, key = { it.key }, contentType = { "cw" }) { entry ->
                                ContinueCard(entry, onClick = { onResume(entry) })
                            }
                        }
                    }
                }
            }
            if (state.error != null && state.rows.all { it == null } && !state.loading) {
                item(key = "error") {
                    MessageBlock(
                        stringResource(R.string.home_load_failed),
                        state.error ?: "",
                        action = { PrimaryButton(stringResource(R.string.common_retry), HIcons.Refresh, vm::load) },
                    )
                }
            }
            itemsIndexed(state.rows, key = { i, row -> row?.key ?: "placeholder-$i" }, contentType = { _, row -> if (row == null) "placeholder" else "row" }) { _, row ->
                when {
                    row == null -> if (state.loading) PosterRowPlaceholder()
                    row.items.isNotEmpty() -> PosterRow(stringResource(row.title), row.items, onOpen)
                }
            }
        }
        // derivedStateOf: recompose the bar only when it flips, not on every scrolled pixel.
        val solid by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 600 } }
        TopBar(solid)
    }
}

@Composable
private fun TopBar(solid: Boolean) {
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (solid) 0.92f else 0f, tween(220), label = "bar")
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to PierrColors.Bg.copy(alpha = 0.55f + alpha * 0.4f),
                    1f to PierrColors.Bg.copy(alpha = alpha * 0.85f),
                ),
            ),
    ) {
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 20.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Pierr", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Box(Modifier.padding(start = 6.dp).size(6.dp).clip(CircleShape).background(PierrColors.Accent))
        }
    }
}

@Composable
private fun Hero(items: List<HeroItem>, onOpen: (MediaItem) -> Unit, onPlay: (MediaItem) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = (maxWidth * 1.32f).coerceAtMost(640.dp)
        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(height).background(PierrColors.Surface))
            return@BoxWithConstraints
        }
        val pager = rememberPagerState { items.size }
        AutoAdvance(pager)
        Box(Modifier.fillMaxWidth().height(height)) {
            HorizontalPager(pager, beyondViewportPageCount = 1, key = { items[it].item.id }) { page ->
                val hero = items[page]
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    AsyncImage(
                        model = Img.backdrop(hero.item.backdropPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // Gentle parallax while swiping.
                                val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
                                translationX = offset * size.width * 0.35f
                            },
                    )
                }
            }
            // Scrims: top for the status bar, bottom fading into the page.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x8C000000),
                        0.18f to Color.Transparent,
                        0.5f to Color.Transparent,
                        0.82f to PierrColors.Bg.copy(alpha = 0.86f),
                        1f to PierrColors.Bg,
                    ),
                ),
            )
            val current = items[pager.currentPage.coerceIn(0, items.lastIndex)]
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = current,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
                    contentKey = { it.item.id },
                    label = "hero-info",
                ) { hero ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        if (hero.logoPath != null) {
                            AsyncImage(
                                model = Img.logo(hero.logoPath),
                                contentDescription = hero.item.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.widthIn(max = 260.dp).heightIn(max = 104.dp).fillMaxWidth().height(104.dp),
                            )
                        } else {
                            Text(
                                hero.item.title,
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            listOfNotNull(
                                stringResource(if (hero.item.type == MediaType.Movie) R.string.home_type_movie else R.string.home_type_series),
                                hero.item.year,
                                *hero.genres.toTypedArray(),
                            ).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = PierrColors.TextDim,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(stringResource(R.string.home_play), HIcons.Play, onClick = { onPlay(current.item) }, modifier = Modifier.width(132.dp))
                    GlassButton(stringResource(R.string.home_details), HIcons.Info, onClick = { onOpen(current.item) }, modifier = Modifier.width(132.dp))
                }
                Spacer(Modifier.height(16.dp))
                PagerDots(items.size, pager.currentPage)
            }
        }
    }
}

@Composable
private fun AutoAdvance(pager: PagerState) {
    val dragging by remember { derivedStateOf { pager.isScrollInProgress } }
    LaunchedEffect(pager.settledPage, dragging, pager.pageCount) {
        if (dragging || pager.pageCount < 2) return@LaunchedEffect
        delay(7_000)
        pager.animateScrollToPage((pager.settledPage + 1) % pager.pageCount, animationSpec = tween(700))
    }
}

@Composable
private fun PagerDots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 18.dp else 6.dp, tween(250), label = "dot")
            Box(
                Modifier.height(6.dp).width(width).clip(RoundedCornerShape(3.dp))
                    .background(if (i == current) PierrColors.Accent else Color(0x55FFFFFF)),
            )
        }
    }
}

@Suppress("unused")
private fun pageOffset(pager: PagerState, page: Int) = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue
