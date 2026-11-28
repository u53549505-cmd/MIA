package com.example.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.actions.AppLaunchTarget
import com.example.actions.DeviceActionExecutor
import com.example.actions.PermissionSnapshot
import com.example.ai.FirebaseMiAiService
import com.example.cloud.CloudSyncRepository
import com.example.memory.MiAiDatabase
import com.example.memory.MiAiRepository
import com.example.robot.PipBotView
import com.example.robot.RobotReaction
import com.example.sensors.ShakeDetector
import com.example.ui.theme.PipBotTheme
import com.example.voice.VoiceController
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FloatingRobotService : Service() {

  private lateinit var windowManager: WindowManager
  private lateinit var lifecycleOwner: OverlayLifecycleOwner
  private lateinit var overlayView: ComposeView
  private lateinit var windowLayoutParams: WindowManager.LayoutParams
  private lateinit var actionExecutor: DeviceActionExecutor
  private lateinit var voiceController: VoiceController
  private lateinit var shakeDetector: ShakeDetector
  private lateinit var repository: MiAiRepository

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var reactionSequenceJob: Job? = null

  private var reactionState by mutableStateOf(RobotReaction.IDLE)
  private var reactionTriggerState by mutableIntStateOf(0)
  private var isPressedState by mutableStateOf(false)
  private var dragTiltState by mutableFloatStateOf(0f)
  private var isPanelExpandedState by mutableStateOf(false)
  private var flashlightOnState by mutableStateOf(false)
  private var pendingImagePathState by mutableStateOf<String?>(null)
  private var installedAppsState by mutableStateOf<List<AppLaunchTarget>>(emptyList())
  private var permissionSnapshotState by mutableStateOf(
    PermissionSnapshot(
      overlayGranted = true,
      micGranted = false,
      notificationsGranted = true,
      accessibilityGranted = false,
    )
  )

  override fun onCreate() {
    super.onCreate()
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    actionExecutor = DeviceActionExecutor(this)
    voiceController = VoiceController(this)
    voiceController.setWakeWordCallbacks(
      onBareWake = {
        triggerReaction(RobotReaction.EXCITED)
        expandPanel(true)
        voiceController.speak("Yes Rrandom?") {
          triggerVoiceControl()
        }
      },
      onWakeWithCommand = { command ->
        triggerReaction(RobotReaction.CURIOUS)
        expandPanel(true)
        repository.sendMessage(command) { reply ->
          triggerReaction(RobotReaction.HAPPY)
          voiceController.speak(reply)
        }
      },
    )

    shakeDetector = ShakeDetector(this) { triggerShakeSequence() }
    shakeDetector.start()

    val cloudSync = runCatching { CloudSyncRepository(this) }.getOrNull()
    repository =
      MiAiRepository(
        dao = MiAiDatabase.getInstance(this).miAiDao(),
        aiService = FirebaseMiAiService(this, actionExecutor),
        scope = serviceScope,
        seedOwnerIdentity = true,
        intentActionService = actionExecutor,
        cloudSync = cloudSync,
      )

    createNotificationChannel()
    startForegroundOverlay()
    attachFloatingWindow()
    refreshDeviceMetadataAsync()

    if (voiceController.hasMicPermission()) {
      voiceController.setWakeWordEnabled(true)
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP_OVERLAY -> {
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_TRIGGER_VOICE -> {
        startForegroundOverlay()
        expandPanel(true)
        triggerVoiceControl()
      }
      ACTION_ENABLE_WAKE_WORD -> {
        startForegroundOverlay()
        voiceController.setWakeWordEnabled(true) { launchMicPermissionActivity() }
      }
      ACTION_ATTACH_IMAGE_PATH -> {
        val path = intent.getStringExtra(EXTRA_ATTACHED_IMAGE_PATH)
        if (!path.isNullOrBlank()) {
          pendingImagePathState = path
          expandPanel(true)
        }
      }
    }
    return START_STICKY
  }

  private fun startForegroundOverlay() {
    val openAppIntent =
      Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_OPEN_ACCOUNT, true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    val openPending =
      PendingIntent.getActivity(
        this,
        101,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent = Intent(this, FloatingRobotService::class.java).setAction(ACTION_STOP_OVERLAY)
    val stopPending =
      PendingIntent.getService(
        this,
        102,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_pipbot_notif)
        .setContentTitle(getString(R.string.notif_title))
        .setContentText(getString(R.string.notif_text))
        .setContentIntent(openPending)
        .addAction(0, getString(R.string.notif_stop_action), stopPending)
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val fgType =
        if (voiceController.hasMicPermission()) {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
      startForeground(
        NOTIFICATION_ID,
        notification,
        fgType,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
          )
          .apply { setShowBadge(false) }
      val manager = getSystemService(NotificationManager::class.java)
      manager.createNotificationChannel(channel)
    }
  }

  private fun attachFloatingWindow() {
    lifecycleOwner = OverlayLifecycleOwner()
    lifecycleOwner.onCreate()

    val windowType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
      }

    val density = resources.displayMetrics.density
    windowLayoutParams =
      WindowManager.LayoutParams(
          WindowManager.LayoutParams.WRAP_CONTENT,
          WindowManager.LayoutParams.WRAP_CONTENT,
          windowType,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
          PixelFormat.TRANSLUCENT,
        )
        .apply {
          gravity = Gravity.TOP or Gravity.START
          x = (24 * density).roundToInt()
          y = (160 * density).roundToInt()
          softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

    overlayView =
      ComposeView(this).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setViewTreeLifecycleOwner(lifecycleOwner)
        setViewTreeViewModelStoreOwner(lifecycleOwner)
        setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        setContent {
          PipBotTheme {
            val uiState by repository.uiState.collectAsStateWithLifecycle()
            val voiceState by voiceController.voiceState.collectAsStateWithLifecycle()
            val haptics = LocalHapticFeedback.current
            val installedApps = installedAppsState
            val permissionSnapshot = permissionSnapshotState

            LaunchedEffect(reactionTriggerState) {
              if (
                reactionTriggerState > 0 &&
                  reactionState != RobotReaction.SURPRISED &&
                  reactionState != RobotReaction.AGITATED
              ) {
                delay(1750L)
                reactionState = RobotReaction.IDLE
              }
            }

            if (!isPanelExpandedState) {
              PipBotView(
                reaction = reactionState,
                reactionTrigger = reactionTriggerState,
                isPressed = isPressedState,
                dragTiltDegrees = dragTiltState,
                size = 86.dp,
                modifier =
                  Modifier.pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitPointerEventScope {
                      while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isPressedState = true
                        var dragged = false
                        var startRawX = windowLayoutParams.x.toFloat()
                        var startRawY = windowLayoutParams.y.toFloat()
                        var totalDx = 0f
                        var totalDy = 0f

                        while (true) {
                          val event = awaitPointerEvent()
                          val change = event.changes.firstOrNull { it.id == down.id } ?: break
                          if (!change.pressed) {
                            isPressedState = false
                            dragTiltState = 0f
                            if (!dragged) {
                              triggerReaction(reactionState.nextTapReaction())
                              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                              expandPanel(true)
                            }
                            break
                          }

                          val delta = change.position - change.previousPosition
                          totalDx += delta.x
                          totalDy += delta.y
                          if (!dragged && hypot(totalDx, totalDy) > touchSlop) {
                            dragged = true
                          }
                          if (dragged) {
                            change.consume()
                            startRawX += delta.x
                            startRawY += delta.y
                            dragTiltState = (delta.x * 0.7f).coerceIn(-14f, 14f)
                            updateWindowPosition(startRawX.roundToInt(), startRawY.roundToInt())
                          }
                        }
                      }
                    }
                  },
              )
            } else {
              FloatingConversationPanel(
                uiState = uiState,
                voiceState = voiceState,
                installedApps = installedApps,
                permissionSnapshot = permissionSnapshot,
                isFlashlightOn = flashlightOnState,
                pendingImagePath = pendingImagePathState,
                onSendMessage = { prompt ->
                  val attached = pendingImagePathState
                  pendingImagePathState = null
                  repository.sendMessage(prompt, attachedImagePath = attached) { reply ->
                    triggerReaction(RobotReaction.HAPPY)
                    voiceController.speak(reply)
                  }
                },
                onPickPhoto = { launchPhotoPickerActivity() },
                onClearPendingPhoto = { pendingImagePathState = null },
                onOpenAccountSync = { launchAccountSyncActivity() },
                onRetryLast = {
                  repository.retryLastMessage { reply ->
                    triggerReaction(RobotReaction.HAPPY)
                    voiceController.speak(reply)
                  }
                },
                onClearChat = {
                  voiceController.stopSpeaking()
                  repository.clearConversation()
                },
                onSaveMemory = { fact ->
                  repository.approveAndSaveMemory(fact)
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                onDismissSuggestedMemory = { repository.dismissSuggestedMemory() },
                onDismissActionBanner = { repository.dismissActionBanner() },
                onDeleteMemory = { id -> repository.deleteMemory(id) },
                onDismissError = { repository.dismissError() },
                onToggleVoiceListening = {
                  if (voiceState.isListening) {
                    voiceController.stopListening()
                  } else {
                    triggerVoiceControl()
                  }
                },
                onToggleWakeWord = {
                  val next = !voiceState.isWakeWordEnabled
                  voiceController.setWakeWordEnabled(next) { launchMicPermissionActivity(enableWake = true) }
                },
                onToggleSpeechOutput = { voiceController.toggleSpeechOutput() },
                onLaunchApp = { app ->
                  val res = actionExecutor.launchPackage(app.packageName, app.label)
                  if (res.success) {
                    expandPanel(false)
                  }
                },
                onOpenAppPermissions = { app ->
                  actionExecutor.openAppPermissionsFor(app.packageName, app.label)
                },
                onOpenSettingsTarget = { target ->
                  actionExecutor.openSettings(target)
                },
                onOpenQuickPanel = { panel ->
                  actionExecutor.openQuickPanel(panel)
                },
                onControlMedia = { cmd ->
                  actionExecutor.adjustAudioAndMedia(cmd)
                },
                onToggleFlashlight = {
                  val result = actionExecutor.toggleFlashlight(!flashlightOnState)
                  if (result.success) {
                    flashlightOnState = actionExecutor.isFlashlightOn()
                  }
                },
                onRequestMicPermission = { launchMicPermissionActivity() },
                onMinimize = {
                  voiceController.stopListening()
                  expandPanel(false)
                },
                onHeaderDrag = { dx, dy ->
                  updateWindowPosition(
                    (windowLayoutParams.x + dx).roundToInt(),
                    (windowLayoutParams.y + dy).roundToInt(),
                  )
                },
                overlayReaction = reactionState,
                overlayReactionTrigger = reactionTriggerState,
              )
            }
          }
        }
      }

    windowManager.addView(overlayView, windowLayoutParams)
  }

  private fun triggerReaction(reaction: RobotReaction) {
    reactionSequenceJob?.cancel()
    reactionState = reaction
    reactionTriggerState += 1
  }

  private fun triggerShakeSequence() {
    reactionSequenceJob?.cancel()
    performShakeHaptic()
    reactionSequenceJob =
      serviceScope.launch(Dispatchers.Main) {
        reactionState = RobotReaction.SURPRISED
        reactionTriggerState += 1
        delay(SHAKE_SURPRISED_DURATION_MS)
        reactionState = RobotReaction.AGITATED
        reactionTriggerState += 1
        delay(SHAKE_AGITATED_DURATION_MS)
        reactionState = RobotReaction.IDLE
      }
  }

  @Suppress("DEPRECATION")
  private fun performShakeHaptic() {
    if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
      overlayView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
    runCatching {
      val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
          getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
      if (vibrator?.hasVibrator() == true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          vibrator.vibrate(
            VibrationEffect.createOneShot(75L, VibrationEffect.DEFAULT_AMPLITUDE)
          )
        } else {
          vibrator.vibrate(75L)
        }
      }
    }
  }

  @VisibleForTesting internal fun getShakeDetectorForTest(): ShakeDetector = shakeDetector

  @VisibleForTesting internal fun currentReactionForTest(): RobotReaction = reactionState

  private fun triggerVoiceControl() {
    voiceController.startListening(
      onFinalTranscript = { spokenText ->
        repository.sendMessage(spokenText) { reply ->
          triggerReaction(RobotReaction.HAPPY)
          voiceController.speak(reply)
        }
      },
      onNeedMicPermission = { launchMicPermissionActivity() },
    )
  }

  private fun launchMicPermissionActivity(enableWake: Boolean = false) {
    val intent =
      Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
        putExtra(MainActivity.EXTRA_ENABLE_WAKE_WORD, enableWake)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    startActivity(intent)
  }

  private fun launchPhotoPickerActivity() {
    val intent =
      Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_PICK_IMAGE, true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    startActivity(intent)
  }

  private fun launchAccountSyncActivity() {
    val intent =
      Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_OPEN_ACCOUNT, true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    startActivity(intent)
  }

  private fun refreshDeviceMetadataAsync() {
    serviceScope.launch {
      val apps = actionExecutor.getInstalledLaunchableApps()
      val perms = actionExecutor.getPermissionSnapshot()
      withContext(Dispatchers.Main) {
        installedAppsState = apps
        permissionSnapshotState = perms
      }
    }
  }

  private fun expandPanel(expand: Boolean) {
    if (isPanelExpandedState == expand) return
    isPanelExpandedState = expand
    if (expand) {
      refreshDeviceMetadataAsync()
    }
    windowLayoutParams.flags =
      if (expand) {
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
      } else {
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
      }
    clampWindowPosition()
    if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
      runCatching { windowManager.updateViewLayout(overlayView, windowLayoutParams) }
    }
  }

  private fun updateWindowPosition(newX: Int, newY: Int) {
    windowLayoutParams.x = newX
    windowLayoutParams.y = newY
    clampWindowPosition()
    if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
      runCatching { windowManager.updateViewLayout(overlayView, windowLayoutParams) }
    }
  }

  private fun clampWindowPosition() {
    val metrics = resources.displayMetrics
    val maxX = (metrics.widthPixels - 120).coerceAtLeast(0)
    val maxY = (metrics.heightPixels - 160).coerceAtLeast(0)
    windowLayoutParams.x = windowLayoutParams.x.coerceIn(0, maxX)
    windowLayoutParams.y = windowLayoutParams.y.coerceIn(0, maxY)
  }

  override fun onDestroy() {
    reactionSequenceJob?.cancel()
    if (::shakeDetector.isInitialized) {
      shakeDetector.stop()
    }
    voiceController.release()
    serviceScope.cancel()
    if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
      runCatching { windowManager.removeView(overlayView) }
    }
    if (::lifecycleOwner.isInitialized) {
      lifecycleOwner.onDestroy()
    }
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val CHANNEL_ID = "pipbot_overlay_channel"
    private const val NOTIFICATION_ID = 7001
    private const val SHAKE_SURPRISED_DURATION_MS = 480L
    private const val SHAKE_AGITATED_DURATION_MS = 1350L
    const val ACTION_STOP_OVERLAY = "com.example.action.STOP_OVERLAY"
    const val ACTION_TRIGGER_VOICE = "com.example.action.TRIGGER_VOICE"
    const val ACTION_ENABLE_WAKE_WORD = "com.example.action.ENABLE_WAKE_WORD"
    const val ACTION_ATTACH_IMAGE_PATH = "com.example.action.ATTACH_IMAGE_PATH"
    const val EXTRA_ATTACHED_IMAGE_PATH = "extra_attached_image_path"

    fun start(context: Context) {
      if (!Settings.canDrawOverlays(context)) return
      val intent = Intent(context, FloatingRobotService::class.java)
      ContextCompat.startForegroundService(context, intent)
    }
  }
}
