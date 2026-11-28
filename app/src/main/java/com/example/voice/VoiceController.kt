package com.example.voice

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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoiceUiState(
  val isListening: Boolean = false,
  val isWakeWordEnabled: Boolean = false,
  val isWakeWordListening: Boolean = false,
  val isSpeaking: Boolean = false,
  val isSpeechOutputEnabled: Boolean = true,
  val partialTranscript: String = "",
  val voiceError: String? = null,
)

sealed interface WakeParseResult {
  data object NotWakePhrase : WakeParseResult

  data object BareWakeWord : WakeParseResult

  data class WakeWithCommand(val command: String) : WakeParseResult
}

class VoiceController(private val context: Context) {

  private val mainHandler = Handler(Looper.getMainLooper())
  private val _voiceState = MutableStateFlow(VoiceUiState())
  val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

  private var speechRecognizer: SpeechRecognizer? = null
  private var textToSpeech: TextToSpeech? = null
  private var ttsReady = false
  private var activeResultCallback: ((String) -> Unit)? = null
  private var wakeBareCallback: (() -> Unit)? = null
  private var wakeCommandCallback: ((String) -> Unit)? = null
  private var isCommandSessionActive = false
  private var pendingWakeRestartRunnable: Runnable? = null

  init {
    mainHandler.post { initTts() }
  }

