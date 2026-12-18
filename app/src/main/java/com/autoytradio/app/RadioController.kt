package com.autoytradio.app

import android.content.Context
import com.autoytradio.app.data.GeminiIntentRefiner
import com.autoytradio.app.data.SettingsStore
import com.autoytradio.app.data.YouTubeSearchRepository
import com.autoytradio.app.domain.PlayHistoryItem
import com.autoytradio.app.domain.QuickPreset
import com.autoytradio.app.domain.RadioUiState
import com.autoytradio.app.domain.SearchMode
import com.autoytradio.app.domain.VideoCandidate
import com.autoytradio.app.player.YouTubeLauncher
import com.autoytradio.app.voice.VoiceCaptureManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single source of truth shared between the Phone Compose UI and Android Auto CarAppService.
 */
class RadioController(
    private val appContext: Context,
    val settings: SettingsStore = SettingsStore(appContext),
    private val repository: YouTubeSearchRepository = YouTubeSearchRepository(),
    private val geminiRefiner: GeminiIntentRefiner = GeminiIntentRefiner(),
    private val voiceManager: VoiceCaptureManager = VoiceCaptureManager(appContext)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeSearchJob: Job? = null

    private val _uiState = MutableStateFlow<RadioUiState>(RadioUiState.Idle)
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private val _favorites = MutableStateFlow(settings.getFavoriteChannels())
    val favorites: StateFlow<List<String>> = _favorites.asStateFlow()

    private val _quickPresets = MutableStateFlow(settings.getQuickPresets())
    val quickPresets: StateFlow<List<QuickPreset>> = _quickPresets.asStateFlow()

    private val _drivingModeEnabled = MutableStateFlow(settings.drivingModeEnabled)
    val drivingModeEnabled: StateFlow<Boolean> = _drivingModeEnabled.asStateFlow()

    private val _history = MutableStateFlow(settings.getRecentHistory())
    val history: StateFlow<List<PlayHistoryItem>> = _history.asStateFlow()

    private val _lastCandidates = MutableStateFlow<List<VideoCandidate>>(emptyList())
    val lastCandidates: StateFlow<List<VideoCandidate>> = _lastCandidates.asStateFlow()

    private val _currentCandidateIndex = MutableStateFlow(0)
    val currentCandidateIndex: StateFlow<Int> = _currentCandidateIndex.asStateFlow()

    private val _searchMode = MutableStateFlow(settings.currentSearchMode())
    val searchMode: StateFlow<SearchMode> = _searchMode.asStateFlow()

    fun hasAudioPermission(): Boolean = voiceManager.hasAudioPermission()

    fun startVoiceSearch() {
        activeSearchJob?.cancel()
        _uiState.value = RadioUiState.Listening("")
        voiceManager.startListening(
            onPartial = { partial ->
                _uiState.value = RadioUiState.Listening(partial)
            },
            onResult = { spoken ->
                searchAndPlay(spoken)
            },
            onError = { err ->
                _uiState.value = RadioUiState.Error(err)
            }
        )
    }

    fun stopVoiceSearch() {
        voiceManager.stopListening()
        if (_uiState.value is RadioUiState.Listening) {
            _uiState.value = RadioUiState.Idle
        }
    }

    fun searchAndPlay(query: String, autoLaunch: Boolean = true) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.value = RadioUiState.Error("검색어를 말씀하시거나 입력해 주세요.")
            return
        }

        activeSearchJob?.cancel()
        _uiState.value = RadioUiState.Searching(trimmed)

        activeSearchJob = scope.launch {
            val result = repository.searchAndSelect(
                rawQuery = trimmed,
                favoriteChannels = _favorites.value,
                preferLongForm = settings.preferLongForm,
                geminiApiKey = settings.geminiApiKey,
                youtubeApiKey = settings.youtubeApiKey
            )

            result.onSuccess { outcome ->
                _lastCandidates.value = outcome.candidates
                _currentCandidateIndex.value = outcome.candidates
                    .indexOfFirst { it.videoId == outcome.selected.videoId }
                    .coerceAtLeast(0)
                _searchMode.value = outcome.modeUsed
                if (autoLaunch) {
                    playVideoCandidate(outcome.selected, trimmed, outcome.modeUsed)
                } else {
                    _uiState.value = RadioUiState.Playing(outcome.selected, trimmed, outcome.modeUsed)
                }
            }.onFailure { err ->
                _uiState.value = RadioUiState.Error(
                    message = err.message ?: "검색 중 오류가 발생했습니다.",
                    lastQuery = trimmed
                )
            }
        }
    }

    fun playFavoriteChannel(channelName: String) {
        searchAndPlay("$channelName 최신 영상 틀어줘", autoLaunch = true)
    }

    fun playPreset(preset: QuickPreset) {
        searchAndPlay(preset.query, autoLaunch = true)
    }

    fun playNextCandidate(): Boolean {
        val list = _lastCandidates.value
        if (list.size <= 1) return false
        val nextIndex = (_currentCandidateIndex.value + 1) % list.size
        _currentCandidateIndex.value = nextIndex
        val next = list[nextIndex]
        playVideoCandidate(next, next.title, _searchMode.value)
        return true
    }

    fun replayCurrent(): Boolean {
        val state = _uiState.value
        if (state is RadioUiState.Playing) {
            playVideoCandidate(state.video, state.spokenText, state.mode)
            return true
        }
        val latest = _history.value.firstOrNull() ?: return false
        playHistoryItem(latest)
        return true
    }

    fun playHistoryItem(item: PlayHistoryItem) {
        val candidate = VideoCandidate(
            videoId = item.videoId,
            title = item.title,
            channelName = item.channelName
        )
        playVideoCandidate(candidate, item.query.ifBlank { item.title }, settings.currentSearchMode())
    }

    fun playVideoCandidate(
        video: VideoCandidate,
        queryLabel: String = video.title,
        mode: SearchMode = settings.currentSearchMode()
    ) {
        val launched = YouTubeLauncher.playVideo(appContext, video.videoId)
        if (launched) {
            _history.value = settings.recordPlay(
                PlayHistoryItem(
                    videoId = video.videoId,
                    title = video.title,
                    channelName = video.channelName,
                    query = queryLabel,
                    playedAtMillis = System.currentTimeMillis()
                )
            )
            _uiState.value = RadioUiState.Playing(video, queryLabel, mode)
        } else {
            _uiState.value = RadioUiState.Error(
                message = "YouTube 앱 실행에 실패했습니다. YouTube 앱 설치 및 '다른 앱 위에 표시' 권한을 확인해 주세요.",
                lastQuery = queryLabel
            )
        }
    }

    fun fallbackOpenYouTubeSearch(query: String) {
        YouTubeLauncher.openSearchFallback(appContext, query)
    }

    fun addFavoriteChannel(channel: String) {
        _favorites.value = settings.addFavoriteChannel(channel)
    }

    fun removeFavoriteChannel(channel: String) {
        _favorites.value = settings.removeFavoriteChannel(channel)
    }

    fun addQuickPreset(rawQuery: String, customLabel: String? = null) {
        _quickPresets.value = settings.addQuickPreset(rawQuery, customLabel)
    }

    fun removeQuickPreset(id: String) {
        _quickPresets.value = settings.removeQuickPreset(id)
    }

    fun setDrivingMode(enabled: Boolean) {
        settings.drivingModeEnabled = enabled
        _drivingModeEnabled.value = enabled
    }

    fun updateApiKeys(geminiKey: String, youtubeKey: String, preferLongForm: Boolean) {
        settings.geminiApiKey = geminiKey
        settings.youtubeApiKey = youtubeKey
        settings.preferLongForm = preferLongForm
        _searchMode.value = settings.currentSearchMode()
    }

    suspend fun testGeminiKey(key: String): Result<String> = geminiRefiner.testConnection(key)

    fun resetStatus() {
        _uiState.value = RadioUiState.Idle
    }
}
