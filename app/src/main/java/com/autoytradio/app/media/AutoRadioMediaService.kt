package com.autoytradio.app.media

import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import com.autoytradio.app.AutoYtRadioApp
import com.autoytradio.app.RadioController
import com.autoytradio.app.domain.RadioUiState
import com.autoytradio.app.domain.SkipButtonDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Auto MediaBrowserService enabling hands-free steering wheel voice commands:
 * 1. Long-press CR-V steering wheel Talk button -> "내 라디오에서 안될과학 심해소설 틀어줘"
 *    -> Google Assistant delivers query directly to onPlayFromSearch().
 * 2. Single-tap steering wheel Next (>>) -> plays next matched video candidate (#2, #3...).
 * 3. Double-tap steering wheel Next (>>) within 900ms -> starts voice search directly.
 */
class AutoRadioMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var controller: RadioController
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val skipDetector = SkipButtonDetector(doubleTapWindowMs = 900L)
    private var stateObserverJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        controller = AutoYtRadioApp.controller(this)

        mediaSession = MediaSessionCompat(this, "AutoRadioMediaService").apply {
            setCallback(sessionCallback)
            setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_PAUSED))
            setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "내 라디오 (YouTube)")
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "핸들 말하기 길게: \"내 라디오에서 ~ 틀어줘\"")
                    .build()
            )
            isActive = true
        }

        sessionToken = mediaSession.sessionToken

        stateObserverJob = serviceScope.launch {
            controller.uiState.collect { state ->
                syncSessionWithState(state)
            }
        }
    }

    override fun onDestroy() {
        stateObserverJob?.cancel()
        serviceScope.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        val extras = Bundle().apply {
            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
            putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
        }
        return BrowserRoot(ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        if (parentId != ROOT_ID) {
            result.sendResult(mutableListOf())
            return
        }

        val items = mutableListOf<MediaBrowserCompat.MediaItem>()

        // 1. Voice trigger item
        items.add(
            buildPlayableItem(
                id = ID_VOICE_START,
                title = "🎤 말로 유튜브 찾기",
                subtitle = "예: \"안될과학 심해소설 영상 틀어줘\""
            )
        )

        // 2. Quick Topic Presets
        controller.quickPresets.value.forEach { preset ->
            items.add(
                buildPlayableItem(
                    id = "$PREFIX_PRESET${preset.id}",
                    title = "⚡ ${preset.label}",
                    subtitle = "원터치 바로 재생 · 쇼츠 제외"
                )
            )
        }

        // 3. Favorite channels
        controller.favorites.value.forEach { channel ->
            items.add(
                buildPlayableItem(
                    id = "$PREFIX_FAV$channel",
                    title = "⭐ $channel 최신 영상",
                    subtitle = "숏츠 제외 라디오 영상 바로 재생"
                )
            )
        }

        // 4. Recent history
        controller.history.value.take(5).forEach { hist ->
            items.add(
                buildPlayableItem(
                    id = "$PREFIX_VID${hist.videoId}",
                    title = "🕘 ${hist.title}",
                    subtitle = hist.channelName.ifBlank { "최근 재생 다시 듣기" }
                )
            )
        }

        result.sendResult(items)
    }

    private val sessionCallback = object : MediaSessionCompat.Callback() {

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            val cleaned = query?.trim().orEmpty()
            mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_BUFFERING))

            if (cleaned.isNotBlank()) {
                controller.searchAndPlay(cleaned, autoLaunch = true)
            } else {
                val firstFav = controller.favorites.value.firstOrNull() ?: "안될과학"
                controller.playFavoriteChannel(firstFav)
            }
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            val id = mediaId.orEmpty()
            when {
                id == ID_VOICE_START -> {
                    controller.startVoiceSearch()
                }
                id.startsWith(PREFIX_PRESET) -> {
                    val presetId = id.removePrefix(PREFIX_PRESET)
                    val preset = controller.quickPresets.value.firstOrNull { it.id == presetId }
                    if (preset != null) {
                        controller.playPreset(preset)
                    }
                }
                id.startsWith(PREFIX_FAV) -> {
                    val channel = id.removePrefix(PREFIX_FAV)
                    controller.playFavoriteChannel(channel)
                }
                id.startsWith(PREFIX_VID) -> {
                    val videoId = id.removePrefix(PREFIX_VID)
                    val hist = controller.history.value.firstOrNull { it.videoId == videoId }
                    if (hist != null) {
                        controller.playHistoryItem(hist)
                    }
                }
            }
        }

        override fun onPlay() {
            val last = controller.history.value.firstOrNull()
            if (last != null) {
                controller.playHistoryItem(last)
            } else {
                controller.playFavoriteChannel(controller.favorites.value.firstOrNull() ?: "안될과학")
            }
        }

        override fun onSkipToNext() {
            when (skipDetector.onTap(SystemClock.elapsedRealtime())) {
                SkipButtonDetector.Action.DOUBLE_TAP -> {
                    controller.startVoiceSearch()
                }
                SkipButtonDetector.Action.SINGLE_TAP -> {
                    if (!controller.playNextCandidate()) {
                        // If no extra candidates, trigger voice search
                        controller.startVoiceSearch()
                    }
                }
            }
        }

        override fun onPause() {
            mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_PAUSED))
        }

        override fun onStop() {
            controller.stopVoiceSearch()
            mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_STOPPED))
        }
    }

    private fun syncSessionWithState(state: RadioUiState) {
        when (state) {
            is RadioUiState.Listening -> {
                mediaSession.setMetadata(
                    MediaMetadataCompat.Builder()
                        .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "🎙️ 듣는 중...")
                        .putString(
                            MediaMetadataCompat.METADATA_KEY_ARTIST,
                            state.partialText.ifBlank { "원하는 유튜브 영상을 말씀해 주세요" }
                        )
                        .build()
                )
                mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_BUFFERING))
            }
            is RadioUiState.Searching -> {
                mediaSession.setMetadata(
                    MediaMetadataCompat.Builder()
                        .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "🔎 검색 중: ${state.spokenText}")
                        .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "내 라디오")
                        .build()
                )
                mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_BUFFERING))
            }
            is RadioUiState.Playing -> {
                mediaSession.setMetadata(
                    MediaMetadataCompat.Builder()
                        .putString(MediaMetadataCompat.METADATA_KEY_TITLE, state.video.title)
                        .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, state.video.channelName)
                        .build()
                )
                mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_PLAYING))
                notifyChildrenChanged(ROOT_ID)
            }
            is RadioUiState.Error -> {
                mediaSession.setPlaybackState(
                    PlaybackStateCompat.Builder()
                        .setActions(SUPPORTED_ACTIONS)
                        .setState(PlaybackStateCompat.STATE_ERROR, 0L, 1f)
                        .setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, state.message)
                        .build()
                )
            }
            RadioUiState.Idle -> {
                mediaSession.setPlaybackState(buildPlaybackState(PlaybackStateCompat.STATE_PAUSED))
            }
        }
    }

    private fun buildPlaybackState(state: Int): PlaybackStateCompat {
        return PlaybackStateCompat.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
            .build()
    }

    private fun buildPlayableItem(
        id: String,
        title: String,
        subtitle: String
    ): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }

    companion object {
        private const val ROOT_ID = "auto_yt_radio_root"
        private const val ID_VOICE_START = "voice:start"
        private const val PREFIX_PRESET = "preset:"
        private const val PREFIX_FAV = "fav:"
        private const val PREFIX_VID = "vid:"

        private const val SUPPORTED_ACTIONS =
            PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID
    }
}
