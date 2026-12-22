package app.pulse.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pulse.core.LibrarySort
import app.pulse.core.Playlist
import app.pulse.core.SongGroup
import app.pulse.core.StreamItem
import app.pulse.core.artistOf
import app.pulse.core.groupByAlbum
import app.pulse.core.groupByArtist
import app.pulse.core.songCount
import app.pulse.download.DlStatus
import app.pulse.download.DownloadItem
import app.pulse.download.toPlayable
import app.pulse.ui.components.AnimSpecs
import app.pulse.ui.components.Thumb
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.theme.Bg1
import app.pulse.ui.theme.Bg2
import app.pulse.ui.theme.Bg3
import app.pulse.ui.theme.Line08
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx3

private enum class LibTab(val label: String) { Songs("Downloaded"), Playlists("Playlists"), Albums("Albums"), Artists("Artists") }

@Composable
fun LibraryScreen(
    downloads: List<DownloadItem>,
    deviceTracks: List<StreamItem>,
    playlists: List<Playlist>,
    sort: LibrarySort,
    onSort: () -> Unit,
    onPlay: (List<DownloadItem>, DownloadItem) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenGroup: (SongGroup) -> Unit,
    onNewPlaylist: () -> Unit,
    onOpenDownloads: () -> Unit,
    connected: Boolean,
    onOpenLiked: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf<LibTab?>(null) }   // null = everything
    val completed = remember(downloads, sort) {
        downloads.filter { it.status == DlStatus.Completed }.let { l ->
            when (sort) {
                LibrarySort.Recent -> l
                LibrarySort.Title -> l.sortedBy { it.title.lowercase() }
                LibrarySort.Artist -> l.sortedBy { (artistOf(it.uploader) ?: "\uFFFF").lowercase() }
            }
        }
    }
    val lists = remember(playlists, sort) { if (sort == LibrarySort.Recent) playlists else playlists.sortedBy { it.name.lowercase() } }
    // Albums and artists come from the songs on this phone: downloads and the phone's own music.
    val songs = remember(completed, deviceTracks) { completed.mapNotNull { it.toPlayable() } + deviceTracks }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Your Library", color = Tx0, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onNewPlaylist() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, "new playlist", tint = Tx1, modifier = Modifier.size(24.dp))
            }
            Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onSort() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Sort, "sort", tint = Tx1, modifier = Modifier.size(24.dp))
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibTab.entries.forEach { t -> Chip(t.label, tab == t) { tab = if (tab == t) null else t } }
        }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(
            tab, label = "libTab", modifier = Modifier.fillMaxSize(),
            transitionSpec = { (fadeIn(AnimSpecs.normal()) + slideInVertically(AnimSpecs.normal()) { it / 24 }) togetherWith fadeOut(AnimSpecs.fast()) },
        ) { shown ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 150.dp)) {
                if (shown == null) {
                    item { Pinned(Icons.Rounded.Download, Tx1, "Downloaded", "${songCount(completed.size)} · available offline", onOpenDownloads) }
                    item { Pinned(Icons.Rounded.Favorite, Red, "Liked Music", if (connected) "Your liked songs on YouTube Music" else "Connect your account to see liked songs", onOpenLiked) }
                }
                if (shown == null || shown == LibTab.Playlists) {
                    if (lists.isNotEmpty() && shown == null) item { SectionLabel("PLAYLISTS") }
                    items(lists, key = { "pl_" + it.id }) { p -> PlaylistRow(p) { onOpenPlaylist(p) } }
                    if (shown == LibTab.Playlists) item { NewPlaylistRow(onNewPlaylist) }
                }
                if (shown == null || shown == LibTab.Songs) {
                    if (completed.isNotEmpty() && shown == null) item { SectionLabel("DOWNLOADED") }
                    items(completed, key = { it.id }) { dl -> LibRow(dl) { onPlay(completed, dl) } }
                    if (completed.isEmpty() && shown == LibTab.Songs) item { Empty("Nothing downloaded yet.") }
                }
                if (shown == LibTab.Albums || shown == LibTab.Artists) {
                    val groups = if (shown == LibTab.Albums) groupByAlbum(songs) else groupByArtist(songs)
                    items(groups, key = { it.name + it.subtitle }) { g -> GroupRow(g, round = shown == LibTab.Artists) { onOpenGroup(g) } }
                    if (groups.isEmpty()) item {
                        Empty(if (shown == LibTab.Albums) "No albums yet. Songs you download from Search bring their album with them." else "No artists yet. Download a song, and its artist shows up here.")
                    }
                }
                if (shown == null && lists.isEmpty() && completed.isEmpty()) item { Empty("Download songs or make a playlist to fill your library.") }
            }
        }
    }
}

@Composable
private fun Pinned(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 4.dp, vertical = 4.dp).fillMaxWidth().height(64.dp).bouncyClick(RoundedCornerShape(12.dp), 0.97f) { onClick() }
            .background(Bg1).border(1.dp, Line08, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Bg2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Tx0, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Tx3, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun NewPlaylistRow(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).bouncyClick(RoundedCornerShape(10.dp), 0.97f) { onClick() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Bg2), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = Red, modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.width(12.dp))
        Text("New playlist", color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GroupRow(g: SongGroup, round: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).bouncyClick(RoundedCornerShape(10.dp), 0.97f) { onClick() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(g.tracks.firstOrNull { it.thumbnailUrl != null }?.thumbnailUrl, Modifier.size(48.dp), if (round) 24.dp else 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(g.name, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(g.subtitle, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Tx3, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Text(text, color = Tx3, fontSize = 13.sp, textAlign = TextAlign.Center) }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Tx2, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 6.dp))
}

@Composable
private fun PlaylistRow(p: Playlist, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (p.tracks.isEmpty()) Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Bg2), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.QueueMusic, null, tint = Tx2, modifier = Modifier.size(22.dp))
        } else Collage(p.tracks, 48.dp, 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Playlist · ${songCount(p.tracks.size)}", color = Tx2, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (active) Color.Black else Tx1, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier.height(32.dp).bouncyClick(RoundedCornerShape(99.dp)) { onClick() }.background(if (active) Color.White else Bg3).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun LibRow(dl: DownloadItem, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)).clickable { onPlay() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Thumb(dl.thumbnailUrl, Modifier.size(48.dp), 8.dp)
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(dl.title, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${dl.uploader} · Downloaded", color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
