package com.synrg.pierr.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.synrg.pierr.BuildConfig
import com.synrg.pierr.R
import com.synrg.pierr.core.Strings
import com.synrg.pierr.episodes.EpisodeAlerts
import com.synrg.pierr.episodes.EpisodeCheckJob
import com.synrg.pierr.handoff.HandoffCheckJob
import com.synrg.pierr.data.AddonEntry
import com.synrg.pierr.data.Settings
import com.synrg.pierr.player.StyledSubtitle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.synrg.pierr.graph
import com.synrg.pierr.ui.components.GlassButton
import com.synrg.pierr.ui.components.PrimaryButton
import com.synrg.pierr.ui.theme.HIcons
import com.synrg.pierr.ui.theme.PierrColors
import com.synrg.pierr.update.UpdateCard
import com.synrg.pierr.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(bottomPadding: Dp) {
    val context = LocalContext.current
    val graph = context.graph
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    // Read here: the toasts below are shown from click handlers and coroutines, outside composition.
    val syncFailed = stringResource(R.string.settings_sync_failed)
    val signedIn = stringResource(R.string.settings_signed_in)
    val signInFailed = stringResource(R.string.settings_sign_in_failed)
    val addonInvalid = stringResource(R.string.settings_addon_invalid)
    val keyCleared = stringResource(R.string.settings_key_cleared)
    val keySaved = stringResource(R.string.settings_key_saved)
    val upToDate = stringResource(R.string.settings_up_to_date)
    val checkFailed = stringResource(R.string.settings_check_failed)

    Column(
        Modifier.fillMaxSize().background(PierrColors.Bg).statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = bottomPadding + 32.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp))

        // Stremio account
        Section(stringResource(R.string.settings_stremio_title), stringResource(R.string.settings_stremio_subtitle)) {
            val email = settings.stremioEmail
            if (email != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(PierrColors.Good))
                    Spacer(Modifier.width(8.dp))
                    Text(email, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(12.dp))
                var syncing by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(stringResource(if (syncing) R.string.settings_syncing else R.string.settings_sync), HIcons.Refresh, enabled = !syncing, onClick = {
                        syncing = true
                        scope.launch {
                            runCatching {
                                val addons = graph.stremio.syncAddons()
                                addons to graph.sync.pull()
                            }
                                .onSuccess { (addons, lib) -> toast(syncSummary(addons, lib.continueWatching, lib.added)) }
                                .onFailure { toast(it.message ?: syncFailed) }
                            syncing = false
                        }
                    }, modifier = Modifier.weight(1f))
                    GlassButton(stringResource(R.string.settings_sign_out), null, onClick = { graph.stremio.logout() })
                }
                // "Download on…": how this phone shows up on the account's other devices.
                Spacer(Modifier.height(14.dp))
                ToggleRow(stringResource(R.string.settings_receive_downloads), settings.receiveDownloads) { on ->
                    graph.settings.update { it.copy(receiveDownloads = on) }
                    graph.devices.announce()
                    HandoffCheckJob.schedule(context, graph.settings.current)
                }
                Text(stringResource(R.string.settings_receive_downloads_hint), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint)
                if (settings.receiveDownloads) {
                    Spacer(Modifier.height(10.dp))
                    var deviceName by remember { mutableStateOf(settings.deviceName.ifBlank { graph.devices.name }) }
                    Field(deviceName, { value ->
                        deviceName = value
                        graph.settings.update { it.copy(deviceName = value.trim()) }
                        graph.devices.announce()
                    }, stringResource(R.string.settings_device_name), KeyboardType.Text)
                }
            } else {
                var user by remember { mutableStateOf("") }
                var pass by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                Field(user, { user = it }, stringResource(R.string.settings_email), KeyboardType.Email)
                Spacer(Modifier.height(8.dp))
                Field(pass, { pass = it }, stringResource(R.string.settings_password), KeyboardType.Password, secret = true)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(stringResource(if (busy) R.string.settings_signing_in else R.string.settings_sign_in), null, enabled = !busy && user.isNotBlank() && pass.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        runCatching {
                            graph.stremio.login(user, pass)
                            graph.sync.pull()
                        }
                            .onSuccess { toast(signedIn); pass = "" }
                            .onFailure { toast(it.message ?: signInFailed) }
                        busy = false
                    }
                }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.settings_password_note),
                    style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        // Addons
        Section(stringResource(R.string.settings_addons_title), stringResource(R.string.settings_addons_subtitle)) {
            settings.addons.forEach { addon ->
                AddonRow(
                    addon,
                    onToggle = { on -> graph.settings.update { s -> s.copy(addons = s.addons.map { if (it.transportUrl == addon.transportUrl) it.copy(enabled = on) else it }) } },
                    onRemove = { graph.settings.update { s -> s.copy(addons = s.addons.filterNot { it.transportUrl == addon.transportUrl }) } },
                )
            }
            if (settings.addons.isEmpty()) {
                Text(stringResource(R.string.settings_addons_empty), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextDim)
            }
            Spacer(Modifier.height(10.dp))
            var url by remember { mutableStateOf("") }
            var adding by remember { mutableStateOf(false) }
            Field(url, { url = it }, stringResource(R.string.settings_addon_url), KeyboardType.Uri)
            Spacer(Modifier.height(8.dp))
            GlassButton(stringResource(if (adding) R.string.settings_adding_addon else R.string.settings_add_addon), HIcons.Add, onClick = {
                if (url.isBlank() || adding) return@GlassButton
                adding = true
                scope.launch {
                    runCatching { graph.addons.fetchManifest(url) }
                        .onSuccess { entry ->
                            graph.settings.update { s -> s.copy(addons = s.addons.filterNot { it.id == entry.id } + entry, addonsSeeded = true) }
                            toast(Strings.get(R.string.settings_addon_added, entry.name))
                            url = ""
                        }
                        .onFailure { toast(it.message ?: addonInvalid) }
                    adding = false
                }
            }, modifier = Modifier.fillMaxWidth())
        }

        // Playback
        Section(stringResource(R.string.settings_playback_title), null) {
            val spanish = stringResource(R.string.settings_lang_spanish)
            val english = stringResource(R.string.settings_lang_english)
            val portuguese = stringResource(R.string.settings_lang_portuguese)
            Label(stringResource(R.string.settings_preferred_audio))
            Choice(
                listOf(
                    "" to stringResource(R.string.settings_lang_original), "es" to spanish, "en" to english,
                    "pt" to portuguese, "ja" to stringResource(R.string.settings_lang_japanese),
                ),
                settings.audioLanguage,
            ) { v ->
                graph.settings.update { it.copy(audioLanguage = v) }
            }
            Spacer(Modifier.height(14.dp))
            Label(stringResource(R.string.settings_subtitles))
            Choice(listOf("" to stringResource(R.string.settings_lang_off), "es" to spanish, "en" to english, "pt" to portuguese), settings.subtitleLanguage) { v ->
                graph.settings.update { it.copy(subtitleLanguage = v) }
            }
            Spacer(Modifier.height(14.dp))
            Label(stringResource(R.string.settings_subtitle_size))
            Choice(
                listOf(
                    "0.85" to stringResource(R.string.settings_size_small),
                    "1.0" to stringResource(R.string.settings_size_normal),
                    "1.2" to stringResource(R.string.settings_size_large),
                    "1.45" to stringResource(R.string.settings_size_huge),
                ),
                settings.subtitleScale.toString(),
            ) { v ->
                graph.settings.update { it.copy(subtitleScale = v.toFloat()) }
            }
            Spacer(Modifier.height(14.dp))
            SubtitleStyleOptions(settings) { transform -> graph.settings.update(transform) }
            Spacer(Modifier.height(14.dp))
            ToggleRow(stringResource(R.string.settings_autoplay_next), settings.autoplayNext) { on -> graph.settings.update { it.copy(autoplayNext = on) } }
            ToggleRow(stringResource(R.string.settings_ask_mobile_data), settings.askOnMobileData) { on -> graph.settings.update { it.copy(askOnMobileData = on) } }
            Spacer(Modifier.height(10.dp))
            ToggleRow(stringResource(R.string.settings_auto_play), settings.autoPlayBest) { on -> graph.settings.update { it.copy(autoPlayBest = on) } }
            Text(stringResource(R.string.settings_auto_play_hint), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint)
            Spacer(Modifier.height(12.dp))
            Label(stringResource(R.string.settings_auto_quality))
            Choice(listOf("4K" to "4K", "1080p" to "1080p", "720p" to "720p"), settings.autoMaxQuality) { v ->
                graph.settings.update { it.copy(autoMaxQuality = v) }
            }
            Spacer(Modifier.height(12.dp))
            Label(stringResource(R.string.settings_auto_size))
            Choice(
                listOf("0" to stringResource(R.string.settings_size_any), "2" to "2 GB", "5" to "5 GB", "10" to "10 GB"),
                settings.autoMaxSizeGb.toString(),
            ) { v -> graph.settings.update { it.copy(autoMaxSizeGb = v.toInt()) } }
        }

        // Downloads
        Section(stringResource(R.string.settings_downloads_title), stringResource(R.string.settings_downloads_subtitle)) {
            ToggleRow(stringResource(R.string.settings_download_wifi_only), settings.downloadWifiOnly) { on -> graph.settings.update { it.copy(downloadWifiOnly = on) } }
            ToggleRow(stringResource(R.string.settings_smart_downloads), settings.smartDownloads) { on -> graph.settings.update { it.copy(smartDownloads = on) } }
            Text(stringResource(R.string.settings_smart_downloads_hint), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint)
            // Only with a card in the phone; checked each time the screen opens.
            val hasCard = remember { graph.downloads.sdDir() != null }
            if (hasCard || settings.downloadStorage == "sd") {
                Spacer(Modifier.height(14.dp))
                Label(stringResource(R.string.settings_storage))
                Choice(
                    listOf("internal" to stringResource(R.string.settings_storage_phone), "sd" to stringResource(R.string.settings_storage_sd)),
                    settings.downloadStorage,
                ) { v -> graph.settings.update { it.copy(downloadStorage = v) } }
                Text(stringResource(R.string.settings_storage_hint), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // New-episode alerts
        Section(stringResource(R.string.settings_alerts_title), stringResource(R.string.settings_alerts_subtitle)) {
            var permitted by remember { mutableStateOf(EpisodeAlerts.permitted(context)) }
            LifecycleResumeEffect(Unit) {
                permitted = EpisodeAlerts.permitted(context)
                onPauseOrDispose { }
            }
            fun openSystemSettings() = context.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                permitted = EpisodeAlerts.permitted(context)
                if (!granted) openSystemSettings() // denied twice: only Android's screen can turn it on
            }
            fun requestPermission() {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openSystemSettings()
            }
            ToggleRow(stringResource(R.string.settings_alerts_toggle), settings.episodeAlerts) { on ->
                graph.settings.update { it.copy(episodeAlerts = on) }
                if (on) graph.episodes.seed()
                EpisodeCheckJob.schedule(context, on, settings.alertsWifiOnly)
                if (on && !permitted) requestPermission()
            }
            if (settings.stremioAuthKey != null) {
                ToggleRow(stringResource(R.string.settings_handoff_toggle), settings.handoffAlerts) { on ->
                    graph.settings.update { it.copy(handoffAlerts = on) }
                    HandoffCheckJob.schedule(context, graph.settings.current)
                    if (on && !permitted) requestPermission()
                }
                Text(stringResource(R.string.settings_handoff_note), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextDim)
            }
            if (settings.episodeAlerts || (settings.handoffAlerts && settings.stremioAuthKey != null)) {
                Spacer(Modifier.height(10.dp))
                ToggleRow(stringResource(R.string.settings_alerts_wifi_only), settings.alertsWifiOnly) { on ->
                    graph.settings.update { it.copy(alertsWifiOnly = on) }
                    EpisodeCheckJob.schedule(context, settings.episodeAlerts, on)
                    HandoffCheckJob.schedule(context, graph.settings.current)
                }
                Text(stringResource(R.string.settings_alerts_wifi_only_hint), style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint)
            }
            if ((settings.episodeAlerts || (settings.handoffAlerts && settings.stremioAuthKey != null)) && !permitted) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.settings_alerts_blocked), style = MaterialTheme.typography.bodySmall, color = PierrColors.Warn)
                Spacer(Modifier.height(8.dp))
                GlassButton(stringResource(R.string.settings_alerts_allow), HIcons.Bell, onClick = ::requestPermission, modifier = Modifier.fillMaxWidth())
            }
        }

        // Metadata
        Section(stringResource(R.string.settings_metadata_title), stringResource(R.string.settings_metadata_subtitle)) {
            Label(stringResource(R.string.settings_language))
            Choice(
                listOf(
                    "es-MX" to stringResource(R.string.settings_lang_spanish_latam),
                    "es-ES" to stringResource(R.string.settings_lang_spanish_spain),
                    "pt-BR" to stringResource(R.string.settings_lang_portuguese),
                    "en-US" to stringResource(R.string.settings_lang_english),
                ),
                settings.language,
            ) { v ->
                graph.settings.update { it.copy(language = v) }
            }
            Spacer(Modifier.height(14.dp))
            var key by remember { mutableStateOf(settings.tmdbKey) }
            Field(key, { key = it }, stringResource(R.string.settings_tmdb_key), KeyboardType.Ascii, secret = true)
            Spacer(Modifier.height(8.dp))
            GlassButton(stringResource(R.string.settings_save_key), HIcons.Check, onClick = {
                graph.settings.update { it.copy(tmdbKey = key.trim()) }
                toast(if (key.isBlank()) keyCleared else keySaved)
            }, modifier = Modifier.fillMaxWidth())
        }

        // Backup
        Section(stringResource(R.string.settings_backup_title), stringResource(R.string.settings_backup_subtitle)) {
            val saved = stringResource(R.string.settings_backup_saved)
            val writeFailed = stringResource(R.string.settings_backup_write_failed)
            val notBackup = stringResource(R.string.settings_backup_failed)
            val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openOutputStream(uri)?.use { graph.backup.export(it) } != null }.getOrDefault(false)
                    }
                    toast(if (ok) saved else writeFailed)
                }
            }
            val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openInputStream(uri)?.use { graph.backup.import(it) } }.getOrNull()
                    }
                    toast(if (result != null) Strings.get(R.string.settings_backup_restored, result.progress, result.list) else notBackup)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(stringResource(R.string.settings_backup_export), HIcons.Download, onClick = {
                    export.launch("pierr-backup-${java.time.LocalDate.now()}.json")
                }, modifier = Modifier.weight(1f))
                GlassButton(stringResource(R.string.settings_backup_import), HIcons.Refresh, onClick = {
                    import.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }, modifier = Modifier.weight(1f))
            }
        }

        if (BuildConfig.SELF_UPDATE) {
            Section(stringResource(R.string.settings_updates_title), stringResource(R.string.settings_updates_subtitle, BuildConfig.VERSION_NAME)) {
                val update by graph.updater.state.collectAsStateWithLifecycle()
                ToggleRow(stringResource(R.string.settings_updates_toggle), settings.checkUpdates) { on -> graph.settings.update { it.copy(checkUpdates = on) } }
                Spacer(Modifier.height(12.dp))
                if (update is UpdateState.Idle) {
                    var checking by remember { mutableStateOf(false) }
                    GlassButton(stringResource(if (checking) R.string.settings_checking else R.string.settings_check_now), HIcons.Refresh, onClick = {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                runCatching { graph.updater.check() }
                                    .onSuccess { if (it == null) toast(upToDate) }
                                    .onFailure { toast(it.message ?: checkFailed) }
                                checking = false
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth())
                } else {
                    UpdateCard(update)
                }
            }
        }

        Text(
            stringResource(R.string.settings_version_footer, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = PierrColors.TextFaint,
            modifier = Modifier.padding(top = 24.dp).align(Alignment.CenterHorizontally),
        )
    }
}

