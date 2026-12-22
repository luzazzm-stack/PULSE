package app.pulse.ui

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pulse.Floating
import app.pulse.HomeViewModel
import app.pulse.LocalMusicViewModel
import app.pulse.SearchViewModel
import app.pulse.SettingsViewModel
import app.pulse.core.AUDIO_PERMISSION
import app.pulse.core.AuthStore
import app.pulse.core.BrowseResult
import app.pulse.core.FavoritesStore
import app.pulse.core.HistoryStore
import app.pulse.core.HomeShelf
import app.pulse.core.LibrarySort
import app.pulse.core.Lyrics
import app.pulse.core.LyricsFinder
import app.pulse.core.MoodCategory
import app.pulse.core.Playlist
import app.pulse.core.PlaylistStore
import app.pulse.core.SongGroup
import app.pulse.core.StoragePromptStore
import app.pulse.core.StreamItem
import app.pulse.core.WebCleanupStore
import app.pulse.core.YtMusic
import app.pulse.core.clearWebSession
import app.pulse.core.hasAudioPermission
import app.pulse.core.hasWebViewData
import app.pulse.core.mostPlayed
import app.pulse.core.songCount
import app.pulse.download.DlFormat
import app.pulse.download.DlStatus
import app.pulse.download.DownloadItem
import app.pulse.download.DownloadManager
import app.pulse.download.PublicStore
import app.pulse.download.toPlayable
import app.pulse.playback.PlayerViewModel
import app.pulse.playback.SongCache
import app.pulse.ui.components.AnimSpecs
import app.pulse.ui.components.AnimatedOverlay
import app.pulse.ui.components.BottomBar
import app.pulse.ui.components.CoverFlight
import app.pulse.ui.components.CoverFlightLayer
import app.pulse.ui.components.DragSheet
import app.pulse.ui.components.LocalCoverFlight
import app.pulse.ui.components.MiniPlayer
import app.pulse.ui.components.PlayerSheetState
import app.pulse.ui.components.PulseTab
import app.pulse.ui.screens.AddToPlaylistSheet
import app.pulse.ui.screens.CategoryScreen
import app.pulse.ui.screens.ChoiceSheet
import app.pulse.ui.screens.CollectionEdit
import app.pulse.ui.screens.CollectionScreen
import app.pulse.ui.screens.ConfirmDialog
import app.pulse.ui.screens.DetailScreen
import app.pulse.ui.screens.DownloadsScreen
import app.pulse.ui.screens.EqualizerScreen
import app.pulse.ui.screens.HomeScreen
import app.pulse.ui.screens.LibraryScreen
import app.pulse.ui.screens.LoginScreen
import app.pulse.ui.screens.LyricsScreen
import app.pulse.ui.screens.NameDialog
import app.pulse.ui.screens.NowPlayingScreen
import app.pulse.ui.screens.OverflowSheet
import app.pulse.ui.screens.PlayerActions
import app.pulse.ui.screens.QueueSheet
import app.pulse.ui.screens.SearchScreen
import app.pulse.ui.screens.SettingsScreen
import app.pulse.ui.screens.VideoScreen
import app.pulse.ui.screens.speedText
import app.pulse.ui.theme.Bg0
import app.pulse.ui.theme.Bg2
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// AnimatedContent keys for the main content layer (tabs use the PulseTab value itself).
private const val DETAIL_LAYER = "detail"
private const val CATEGORY_LAYER = "category"
private const val PAGE_LAYER = "page"

/** Which [CollectionScreen] is open. A playlist by id, so the page follows its edits. */
private sealed interface SongPage {
    data class OfPlaylist(val id: String) : SongPage
    data class OfGroup(val group: SongGroup) : SongPage
    data object History : SongPage
}

private class Confirm(val title: String, val text: String, val action: String, val run: () -> Unit)

/** MediaStore row id of a content:// uri (the same id in the Downloads and Audio views), or null for anything else. */
private fun mediaRowId(s: String): Long? {
    if (!s.startsWith("content://")) return null
    val uri = Uri.parse(s)
    if (uri.authority != MediaStore.AUTHORITY) return null   // another provider's document id is not a MediaStore row
    return runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it >= 0 }
}

/** A picked folder's readable name — "Music/Songs", "Phone storage", "SD card/Music" — from its tree document id. */
private fun folderLabel(tree: Uri): String {
    val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
    if (tree.authority != "com.android.externalstorage.documents") return id
    val path = id.substringAfter(':', "")
    return if (id.substringBefore(':') == "primary") path.ifEmpty { "Phone storage" }
    else "SD card" + (if (path.isEmpty()) "" else "/$path")
}

