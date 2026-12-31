package com.example.monoplayer.service

import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.example.monoplayer.MainActivity
import com.example.monoplayer.data.AppPreferencesRepository
import com.example.monoplayer.data.ArtworkLoader
import com.example.monoplayer.data.LibraryScanner
import com.example.monoplayer.data.Playlist
import com.example.monoplayer.data.RepeatScopeMode
import com.example.monoplayer.data.TrackItem
import com.example.monoplayer.dsp.DspStateHolder
import com.example.monoplayer.dsp.HiResUpsamplingAudioProcessor
import com.example.monoplayer.dsp.MonoDspAudioProcessor
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * OS-Integrated MediaSessionService for Android:
 * - Provides lock-screen transport controls, notification media player with album art,
 *   Bluetooth AVRCP / car stereo integration, headphone button controls, and audio focus handling.
 * - Implements Media3 [MediaSession.Callback.onPlaybackResumption] and active Bluetooth A2DP / BLE
 *   sink detection so MonoPlayer wins Bluetooth auto-play priority and resumes the last played track.
 * - Injects [MonoDspAudioProcessor] directly into ExoPlayer's [DefaultAudioSink] pipeline.
 */
@OptIn(UnstableApi::class)
class MonoPlaybackService : MediaLibraryService() {

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var player: ExoPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var trackedFlushGen = -1
    private var flushStartMediaPosMs = 0L
    private var gaplessAccumulatedMs = 0L

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var prefsRepo: AppPreferencesRepository

    private var audioManager: AudioManager? = null
    private var lastBtSinkTriggerTimeMs = 0L
    private var hadBtSinkOnInit = false

