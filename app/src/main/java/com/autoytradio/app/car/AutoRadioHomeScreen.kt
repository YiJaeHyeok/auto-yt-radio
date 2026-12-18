package com.autoytradio.app.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.autoytradio.app.AutoYtRadioApp
import com.autoytradio.app.R
import com.autoytradio.app.domain.RadioUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Distraction-optimized Android Auto home screen for Honda CR-V 2020.
 * Strictly stays within <= 6 rows so it never violates driving list limits.
 * v1.2.0: Adds 1-tap Quick Presets and ActionStrip "다음 후보" skip button.
 */
class AutoRadioHomeScreen(carContext: CarContext) : Screen(carContext) {

    private val controller = AutoYtRadioApp.controller(carContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                observerJob?.cancel()
                observerJob = scope.launch {
                    combine(
                        controller.uiState,
                        controller.quickPresets,
                        controller.favorites,
                        controller.history,
                        controller.lastCandidates
                    ) { state, presets, favs, hist, candidates ->
                        listOf(state, presets, favs, hist, candidates)
                    }.collect { invalidate() }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                observerJob?.cancel()
                observerJob = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = controller.uiState.value
        val presets = controller.quickPresets.value
        val favorites = controller.favorites.value
        val history = controller.history.value
        val candidates = controller.lastCandidates.value
        val candidateIndex = controller.currentCandidateIndex.value

        val listBuilder = ItemList.Builder()
        var rowCount = 0

        // Row 1: Primary One-Tap Voice Search Button + Live Status
        listBuilder.addItem(buildPrimaryVoiceRow(state, candidateIndex, candidates.size))
        rowCount++

        // Row 2..3: Top Quick Presets (1-tap topic radio)
        val maxPresetRows = if (favorites.isNotEmpty()) 2 else 3
        presets.take(maxPresetRows).forEach { preset ->
            if (rowCount < MAX_CAR_ROWS) {
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("⚡ ${preset.label}")
                        .addText("원터치 바로 재생 · 쇼츠 제외")
                        .setImage(carIcon(R.drawable.ic_car_play, CarColor.YELLOW))
                        .setOnClickListener {
                            CarToast.makeText(carContext, "${preset.label} 검색 중...", CarToast.LENGTH_SHORT).show()
                            controller.playPreset(preset)
                        }
                        .build()
                )
                rowCount++
            }
        }

        // Row 4..5: Top Favorite Channels (Quick 1-Tap Latest Radio)
        val maxFavRows = if (history.isNotEmpty()) 2 else (MAX_CAR_ROWS - rowCount)
        favorites.take(maxFavRows).forEach { channel ->
            if (rowCount < MAX_CAR_ROWS) {
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("⭐ $channel 최신 영상")
                        .addText("터치하면 숏츠 제외 최신 영상 바로 재생")
                        .setImage(carIcon(R.drawable.ic_car_play, CarColor.DEFAULT))
                        .setOnClickListener {
                            CarToast.makeText(carContext, "$channel 최신 영상 검색 중...", CarToast.LENGTH_SHORT).show()
                            controller.playFavoriteChannel(channel)
                        }
                        .build()
                )
                rowCount++
            }
        }

        // Remaining rows (up to 6 total): Recent History for Instant Replay
        history.take(MAX_CAR_ROWS - rowCount).forEach { item ->
            if (rowCount < MAX_CAR_ROWS) {
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("🕘 ${item.title.take(40)}")
                        .addText(item.channelName.ifBlank { "최근 재생 다시 듣기" })
                        .setImage(carIcon(R.drawable.ic_car_history, CarColor.DEFAULT))
                        .setOnClickListener {
                            CarToast.makeText(carContext, "다시 재생: ${item.title.take(24)}", CarToast.LENGTH_SHORT).show()
                            controller.playHistoryItem(item)
                        }
                        .build()
                )
                rowCount++
            }
        }

        val actionStripBuilder = ActionStrip.Builder()
        if (state is RadioUiState.Listening) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("중지")
                    .setIcon(carIcon(R.drawable.ic_car_stop, CarColor.RED))
                    .setOnClickListener { controller.stopVoiceSearch() }
                    .build()
            )
        } else {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("음성 검색")
                    .setIcon(carIcon(R.drawable.ic_car_mic, CarColor.YELLOW))
                    .setOnClickListener { triggerVoiceFromCar() }
                    .build()
            )
            if (candidates.size > 1) {
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setTitle("다음 후보")
                        .setIcon(carIcon(R.drawable.ic_car_next, CarColor.GREEN))
                        .setOnClickListener {
                            if (controller.playNextCandidate()) {
                                CarToast.makeText(carContext, "다음 후보 영상으로 전환합니다", CarToast.LENGTH_SHORT).show()
                            }
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_home_title))
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStripBuilder.build())
            .setSingleList(listBuilder.build())
            .build()
    }

    private fun buildPrimaryVoiceRow(
        state: RadioUiState,
        candidateIndex: Int,
        candidateCount: Int
    ): Row {
        return when (state) {
            is RadioUiState.Listening -> {
                val subtitle = state.partialText.ifBlank {
                    "지금 말씀하세요 (예: 안될과학 심해소설 틀어줘)"
                }
                Row.Builder()
                    .setTitle("🎙️ 듣는 중... (터치하면 중지)")
                    .addText(subtitle)
                    .setImage(carIcon(R.drawable.ic_car_stop, CarColor.RED))
                    .setOnClickListener { controller.stopVoiceSearch() }
                    .build()
            }
            is RadioUiState.Searching -> {
                Row.Builder()
                    .setTitle("🔎 유튜브 검색 중...")
                    .addText("\"${state.spokenText}\"")
                    .setImage(carIcon(R.drawable.ic_car_mic, CarColor.YELLOW))
                    .build()
            }
            is RadioUiState.Playing -> {
                val dur = state.video.durationLabel?.let { " · $it" }.orEmpty()
                val idx = if (candidateCount > 1) " (${candidateIndex + 1}/$candidateCount)" else ""
                Row.Builder()
                    .setTitle("🎤 말로 유튜브 찾기$idx")
                    .addText("재생 중: ${state.video.title.take(34)}$dur")
                    .setImage(carIcon(R.drawable.ic_car_mic, CarColor.GREEN))
                    .setOnClickListener { triggerVoiceFromCar() }
                    .build()
            }
            is RadioUiState.Error -> {
                Row.Builder()
                    .setTitle("🎤 다시 말로 찾기")
                    .addText(state.message.take(50))
                    .setImage(carIcon(R.drawable.ic_car_mic, CarColor.RED))
                    .setOnClickListener { triggerVoiceFromCar() }
                    .build()
            }
            RadioUiState.Idle -> {
                Row.Builder()
                    .setTitle("🎤 말로 유튜브 찾기")
                    .addText("예: \"안될과학 심해소설 영상 틀어줘\"")
                    .setImage(carIcon(R.drawable.ic_car_mic, CarColor.YELLOW))
                    .setOnClickListener { triggerVoiceFromCar() }
                    .build()
            }
        }
    }

    private fun triggerVoiceFromCar() {
        if (!controller.hasAudioPermission()) {
            CarToast.makeText(
                carContext,
                "먼저 폰 앱에서 마이크 권한을 허용해 주세요",
                CarToast.LENGTH_LONG
            ).show()
            return
        }
        controller.startVoiceSearch()
    }

    private fun carIcon(resId: Int, tint: CarColor): CarIcon {
        return CarIcon.Builder(IconCompat.createWithResource(carContext, resId))
            .setTint(tint)
            .build()
    }

    companion object {
        private const val MAX_CAR_ROWS = 6
    }
}