@Composable
fun PulseRoot(homeVm: HomeViewModel, searchVm: SearchViewModel, playerVm: PlayerViewModel, settingsVm: SettingsViewModel, localVm: LocalMusicViewModel) {
    val homeState by homeVm.state.collectAsStateWithLifecycle()
    val searchState by searchVm.state.collectAsStateWithLifecycle()
    val playerUi by playerVm.ui.collectAsStateWithLifecycle()
    val downloads by DownloadManager.items.collectAsStateWithLifecycle()
    val settings by settingsVm.state.collectAsStateWithLifecycle()
    val connected by AuthStore.connectedFlow.collectAsStateWithLifecycle()
    val sessionExpired by AuthStore.expiredFlow.collectAsStateWithLifecycle()
    val playlists by PlaylistStore.playlists.collectAsStateWithLifecycle()
    val likedSet by FavoritesStore.liked.collectAsStateWithLifecycle()
    val localTracks by localVm.tracks.collectAsStateWithLifecycle()
    val localScanning by localVm.scanning.collectAsStateWithLifecycle()
    val localScanned by localVm.scanned.collectAsStateWithLifecycle()
    val onWifi by DownloadManager.onWifi.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Below Android 10, publishing to shared storage needs WRITE_EXTERNAL_STORAGE; a grant moves app-storage
    // downloads out. Once READ is held (same permission group) the system grants WRITE without a dialog, so it's
    // requested whenever that's the case — once per session, so a policy denial can't loop through ON_RESUME.
    val writePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) DownloadManager.migrateToPublic()
    }
    var legacyWriteTried by remember { mutableStateOf(false) }
    val ensureLegacyWrite: () -> Unit = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !legacyWriteTried &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            legacyWriteTried = true
            writePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    // Device music-library permission + one-shot scan for the Downloads "On this device" section.
    var hasAudio by remember { mutableStateOf(hasAudioPermission(context)) }
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudio = granted
        if (granted) {
            localVm.scan(force = true)
            ensureLegacyWrite()
        }
    }
    LaunchedEffect(Unit) { if (hasAudio) localVm.scan() }

    // Re-check the audio permission on every RESUME, so a grant made from system Settings (after the in-app
    // request was permanently denied) is picked up without needing a full app restart.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasAudioPermission(context)
                if (granted != hasAudio) { hasAudio = granted; if (granted) localVm.scan(force = true) }
                // Downloads are ordinary files now: drop ones deleted in the Files app, and (below Android 10) pick up
                // a storage grant made in system Settings — or complete a READ grant to WRITE, which needs no dialog.
                DownloadManager.refreshNetwork()
                DownloadManager.reconcile()
                DownloadManager.keepAlive()   // in case Android refused the download service at a background start
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    ensureLegacyWrite()
                    DownloadManager.migrateToPublic()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Older versions left the Google session in the sign-in WebView's data after capturing it: clear that once.
    // The app's own encrypted copy (AuthStore) is separate and stays.
    LaunchedEffect(Unit) {
        if (!WebCleanupStore.done(context)) {
            if (hasWebViewData(context)) clearWebSession()
            WebCleanupStore.setDone(context)
        }
    }

    // Below Android 10 with no storage permission at all: ask once ever (persisted, device-local) when the first
    // download exists; until it's granted downloads stay in app storage.
    LaunchedEffect(downloads.isNotEmpty()) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && downloads.isNotEmpty() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED &&
            !StoragePromptStore.asked(context)
        ) {
            StoragePromptStore.setAsked(context)
            writePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    // Settings → Download location: the system folder picker. The grant is persisted so downloads keep writing
    // there after a restart. Earlier folders' grants are kept — songs already saved there must stay playable.
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
                .onSuccess {
                    val label = folderLabel(uri)
                    settingsVm.setDownloadFolder(uri.toString(), label)
                    Toast.makeText(context, "New downloads will be saved to $label", Toast.LENGTH_SHORT).show()
                }
                .onFailure { Toast.makeText(context, "Couldn't use that folder — pick another", Toast.LENGTH_SHORT).show() }
        }
    }
    val presetFolder = settings.downloadRelPath ?: PublicStore.DEFAULT_REL_PATH
    val customFolderLabel = settings.downloadTreeUri?.let { settings.downloadFolderLabel ?: "Custom folder" }

    // Published downloads are in shared storage, so the device scan finds them too — hide the ones the Downloads
    // list already shows (same MediaStore row id; ones at a known path the scan itself skips). Keyed on the id
    // SET, which only changes when a download lands or goes — progress ticks don't re-filter the library.
    // Every download row id seen this session stays hidden: the scan is a snapshot, so a removed (or reconciled-away)
    // download would otherwise come back under On this device as a dead row until the next Rescan.
    val seenOwnRowIds = remember { HashSet<Long>() }
    val ownRowIds = remember(downloads) {
        downloads.mapNotNullTo(HashSet<Long>()) { d -> d.filePath?.let(::mediaRowId) }.also { seenOwnRowIds.addAll(it) }
    }
    val deviceTracks = remember(localTracks, ownRowIds) {
        if (seenOwnRowIds.isEmpty()) localTracks else localTracks.filterNot { mediaRowId(it.url) in seenOwnRowIds }
    }

    var tab by remember { mutableStateOf(PulseTab.Home) }
    val sheet = remember { PlayerSheetState(scope) }
    val flight = remember { CoverFlight(scope) }
    // A page of songs that live in the app (a playlist, an artist or album of the library, the history).
    var page by remember { mutableStateOf<SongPage?>(null) }
    var lastPage by remember { mutableStateOf<SongPage?>(null) }   // still drawn while it leaves
    if (page != null && page != lastPage) lastPage = page
    val history by HistoryStore.played.collectAsStateWithLifecycle()
    var showSort by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var showConfirm by remember { mutableStateOf(false) }
    // The song a new playlist starts with; null when it was made from the Library's own button.
    var newPlaylistTrack by remember { mutableStateOf<StreamItem?>(null) }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    var showPicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf<Lyrics?>(null) }
    var showSleep by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var fullScreen by remember { mutableStateOf(false) }
    val floating by Floating.active.collectAsStateWithLifecycle()
    val activity = context as? Activity
    // The menu was opened from the player: it then has the player's own rows too.
    var overflowOfPlayer by remember { mutableStateOf(false) }
    var historyTab by remember { mutableStateOf(0) }
    var savedMb by remember { mutableStateOf<Int?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showAddPlaylist by remember { mutableStateOf(false) }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var overflowTrack by remember { mutableStateOf<StreamItem?>(null) }
    // The track the DownloadPicker was opened FOR. The picker is reachable from NowPlaying (current
    // track) AND from any overflow sheet (that sheet's track) — resolving the target at pick time
    // via playerUi.current downloaded the wrong track from Search/Detail overflow menus.
    var pickerTarget by remember { mutableStateOf<StreamItem?>(null) }
    var detailBrowseId by remember { mutableStateOf<String?>(null) }
    var detailResult by remember { mutableStateOf<BrowseResult?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf(false) }
    // Bumped by DetailScreen's Retry button to re-run the effect for the same browseId.
    var detailAttempt by remember { mutableStateOf(0) }
    // The tapped "Moods & genres" tile — non-null shows CategoryScreen (YT's curated page for that
    // category) above the tab content but below the Detail/NowPlaying/sheet overlays.
    var categoryTarget by remember { mutableStateOf<MoodCategory?>(null) }
    var categoryShelves by remember { mutableStateOf<List<HomeShelf>?>(null) }
    var categoryLoading by remember { mutableStateOf(false) }
    var categoryError by remember { mutableStateOf(false) }
    // Bumped by CategoryScreen's Retry button to re-run the effect for the same category.
    var categoryAttempt by remember { mutableStateOf(0) }
    // Last non-null category, kept so CategoryScreen can still draw its title during the exit
    // animation (categoryTarget itself is nulled instantly on back/dismiss). Never cleared —
    // categoryShelves/detailResult follow the same keep-until-next-open pattern.
    var lastCategory by remember { mutableStateOf<MoodCategory?>(null) }
    if (categoryTarget != null && categoryTarget != lastCategory) lastCategory = categoryTarget

    LaunchedEffect(categoryTarget, categoryAttempt) {
        val cat = categoryTarget
        val id = cat?.browseId
        if (cat != null && id != null) {
            categoryLoading = true
            categoryShelves = null
            categoryError = false
            // categoryPage() throws on hard failure (like browse()) — surface it as the error state
            // with Retry instead of a spinner that never resolves.
            val r = withContext(Dispatchers.IO) { runCatching { YtMusic.categoryPage(id, cat.params) } }
            categoryShelves = r.getOrNull()
            categoryError = r.isFailure
            categoryLoading = false
        }
    }

    LaunchedEffect(detailBrowseId, detailAttempt) {
        val id = detailBrowseId
        if (id != null) {
            detailLoading = true
            detailResult = null
            detailError = false
            // browse() throws on network failure / rate-limit HTML (instead of returning a hollow
            // "Playlist, 0 tracks" page) — keep the failure distinct from "still loading", or every
            // rate-limited open would sit on DetailScreen's spinner forever with no way out.
            val r = withContext(Dispatchers.IO) { runCatching { YtMusic.browse(id) } }
            detailResult = r.getOrNull()
            detailError = r.isFailure
            detailLoading = false
        }
    }

    val play = remember(playerVm) { { list: List<StreamItem>, i: Int -> playerVm.playList(list, i) } }
    // Downloaded and on-device music play as ONE library: a tap anywhere queues the completed downloads and then
    // the on-device songs, starting at the tapped one, so Next / Previous / shuffle reach both. (A one-song queue —
    // the old playLocalFile — left them with nothing to do.) The Downloads page builds its own queue from the
    // lists it shows; the Library tab's downloads use the full device list.
    val playYourMusic = remember(playerVm) { { queue: List<StreamItem>, i: Int -> playerVm.playList(queue, i, "Your music") } }
    val removeDl = remember { { dl: DownloadItem -> DownloadManager.remove(dl) } }

    val startConnect: () -> Unit = { showLogin = true }

    val closeDetail: () -> Unit = { detailBrowseId = null; flight.goBack() }
    LaunchedEffect(Unit) { searchVm.loadCategories() }   // Home's mood chips

    // Back navigation — exactly one is enabled at a time. The when-cascade mirrors z-order top-down,
    // and its conditions MUST stay consistent with the enabled-expression: categoryTarget sits BELOW
    // detail (a category card can open DetailScreen on top) and ABOVE the plain tab.
    BackHandler(enabled = fullScreen || showSleep || showSpeed || showEqualizer || showLogin || showConfirm || showRename || showSort || showNewPlaylist || showAddPlaylist || showOverflow || showPicker || showLyrics || showQueue || showSettings || sheet.open || detailBrowseId != null || categoryTarget != null || page != null || tab != PulseTab.Home) {
        when {
            fullScreen -> fullScreen = false
            showSleep -> showSleep = false
            showSpeed -> showSpeed = false
            showEqualizer -> showEqualizer = false
            showLogin -> showLogin = false
            showConfirm -> showConfirm = false
            showRename -> showRename = false
            showSort -> showSort = false
            showNewPlaylist -> showNewPlaylist = false
            showAddPlaylist -> showAddPlaylist = false
            showOverflow -> showOverflow = false
            showPicker -> showPicker = false
            showLyrics -> showLyrics = false
            showQueue -> showQueue = false
            showSettings -> showSettings = false
            sheet.open -> sheet.collapse()
            detailBrowseId != null -> closeDetail()
            categoryTarget != null -> categoryTarget = null
            page != null -> page = null
            else -> tab = PulseTab.Home
        }
    }

    LaunchedEffect(sessionExpired) {
        if (sessionExpired) Toast.makeText(context, "YouTube signed you out — sign in again in Settings", Toast.LENGTH_LONG).show()
    }

    LaunchedEffect(playerUi.error) {
        if (playerUi.error != null) Toast.makeText(context, playerUi.error, Toast.LENGTH_SHORT).show()
    }

    // When playback is fully cleared (notification Close), close any open player overlay so it doesn't
    // auto-reopen the next time a track starts.
    LaunchedEffect(playerUi.hasCurrent) {
        if (!playerUi.hasCurrent) { sheet.collapse(); showQueue = false; showLyrics = false; showSleep = false; showSpeed = false }
    }
    val curUrl = playerUi.current?.url

    // Account-like bookkeeping, session-scoped and in-memory. likeStatusChecked: videoIds whose
    // account likeStatus was already fetched this session — one "next" call per track, ever.
    // userToggledLikes: videoIds the user hearted/unhearted themselves this session — account
    // reconciliation must never overwrite those (the user's own tap is fresher than any fetch).
    val likeStatusChecked = remember { mutableSetOf<String>() }
    val userToggledLikes = remember { mutableSetOf<String>() }

    // Reflect the ACCOUNT's truth on the heart: when the playing track changes while connected, ask
    // YouTube for its like state once per videoId per session and reconcile the local FavoritesStore
    // (add on LIKE, remove on INDIFFERENT — idempotent, so no flicker when they already agree).
    // Null status (offline, expired session, shape change) changes nothing.
    LaunchedEffect(curUrl, connected) {
        val url = curUrl ?: return@LaunchedEffect
        if (!connected) return@LaunchedEffect
        // Local files have no ?v= — getQueryParameter returns null and we bail.
        val vid = runCatching { android.net.Uri.parse(url).getQueryParameter("v") }.getOrNull() ?: return@LaunchedEffect
        if (vid in userToggledLikes || !likeStatusChecked.add(vid)) return@LaunchedEffect
        val status = withContext(Dispatchers.IO) { runCatching { YtMusic.likeStatus(vid) }.getOrNull() }
        if (vid in userToggledLikes) return@LaunchedEffect   // user tapped the heart while the fetch was in flight
        when (status) {
            "LIKE" -> FavoritesStore.add(url)
            "INDIFFERENT" -> FavoritesStore.remove(url)
        }
    }

    // The song's length decides which timing fits, so wait until it is known.
    val lyricsLength = if (playerUi.loading) 0L else playerUi.durationMs / 1000
    LaunchedEffect(showLyrics, curUrl, lyricsLength > 0) {
        // Cleared before anything else: a search cancelled by a track change never gets to clear its own spinner.
        lyrics = null
        lyricsLoading = false
        val song = playerUi.current
        if (showLyrics && song != null) {
            lyricsLoading = true
            if (lyricsLength == 0L) delay(4000)   // no length after all: go without
            val vid = runCatching { Uri.parse(song.url).getQueryParameter("v") }.getOrNull()
            lyrics = withContext(Dispatchers.IO) { runCatching { LyricsFinder.find(song, lyricsLength, vid) }.getOrNull() }
            lyricsLoading = false
        }
    }
    LaunchedEffect(showSettings, settings.cacheMb) { if (showSettings) savedMb = withContext(Dispatchers.IO) { SongCache.usedMb(context) } }

    val videoShown = playerUi.videoMode && playerUi.hasCurrent && (sheet.settled || fullScreen)
    LaunchedEffect(playerUi.videoMode, playerUi.hasCurrent) { if (!playerUi.videoMode || !playerUi.hasCurrent) fullScreen = false }
    LaunchedEffect(videoShown, playerUi.isPlaying) { activity?.let { Floating.want(it, videoShown && playerUi.isPlaying) } }
    val nowAt: () -> Long = { playerVm.exoPlayer()?.takeIf { it.mediaItemCount > 0 }?.currentPosition ?: playerUi.positionMs }

    CompositionLocalProvider(LocalCoverFlight provides flight) {
    Box(Modifier.fillMaxSize().background(Bg0)) {
        Box(Modifier.fillMaxSize()) {
            // Layer key: detail wins over category wins over the plain tab — same precedence the
            // old if/else chain had. AnimatedContent keeps the OUTGOING layer composed during its
            // exit; the data it reads (detailResult / categoryShelves / lastCategory) is only
            // cleared on the NEXT open, never on close, so the exit frames stay fully drawn.
            val contentLayer: Any = when {
                detailBrowseId != null -> DETAIL_LAYER
                categoryTarget != null -> CATEGORY_LAYER
                page != null -> PAGE_LAYER
                else -> tab
            }
            AnimatedContent(
                targetState = contentLayer,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val enteringOverlay = targetState == DETAIL_LAYER || targetState == CATEGORY_LAYER || targetState == PAGE_LAYER
                    val leavingOverlay = initialState == DETAIL_LAYER || initialState == CATEGORY_LAYER || initialState == PAGE_LAYER
                    val transform = when {
                        // A cover is flying between the two pages: they only fade, so it has still ground to land on.
                        flight.flying -> fadeIn(AnimSpecs.normal()) togetherWith fadeOut(AnimSpecs.normal())
                        // Detail closing back to the Category beneath it: play the CLOSE motion —
                        // the revealed category simply fades in while the exiting detail (kept on
                        // top via its entry zIndex) fades + sinks. Must precede enteringOverlay,
                        // which matches this pair too and would play the open transform on a back.
                        initialState == DETAIL_LAYER && targetState == CATEGORY_LAYER ->
                            fadeIn(AnimSpecs.normal()) togetherWith (fadeOut(AnimSpecs.fast()) + slideOutVertically(AnimSpecs.fast()) { it / 20 })
                        // Overlay opens: fade + slight rise over a fading tab.
                        enteringOverlay -> (fadeIn(AnimSpecs.normal()) + slideInVertically(AnimSpecs.normal()) { it / 20 }) togetherWith fadeOut(AnimSpecs.fast())
                        // Overlay closes: it fades + sinks (kept on top via its entry zIndex).
                        leavingOverlay -> fadeIn(AnimSpecs.normal()) togetherWith (fadeOut(AnimSpecs.fast()) + slideOutVertically(AnimSpecs.fast()) { it / 20 })
                        // Tab <-> tab: a short step in the direction of the tapped tab.
                        else -> {
                            val dir = if ((targetState as? PulseTab)?.ordinal ?: 0 > ((initialState as? PulseTab)?.ordinal ?: 0)) 1 else -1
                            (fadeIn(AnimSpecs.normal()) + slideInHorizontally(AnimSpecs.normal()) { dir * it / 12 }) togetherWith
                                (fadeOut(AnimSpecs.fast()) + slideOutHorizontally(AnimSpecs.normal()) { -dir * it / 12 })
                        }
                    }
                    // Detail above category above tabs — an exiting layer keeps the zIndex it
                    // entered with, so a closing Detail slides out OVER what it reveals.
                    transform.targetContentZIndex = when (targetState) {
                        DETAIL_LAYER -> 2f
                        CATEGORY_LAYER -> 1f
                        PAGE_LAYER -> 0.5f
                        else -> 0f
                    }
                    transform
                },
                label = "contentLayer",
            ) { layer ->
                if (layer == DETAIL_LAYER) {
                    DetailScreen(
                        result = detailResult, loading = detailLoading, error = detailError, currentUrl = curUrl, isPlaying = playerUi.isPlaying,
                        onBack = closeDetail,
                        onRetry = { detailAttempt++ },
                        onPlay = { list, i -> playerVm.playList(list, i, detailResult?.title ?: "Emma") },
                        onShuffle = { playerVm.playList(it.shuffled(), 0, detailResult?.title ?: "Emma") },
                        onDownloadAll = { list, audio -> DownloadManager.enqueueAll(context, list, if (audio) DlFormat.M4A else DlFormat.MP4) },
                        onDownloadTrack = { t, audio -> DownloadManager.enqueue(context, t.url, t.title, t.uploader, t.thumbnailUrl, if (audio) DlFormat.M4A else DlFormat.MP4); Toast.makeText(context, "Download started", Toast.LENGTH_SHORT).show() },
                        onMore = { detailResult?.tracks?.firstOrNull()?.let { overflowTrack = it; overflowOfPlayer = false; showOverflow = true } },
                        audioByDefault = !settings.defaultVideo,
                    )
                } else if (layer == CATEGORY_LAYER) {
                    // Below DetailScreen (a category card can open one on top), above the tab content.
                    CategoryScreen(
                        title = (categoryTarget ?: lastCategory)?.name ?: "",
                        shelves = categoryShelves, loading = categoryLoading, error = categoryError, currentUrl = curUrl,
                        onBack = { categoryTarget = null },
                        onRetry = { categoryAttempt++ },
                        onPlay = play,
                        onOpenDetail = { detailBrowseId = it },
                        onBrowse = { q -> categoryTarget = null; searchVm.searchFor(q); tab = PulseTab.Search },
                    )
                } else if (layer == PAGE_LAYER) {
                    val p = page ?: lastPage
                    val playlist = (p as? SongPage.OfPlaylist)?.let { o -> playlists.firstOrNull { it.id == o.id } }
                    val group = (p as? SongPage.OfGroup)?.group
                    val tracks = playlist?.tracks ?: group?.tracks ?: if (p == SongPage.History) remember(history, historyTab) { (if (historyTab == 1) history.mostPlayed() else history).map { it.track } } else emptyList()
                    val title = playlist?.name ?: group?.name ?: if (p == SongPage.History) (if (historyTab == 1) "Most played" else "Recently played") else ""
                    CollectionScreen(
                        title = title,
                        subtitle = group?.subtitle ?: songCount(tracks.size),
                        tracks = tracks,
                        emptyText = if (p == SongPage.History) (if (historyTab == 1) "Songs you play more than once show up here." else "Songs you play show up here.") else "No songs yet. Tap ⋮ next to a song, then Add to playlist.",
                        currentUrl = curUrl, isPlaying = playerUi.isPlaying,
                        onBack = { page = null },
                        onPlay = { i -> playerVm.playList(tracks, i, title) },
                        onShuffle = { playerVm.shuffleAll(tracks, title) },
                        onMore = { t -> overflowTrack = t; overflowOfPlayer = false; showOverflow = true },
                        edit = playlist?.let { pl ->
                            CollectionEdit(
                                onRename = { renaming = pl; showRename = true },
                                onDelete = {
                                    confirm = Confirm("Delete ${pl.name}?", "The playlist goes away. Its songs stay wherever they are.", "Delete") { PlaylistStore.delete(pl.id); page = null }
                                    showConfirm = true
                                },
                                onRemove = { i -> pl.tracks.getOrNull(i)?.let { PlaylistStore.removeTrack(pl.id, it.url) } },
                                onMove = { a, b -> PlaylistStore.moveTrack(pl.id, a, b) },
                            )
                        },
                        tabs = if (p == SongPage.History) listOf("Recent", "Most played") else emptyList(), tab = historyTab, onTab = { historyTab = it },
                        extra = if (p == SongPage.History) Icons.Rounded.DeleteOutline to {
                            confirm = Confirm("Clear history?", "The list of played songs is emptied. Songs, playlists and likes stay.", "Clear") { HistoryStore.clear() }
                            showConfirm = true
                        } else null,
                    )
                } else when (layer as PulseTab) {
                PulseTab.Home -> HomeScreen(
                    homeState, curUrl, play,
                    onBrowse = { q -> searchVm.searchFor(q); tab = PulseTab.Search },
                    onOpenDetail = { detailBrowseId = it },
                    onRetry = { homeVm.load() },
                    onSettings = { showSettings = true },
                    onOpenDownloads = { tab = PulseTab.Downloads },
                    onHistory = { page = SongPage.History },
                    moods = remember(searchState.categories) { searchState.categories.filter { it.browseId != null }.take(12) },
                    onOpenMood = { categoryTarget = it },
                    sessionExpired = sessionExpired,
                    onReconnect = startConnect,
                )
                PulseTab.Search -> SearchScreen(
                    searchState, curUrl, playerUi.isPlaying,
                    onQuery = searchVm::setQuery, onSearch = searchVm::search,
                    onSearchFor = { q -> searchVm.searchFor(q) }, onClearRecents = searchVm::clearRecents,
                    onClearQuery = searchVm::clearQuery, onPlay = play,
                    onTab = searchVm::setTab,
                    onLoadCategories = searchVm::loadCategories,
                    onRequestArt = searchVm::requestCategoryArt,
                    onOpenCategory = { categoryTarget = it },
                    onDownload = { t -> DownloadManager.enqueue(context, t.url, t.title, t.uploader, t.thumbnailUrl, if (settings.defaultVideo) DlFormat.MP4 else DlFormat.M4A); Toast.makeText(context, "Download started", Toast.LENGTH_SHORT).show() },
                    onMore = { t -> overflowTrack = t; overflowOfPlayer = false; showOverflow = true },
                    onOpenPage = { detailBrowseId = it },
                )
                PulseTab.Library -> LibraryScreen(
                    downloads, deviceTracks, playlists,
                    sort = settings.librarySort,
                    onSort = { showSort = true },
                    // Library lists the completed downloads too: same one-library queue as the Downloads tab.
                    onPlay = { shown, dl ->
                        val queue = shown.mapNotNull { it.toPlayable() } + deviceTracks
                        playYourMusic(queue, queue.indexOfFirst { it.url == dl.filePath }.coerceAtLeast(0))
                    },
                    onOpenPlaylist = { page = SongPage.OfPlaylist(it.id) },
                    onOpenGroup = { page = SongPage.OfGroup(it) },
                    onNewPlaylist = { newPlaylistTrack = null; showNewPlaylist = true },
                    onOpenDownloads = { tab = PulseTab.Downloads },
                    connected = connected,
                    onOpenLiked = { if (connected) detailBrowseId = YtMusic.LIKED_BROWSE_ID else startConnect() },
                )
                PulseTab.Downloads -> DownloadsScreen(
                    items = downloads,
                    localTracks = deviceTracks,
                    hasAudioPermission = hasAudio,
                    scanningLocal = localScanning,
                    onRequestPermission = { audioPermLauncher.launch(AUDIO_PERMISSION) },
                    onRescanLocal = { localVm.scan(force = true) },
                    onPlay = playYourMusic, onRemove = removeDl,
                    onRetry = { DownloadManager.enqueue(context, it.url, it.title, it.uploader, it.thumbnailUrl, it.format) },
                    onBrowse = { tab = PulseTab.Home },
                    onOpenSettings = { showSettings = true },
                    waitingForWifi = settings.wifiOnly && !onWifi,
                    // Downloaded + on-device songs as ONE shuffled queue.
                    onShuffle = { dls, locals ->
                        val downloaded = dls.mapNotNull { it.toPlayable() }
                        android.util.Log.i("PULSE", "shuffle: ${downloaded.size} downloads + ${locals.size} on-device (scanned=$localScanned, scanning=$localScanning, hasAudio=$hasAudio)")
                        if (!localScanned) {
                            // Right after a cold start the device scan may not have finished — or started — when
                            // Shuffle is tapped, and a queue built now would be downloads only. Make sure it runs,
                            // wait for it (bounded), then merge its result.
                            Toast.makeText(context, "Adding your device's music…", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                localVm.scan()
                                withTimeoutOrNull(15_000) { localVm.scanned.first { it } }
                                val device = localVm.tracks.value.filterNot { mediaRowId(it.url) in seenOwnRowIds }
                                android.util.Log.i("PULSE", "shuffle after scan: ${downloaded.size} downloads + ${device.size} on-device")
                                playerVm.shuffleAll(downloaded + device, "Downloads")
                            }
                        } else {
                            playerVm.shuffleAll(downloaded + locals, "Downloads")
                        }
                    },
                )
                }
            }
        }

        CoverFlightLayer(flight)

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            // MiniPlayer pops in (expand + fade, slight spring overshoot) when a track first
            // exists and shrinks away when playback is cleared. MiniPlayer itself remembers the
            // last track so it stays drawn during the exit animation.
            AnimatedOverlay(visible = playerUi.hasCurrent, enter = AnimSpecs.miniPlayerEnter, exit = AnimSpecs.miniPlayerExit) {
                MiniPlayer(playerUi, sheet, onPlayPause = { playerVm.togglePlay() }, onNext = { playerVm.next() })
            }
            // Tapping a bottom tab must also dismiss any open album/playlist/detail/category overlay —
            // otherwise those (which win the branches above the `when (tab)`) keep painting over the tab.
            BottomBar(tab) { selected -> detailBrowseId = null; categoryTarget = null; page = null; tab = selected }
        }

        // The mini player grown to full screen: drawn whenever it is not all the way down.
        if (sheet.shown) {
            NowPlayingScreen(
                sheet = sheet,
                ui = playerUi,
                onPrevTrack = { playerVm.prevTrack() },
                onPlayPause = { playerVm.togglePlay() },
                onNext = { playerVm.next() },
                onPrev = { playerVm.prev() },
                onSeek = { playerVm.seekTo(it) },
                // hasCurrent / current guards: the screen stays clickable through its 250 ms exit
                // slide after clearAll(), and the hasCurrent cleanup effect above never reruns for
                // flags armed AFTER it fired — an unguarded tap on the dying screen would auto-open
                // the overlay on the next play (or open it for a null track via More/Download).
                onDownload = { playerUi.current?.let { pickerTarget = it; showPicker = true } },
                onLyrics = { if (playerUi.hasCurrent) showLyrics = true },
                onQueue = { if (playerUi.hasCurrent) showQueue = true },
                onMore = { playerUi.current?.let { overflowTrack = it; overflowOfPlayer = true; showOverflow = true } },
                player = playerVm.exoPlayer(),
                onToggleVideo = { playerVm.toggleVideoMode() },
                source = playerUi.source,
                liked = curUrl != null && curUrl in likedSet,
                onToggleLike = {
                    curUrl?.let { url ->
                        val nowLiked = url !in likedSet
                        FavoritesStore.toggle(url)   // offline-first: the heart flips locally right away, always
                        // Mark the tap even when DISCONNECTED — the reconciliation effect re-runs on a
                        // mid-session login, and an unmarked offline toggle would get undone by the
                        // account fetch. The user's own tap is fresher than any fetch, always.
                        val vid = runCatching { android.net.Uri.parse(url).getQueryParameter("v") }.getOrNull()
                        if (vid != null) userToggledLikes.add(vid)
                        // Mirror the like onto the user's YouTube account so Liked Music stays in sync.
                        if (connected && vid != null) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { runCatching { YtMusic.rate(vid, nowLiked) }.getOrDefault(false) }
                                // Keep the local state either way (reconciliation can re-sync a later
                                // session) — just tell the user the account didn't get it.
                                if (!ok) Toast.makeText(context, "Couldn't sync like to YouTube", Toast.LENGTH_SHORT).show()
                            }
                        }
                        // Not connected: local-only, silently — exactly today's behavior.
                    }
                },
                onShuffle = { playerVm.toggleShuffle() },
                onRepeat = { playerVm.cycleRepeat() },
                videoElsewhere = fullScreen || floating,
                onFullScreen = { fullScreen = true },
            )
        }

        // Bottom sheets: scrim (inside the sheet composable) fades with the subtree while the
        // whole thing slides up a third — no edits needed inside the Sheet scaffolds.
        AnimatedOverlay(visible = showQueue && playerUi.hasCurrent, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            QueueSheet(
                playerUi, onDismiss = { showQueue = false },
                onJump = { playerVm.jumpTo(it) }, onMove = { a, b -> playerVm.moveInQueue(a, b) }, onRemove = { playerVm.removeFromQueue(it) },
            )
        }

        AnimatedOverlay(visible = showLyrics && playerUi.hasCurrent) {
            val cur = playerUi.current
            LyricsScreen(
                title = cur?.title ?: "", coverUrl = cur?.thumbnailUrl, lyrics = lyrics, loading = lyricsLoading, playing = playerUi.isPlaying,
                position = nowAt, onSeek = { playerVm.seekTo(it) }, onClose = { showLyrics = false },
            )
        }

        AnimatedOverlay(visible = showSettings) {
            Box(Modifier.fillMaxSize().background(Bg0)) {
                SettingsScreen(
                    s = settings,
                    completedDownloads = downloads.count { it.status == DlStatus.Completed },
                    connected = connected,
                    sessionExpired = sessionExpired,
                    onConnect = startConnect,
                    onDisconnect = { scope.launch { AuthStore.clear(context); clearWebSession(); homeVm.load() } },
                    onBack = { showSettings = false },
                    onSetVideo = { settingsVm.setVideo(it) },
                    onSetWifi = { settingsVm.setWifiOnly(it) },
                    onSetPreferVideo = { settingsVm.setPreferVideo(it) },
                    onSetMax = { settingsVm.setMaxConcurrent(it) },
                    onSetStreamKbps = { settingsVm.setStreamKbps(it) },
                    onSetStreamHeight = { settingsVm.setStreamHeight(it) },
                    onSetDownloadHeight = { settingsVm.setDownloadHeight(it) },
                    onSetSimilar = { settingsVm.setSimilarSongs(it) },
                    onSetFade = { settingsVm.setFadeSec(it) },
                    onSetCache = { settingsVm.setCacheMb(it) },
                    onEqualizer = { showEqualizer = true },
                    savedMb = savedMb,
                    onClearSaved = { scope.launch { savedMb = withContext(Dispatchers.IO) { SongCache.clear(context); SongCache.usedMb(context) } } },
                    version = version,
                    downloadLocation = customFolderLabel ?: presetFolder,
                    locationPresets = PublicStore.PRESETS,
                    selectedPreset = if (customFolderLabel == null) presetFolder else null,
                    customFolder = customFolderLabel,
                    onPickPreset = { settingsVm.setDownloadPreset(it) },
                    onPickFolder = {
                        // Some debloated / Go builds ship no system folder picker at all.
                        try {
                            folderPicker.launch(null)
                        } catch (e: android.content.ActivityNotFoundException) {
                            Toast.makeText(context, "No folder picker on this phone — choose one of the folders above", Toast.LENGTH_LONG).show()
                        }
                    },
                )
            }
        }

        AnimatedOverlay(visible = showLogin) {
            Box(Modifier.fillMaxSize().background(Bg0)) {
                LoginScreen(
                    onConnected = { cookies ->
                        scope.launch {
                            AuthStore.save(context, cookies)   // flips AuthStore.connected → HomeViewModel re-fetches
                            clearWebSession()                  // only the encrypted copy remains
                            homeVm.load()                      // signing in again doesn't flip `connected`, so ask
                            showLogin = false
                            Toast.makeText(context, "Connected — your home is personalized now", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onCancel = { showLogin = false },
                )
            }
        }

        // overflowTrack is never cleared on dismiss (only replaced on the next open), so the
        // sheet keeps its row content through the exit slide.
        AnimatedOverlay(visible = showOverflow, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            overflowTrack?.let { t ->
                OverflowSheet(
                    item = t,
                    player = if (overflowOfPlayer) PlayerActions(
                        sleep = { showOverflow = false; showSleep = true },
                        speed = { showOverflow = false; showSpeed = true },
                        equalizer = { showOverflow = false; showEqualizer = true },
                    ) else null,
                    onDismiss = { showOverflow = false },
                    onAddToPlaylist = { showOverflow = false; showAddPlaylist = true },
                    onAddToQueue = { playerVm.addToQueue(t); showOverflow = false; Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show() },
                    onDownload = { pickerTarget = t; showOverflow = false; showPicker = true },
                    onShare = {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, t.url) }, "Share"))
                        showOverflow = false
                    },
                )
            }
        }

        // Declared AFTER the overflow sheet: its onDownload swaps sheets in one handler, so both
        // animations run at once and Box order decides who's on top — the entering picker must
        // rise OVER the exiting overflow + scrim (like overflow -> AddToPlaylist below), not
        // hidden beneath them. Position relative to the other overlays is inert.
        AnimatedOverlay(visible = showPicker, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            DownloadPicker(
                onDismiss = { showPicker = false; pickerTarget = null },
                onPick = { fmt ->
                    pickerTarget?.let { c ->
                        if (!c.url.startsWith("http")) {
                            // A device-library track or a finished download (a content:// uri, or a path below
                            // Android 10) — it's already stored locally; there's nothing to download.
                            Toast.makeText(context, "This song is already on your device", Toast.LENGTH_SHORT).show()
                        } else {
                            DownloadManager.enqueue(context, c.url, c.title, c.uploader, c.thumbnailUrl, fmt)
                            Toast.makeText(context, "Download started — see the Downloads tab", Toast.LENGTH_SHORT).show()
                        }
                    }
                    showPicker = false
                    pickerTarget = null
                },
            )
        }

        AnimatedOverlay(visible = showAddPlaylist, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            AddToPlaylistSheet(
                playlists = playlists,
                onDismiss = { showAddPlaylist = false },
                onNew = { newPlaylistTrack = overflowTrack; showNewPlaylist = true },
                onAdd = { pid -> overflowTrack?.let { PlaylistStore.addTrack(pid, it) }; showAddPlaylist = false; Toast.makeText(context, "Added to playlist", Toast.LENGTH_SHORT).show() },
            )
        }

        // Centered dialog, not sheet-like: fade + subtle scale. Its text-field state still resets
        // per open because AnimatedVisibility disposes content once fully hidden (same as before).
        AnimatedOverlay(visible = showNewPlaylist, enter = AnimSpecs.dialogEnter, exit = AnimSpecs.dialogExit) {
            NameDialog(
                "New playlist", "Create", "",
                onDismiss = { showNewPlaylist = false },
                onDone = { name ->
                    val id = PlaylistStore.create(name.trim())
                    val first = newPlaylistTrack
                    if (first != null) PlaylistStore.addTrack(id, first) else { detailBrowseId = null; categoryTarget = null; page = SongPage.OfPlaylist(id) }
                    showNewPlaylist = false; showAddPlaylist = false
                    if (first != null) Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
                },
            )
        }

        AnimatedOverlay(visible = showRename, enter = AnimSpecs.dialogEnter, exit = AnimSpecs.dialogExit) {
            renaming?.let { pl ->
                NameDialog("Rename playlist", "Save", pl.name, onDismiss = { showRename = false }, onDone = { PlaylistStore.rename(pl.id, it); showRename = false })
            }
        }

        AnimatedOverlay(visible = showConfirm, enter = AnimSpecs.dialogEnter, exit = AnimSpecs.dialogExit) {
            confirm?.let { ask -> ConfirmDialog(ask.title, ask.text, ask.action, onDismiss = { showConfirm = false }, onConfirm = { showConfirm = false; ask.run() }) }
        }

        AnimatedOverlay(visible = showSleep, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            val running = playerUi.sleepAt > 0
            val options = (if (running || playerUi.sleepAtEnd) listOf(0 to "Turn off") else emptyList()) + listOf(5, 10, 15, 30, 45, 60).map { it to "$it minutes" } + (-1 to "When this song ends")
            ChoiceSheet("Stop playing in", options, if (playerUi.sleepAtEnd) -1 else -2, onDismiss = { showSleep = false }) { playerVm.setSleep(it); showSleep = false }
        }

        AnimatedOverlay(visible = showSpeed, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            ChoiceSheet("Playback speed", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it to if (it == 1f) "Normal" else speedText(it) }, playerUi.speed, onDismiss = { showSpeed = false }) { playerVm.setSpeed(it); showSpeed = false }
        }

        AnimatedOverlay(visible = showEqualizer) { EqualizerScreen(onBack = { showEqualizer = false }) }

        AnimatedOverlay(visible = showSort, enter = AnimSpecs.sheetEnter, exit = AnimSpecs.sheetExit) {
            ChoiceSheet("Sort library by", LibrarySort.entries.map { it to it.label }, settings.librarySort, onDismiss = { showSort = false }) { settingsVm.setLibrarySort(it); showSort = false }
        }

        // Above everything: the video on the whole screen, or alone in the small window over other apps.
        val exo = playerVm.exoPlayer()
        if ((fullScreen || (floating && playerUi.videoMode)) && exo != null && playerUi.hasCurrent) {
            VideoScreen(
                playerUi, exo, floating, nowAt,
                onExit = { fullScreen = false },
                onFloat = activity?.takeIf { Floating.possible(it) }?.let { a -> { Floating.start(a) } },
                onPlayPause = { playerVm.togglePlay() }, onNext = { playerVm.next() }, onPrev = { playerVm.prev() }, onSeek = { playerVm.seekTo(it) },
            )
        }
    }
    }
}

@Composable
private fun DownloadPicker(onDismiss: () -> Unit, onPick: (DlFormat) -> Unit) {
    DragSheet(onDismiss) {
        Column(Modifier.padding(20.dp)) {
            Text("Download", color = Tx0, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(10.dp))
            PickerRow(DlFormat.MP4, "Best quality video, larger file", recommended = true, onPick)
            PickerRow(DlFormat.M4A, "Audio only, original quality", recommended = false, onPick)
            PickerRow(DlFormat.MP3, "Audio, converted to MP3 (universal)", recommended = false, onPick)
        }
    }
}

@Composable
private fun PickerRow(fmt: DlFormat, subtitle: String, recommended: Boolean, onPick: (DlFormat) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onPick(fmt) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (fmt == DlFormat.MP4) Icons.Rounded.Videocam else Icons.Rounded.MusicNote, null, tint = Tx0, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(fmt.label, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Tx2, fontSize = 11.sp)
        }
        if (recommended) Text("DEFAULT", color = Red, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
