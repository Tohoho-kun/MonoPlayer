package com.example.monoplayer.service

import androidx.media3.common.util.UnstableApi
import com.example.monoplayer.data.Playlist
import com.example.monoplayer.data.TrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class AutoMediaLibraryTreeTest {

    private val tracks = listOf(
        TrackItem(
            id = "t1",
            uriString = "content://media/external/audio/media/1",
            title = "Midnight Drive",
            rawArtist = "The Mono Lab",
            normalizedArtistKey = "monolab",
            canonicalArtistName = "The Mono Lab",
            album = "Night Sessions",
            durationMs = 180_000L,
            trackNumber = 1
        ),
        TrackItem(
            id = "t2",
            uriString = "content://media/external/audio/media/2",
            title = "Wangan Express",
            rawArtist = "Mono Lab, The",
            normalizedArtistKey = "monolab",
            canonicalArtistName = "The Mono Lab",
            album = "Night Sessions",
            durationMs = 210_000L,
            trackNumber = 2
        ),
        TrackItem(
            id = "t3",
            uriString = "content://media/external/audio/media/3",
            title = "Dawn Breeze",
            rawArtist = "Blue Horizon",
            normalizedArtistKey = "bluehorizon",
            canonicalArtistName = "Blue Horizon",
            album = "Morning Tape",
            durationMs = 200_000L,
            trackNumber = 1
        )
    )

    private val playlists = listOf(
        Playlist(
            id = "pl1",
            name = "Drive Mix",
            description = "Highway favorites",
            trackIds = listOf("t3", "t2")
        )
    )

    @Test
    fun rootReturnsFourTopLevelTabs() {
        val children = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.ROOT_ID,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 20,
            artworkUriProvider = { null }
        )
        assertEquals(
            listOf(
                AutoMediaLibraryTree.TAB_SONGS,
                AutoMediaLibraryTree.TAB_ALBUMS,
                AutoMediaLibraryTree.TAB_ARTISTS,
                AutoMediaLibraryTree.TAB_PLAYLISTS
            ),
            children.map { it.mediaId }
        )
        assertTrue(children.all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false })
    }

    @Test
    fun albumsAndArtistsDrillDownAndPagination() {
        val albums = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.TAB_ALBUMS,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 10,
            artworkUriProvider = { null }
        )
        assertEquals(2, albums.size)
        val nightAlbum = albums.first { it.mediaMetadata.title == "Night Sessions" }
        val albumTracks = AutoMediaLibraryTree.getChildren(
            parentId = nightAlbum.mediaId,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 10,
            artworkUriProvider = { null }
        )
        assertEquals(2, albumTracks.size)
        assertEquals("Midnight Drive", albumTracks[0].mediaMetadata.title)
        assertEquals("Wangan Express", albumTracks[1].mediaMetadata.title)

        // Verify pagination on songs
        val page0 = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.TAB_SONGS,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 2,
            artworkUriProvider = { null }
        )
        val page1 = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.TAB_SONGS,
            tracks = tracks,
            playlists = playlists,
            page = 1,
            pageSize = 2,
            artworkUriProvider = { null }
        )
        assertEquals(2, page0.size)
        assertEquals(1, page1.size)

        // Artist grouping absorbs variations
        val artists = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.TAB_ARTISTS,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 10,
            artworkUriProvider = { null }
        )
        assertEquals(2, artists.size)
    }

    @Test
    fun playlistsTabAndDrillDown() {
        val pls = AutoMediaLibraryTree.getChildren(
            parentId = AutoMediaLibraryTree.TAB_PLAYLISTS,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 10,
            artworkUriProvider = { null }
        )
        assertEquals(1, pls.size)
        val plTracks = AutoMediaLibraryTree.getChildren(
            parentId = pls[0].mediaId,
            tracks = tracks,
            playlists = playlists,
            page = 0,
            pageSize = 10,
            artworkUriProvider = { null }
        )
        assertEquals(listOf("Dawn Breeze", "Wangan Express"), plTracks.map { it.mediaMetadata.title })
    }

    @Test
    fun searchMatchesTitleArtistNormalizedAndAlbum() {
        val byTitle = AutoMediaLibraryTree.search("wangan", tracks, 0, 10) { null }
        assertEquals(1, byTitle.size)
        assertEquals("Wangan Express", byTitle[0].mediaMetadata.title)

        val byAlbum = AutoMediaLibraryTree.search("morning", tracks, 0, 10) { null }
        assertEquals(1, byAlbum.size)
        assertEquals("Dawn Breeze", byAlbum[0].mediaMetadata.title)

        val byArtist = AutoMediaLibraryTree.search("Mono Lab, The", tracks, 0, 10) { null }
        assertEquals(2, byArtist.size)
    }

    @Test
    fun resolvePlaybackQueuePreservesAlbumAndPlaylistContext() {
        val albums = AutoMediaLibraryTree.getChildren(
            AutoMediaLibraryTree.TAB_ALBUMS, tracks, playlists, 0, 10
        ) { null }
        val nightAlbum = albums.first { it.mediaMetadata.title == "Night Sessions" }
        val albumTracks = AutoMediaLibraryTree.getChildren(
            nightAlbum.mediaId, tracks, playlists, 0, 10
        ) { null }

        val albumQueue = AutoMediaLibraryTree.resolvePlaybackQueue(
            mediaId = albumTracks[1].mediaId,
            tracks = tracks,
            playlists = playlists,
            artworkUriProvider = { null },
            mediaUriProvider = { null }
        )
        assertNotNull(albumQueue)
        assertEquals(listOf("t1", "t2"), albumQueue!!.first.map { it.mediaId })
        assertEquals(1, albumQueue.second)

        val plQueue = AutoMediaLibraryTree.resolvePlaybackQueue(
            mediaId = "play|playlist|pl1|t2",
            tracks = tracks,
            playlists = playlists,
            artworkUriProvider = { null },
            mediaUriProvider = { null }
        )
        assertNotNull(plQueue)
        assertEquals(listOf("t3", "t2"), plQueue!!.first.map { it.mediaId })
        assertEquals(1, plQueue.second)
    }
}
