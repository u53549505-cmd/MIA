package com.example.actions

data class AppLaunchTarget(
  val label: String,
  val packageName: String,
)

data class PermissionSnapshot(
  val overlayGranted: Boolean,
  val micGranted: Boolean,
  val notificationsGranted: Boolean,
  val accessibilityGranted: Boolean = false,
)

data class ActionResult(
  val success: Boolean,
  val message: String,
)

/**
 * Service abstraction enabling the AI companion to discover installed apps and execute
 * Android intent, media/audio, Quick-Panel, and optional Accessibility actions.
 */
interface IntentActionService {
  fun isFlashlightOn(): Boolean

  fun getPermissionSnapshot(): PermissionSnapshot

  fun getInstalledLaunchableApps(): List<AppLaunchTarget>

  fun launchApp(appQuery: String): ActionResult

  fun launchPackage(packageName: String, displayLabel: String): ActionResult

  fun openSettings(target: String): ActionResult

  fun openQuickPanel(panel: String): ActionResult

  fun openAppPermissionsFor(packageName: String, label: String): ActionResult

  fun openCamera(videoMode: Boolean = false): ActionResult

  fun setAlarm(hour: Int, minute: Int, label: String? = null): ActionResult

  fun setTimer(seconds: Int, label: String? = null): ActionResult

  fun searchWeb(query: String): ActionResult

  fun dialNumber(phoneNumber: String): ActionResult

  fun composeMessage(recipient: String?, messageBody: String): ActionResult

  fun toggleFlashlight(enable: Boolean): ActionResult

  fun adjustAudioAndMedia(command: String): ActionResult

  fun readScreenContent(): ActionResult

  fun tapScreenElement(label: String): ActionResult

  fun scrollScreen(forward: Boolean): ActionResult

  fun performSystemNav(action: String): ActionResult

  fun tryHandleDirectIntentCommand(rawCommand: String): ActionResult?
}
