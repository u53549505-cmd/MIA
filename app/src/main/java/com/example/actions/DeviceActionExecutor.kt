package com.example.actions

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.accessibility.PipBotAccessibilityService

class DeviceActionExecutor(private val context: Context) : IntentActionService {

  private var torchEnabledState = false

  override fun isFlashlightOn(): Boolean = torchEnabledState

  override fun getPermissionSnapshot(): PermissionSnapshot {
    val overlay = Settings.canDrawOverlays(context)
    val mic =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val notifications =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    val accessibility = PipBotAccessibilityService.isEnabledInSettings(context)
    return PermissionSnapshot(
      overlayGranted = overlay,
      micGranted = mic,
      notificationsGranted = notifications,
      accessibilityGranted = accessibility,
    )
  }

  override fun getInstalledLaunchableApps(): List<AppLaunchTarget> {
    return try {
      val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val pm = context.packageManager
      val resolveInfos =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.queryIntentActivities(intent, 0)
        }

      resolveInfos
        .asSequence()
        .mapNotNull { info ->
          val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
          if (pkg == context.packageName) return@mapNotNull null
          val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
          if (label.isEmpty()) return@mapNotNull null
          AppLaunchTarget(label = label, packageName = pkg)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
        .toList()
    } catch (e: Exception) {
      Log.e(TAG, "Unable to query launchable apps", e)
      emptyList()
    }
  }

  override fun launchApp(appQuery: String): ActionResult {
    val apps = getInstalledLaunchableApps()
    val match = findBestAppMatch(appQuery, apps)
    if (match == null) {
      val cleaned = cleanAppQuery(appQuery)
      return if (cleaned.isEmpty()) {
        ActionResult(false, "Tell me which app name you want to open.")
      } else {
        ActionResult(false, "I couldn't find an installed app matching \"$cleaned\".")
      }
    }

    return launchPackage(match.packageName, match.label)
  }

  override fun launchPackage(packageName: String, displayLabel: String): ActionResult {
    return try {
      val launchIntent =
        context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      if (launchIntent == null) {
        ActionResult(false, "$displayLabel doesn't expose a launchable screen.")
      } else {
        context.startActivity(launchIntent)
        ActionResult(true, "Opened $displayLabel.")
      }
    } catch (e: Exception) {
      Log.e(TAG, "Failed launching package $packageName", e)
      ActionResult(false, "Couldn't open $displayLabel: ${e.localizedMessage ?: "error"}")
    }
  }