    private val btAudioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (!hadBtSinkOnInit) {
                hadBtSinkOnInit = true
                return
            }
            val addedBtSink = addedDevices?.any { dev ->
                dev.isSink && (
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    )
            } == true
            if (addedBtSink) {
                handleBluetoothSinkConnected()
            }
        }
    }

    private val btBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                val prevState = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1)
                if (state == BluetoothProfile.STATE_CONNECTED && prevState != BluetoothProfile.STATE_CONNECTED) {
                    handleBluetoothSinkConnected()
                }
            }
        }
    }

    private val syncClockRunnable = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && p.isPlaying) {
                val gen = DspStateHolder.syncBuffer.flushGeneration
                val posMs = p.currentPosition.coerceAtLeast(0L)
                if (gen != trackedFlushGen) {
                    trackedFlushGen = gen
                    flushStartMediaPosMs = posMs
                    gaplessAccumulatedMs = 0L
                }
                val playedStreamMs = (gaplessAccumulatedMs + (posMs - flushStartMediaPosMs)).coerceAtLeast(0L)
                DspStateHolder.syncBuffer.updatePlayedStreamClock(
                    playedStreamMs = playedStreamMs,
                    nowRealtimeMs = System.nanoTime() / 1_000_000L,
                    gen = gen
                )

                // Service-level deterministic track tail fade-out (when crossfade is active)
                val cfSec = DspStateHolder.crossfadeSec
                val durMs = p.duration
                if (cfSec > 0.05f && durMs > 3000L) {
                    val cfMs = (cfSec * 1000f).toLong().coerceAtMost(durMs / 3)
                    val remainingMs = durMs - posMs
                    DspStateHolder.crossfadeMultiplier = when {
                        remainingMs in 1..cfMs -> (remainingMs.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f)
                        else -> 1.0f
                    }
                } else {
                    DspStateHolder.crossfadeMultiplier = 1.0f
                }
            }
            mainHandler.postDelayed(this, 45L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefsRepo = AppPreferencesRepository(this)
        DspStateHolder.initializeFromPreferences(this)

        val hiResUpsampler = HiResUpsamplingAudioProcessor()
        val dspProcessor = MonoDspAudioProcessor()
        val processorChain = object : AudioProcessorChain {
            private val processors = arrayOf<AudioProcessor>(hiResUpsampler, dspProcessor)
            override fun getAudioProcessors(): Array<AudioProcessor> = processors
            override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters =
                playbackParameters
            override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false
            override fun getMediaDuration(playoutDuration: Long): Long = playoutDuration
            override fun getSkippedOutputFrameCount(): Long = 0L
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessorChain(processorChain)
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // Automatically pause when headphones are unplugged
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    prefsRepo.saveLastPlaybackPositionMs(exoPlayer.currentPosition.coerceAtLeast(0L))
                }
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                DspStateHolder.resetCrossfadeOnTrackBoundary()
                val mediaId = mediaItem?.mediaId ?: return
                val session = prefsRepo.loadPlaybackSession()
                if (session != null) {
                    prefsRepo.savePlaybackSession(
                        session.copy(
                            currentTrackId = mediaId,
                            activeQueueIndex = exoPlayer.currentMediaItemIndex.coerceAtLeast(0),
                            positionMs = 0L
                        )
                    )
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                DspStateHolder.resetCrossfadeOnTrackBoundary()
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    val finishedSpan = (oldPosition.positionMs - flushStartMediaPosMs).coerceAtLeast(0L)
                    gaplessAccumulatedMs += finishedSpan
                    flushStartMediaPosMs = newPosition.positionMs.coerceAtLeast(0L)
                } else {
                    flushStartMediaPosMs = newPosition.positionMs.coerceAtLeast(0L)
                    gaplessAccumulatedMs = 0L
                }
            }
        })

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val sessionCallback = object : MediaLibrarySession.Callback {
            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val rootExtras = Bundle().apply {
                    putInt(
                        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                        MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                    )
                    putInt(
                        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                        MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                    )
                }
                val responseParams = LibraryParams.Builder().setExtras(rootExtras).build()
                return Futures.immediateFuture(
                    LibraryResult.ofItem(AutoMediaLibraryTree.rootItem(), responseParams)
                )
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    try {
                        val (tracks, playlists) = loadLibraryTracksAndPlaylists()
                        val children = AutoMediaLibraryTree.getChildren(
                            parentId = parentId,
                            tracks = tracks,
                            playlists = playlists,
                            page = page,
                            pageSize = pageSize
                        )
                        future.set(LibraryResult.ofItemList(ImmutableList.copyOf(children), params))
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val future = SettableFuture.create<LibraryResult<MediaItem>>()
                serviceScope.launch {
                    try {
                        val (tracks, playlists) = loadLibraryTracksAndPlaylists()
                        val item = AutoMediaLibraryTree.getItem(mediaId, tracks, playlists)
                        if (item != null) {
                            future.set(LibraryResult.ofItem(item, null))
                        } else {
                            future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
                        }
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                val future = SettableFuture.create<LibraryResult<Void>>()
                serviceScope.launch {
                    try {
                        val (tracks, _) = loadLibraryTracksAndPlaylists()
                        val results = AutoMediaLibraryTree.search(query, tracks, 0, Int.MAX_VALUE)
                        session.notifySearchResultChanged(browser, query, results.size, params)
                        future.set(LibraryResult.ofVoid(params))
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
                serviceScope.launch {
                    try {
                        val (tracks, _) = loadLibraryTracksAndPlaylists()
                        val results = AutoMediaLibraryTree.search(query, tracks, page, pageSize)
                        future.set(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long
            ): ListenableFuture<MediaItemsWithStartPosition> {
                if (mediaItems.isNotEmpty() && mediaItems.all { it.localConfiguration != null }) {
                    return Futures.immediateFuture(
                        MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                    )
                }
                val targetId = mediaItems.getOrNull(startIndex)?.mediaId
                    ?: mediaItems.firstOrNull()?.mediaId
                    ?: return Futures.immediateFuture(
                        MediaItemsWithStartPosition(emptyList(), 0, 0L)
                    )
                val future = SettableFuture.create<MediaItemsWithStartPosition>()
                serviceScope.launch {
                    try {
                        val (tracks, playlists) = loadLibraryTracksAndPlaylists()
                        val resolved = AutoMediaLibraryTree.resolvePlaybackQueue(targetId, tracks, playlists)
                        if (resolved != null) {
                            future.set(MediaItemsWithStartPosition(resolved.first, resolved.second, 0L))
                        } else {
                            future.set(MediaItemsWithStartPosition(emptyList(), 0, 0L))
                        }
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                if (mediaItems.all { it.localConfiguration != null }) {
                    return Futures.immediateFuture(mediaItems)
                }
                val future = SettableFuture.create<MutableList<MediaItem>>()
                serviceScope.launch {
                    try {
                        val (tracks, _) = loadLibraryTracksAndPlaylists()
                        val byId = tracks.associateBy { it.id }
                        val resolved = mediaItems.map { item ->
                            if (item.localConfiguration != null) {
                                item
                            } else {
                                val trackId = item.mediaId.substringAfterLast("|")
                                val track = byId[trackId] ?: byId[item.mediaId]
                                if (track != null) {
                                    AutoMediaLibraryTree.buildPlayableMediaItem(track, item.mediaId)
                                } else {
                                    item
                                }
                            }
                        }.toMutableList()
                        future.set(resolved)
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaItemsWithStartPosition>()
                serviceScope.launch {
                    try {
                        val restored = loadPersistedOrScannedMediaItems()
                        future.set(restored)
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }

            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
            ): Boolean {
                val p = player
                if (p != null && p.mediaItemCount == 0) {
                    // Pre-populate queue from persisted state so play button immediately starts music
                    val quickItems = buildMediaItemsFromCacheSynchronously()
                    if (quickItems != null && quickItems.mediaItems.isNotEmpty()) {
                        p.setMediaItems(
                            quickItems.mediaItems,
                            quickItems.startIndex,
                            quickItems.startPositionMs
                        )
                        p.prepare()
                    }
                }
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }
        }

        mediaLibrarySession = MediaLibrarySession.Builder(this, exoPlayer, sessionCallback)
            .setSessionActivity(sessionActivityIntent)
            .setBitmapLoader(ArtBitmapLoader(this))
            .build()

        player = exoPlayer
        preloadPersistedQueueIntoPlayerIfIdle(exoPlayer)
        mainHandler.post(syncClockRunnable)

        registerBluetoothAutoPlayMonitor()

        serviceScope.launch {
            var lastFormatKey: Pair<Boolean, Boolean>? = null
            DspStateHolder.hiResConfigFlow.collect { cfg ->
                val key = cfg.floatOutputEnabled to cfg.upsampleTo96kEnabled
                val prev = lastFormatKey
                lastFormatKey = key
                if (prev != null && prev != key) {
                    val p = player ?: return@collect
                    if (p.mediaItemCount > 0) {
                        val index = p.currentMediaItemIndex
                        val pos = p.currentPosition.coerceAtLeast(0L)
                        val playWhenReady = p.playWhenReady
                        p.stop()
                        p.seekTo(index, pos)
                        p.prepare()
                        p.playWhenReady = playWhenReady
                    }
                }
            }
        }
    }

    private fun preloadPersistedQueueIntoPlayerIfIdle(exoPlayer: ExoPlayer) {
        if (exoPlayer.mediaItemCount > 0) return
        val restored = buildMediaItemsFromCacheSynchronously() ?: return
        if (restored.mediaItems.isEmpty()) return
        val savedSession = prefsRepo.loadPlaybackSession()
        exoPlayer.shuffleModeEnabled = savedSession?.shuffleEnabled ?: false
        exoPlayer.repeatMode = when (
            RepeatScopeMode.entries.find { it.name == savedSession?.repeatModeName }
        ) {
            RepeatScopeMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatScopeMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_ALL
        }
        exoPlayer.setMediaItems(restored.mediaItems, restored.startIndex, restored.startPositionMs)
        exoPlayer.prepare()
    }

    private fun buildMediaItemsFromCacheSynchronously(): MediaItemsWithStartPosition? {
        val cachedTracks = prefsRepo.loadCachedLibraryTracks()
        if (cachedTracks.isEmpty()) return null
        return buildResumptionItemsFromTracks(cachedTracks)
    }

    private suspend fun loadPersistedOrScannedMediaItems(): MediaItemsWithStartPosition {
        var tracks = prefsRepo.loadCachedLibraryTracks()
        if (tracks.isEmpty()) {
            tracks = LibraryScanner.scanAllSources(
                context = this@MonoPlaybackService,
                safFolderUris = prefsRepo.loadSafFolders(),
                customAliasMap = prefsRepo.loadCustomArtistAliases()
            )
        }
        return buildResumptionItemsFromTracks(tracks)
            ?: MediaItemsWithStartPosition(emptyList(), 0, 0L)
    }

    private fun buildResumptionItemsFromTracks(tracks: List<TrackItem>): MediaItemsWithStartPosition? {
        if (tracks.isEmpty()) return null
        val saved = prefsRepo.loadPlaybackSession()
        val byId = tracks.associateBy { it.id }
        val nonDemo = tracks.filter { !it.isDemoTrack }

        val queueTracks = saved?.queueTrackIds
            ?.mapNotNull { byId[it] }
            ?.takeIf { it.isNotEmpty() }
            ?: nonDemo.ifEmpty { tracks }

        val targetTrack = saved?.currentTrackId?.let { byId[it] }
            ?: queueTracks.getOrNull((saved?.activeQueueIndex ?: 0).coerceIn(0, queueTracks.lastIndex))
            ?: queueTracks.first()

        val startIndex = queueTracks.indexOfFirst { it.id == targetTrack.id }.coerceAtLeast(0)
        val startPosMs = (saved?.positionMs ?: 0L).coerceIn(0L, targetTrack.durationMs.coerceAtLeast(0L))

        val mediaItems = queueTracks.map { track ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.canonicalArtistName)
                .setSubtitle(track.rawArtist)
                .setAlbumTitle(track.album)
                .setTrackNumber(track.trackNumber)
                .setArtworkUri(ArtworkLoader.artworkUriFor(track))
                .build()

            MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.parse(track.uriString))
                .setMediaMetadata(metadata)
                .build()
        }

        return MediaItemsWithStartPosition(mediaItems, startIndex, startPosMs)
    }

    private fun registerBluetoothAutoPlayMonitor() {
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        hadBtSinkOnInit = false
        audioManager?.registerAudioDeviceCallback(btAudioDeviceCallback, mainHandler)

        try {
            val filter = IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            ContextCompat.registerReceiver(
                this,
                btBroadcastReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
        }
    }

    private fun handleBluetoothSinkConnected() {
        if (!prefsRepo.loadAutoPlayOnBluetoothConnect()) return
        val now = System.currentTimeMillis()
        if (now - lastBtSinkTriggerTimeMs < 2500L) return
        lastBtSinkTriggerTimeMs = now

        // Resume or claim priority shortly after BT audio route settles
        mainHandler.postDelayed({
            val p = player ?: return@postDelayed
            if (!prefsRepo.loadAutoPlayOnBluetoothConnect()) return@postDelayed
            if (p.mediaItemCount == 0) {
                preloadPersistedQueueIntoPlayerIfIdle(p)
            }
            if (p.mediaItemCount > 0 && !p.isPlaying) {
                p.play()
            }
        }, 450L)
    }

    private suspend fun loadLibraryTracksAndPlaylists(): Pair<List<TrackItem>, List<Playlist>> =
        withContext(Dispatchers.IO) {
            var tracks = prefsRepo.loadCachedLibraryTracks()
            if (tracks.isEmpty()) {
                tracks = LibraryScanner.scanAllSources(
                    context = this@MonoPlaybackService,
                    safFolderUris = prefsRepo.loadSafFolders(),
                    customAliasMap = prefsRepo.loadCustomArtistAliases()
                )
            }
            val demoIds = tracks.filter { it.isDemoTrack }.map { it.id }
            val playlists = prefsRepo.loadPlaylists(demoIds)
            tracks to playlists
        }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p != null) {
            prefsRepo.saveLastPlaybackPositionMs(p.currentPosition.coerceAtLeast(0L))
        }
        // Keep service & MediaSession alive if BT auto-play priority is enabled and a queue is loaded
        if (prefsRepo.loadAutoPlayOnBluetoothConnect() && p != null && p.mediaItemCount > 0) {
            return
        }
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(syncClockRunnable)
        audioManager?.unregisterAudioDeviceCallback(btAudioDeviceCallback)
        try {
            unregisterReceiver(btBroadcastReceiver)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        mediaLibrarySession?.run {
            prefsRepo.saveLastPlaybackPositionMs(player.currentPosition.coerceAtLeast(0L))
            player.release()
            release()
            mediaLibrarySession = null
        }
        player = null
        super.onDestroy()
    }
}
