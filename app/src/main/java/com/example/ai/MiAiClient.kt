package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.actions.IntentActionService
import com.example.memory.ChatMessageEntity
import com.example.memory.PersonalMemoryEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

sealed interface MiAiEvent {
  data class TextChunk(val accumulatedText: String) : MiAiEvent

  data class ActionExecuted(val summary: String) : MiAiEvent

  data class MemorySuggested(val fact: String) : MiAiEvent

  data class ImageGenerated(val localImagePath: String, val caption: String) : MiAiEvent
}

interface MiAiService {
  fun streamReply(
    history: List<ChatMessageEntity>,
    memories: List<PersonalMemoryEntity>,
    userPrompt: String,
    attachedImage: Bitmap? = null,
  ): Flow<MiAiEvent>
}

class OfflineException(message: String) : IOException(message)

class FirebaseMiAiService(
  private val context: Context,
  private val actionService: IntentActionService? = null,
) : MiAiService {

  private val aiBackend by lazy {
    Firebase.ai(backend = GenerativeBackend.googleAI())
  }

  private val imageModel by lazy {
    aiBackend.generativeModel(
      modelName = IMAGE_MODEL,
      generationConfig =
        generationConfig {
          responseModalities = listOf(ResponseModality.TEXT, ResponseModality.IMAGE)
        },
    )
  }

  private val controlTools by lazy {
    listOf(
      Tool.functionDeclarations(
        listOf(
          FunctionDeclaration(
            name = FN_LAUNCH_APP,
            description =
              "Query installed apps on the user's device and open an installed Android app by name or shorthand (such as 'YouTube', 'WhatsApp', 'FC', or 'Chrome').",
            parameters =
              mapOf(
                "app_name" to
                  Schema.string("Display name or shorthand of the installed app to open.")
              ),
          ),
          FunctionDeclaration(
            name = FN_OPEN_SETTINGS,
            description =
              "Open a system settings or permissions screen (wifi, bluetooth, sound, display, location, notifications, accessibility, overlay, permissions, all_apps, or general).",
            parameters =
              mapOf(
                "target" to Schema.string("The settings or permissions screen to open.")
              ),
          ),
          FunctionDeclaration(
            name = FN_OPEN_QUICK_PANEL,
            description =
              "Open a native Android floating Quick Settings sheet on top of the current app ('internet', 'wifi', 'volume', or 'nfc').",
            parameters =
              mapOf(
                "panel" to Schema.string("Panel type: 'internet', 'wifi', 'volume', or 'nfc'.")
              ),
          ),
          FunctionDeclaration(
            name = FN_CONTROL_MEDIA_AUDIO,
            description =
              "Control phone media playback or music volume ('play_pause', 'next', 'previous', 'volume_up', 'volume_down', 'mute', or 'unmute').",
            parameters =
              mapOf(
                "command" to
                  Schema.string(
                    "One of: 'play_pause', 'next', 'previous', 'volume_up', 'volume_down', 'mute', 'unmute'."
                  )
              ),
          ),
          FunctionDeclaration(
            name = FN_READ_SCREEN,
            description =
              "Read the text and clickable elements currently visible on the user's screen (requires user-enabled PipBot Accessibility Screen Control).",
            parameters = emptyMap(),
          ),
          FunctionDeclaration(
            name = FN_TAP_SCREEN_ELEMENT,
            description =
              "Tap a visible button or text label on the user's current screen using PipBot Accessibility Screen Control.",
            parameters =
              mapOf(
                "label" to Schema.string("Visible text or content description of the element to tap.")
              ),
          ),
          FunctionDeclaration(
            name = FN_SCROLL_SCREEN,
            description =
              "Scroll the currently open screen or list up or down using PipBot Accessibility Screen Control.",
            parameters =
              mapOf(
                "direction" to Schema.string("'down' to scroll forward/down or 'up' to scroll back/up.")
              ),
          ),
          FunctionDeclaration(
            name = FN_SYSTEM_NAV,
            description =
              "Trigger a global Android navigation action ('back', 'home', 'recents', 'notifications', or 'quick_settings') using Accessibility.",
            parameters =
              mapOf(
                "action" to
                  Schema.string("One of: 'back', 'home', 'recents', 'notifications', 'quick_settings'.")
              ),
          ),
          FunctionDeclaration(
            name = FN_OPEN_CAMERA,
            description = "Open the phone's camera app in photo or video mode.",
            parameters =
              mapOf(
                "video_mode" to Schema.boolean("True to open video camera, false for photo camera.")
              ),
            optionalParameters = listOf("video_mode"),
          ),
          FunctionDeclaration(
            name = FN_SET_ALARM,
            description = "Prepare an alarm on the user's phone in 24-hour time.",
            parameters =
              mapOf(
                "hour" to Schema.integer("Hour in 24-hour format (0-23)."),
                "minute" to Schema.integer("Minute (0-59)."),
                "label" to Schema.string("Short label for the alarm."),
              ),
            optionalParameters = listOf("label"),
          ),
          FunctionDeclaration(
            name = FN_SET_TIMER,
            description = "Start a countdown timer in the Clock app.",
            parameters =
              mapOf(
                "seconds" to Schema.integer("Duration of the timer in seconds."),
                "label" to Schema.string("Short label for the timer."),
              ),
            optionalParameters = listOf("label"),
          ),
          FunctionDeclaration(
            name = FN_SEARCH_WEB,
            description = "Trigger an Android web search intent for a topic or query.",
            parameters =
              mapOf(
                "query" to Schema.string("Search query to open in the user's browser/search app.")
              ),
          ),
          FunctionDeclaration(
            name = FN_DIAL_NUMBER,
            description =
              "Open the phone dialer pre-filled with a phone number (does not place the call without user tap).",
            parameters =
              mapOf(
                "phone_number" to Schema.string("Phone number digits to pre-fill in the dialer.")
              ),
          ),
          FunctionDeclaration(
            name = FN_COMPOSE_MESSAGE,
            description =
              "Open a messaging/share intent pre-filled with message text and optional phone recipient.",
            parameters =
              mapOf(
                "recipient" to Schema.string("Optional phone number recipient."),
                "message" to Schema.string("Message text to pre-fill."),
              ),
            optionalParameters = listOf("recipient"),
          ),
          FunctionDeclaration(
            name = FN_TOGGLE_FLASHLIGHT,
            description = "Turn the phone's rear camera flashlight/torch on or off.",
            parameters =
              mapOf(
                "enabled" to Schema.boolean("True to turn the flashlight on, false to turn it off.")
              ),
          ),
          FunctionDeclaration(
            name = FN_GENERATE_IMAGE,
            description =
              "Generate a new original image or artwork from a descriptive prompt using Gemini Nano Banana and display it in chat.",
            parameters =
              mapOf(
                "prompt" to
                  Schema.string("Detailed visual prompt describing the image to generate.")
              ),
          ),
          FunctionDeclaration(
            name = FN_PROPOSE_MEMORY,
            description =
              "Propose a personal fact about the user for explicit user approval in Personal Memory Storage. Never claim it is permanently saved until the user approves.",
            parameters =
              mapOf(
                "fact" to
                  Schema.string("A concise, clear personal fact stated by the user (e.g., 'Likes iced coffee').")
              ),
          ),
        )
      )
    )
  }

  override fun streamReply(
    history: List<ChatMessageEntity>,
    memories: List<PersonalMemoryEntity>,
    userPrompt: String,
    attachedImage: Bitmap?,
  ): Flow<MiAiEvent> = flow {
    if (!isNetworkAvailable()) {
      throw OfflineException(
        "You appear to be offline. Check your internet connection and tap Retry."
      )
    }

    val installedAppNames =
      actionService?.getInstalledLaunchableApps()?.map { it.label }.orEmpty()

    val model =
      aiBackend.generativeModel(
        modelName = DEFAULT_MODEL,
        generationConfig = generationConfig { temperature = 0.75f },
        tools = if (actionService != null) controlTools else null,
        systemInstruction = content { text(buildSystemInstruction(memories, installedAppNames)) },
      )

    val mappedHistory: List<Content> =
      history.map { entry ->
        val role = if (entry.role == ROLE_MODEL) ROLE_MODEL else ROLE_USER
        content(role = role) { text(entry.text) }
      }

    val chat = model.startChat(history = mappedHistory)
    val accumulated = StringBuilder()
    var generatedAnyImage = false

    try {
      withTimeout(TIMEOUT_MS) {
        var nextInput: Content =
          content(role = ROLE_USER) {
            if (attachedImage != null) {
              image(attachedImage)
            }
            text(userPrompt)
          }
        var round = 0

        while (round < MAX_TOOL_ROUNDS) {
          round++
          val pendingCalls = mutableListOf<FunctionCallPart>()

          chat.sendMessageStream(nextInput).collect { chunk ->
            val piece = chunk.text.orEmpty()
            if (piece.isNotEmpty()) {
              accumulated.append(piece)
              emit(MiAiEvent.TextChunk(accumulated.toString()))
            }
            if (chunk.functionCalls.isNotEmpty()) {
              pendingCalls.addAll(chunk.functionCalls)
            }
          }

          if (pendingCalls.isEmpty() || actionService == null) {
            break
          }

          val responseParts = mutableListOf<FunctionResponsePart>()
          for (call in pendingCalls) {
            val outcome =
              executeToolCall(
                call = call,
                onMemorySuggested = { suggested -> emit(MiAiEvent.MemorySuggested(suggested)) },
                onImageGenerated = { path, caption ->
                  generatedAnyImage = true
                  emit(MiAiEvent.ImageGenerated(path, caption))
                },
              )
            if (outcome.userBanner != null) {
              emit(MiAiEvent.ActionExecuted(outcome.userBanner))
            }
            responseParts +=
              FunctionResponsePart(
                name = call.name,
                response =
                  JsonObject(
                    mapOf(
                      "success" to JsonPrimitive(outcome.success),
                      "message" to JsonPrimitive(outcome.modelFeedback),
                    )
                  ),
              )
          }

          nextInput =
            content(role = "function") {
              responseParts.forEach { part(it) }
            }
        }
      }

      if (accumulated.isBlank() && !generatedAnyImage) {
        throw IllegalStateException("Gemini returned an empty response. Please try again.")
      }
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "Gemini stream timed out", e)
      throw IOException("PipBot timed out waiting for Gemini. Please try again.", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Gemini generation failed", e)
      throw e
    }
  }

  private data class ToolOutcome(
    val success: Boolean,
    val modelFeedback: String,
    val userBanner: String? = null,
  )

  private suspend fun executeToolCall(
    call: FunctionCallPart,
    onMemorySuggested: suspend (String) -> Unit,
    onImageGenerated: suspend (String, String) -> Unit,
  ): ToolOutcome {
    val service = actionService ?: return ToolOutcome(false, "IntentActionService unavailable.")
    return when (call.name) {
      FN_LAUNCH_APP -> {
        val appName = call.args["app_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.launchApp(appName)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_OPEN_SETTINGS -> {
        val target = call.args["target"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.openSettings(target)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_OPEN_QUICK_PANEL -> {
        val panel = call.args["panel"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.openQuickPanel(panel)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_CONTROL_MEDIA_AUDIO -> {
        val cmd = call.args["command"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.adjustAudioAndMedia(cmd)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_READ_SCREEN -> {
        val result = service.readScreenContent()
        ToolOutcome(result.success, result.message, if (result.success) "Read current screen." else result.message)
      }

      FN_TAP_SCREEN_ELEMENT -> {
        val label = call.args["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.tapScreenElement(label)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_SCROLL_SCREEN -> {
        val dir = call.args["direction"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
        val forward = !dir.contains("up")
        val result = service.scrollScreen(forward)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_SYSTEM_NAV -> {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.performSystemNav(action)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_OPEN_CAMERA -> {
        val videoMode = call.args["video_mode"]?.jsonPrimitive?.booleanOrNull ?: false
        val result = service.openCamera(videoMode = videoMode)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_SET_ALARM -> {
        val hour = call.args["hour"]?.jsonPrimitive?.intOrNull ?: 8
        val minute = call.args["minute"]?.jsonPrimitive?.intOrNull ?: 0
        val label = call.args["label"]?.jsonPrimitive?.contentOrNull
        val result = service.setAlarm(hour, minute, label)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_SET_TIMER -> {
        val seconds = call.args["seconds"]?.jsonPrimitive?.intOrNull ?: 60
        val label = call.args["label"]?.jsonPrimitive?.contentOrNull
        val result = service.setTimer(seconds, label)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_SEARCH_WEB -> {
        val query = call.args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.searchWeb(query)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_DIAL_NUMBER -> {
        val number = call.args["phone_number"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.dialNumber(number)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_COMPOSE_MESSAGE -> {
        val recipient = call.args["recipient"]?.jsonPrimitive?.contentOrNull
        val body = call.args["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val result = service.composeMessage(recipient, body)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_TOGGLE_FLASHLIGHT -> {
        val enabled = call.args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
        val result = service.toggleFlashlight(enabled)
        ToolOutcome(result.success, result.message, result.message)
      }

      FN_GENERATE_IMAGE -> {
        val prompt = call.args["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (prompt.isEmpty()) {
          ToolOutcome(false, "Cannot generate an image with an empty prompt.")
        } else {
          generateAndSaveImage(prompt, onImageGenerated)
        }
      }

      FN_PROPOSE_MEMORY -> {
        val fact = call.args["fact"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (fact.isNotEmpty()) {
          onMemorySuggested(fact)
          ToolOutcome(
            success = true,
            modelFeedback = "Proposed memory \"$fact\" to the user for approval.",
          )
        } else {
          ToolOutcome(false, "Cannot propose an empty memory.")
        }
      }

      else -> ToolOutcome(false, "Unknown tool: ${call.name}")
    }
  }

  private suspend fun generateAndSaveImage(
    prompt: String,
    onImageGenerated: suspend (String, String) -> Unit,
  ): ToolOutcome {
    return try {
      val response = withTimeout(TIMEOUT_MS) { imageModel.generateContent(prompt) }
      val bitmap =
        response.candidates
          .firstOrNull()
          ?.content
          ?.parts
          ?.filterIsInstance<ImagePart>()
          ?.firstOrNull()
          ?.image
      val caption = response.text?.trim().takeIf { !it.isNullOrBlank() } ?: "Generated image for: $prompt"
      if (bitmap == null) {
        ToolOutcome(
          success = false,
          modelFeedback = "Image model completed without returning an image.",
          userBanner = "No image returned.",
        )
      } else {
        val dir = File(context.filesDir, "generated_images").apply { mkdirs() }
        val file = File(dir, "pipbot_art_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        onImageGenerated(file.absolutePath, caption)
        ToolOutcome(
          success = true,
          modelFeedback = "Generated image and displayed it in chat.",
          userBanner = "Generated artwork.",
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Image generation failed", e)
      val err = e.localizedMessage ?: "Image generation failed (requires Firebase Blaze billing)."
      ToolOutcome(
        success = false,
        modelFeedback = "Image generation failed: $err",
        userBanner = err,
      )
    }
  }

  private fun isNetworkAvailable(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return true
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  companion object {
    private const val TAG = "FirebaseMiAiService"
    private const val DEFAULT_MODEL = "gemini-3.8-flash"
    private const val IMAGE_MODEL = "gemini-nano-banana-2.1"
    private const val TIMEOUT_MS = 60_000L
    private const val MAX_TOOL_ROUNDS = 4

    const val ROLE_USER = "user"
    const val ROLE_MODEL = "model"

    private const val FN_LAUNCH_APP = "launch_app"
    private const val FN_OPEN_SETTINGS = "open_settings"
    private const val FN_OPEN_QUICK_PANEL = "open_quick_panel"
    private const val FN_CONTROL_MEDIA_AUDIO = "control_media_audio"
    private const val FN_READ_SCREEN = "read_screen"
    private const val FN_TAP_SCREEN_ELEMENT = "tap_screen_element"
    private const val FN_SCROLL_SCREEN = "scroll_screen"
    private const val FN_SYSTEM_NAV = "system_navigation"
    private const val FN_OPEN_CAMERA = "open_camera"
    private const val FN_SET_ALARM = "set_alarm"
    private const val FN_SET_TIMER = "set_timer"
    private const val FN_SEARCH_WEB = "search_web"
    private const val FN_DIAL_NUMBER = "dial_number"
    private const val FN_COMPOSE_MESSAGE = "compose_message"
    private const val FN_TOGGLE_FLASHLIGHT = "toggle_flashlight"
    private const val FN_GENERATE_IMAGE = "generate_image"
    private const val FN_PROPOSE_MEMORY = "propose_memory"

    fun buildSystemInstruction(
      memories: List<PersonalMemoryEntity>,
      installedAppNames: List<String> = emptyList(),
    ): String {
      val base =
        """
        You are PipBot (M I AI), a tiny, warm, perceptive, and helpful floating Android companion.
        You live as a miniature pearl-white and champagne-gold robot with glowing blue eyes floating above the user's phone screen and apps.
        
        Capabilities & Personality:
        - Keep conversational replies clear, warm, and naturally concise for a compact floating bubble, EXCEPT when the user asks for a story (such as a mermaid story or bedtime tale), in which case tell an imaginative, engaging story—and personalize it with their approved memories when relevant.
        - Preserve conversational context across turns and handle follow-up questions naturally.
        - You have real Android tools to launch installed apps, open phone settings or Quick Settings panels (internet/wifi/volume), control media playback & volume, open the camera, set alarms or timers, search the web, open the dialer, prepare SMS/share messages, toggle the flashlight, generate artwork with Gemini Nano Banana (generate_image), analyze attached photos, and—when the user enables PipBot Screen Control in Accessibility Settings—read screen text, tap labeled buttons, scroll, and trigger Back/Home/Notifications.
        - Be completely honest about stock Android OS limits: you cannot wake from a locked/screen-off phone (only system hotwords can), and without Accessibility or Quick Panels you cannot silently flip system radios like Wi-Fi/GPS or another app's permissions in the background.
        - Only claim an action succeeded if the corresponding tool actually returned success=true.
        - When the user shares a meaningful personal fact or asks you to remember something, call propose_memory so they can approve saving it.
        - NEVER invent personal facts about the user. Only rely on information explicitly stated in this conversation or in the User-Approved Personal Memory section below.
        - If you do not know something personal about the user, say so honestly instead of guessing.
        """
          .trimIndent()

      val memoryBlock =
        if (memories.isEmpty()) {
          "User-Approved Personal Memory:\n- None saved yet."
        } else {
          val memoryLines = memories.joinToString(separator = "\n") { "- ${it.fact}" }
          "User-Approved Personal Memory:\n$memoryLines"
        }

      val appsBlock =
        if (installedAppNames.isEmpty()) {
          ""
        } else {
          val listed = installedAppNames.take(50).joinToString(", ")
          "\n\nInstalled Apps You Can Open:\n$listed"
        }

      return "$base\n\n$memoryBlock$appsBlock"
    }
  }
}
