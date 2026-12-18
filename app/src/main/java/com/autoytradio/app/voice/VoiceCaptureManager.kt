package com.autoytradio.app.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Crash-safe headless SpeechRecognizer controller for Android Auto (CarAppService).
 * Avoids Android 14/15 ForegroundServiceType.MICROPHONE crashes.
 */
class VoiceCaptureManager(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startListening(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            runCatching {
                if (!hasAudioPermission()) {
                    onError("마이크 권한이 필요합니다. 폰 앱에서 마이크 권한을 허용해 주세요.")
                    return@post
                }

                if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                    onError("이 기기에서 Google 음성 인식 서비스를 사용할 수 없습니다.")
                    return@post
                }

                stopInternal()
                active = true

                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = sr

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        onPartial("")
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        if (!active) return
                        stopInternal()
                        onError(mapErrorMessage(error))
                    }

                    override fun onResults(results: Bundle?) {
                        if (!active) return
                        val spoken = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        stopInternal()
                        if (spoken.isBlank()) {
                            onError("음성이 인식되지 않았습니다. 다시 한 번 말씀해 주세요.")
                        } else {
                            onResult(spoken)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!active) return
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            onPartial(partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ko-KR")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                }

                sr.startListening(intent)
            }.onFailure { e ->
                stopInternal()
                onError("음성 인식 시작 실패: ${e.localizedMessage ?: "다시 시도해 주세요."}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            stopInternal()
        }
    }

    private fun stopInternal() {
        active = false
        runCatching {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    private fun mapErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "마이크 오디오 입력 오류가 발생했습니다."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 허용되지 않았습니다."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "네트워크 연결을 확인해 주세요."
        SpeechRecognizer.ERROR_NO_MATCH -> "말씀을 알아듣지 못했습니다. 다시 한 번 말씀해 주세요."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식이 이미 실행 중입니다. 잠시 후 다시 눌러주세요."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "음성 입력이 감지되지 않았습니다."
        else -> "음성 인식 오류 (코드 $error). 다시 시도해 주세요."
    }
}
