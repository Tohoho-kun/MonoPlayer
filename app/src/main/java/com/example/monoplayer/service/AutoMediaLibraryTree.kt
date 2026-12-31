package com.example.monoplayer.service

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.monoplayer.data.ArtistNormalizer
import com.example.monoplayer.data.ArtworkLoader
import com.example.monoplayer.data.Playlist
import com.example.monoplayer.data.TrackItem
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.min

/**
 * Pure, unit-testable Android Auto browse / search / queue tree built on top of MonoPlayer's
 * cached [TrackItem] and [Playlist] lists.
 */
@UnstableApi
object AutoMediaLibraryTree {

    const val ROOT_ID = "root"
    const val TAB_SONGS = "tab_songs"
    const val TAB_ALBUMS = "tab_albums"
    const val TAB_ARTISTS = "tab_artists"
    const val TAB_PLAYLISTS = "tab_playlists"

    private const val PREFIX_ALBUM = "album:"
    private const val PREFIX_ARTIST = "artist:"
    private const val PREFIX_PLAYLIST = "playlist:"
    private const val PREFIX_PLAY = "play|"

    private fun enc(raw: String): String = URLEncoder.encode(raw, "UTF-8")
    private fun dec(encoded: String): String = try {
        URLDecoder.decode(encoded, "UTF-8")
    } catch (_: Exception) {
        encoded
    }

    private fun effectiveTracks(tracks: List<TrackItem>): List<TrackItem> =
        tracks.filter { !it.isDemoTrack }.ifEmpty { tracks }

    private fun paginate(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (items.isEmpty() || page < 0) return emptyList()
        val safePageSize = if (pageSize <= 0) items.size else pageSize
        val start = page.toLong() * safePageSize.toLong()
        if (start >= items.size) return emptyList()
        val end = min(start + safePageSize.toLong(), items.size.toLong()).toInt()
        return items.subList(start.toInt(), end)
    }

