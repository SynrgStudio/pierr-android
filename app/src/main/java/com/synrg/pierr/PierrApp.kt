package com.synrg.pierr

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.synrg.pierr.core.AppGraph
import com.synrg.pierr.core.Shortcuts
import com.synrg.pierr.core.Strings
import com.synrg.pierr.widget.ContinueWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

class PierrApp : Application(), SingletonImageLoader.Factory {
    val graph: AppGraph by lazy { AppGraph(this) }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        Strings.init(this)
        // Warm the stores off the main thread so the first frame never waits on disk.
        graph.scope.launch(Dispatchers.IO) {
            graph.settings
            graph.progress
            graph.watchlist
        }
        // Launcher shortcuts follow "Continue watching" (only when the titles in it change).
        graph.scope.launch {
            graph.progress.inProgress
                .map { it.take(4) }
                .distinctUntilChanged { a, b -> a.map { it.key } == b.map { it.key } }
                .debounce(2_000)
                .collectLatest { runCatching { Shortcuts.update(this@PierrApp, it) } }
        }
        // The home screen widget follows it too, time left included (rounded to minutes).
        graph.scope.launch {
            graph.progress.inProgress
                .map { list -> list.take(3).map { it.key to it.remainingMin } }
                .distinctUntilChanged()
                .debounce(3_000)
                .collectLatest { runCatching { ContinueWidget.refresh(this@PierrApp) } }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.imageHttp })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images").toOkioPath())
                    .maxSizeBytes(400L * 1024 * 1024)
                    .build()
            }
            .crossfade(160)
            .build()
}

val Context.graph: AppGraph get() = (applicationContext as PierrApp).graph