  private fun initTts() {
    try {
      textToSpeech =
        TextToSpeech(context.applicationContext) { status ->
          if (status == TextToSpeech.SUCCESS) {
            val langResult = textToSpeech?.setLanguage(Locale.getDefault())
            ttsReady =
              langResult != TextToSpeech.LANG_MISSING_DATA &&
                langResult != TextToSpeech.LANG_NOT_SUPPORTED
            textToSpeech?.setPitch(1.06f)
            textToSpeech?.setSpeechRate(1.02f)
            textToSpeech?.setOnUtteranceProgressListener(
              object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                  _voiceState.value = _voiceState.value.copy(isSpeaking = true)
                }

                override fun onDone(utteranceId: String?) {
                  _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                  if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive) {
                    scheduleWakeCycle(350L)
                  }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                  _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                  if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive) {
                    scheduleWakeCycle(450L)
                  }
                }
              }
            )
          } else {
            Log.w(TAG, "TextToSpeech init failed with status=$status")
          }
        }
    } catch (e: Exception) {
      Log.e(TAG, "Failed initializing TextToSpeech", e)
    }
  }

  fun hasMicPermission(): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun setWakeWordCallbacks(
    onBareWake: () -> Unit,
    onWakeWithCommand: (String) -> Unit,
  ) {
    wakeBareCallback = onBareWake
    wakeCommandCallback = onWakeWithCommand
  }

  fun setWakeWordEnabled(enabled: Boolean, onNeedMicPermission: () -> Unit = {}) {
    if (enabled && !hasMicPermission()) {
      _voiceState.value = _voiceState.value.copy(isWakeWordEnabled = false, isWakeWordListening = false)
      onNeedMicPermission()
      return
    }
    _voiceState.value = _voiceState.value.copy(isWakeWordEnabled = enabled, voiceError = null)
    if (enabled) {
      if (!isCommandSessionActive && !_voiceState.value.isSpeaking) {
        scheduleWakeCycle(150L)
      }
    } else {
      cancelScheduledWakeCycle()
      if (!isCommandSessionActive) {
        mainHandler.post {
          try {
            speechRecognizer?.cancel()
          } catch (_: Exception) {}
          _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)
        }
      }
    }
  }

  fun toggleSpeechOutput() {
    val next = !_voiceState.value.isSpeechOutputEnabled
    _voiceState.value = _voiceState.value.copy(isSpeechOutputEnabled = next)
    if (!next) {
      stopSpeaking()
    }
  }

  fun clearVoiceError() {
    _voiceState.value = _voiceState.value.copy(voiceError = null)
  }

  fun startListening(
    onFinalTranscript: (String) -> Unit,
    onNeedMicPermission: () -> Unit,
  ) {
    if (!hasMicPermission()) {
      onNeedMicPermission()
      return
    }

    mainHandler.post {
      cancelScheduledWakeCycle()
      stopSpeaking()
      isCommandSessionActive = true
      _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)

      if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        isCommandSessionActive = false
        _voiceState.value =
          _voiceState.value.copy(
            isListening = false,
            voiceError = "Speech recognition service is not available on this device.",
          )
        return@post
      }

      activeResultCallback = onFinalTranscript
      startRecognizerSession(isWakeMode = false)
    }
  }

  fun stopListening() {
    mainHandler.post {
      isCommandSessionActive = false
      try {
        speechRecognizer?.stopListening()
      } catch (_: Exception) {}
      _voiceState.value = _voiceState.value.copy(isListening = false, partialTranscript = "")
      if (_voiceState.value.isWakeWordEnabled) {
        scheduleWakeCycle(450L)
      }
    }
  }

  private fun scheduleWakeCycle(delayMs: Long) {
    cancelScheduledWakeCycle()
    if (!_voiceState.value.isWakeWordEnabled || isCommandSessionActive || _voiceState.value.isSpeaking) {
      return
    }
    val runnable = Runnable {
      if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive && !_voiceState.value.isSpeaking) {
        if (hasMicPermission() && SpeechRecognizer.isRecognitionAvailable(context)) {
          startRecognizerSession(isWakeMode = true)
        }
      }
    }
    pendingWakeRestartRunnable = runnable
    mainHandler.postDelayed(runnable, delayMs)
  }

  private fun cancelScheduledWakeCycle() {
    pendingWakeRestartRunnable?.let { mainHandler.removeCallbacks(it) }
    pendingWakeRestartRunnable = null
  }

  private fun startRecognizerSession(isWakeMode: Boolean) {
    try {
      speechRecognizer?.destroy()
      val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
      speechRecognizer = recognizer
      recognizer.setRecognitionListener(
        object : RecognitionListener {
          override fun onReadyForSpeech(params: Bundle?) {
            if (isWakeMode) {
              _voiceState.value = _voiceState.value.copy(isWakeWordListening = true)
            } else {
              _voiceState.value =
                _voiceState.value.copy(
                  isListening = true,
                  partialTranscript = "",
                  voiceError = null,
                )
            }
          }

          override fun onBeginningOfSpeech() {}

          override fun onRmsChanged(rmsdB: Float) {}

          override fun onBufferReceived(buffer: ByteArray?) {}

          override fun onEndOfSpeech() {
            if (isWakeMode) {
              _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)
            } else {
              _voiceState.value = _voiceState.value.copy(isListening = false)
            }
          }

          override fun onError(error: Int) {
            if (isWakeMode) {
              _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)
              if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive) {
                val backoffMs =
                  if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 600L
                scheduleWakeCycle(backoffMs)
              }
              return
            }

            isCommandSessionActive = false
            val message =
              when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                  "Microphone permission is required for voice control."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                  "Network error while recognizing speech."
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic and try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                else -> "Voice recognition interrupted (code $error)."
              }
            _voiceState.value =
              _voiceState.value.copy(
                isListening = false,
                partialTranscript = "",
                voiceError = message,
              )
            if (_voiceState.value.isWakeWordEnabled) {
              scheduleWakeCycle(800L)
            }
          }

          override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val transcript = matches?.firstOrNull()?.trim().orEmpty()

            if (isWakeMode) {
              _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)
              if (transcript.isNotEmpty()) {
                when (val parsed = parseWakeCommand(transcript)) {
                  is WakeParseResult.BareWakeWord -> {
                    wakeBareCallback?.invoke()
                    return
                  }

                  is WakeParseResult.WakeWithCommand -> {
                    wakeCommandCallback?.invoke(parsed.command)
                    return
                  }

                  WakeParseResult.NotWakePhrase -> Unit
                }
              }
              if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive) {
                scheduleWakeCycle(350L)
              }
              return
            }

            isCommandSessionActive = false
            _voiceState.value =
              _voiceState.value.copy(
                isListening = false,
                partialTranscript = "",
                voiceError = null,
              )
            if (transcript.isNotEmpty()) {
              activeResultCallback?.invoke(transcript)
            } else if (_voiceState.value.isWakeWordEnabled) {
              scheduleWakeCycle(500L)
            }
          }

          override fun onPartialResults(partialResults: Bundle?) {
            if (isWakeMode) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
              _voiceState.value = _voiceState.value.copy(partialTranscript = partial)
            }
          }

          override fun onEvent(eventType: Int, params: Bundle?) {}
        }
      )

      val recognizerIntent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
          )
          putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
          putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, !isWakeMode)
          putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

      if (isWakeMode) {
        _voiceState.value = _voiceState.value.copy(isWakeWordListening = true)
      } else {
        _voiceState.value =
          _voiceState.value.copy(isListening = true, partialTranscript = "", voiceError = null)
      }
      recognizer.startListening(recognizerIntent)
    } catch (e: Exception) {
      Log.e(TAG, "Failed starting SpeechRecognizer (wake=$isWakeMode)", e)
      isCommandSessionActive = false
      _voiceState.value =
        _voiceState.value.copy(
          isListening = false,
          isWakeWordListening = false,
          voiceError = if (isWakeMode) null else (e.localizedMessage ?: "Couldn't start voice listening."),
        )
    }
  }

  fun speak(text: String, onDone: (() -> Unit)? = null) {
    val cleanText =
      text
        .replace(Regex("[*_`#>]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (!_voiceState.value.isSpeechOutputEnabled || !ttsReady || cleanText.isEmpty()) {
      onDone?.invoke()
      return
    }

    mainHandler.post {
      cancelScheduledWakeCycle()
      if (_voiceState.value.isWakeWordListening) {
        try {
          speechRecognizer?.cancel()
        } catch (_: Exception) {}
        _voiceState.value = _voiceState.value.copy(isWakeWordListening = false)
      }
      try {
        if (onDone != null) {
          val id = "pipbot_cb_${System.currentTimeMillis()}"
          textToSpeech?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(utteranceId: String?) {
                _voiceState.value = _voiceState.value.copy(isSpeaking = true)
              }

              override fun onDone(utteranceId: String?) {
                _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                if (utteranceId == id) {
                  mainHandler.post { onDone() }
                } else if (_voiceState.value.isWakeWordEnabled && !isCommandSessionActive) {
                  scheduleWakeCycle(350L)
                }
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                if (utteranceId == id) {
                  mainHandler.post { onDone() }
                }
              }
            }
          )
          textToSpeech?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, id)
        } else {
          textToSpeech?.speak(
            cleanText,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "pipbot_${System.currentTimeMillis()}",
          )
        }
      } catch (e: Exception) {
        Log.e(TAG, "TextToSpeech speak failed", e)
        onDone?.invoke()
      }
    }
  }

  fun stopSpeaking() {
    mainHandler.post {
      try {
        textToSpeech?.stop()
      } catch (_: Exception) {}
      _voiceState.value = _voiceState.value.copy(isSpeaking = false)
    }
  }

  fun release() {
    cancelScheduledWakeCycle()
    mainHandler.post {
      try {
        speechRecognizer?.destroy()
        speechRecognizer = null
      } catch (_: Exception) {}
      try {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
      } catch (_: Exception) {}
    }
  }

  companion object {
    private const val TAG = "VoiceController"

    private val WAKE_PREFIX_REGEX =
      Regex(
        """^(?:hey|hi|hello|okay|ok)?[\s,]*(?:m\.?\s*i\.?\s*a\.?|mia|maya|miya|me\s+a)[\s,!.:?-]*(.*)$""",
        RegexOption.IGNORE_CASE,
      )

    fun parseWakeCommand(transcript: String): WakeParseResult {
      val trimmed = transcript.trim()
      if (trimmed.isEmpty()) return WakeParseResult.NotWakePhrase

      val match = WAKE_PREFIX_REGEX.matchEntire(trimmed) ?: return WakeParseResult.NotWakePhrase
      val hasGreetingOrExact =
        trimmed.lowercase().let { lower ->
          lower.startsWith("hi ") ||
            lower.startsWith("hey ") ||
            lower.startsWith("hello ") ||
            lower.startsWith("ok ") ||
            lower.startsWith("okay ") ||
            lower == "mia" ||
            lower == "m i a" ||
            lower == "maya" ||
            lower == "miya"
        }
      if (!hasGreetingOrExact) return WakeParseResult.NotWakePhrase

      val remainder = match.groupValues[1].trim()
      return if (remainder.isEmpty()) {
        WakeParseResult.BareWakeWord
      } else {
        WakeParseResult.WakeWithCommand(remainder)
      }
    }
  }
}