    private fun buildContentStyleExtras(
        contentStyleBrowsable: Int?,
        contentStylePlayable: Int?
    ): Bundle? {
        if (contentStyleBrowsable == null && contentStylePlayable == null) return null
        return try {
            Bundle().apply {
                if (contentStyleBrowsable != null) {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, contentStyleBrowsable)
                }
                if (contentStylePlayable != null) {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, contentStylePlayable)
                }
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun browsableItem(
        id: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        artworkUri: Uri? = null,
        contentStyleBrowsable: Int? = null,
        contentStylePlayable: Int? = null
    ): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
        if (!subtitle.isNullOrBlank()) {
            metaBuilder.setSubtitle(subtitle)
        }
        if (artworkUri != null) {
            metaBuilder.setArtworkUri(artworkUri)
        }
        buildContentStyleExtras(contentStyleBrowsable, contentStylePlayable)?.let {
            metaBuilder.setExtras(it)
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    fun rootItem(): MediaItem = browsableItem(
        id = ROOT_ID,
        title = "MonoPlayer",
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        contentStyleBrowsable = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        contentStylePlayable = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
    )

    fun buildPlayableMediaItem(
        track: TrackItem,
        mediaId: String = track.id,
        artworkUriProvider: (TrackItem) -> Uri? = { ArtworkLoader.artworkUriFor(it) },
        mediaUriProvider: (String) -> Uri? = { Uri.parse(it) }
    ): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.canonicalArtistName)
            .setSubtitle(track.rawArtist)
            .setAlbumTitle(track.album)
            .setTrackNumber(track.trackNumber)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        artworkUriProvider(track)?.let { metaBuilder.setArtworkUri(it) }
        val itemBuilder = MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metaBuilder.build())
        mediaUriProvider(track.uriString)?.let { itemBuilder.setUri(it) }
        return itemBuilder.build()
    }

    private fun buildBrowseTrackItem(
        track: TrackItem,
        mediaId: String,
        artworkUriProvider: (TrackItem) -> Uri?
    ): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.canonicalArtistName)
            .setSubtitle("${track.rawArtist} — ${track.album}")
            .setAlbumTitle(track.album)
            .setTrackNumber(track.trackNumber)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        artworkUriProvider(track)?.let { metaBuilder.setArtworkUri(it) }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    fun getChildren(
        parentId: String,
        tracks: List<TrackItem>,
        playlists: List<Playlist>,
        page: Int,
        pageSize: Int,
        artworkUriProvider: (TrackItem) -> Uri? = { ArtworkLoader.contentArtworkUriFor(it) }
    ): List<MediaItem> {
        val activeTracks = effectiveTracks(tracks)
        val allItems: List<MediaItem> = when {
            parentId == ROOT_ID -> listOf(
                browsableItem(
                    id = TAB_SONGS,
                    title = "全曲",
                    subtitle = "${activeTracks.size} 曲",
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                ),
                browsableItem(
                    id = TAB_ALBUMS,
                    title = "アルバム",
                    subtitle = "${activeTracks.map { it.album }.distinct().size} アルバム",
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
                    contentStyleBrowsable = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                ),
                browsableItem(
                    id = TAB_ARTISTS,
                    title = "アーティスト",
                    subtitle = "${activeTracks.map { it.normalizedArtistKey }.distinct().size} アーティスト",
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
                ),
                browsableItem(
                    id = TAB_PLAYLISTS,
                    title = "プレイリスト",
                    subtitle = "${playlists.size} 件",
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                )
            )

            parentId == TAB_SONGS -> activeTracks
                .sortedWith(compareBy({ it.title.lowercase() }, { it.canonicalArtistName.lowercase() }))
                .map { track ->
                    buildBrowseTrackItem(track, "play|songs|${track.id}", artworkUriProvider)
                }

            parentId == TAB_ALBUMS -> activeTracks
                .groupBy { it.album }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (albumName, list) ->
                    val sorted = list.sortedWith(compareBy({ it.trackNumber }, { it.title }))
                    val first = sorted.first()
                    browsableItem(
                        id = "$PREFIX_ALBUM${enc(albumName)}",
                        title = albumName,
                        subtitle = "${first.canonicalArtistName} • ${sorted.size} 曲",
                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                        artworkUri = artworkUriProvider(first)
                    )
                }

            parentId == TAB_ARTISTS -> activeTracks
                .groupBy { it.normalizedArtistKey }
                .entries
                .sortedBy { it.value.first().canonicalArtistName.lowercase() }
                .map { (normKey, list) ->
                    val first = list.first()
                    val albumCount = list.map { it.album }.distinct().size
                    browsableItem(
                        id = "$PREFIX_ARTIST${enc(normKey)}",
                        title = first.canonicalArtistName,
                        subtitle = "$albumCount アルバム • ${list.size} 曲",
                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                        artworkUri = artworkUriProvider(first)
                    )
                }

            parentId == TAB_PLAYLISTS -> playlists.map { pl ->
                val byId = tracks.associateBy { it.id }
                val firstTrack = pl.trackIds.firstNotNullOfOrNull { byId[it] }
                browsableItem(
                    id = "$PREFIX_PLAYLIST${pl.id}",
                    title = pl.name,
                    subtitle = "${pl.trackIds.size} 曲",
                    mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    artworkUri = firstTrack?.let(artworkUriProvider)
                )
            }

            parentId.startsWith(PREFIX_ALBUM) -> {
                val albumName = dec(parentId.removePrefix(PREFIX_ALBUM))
                val encAlbum = enc(albumName)
                activeTracks
                    .filter { it.album == albumName }
                    .sortedWith(compareBy({ it.trackNumber }, { it.title }))
                    .map { track ->
                        buildBrowseTrackItem(track, "play|album|$encAlbum|${track.id}", artworkUriProvider)
                    }
            }

            parentId.startsWith(PREFIX_ARTIST) -> {
                val normKey = dec(parentId.removePrefix(PREFIX_ARTIST))
                val encKey = enc(normKey)
                activeTracks
                    .filter { it.normalizedArtistKey == normKey }
                    .sortedWith(compareBy({ it.album }, { it.trackNumber }, { it.title }))
                    .map { track ->
                        buildBrowseTrackItem(track, "play|artist|$encKey|${track.id}", artworkUriProvider)
                    }
            }

            parentId.startsWith(PREFIX_PLAYLIST) -> {
                val playlistId = parentId.removePrefix(PREFIX_PLAYLIST)
                val pl = playlists.find { it.id == playlistId } ?: return emptyList()
                val byId = tracks.associateBy { it.id }
                pl.trackIds.mapNotNull { byId[it] }.map { track ->
                    buildBrowseTrackItem(track, "play|playlist|$playlistId|${track.id}", artworkUriProvider)
                }
            }

            else -> emptyList()
        }
        return paginate(allItems, page, pageSize)
    }

    fun getItem(
        mediaId: String,
        tracks: List<TrackItem>,
        playlists: List<Playlist>,
        artworkUriProvider: (TrackItem) -> Uri? = { ArtworkLoader.contentArtworkUriFor(it) }
    ): MediaItem? {
        if (mediaId == ROOT_ID) return rootItem()
        if (mediaId == TAB_SONGS || mediaId == TAB_ALBUMS || mediaId == TAB_ARTISTS || mediaId == TAB_PLAYLISTS) {
            return getChildren(ROOT_ID, tracks, playlists, 0, Int.MAX_VALUE, artworkUriProvider)
                .firstOrNull { it.mediaId == mediaId }
        }
        val activeTracks = effectiveTracks(tracks)
        return when {
            mediaId.startsWith(PREFIX_ALBUM) -> {
                val albumName = dec(mediaId.removePrefix(PREFIX_ALBUM))
                val list = activeTracks.filter { it.album == albumName }
                val first = list.firstOrNull() ?: return null
                browsableItem(
                    id = mediaId,
                    title = albumName,
                    subtitle = "${first.canonicalArtistName} • ${list.size} 曲",
                    mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                    artworkUri = artworkUriProvider(first)
                )
            }
            mediaId.startsWith(PREFIX_ARTIST) -> {
                val normKey = dec(mediaId.removePrefix(PREFIX_ARTIST))
                val list = activeTracks.filter { it.normalizedArtistKey == normKey }
                val first = list.firstOrNull() ?: return null
                browsableItem(
                    id = mediaId,
                    title = first.canonicalArtistName,
                    subtitle = "${list.size} 曲",
                    mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                    artworkUri = artworkUriProvider(first)
                )
            }
            mediaId.startsWith(PREFIX_PLAYLIST) -> {
                val playlistId = mediaId.removePrefix(PREFIX_PLAYLIST)
                val pl = playlists.find { it.id == playlistId } ?: return null
                val byId = tracks.associateBy { it.id }
                val first = pl.trackIds.firstNotNullOfOrNull { byId[it] }
                browsableItem(
                    id = mediaId,
                    title = pl.name,
                    subtitle = "${pl.trackIds.size} 曲",
                    mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    artworkUri = first?.let(artworkUriProvider)
                )
            }
            mediaId.startsWith(PREFIX_PLAY) -> {
                val parts = mediaId.split("|")
                val trackId = parts.lastOrNull() ?: return null
                val track = tracks.find { it.id == trackId } ?: return null
                buildBrowseTrackItem(track, mediaId, artworkUriProvider)
            }
            else -> {
                val track = tracks.find { it.id == mediaId } ?: return null
                buildBrowseTrackItem(track, mediaId, artworkUriProvider)
            }
        }
    }

    fun search(
        query: String,
        tracks: List<TrackItem>,
        page: Int,
        pageSize: Int,
        artworkUriProvider: (TrackItem) -> Uri? = { ArtworkLoader.contentArtworkUriFor(it) }
    ): List<MediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val qLower = trimmed.lowercase()
        val qNorm = ArtistNormalizer.computeCanonicalKey(trimmed)
        val matched = effectiveTracks(tracks).filter { track ->
            track.title.lowercase().contains(qLower) ||
                track.canonicalArtistName.lowercase().contains(qLower) ||
                track.rawArtist.lowercase().contains(qLower) ||
                track.album.lowercase().contains(qLower) ||
                (qNorm.isNotEmpty() && track.normalizedArtistKey.contains(qNorm))
        }.map { track ->
            buildBrowseTrackItem(track, "play|search|${track.id}", artworkUriProvider)
        }
        return paginate(matched, page, pageSize)
    }

    fun resolvePlaybackQueue(
        mediaId: String,
        tracks: List<TrackItem>,
        playlists: List<Playlist>,
        artworkUriProvider: (TrackItem) -> Uri? = { ArtworkLoader.artworkUriFor(it) },
        mediaUriProvider: (String) -> Uri? = { Uri.parse(it) }
    ): Pair<List<MediaItem>, Int>? {
        val activeTracks = effectiveTracks(tracks)
        val byId = tracks.associateBy { it.id }

        if (mediaId.startsWith(PREFIX_PLAY)) {
            val parts = mediaId.split("|")
            if (parts.size >= 3) {
                val scope = parts[1]
                val targetId = parts.last()
                val queueTracks: List<TrackItem> = when (scope) {
                    "songs" -> activeTracks.sortedWith(compareBy({ it.title.lowercase() }, { it.canonicalArtistName.lowercase() }))
                    "album" -> {
                        val albumName = if (parts.size >= 4) dec(parts[2]) else return null
                        activeTracks
                            .filter { it.album == albumName }
                            .sortedWith(compareBy({ it.trackNumber }, { it.title }))
                    }
                    "artist" -> {
                        val normKey = if (parts.size >= 4) dec(parts[2]) else return null
                        activeTracks
                            .filter { it.normalizedArtistKey == normKey }
                            .sortedWith(compareBy({ it.album }, { it.trackNumber }, { it.title }))
                    }
                    "playlist" -> {
                        val playlistId = if (parts.size >= 4) parts[2] else return null
                        val pl = playlists.find { it.id == playlistId } ?: return null
                        pl.trackIds.mapNotNull { byId[it] }
                    }
                    "search" -> {
                        val single = byId[targetId] ?: return null
                        listOf(single)
                    }
                    else -> emptyList()
                }
                if (queueTracks.isEmpty()) return null
                val startIdx = queueTracks.indexOfFirst { it.id == targetId }.coerceAtLeast(0)
                return queueTracks.map { buildPlayableMediaItem(it, it.id, artworkUriProvider, mediaUriProvider) } to startIdx
            }
        }

        // Fallback: raw track ID
        val single = byId[mediaId] ?: return null
        val queueTracks = activeTracks.ifEmpty { listOf(single) }
        val startIdx = queueTracks.indexOfFirst { it.id == single.id }
        return if (startIdx >= 0) {
            queueTracks.map { buildPlayableMediaItem(it, it.id, artworkUriProvider, mediaUriProvider) } to startIdx
        } else {
            listOf(buildPlayableMediaItem(single, single.id, artworkUriProvider, mediaUriProvider)) to 0
        }
    }
}
