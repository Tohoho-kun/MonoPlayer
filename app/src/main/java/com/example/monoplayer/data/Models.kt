package com.example.monoplayer.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class TrackItem(
    val id: String,
    val uriString: String,
    val title: String,
    val rawArtist: String,
    val normalizedArtistKey: String,
    val canonicalArtistName: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int = 0,
    val sampleRate: Int = 44100,
    val bitrateKbps: Int = 1411,
    val channels: Int = 2,
    val folderPath: String = "",
    val genre: String = "",
    val isDemoTrack: Boolean = false
)

@Immutable
data class AlbumGroup(
    val albumName: String,
    val artistName: String,
    val tracks: List<TrackItem>,
    val representativeTrack: TrackItem
)

@Immutable
data class ArtistGroup(
    val normalizedKey: String,
    val canonicalName: String,
    val rawVariations: Set<String>,
    val tracks: List<TrackItem>,
    val albumsCount: Int
)

@Immutable
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val description: String = "",
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class PersistedPlaybackSession(
    val scopeTypeName: String = PlaybackScopeType.ALL_LIBRARY.name,
    val scopeTitle: String = "全曲ライブラリ",
    val queueTrackIds: List<String> = emptyList(),
    val activeQueueIndex: Int = 0,
    val currentTrackId: String? = null,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatModeName: String = RepeatScopeMode.REPEAT_SCOPE.name,
    val librarySubTabName: String = LibrarySubTab.SONGS.name,
    val lastExpandedAlbumName: String? = null,
    val lastExpandedArtistKey: String? = null
)

enum class PlaybackScopeType(val label: String) {
    ALL_LIBRARY("ALL LIBRARY"),
    ALBUM("ALBUM SCOPE"),
    ARTIST("ARTIST SCOPE"),
    PLAYLIST("PLAYLIST SCOPE"),
    FOLDER("FOLDER SCOPE")
}

enum class LibrarySubTab(val title: String) {
    SONGS("曲一覧"),
    ALBUMS("アルバム"),
    ARTISTS("アーティスト"),
    PLAYLISTS("プレイリスト"),
    FOLDERS("フォルダ探索")
}

enum class RepeatScopeMode(val label: String) {
    OFF("リピートOFF"),
    REPEAT_ONE("1曲リピート"),
    REPEAT_SCOPE("スコープ全体リピート") // Repeats current Album, Artist, or Playlist
}

/**
 * Customizable Now-Playing UI Display Config ("再生画面表示項目のカスタマイズを可能にする")
 * Defaults keep the Now Playing screen calm, minimal, and focused on Jacket / Settings Overview.
 */
@Serializable
data class PlayerDisplayConfig(
    val showJacketArt: Boolean = true,
    val showSettingsOverview: Boolean = false,
    val showArtistAndAlbum: Boolean = true,
    val showAudioFormatBadge: Boolean = false,
    val showScopeAndPlaylistBar: Boolean = false,
    val showCpuUsage: Boolean = false
)