private fun syncSummary(addons: Int, continueWatching: Int, added: Int): String = buildList {
    add(Strings.plural(R.plurals.settings_sync_addons, addons, addons))
    if (continueWatching > 0) add(Strings.get(R.string.settings_sync_continue_watching, continueWatching))
    if (added > 0) add(Strings.plural(R.plurals.settings_sync_added, added, added))
}.joinToString(" · ")

/** Color, edge, font and height of the subtitles, over a preview of how they will look. */
@Composable
private fun SubtitleStyleOptions(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    Label(stringResource(R.string.settings_subtitle_style))
    Box(
        Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF3A4A5E), Color(0xFF1B2430), Color(0xFF0B0F14)))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val bottom = when (settings.subtitlePosition) {
            "low" -> 6.dp
            "high" -> 30.dp
            else -> 14.dp
        }
        StyledSubtitle(
            stringResource(R.string.settings_subtitle_sample), settings, (16 * settings.subtitleScale).sp,
            Modifier.padding(bottom = bottom, start = 12.dp, end = 12.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
    Label(stringResource(R.string.settings_subtitle_color))
    Choice(
        listOf(
            "white" to stringResource(R.string.settings_color_white),
            "yellow" to stringResource(R.string.settings_color_yellow),
            "cyan" to stringResource(R.string.settings_color_cyan),
        ),
        settings.subtitleColor,
    ) { v -> update { it.copy(subtitleColor = v) } }
    Spacer(Modifier.height(10.dp))
    Label(stringResource(R.string.settings_subtitle_edge))
    Choice(
        listOf(
            "outline" to stringResource(R.string.settings_edge_outline),
            "shadow" to stringResource(R.string.settings_edge_shadow),
            "box" to stringResource(R.string.settings_edge_box),
        ),
        settings.subtitleEdge,
    ) { v -> update { it.copy(subtitleEdge = v) } }
    Spacer(Modifier.height(10.dp))
    Label(stringResource(R.string.settings_subtitle_font))
    Choice(
        listOf(
            "medium" to stringResource(R.string.settings_font_medium),
            "bold" to stringResource(R.string.settings_font_bold),
            "serif" to stringResource(R.string.settings_font_serif),
        ),
        settings.subtitleFont,
    ) { v -> update { it.copy(subtitleFont = v) } }
    Spacer(Modifier.height(10.dp))
    Label(stringResource(R.string.settings_subtitle_position))
    Choice(
        listOf(
            "low" to stringResource(R.string.settings_position_low),
            "normal" to stringResource(R.string.settings_position_normal),
            "high" to stringResource(R.string.settings_position_high),
        ),
        settings.subtitlePosition,
    ) { v -> update { it.copy(subtitlePosition = v) } }
}

@Composable
private fun Section(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(PierrColors.Surface)
            .border(1.dp, PierrColors.Outline, RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PierrColors.TextDim, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = PierrColors.TextDim, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, secret: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PierrColors.Accent,
            unfocusedBorderColor = PierrColors.Outline,
            focusedLabelColor = PierrColors.Accent,
            cursorColor = PierrColors.Accent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Choice(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PierrColors.SurfaceHigh).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (active) PierrColors.SurfaceHighest else PierrColors.SurfaceHigh)
                    .clickable { onSelect(value) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Two lines when it must ("Spanish (Latin America)" next to three other choices).
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) PierrColors.Accent else PierrColors.TextDim,
                    maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = PierrColors.Accent, checkedThumbColor = PierrColors.OnAccent))
    }
}

@Composable
private fun AddonRow(addon: AddonEntry, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(PierrColors.SurfaceHigh), contentAlignment = Alignment.Center) {
            if (addon.logo != null) AsyncImage(addon.logo, null, modifier = Modifier.size(36.dp))
            else Icon(HIcons.Link, null, tint = PierrColors.TextDim, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val streams = stringResource(R.string.settings_addon_streams)
            val subtitles = stringResource(R.string.settings_addon_subtitles)
            Text(addon.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                addon.resources.joinToString(" · ") { if (it.name == "stream") streams else if (it.name == "subtitles") subtitles else it.name },
                style = MaterialTheme.typography.bodySmall, color = PierrColors.TextFaint, maxLines = 1,
            )
        }
        Icon(
            HIcons.Delete, stringResource(R.string.common_remove), tint = PierrColors.TextFaint,
            modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onRemove).padding(8.dp),
        )
        Switch(addon.enabled, onToggle, colors = SwitchDefaults.colors(checkedTrackColor = PierrColors.Accent, checkedThumbColor = PierrColors.OnAccent))
    }
}