  override fun openSettings(target: String): ActionResult {
    val key = target.trim().lowercase()
    return try {
      if (key.contains("panel")) {
        return openQuickPanel(key)
      }
      val intent =
        when {
          key.contains("accessibility") -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
          key.contains("wifi") || key.contains("wi-fi") || key.contains("internet") ->
            Intent(Settings.ACTION_WIFI_SETTINGS)
          key.contains("bluetooth") -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
          key.contains("sound") || key.contains("volume") || key.contains("audio") ->
            Intent(Settings.ACTION_SOUND_SETTINGS)
          key.contains("display") || key.contains("brightness") || key.contains("screen") ->
            Intent(Settings.ACTION_DISPLAY_SETTINGS)
          key.contains("location") || key.contains("gps") ->
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
          key.contains("battery") || key.contains("power") ->
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
          key.contains("notif") -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
              Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
              }
            } else {
              Intent(Settings.ACTION_SETTINGS)
            }
          }
          key.contains("overlay") || key.contains("draw") ->
            Intent(
              Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
              Uri.parse("package:${context.packageName}"),
            )
          key.contains("all_apps") || key.contains("manage_apps") ->
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
          key.contains("permission") || key.contains("app_info") || key.contains("pipbot") ->
            Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.parse("package:${context.packageName}"),
            )
          else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

      context.startActivity(intent)
      ActionResult(true, "Opened ${target.ifBlank { "Settings" }}.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed opening settings for $target", e)
      ActionResult(false, "Couldn't open settings for $target.")
    }
  }

  override fun openQuickPanel(panel: String): ActionResult {
    val key = panel.trim().lowercase()
    return try {
      val intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val action =
            when {
              key.contains("volume") || key.contains("sound") || key.contains("audio") ->
                Settings.Panel.ACTION_VOLUME
              key.contains("wifi") || key.contains("wi-fi") -> Settings.Panel.ACTION_WIFI
              key.contains("nfc") -> Settings.Panel.ACTION_NFC
              else -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            }
          Intent(action)
        } else {
          when {
            key.contains("volume") || key.contains("sound") -> Intent(Settings.ACTION_SOUND_SETTINGS)
            else -> Intent(Settings.ACTION_WIFI_SETTINGS)
          }
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

      val resolved = intent.resolveActivity(context.packageManager)
      if (resolved != null) {
        context.startActivity(intent)
      } else {
        val fallback =
          if (key.contains("volume") || key.contains("sound")) Intent(Settings.ACTION_SOUND_SETTINGS)
          else Intent(Settings.ACTION_WIFI_SETTINGS)
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(fallback)
      }
      ActionResult(true, "Opened ${panel.ifBlank { "quick" }} panel.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed opening quick panel $panel", e)
      ActionResult(false, "Couldn't open $panel panel.")
    }
  }

  override fun openAppPermissionsFor(packageName: String, label: String): ActionResult {
    return try {
      val intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
          )
          .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      context.startActivity(intent)
      ActionResult(true, "Opened permissions for $label.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed opening permissions for $packageName", e)
      ActionResult(false, "Couldn't open permissions for $label.")
    }
  }

  override fun openCamera(videoMode: Boolean): ActionResult {
    return try {
      val action =
        if (videoMode) MediaStore.INTENT_ACTION_VIDEO_CAMERA
        else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
      val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      context.startActivity(intent)
      ActionResult(true, if (videoMode) "Opened video camera." else "Opened Camera.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed opening camera", e)
      ActionResult(false, "Couldn't open Camera on this device.")
    }
  }

  override fun setAlarm(hour: Int, minute: Int, label: String?): ActionResult {
    val safeHour = hour.coerceIn(0, 23)
    val safeMinute = minute.coerceIn(0, 59)
    return try {
      val intent =
        Intent(AlarmClock.ACTION_SET_ALARM).apply {
          putExtra(AlarmClock.EXTRA_HOUR, safeHour)
          putExtra(AlarmClock.EXTRA_MINUTES, safeMinute)
          if (!label.isNullOrBlank()) {
            putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
          }
          putExtra(AlarmClock.EXTRA_SKIP_UI, false)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      val formatted = String.format("%02d:%02d", safeHour, safeMinute)
      ActionResult(true, "Prepared alarm for $formatted.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed setting alarm", e)
      ActionResult(false, "Couldn't open the Clock app to set an alarm.")
    }
  }

  override fun setTimer(seconds: Int, label: String?): ActionResult {
    val safeSeconds = seconds.coerceIn(1, 86_400)
    return try {
      val intent =
        Intent(AlarmClock.ACTION_SET_TIMER).apply {
          putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
          if (!label.isNullOrBlank()) {
            putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
          }
          putExtra(AlarmClock.EXTRA_SKIP_UI, false)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      ActionResult(true, "Prepared timer for ${safeSeconds}s.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed setting timer", e)
      ActionResult(false, "Couldn't open the Clock app to set a timer.")
    }
  }

  override fun searchWeb(query: String): ActionResult {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      return ActionResult(false, "Tell me what you want to search for.")
    }
    return try {
      val searchIntent =
        Intent(Intent.ACTION_WEB_SEARCH).apply {
          putExtra(SearchManager.QUERY, trimmed)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      val pm = context.packageManager
      val targetIntent =
        if (searchIntent.resolveActivity(pm) != null) {
          searchIntent
        } else {
          Intent(
              Intent.ACTION_VIEW,
              Uri.parse("https://www.google.com/search?q=${Uri.encode(trimmed)}"),
            )
            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
      context.startActivity(targetIntent)
      ActionResult(true, "Searching the web for \"$trimmed\".")
    } catch (e: Exception) {
      Log.e(TAG, "Failed web search for $trimmed", e)
      ActionResult(false, "Couldn't launch a browser search.")
    }
  }

  override fun dialNumber(phoneNumber: String): ActionResult {
    val sanitized = phoneNumber.trim().filter { it.isDigit() || it in setOf('+', '*', '#', '-') }
    if (sanitized.isEmpty()) {
      return ActionResult(false, "Please provide a valid phone number.")
    }
    return try {
      val intent =
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized")).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      ActionResult(true, "Opened dialer for $sanitized.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed opening dialer", e)
      ActionResult(false, "Couldn't open the phone dialer.")
    }
  }

  override fun composeMessage(recipient: String?, messageBody: String): ActionResult {
    val body = messageBody.trim()
    val target = recipient?.trim().orEmpty()
    return try {
      val intent =
        if (target.isNotEmpty()) {
          Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(target)}")).apply {
            if (body.isNotEmpty()) putExtra("sms_body", body)
          }
        } else {
          Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
          }
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

      val chooserOrDirect =
        if (target.isNotEmpty()) intent
        else Intent.createChooser(intent, "Send message").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(chooserOrDirect)
      ActionResult(
        true,
        if (target.isNotEmpty()) "Prepared message to $target." else "Prepared message to share.",
      )
    } catch (e: Exception) {
      Log.e(TAG, "Failed composing message", e)
      ActionResult(false, "Couldn't open a messaging app.")
    }
  }

  override fun toggleFlashlight(enable: Boolean): ActionResult {
    return try {
      val hasFlash = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
      if (!hasFlash) {
        return ActionResult(false, "This device doesn't have a camera flashlight.")
      }
      val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        ?: return ActionResult(false, "Camera service unavailable.")

      val flashCameraId =
        cameraManager.cameraIdList.firstOrNull { id ->
          val chars = cameraManager.getCameraCharacteristics(id)
          chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ActionResult(false, "No controllable flashlight found.")

      cameraManager.setTorchMode(flashCameraId, enable)
      torchEnabledState = enable
      ActionResult(true, if (enable) "Turned flashlight on." else "Turned flashlight off.")
    } catch (e: Exception) {
      Log.e(TAG, "Failed toggling flashlight", e)
      ActionResult(false, "Couldn't toggle flashlight: ${e.localizedMessage ?: "busy"}")
    }
  }

  override fun adjustAudioAndMedia(command: String): ActionResult {
    val key = command.trim().lowercase()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      ?: return ActionResult(false, "Audio service is unavailable.")

    return try {
      when {
        key.contains("up") || key.contains("louder") || key.contains("raise") -> {
          audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_RAISE,
            AudioManager.FLAG_SHOW_UI,
          )
          ActionResult(true, "Turned media volume up.")
        }
        key.contains("down") || key.contains("quieter") || key.contains("lower") -> {
          audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI,
          )
          ActionResult(true, "Turned media volume down.")
        }
        key.contains("unmute") -> {
          audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_UNMUTE,
            AudioManager.FLAG_SHOW_UI,
          )
          ActionResult(true, "Unmuted media volume.")
        }
        key.contains("mute") -> {
          audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_MUTE,
            AudioManager.FLAG_SHOW_UI,
          )
          ActionResult(true, "Muted media volume.")
        }
        key.contains("next") || key.contains("skip") -> {
          dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
          ActionResult(true, "Skipped to next media track.")
        }
        key.contains("prev") || key.contains("back") -> {
          dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
          ActionResult(true, "Went to previous media track.")
        }
        key.contains("pause") || key.contains("play") || key.contains("resume") || key.contains("stop") -> {
          dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
          ActionResult(true, "Toggled media playback.")
        }
        else -> ActionResult(false, "Unknown audio/media command: $command")
      }
    } catch (e: Exception) {
      Log.e(TAG, "Failed media/audio control: $command", e)
      ActionResult(false, "Couldn't adjust audio/media: ${e.localizedMessage ?: "error"}")
    }
  }

  private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
  }

  override fun readScreenContent(): ActionResult {
    val service = PipBotAccessibilityService.activeInstance()
      ?: return ActionResult(
        false,
        "Enable PipBot Screen Control in Android Accessibility Settings to let PipBot read your screen.",
      )
    return service.readScreenSummary()
  }

  override fun tapScreenElement(label: String): ActionResult {
    val service = PipBotAccessibilityService.activeInstance()
      ?: return ActionResult(
        false,
        "Enable PipBot Screen Control in Android Accessibility Settings to let PipBot tap on screen.",
      )
    return service.tapNodeByText(label)
  }

  override fun scrollScreen(forward: Boolean): ActionResult {
    val service = PipBotAccessibilityService.activeInstance()
      ?: return ActionResult(
        false,
        "Enable PipBot Screen Control in Android Accessibility Settings to let PipBot scroll your screen.",
      )
    return service.scrollScreen(forward)
  }

  override fun performSystemNav(action: String): ActionResult {
    val service = PipBotAccessibilityService.activeInstance()
      ?: return ActionResult(
        false,
        "Enable PipBot Screen Control in Android Accessibility Settings for Back/Home/Notifications actions.",
      )
    return service.performGlobalNav(action)
  }

  override fun tryHandleDirectIntentCommand(rawCommand: String): ActionResult? {
    val trimmed = rawCommand.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase()

    return when {
      lower == "turn on flashlight" || lower == "flashlight on" -> toggleFlashlight(true)
      lower == "turn off flashlight" || lower == "flashlight off" -> toggleFlashlight(false)
      lower == "open camera" || lower == "take a photo" -> openCamera(videoMode = false)
      lower == "volume up" || lower == "turn volume up" -> adjustAudioAndMedia("volume_up")
      lower == "volume down" || lower == "turn volume down" -> adjustAudioAndMedia("volume_down")
      lower == "mute" || lower == "mute volume" -> adjustAudioAndMedia("mute")
      lower == "unmute" || lower == "unmute volume" -> adjustAudioAndMedia("unmute")
      lower == "play" || lower == "pause" || lower == "play pause" -> adjustAudioAndMedia("play_pause")
      lower == "next song" || lower == "next track" || lower == "skip song" -> adjustAudioAndMedia("next")
      lower == "previous song" || lower == "previous track" -> adjustAudioAndMedia("previous")
      lower == "read screen" || lower == "what's on my screen" || lower == "whats on my screen" ->
        readScreenContent()
      lower == "scroll down" -> scrollScreen(forward = true)
      lower == "scroll up" -> scrollScreen(forward = false)
      lower == "go back" || lower == "press back" -> performSystemNav("back")
      lower == "go home" || lower == "press home" -> performSystemNav("home")
      lower == "open notifications" || lower == "show notifications" ->
        performSystemNav("notifications")
      lower == "open quick settings" || lower == "quick settings" ->
        performSystemNav("quick_settings")
      lower.startsWith("tap ") -> tapScreenElement(trimmed.substringAfter("tap ").trim())
      lower.startsWith("search for ") -> searchWeb(trimmed.substringAfter("search for ").trim())
      lower.startsWith("search ") -> searchWeb(trimmed.substringAfter("search ").trim())
      lower.startsWith("dial ") || lower.startsWith("call ") -> {
        val numberPart = trimmed.substringAfter(" ").trim()
        if (numberPart.any { it.isDigit() }) dialNumber(numberPart) else null
      }
      lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ") -> {
        val target = trimmed.substringAfter(" ").trim()
        val targetLower = target.lowercase()
        when {
          targetLower.contains("internet panel") || targetLower.contains("wifi panel") ->
            openQuickPanel(targetLower)
          targetLower.contains("volume panel") -> openQuickPanel("volume")
          targetLower.contains("accessibility") -> openSettings("accessibility")
          targetLower.contains("wifi") || targetLower.contains("wi-fi") -> openSettings("wifi")
          targetLower.contains("bluetooth") -> openSettings("bluetooth")
          targetLower.contains("permission") -> openSettings("permissions")
          targetLower == "settings" -> openSettings("general")
          else -> launchApp(target)
        }
      }
      else -> null
    }
  }

  companion object {
    private const val TAG = "DeviceActionExecutor"

    private val FILLER_PREFIXES = listOf("open ", "launch ", "start ", "my ", "the ", "app ")

    fun cleanAppQuery(rawQuery: String): String {
      var cleaned = rawQuery.trim().lowercase().replace(Regex("[^a-z0-9\\s]"), " ")
      cleaned = cleaned.replace(Regex("\\s+"), " ").trim()
      var changed = true
      while (changed) {
        changed = false
        for (prefix in FILLER_PREFIXES) {
          if (cleaned.startsWith(prefix)) {
            cleaned = cleaned.removePrefix(prefix).trim()
            changed = true
          }
        }
      }
      if (cleaned.endsWith(" app") && cleaned.length > 4) {
        cleaned = cleaned.removeSuffix(" app").trim()
      }
      return cleaned
    }

    private val COMMON_SHORTHANDS =
      mapOf(
        "yt" to "youtube",
        "ig" to "instagram",
        "fb" to "facebook",
        "wa" to "whatsapp",
        "tt" to "tiktok",
        "snap" to "snapchat",
        "gm" to "gmail",
      )

    fun findBestAppMatch(rawQuery: String, apps: List<AppLaunchTarget>): AppLaunchTarget? {
      val cleaned = cleanAppQuery(rawQuery)
      if (cleaned.isEmpty()) return null
      val compactQuery = cleaned.replace(" ", "")
      val expandedQuery = COMMON_SHORTHANDS[compactQuery] ?: cleaned

      fun normalizeLabel(label: String): String =
        label.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()

      fun acronymOf(normalizedLabel: String): String =
        normalizedLabel
          .split(" ")
          .filter { it.isNotEmpty() }
          .map { it.first() }
          .joinToString("")

      fun camelInitialsOf(rawLabel: String): String =
        rawLabel.filter { it.isUpperCase() }.lowercase()

      return apps.firstOrNull { normalizeLabel(it.label) == expandedQuery }
        ?: apps.firstOrNull { normalizeLabel(it.label).startsWith(expandedQuery) }
        ?: apps.firstOrNull { app ->
          normalizeLabel(app.label).split(" ").any { token -> token == compactQuery }
        }
        ?: apps.firstOrNull { app ->
          val acronym = acronymOf(normalizeLabel(app.label))
          val camel = camelInitialsOf(app.label)
          compactQuery.length >= 2 &&
            (acronym == compactQuery || acronym.contains(compactQuery) || camel == compactQuery)
        }
        ?: apps.firstOrNull { normalizeLabel(it.label).contains(expandedQuery) }
        ?: apps.firstOrNull { expandedQuery.contains(normalizeLabel(it.label)) }
        ?: apps.firstOrNull { app ->
          compactQuery.length >= 2 &&
            app.packageName.lowercase().split(".").any { segment ->
              segment == compactQuery || segment.contains(compactQuery)
            }
        }
    }
  }
}
