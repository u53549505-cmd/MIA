package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.ai.configureAppCheck
import com.example.cloud.GoogleAuthManager
import com.example.overlay.FloatingRobotService
import com.example.robot.PipBotView
import com.example.robot.RobotReaction
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.IceBlueGlow
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightGlassSurface
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.ObsidianVisorBottom
import com.example.ui.theme.PipBotTheme
import com.example.ui.theme.WarmIvoryText
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

  private var pendingEnableWakeWord = false

  private val micPermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (Settings.canDrawOverlays(this)) {
        FloatingRobotService.start(this)
        if (granted) {
          val action =
            if (pendingEnableWakeWord) FloatingRobotService.ACTION_ENABLE_WAKE_WORD
            else FloatingRobotService.ACTION_TRIGGER_VOICE
          startService(Intent(this, FloatingRobotService::class.java).setAction(action))
        }
        finish()
      }
    }

  private val photoPickerLauncher =
    registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null && Settings.canDrawOverlays(this)) {
        lifecycleScope.launch {
          val savedPath = copyAndResizeImageToCache(uri)
          FloatingRobotService.start(this@MainActivity)
          if (savedPath != null) {
            startService(
              Intent(this@MainActivity, FloatingRobotService::class.java)
                .setAction(FloatingRobotService.ACTION_ATTACH_IMAGE_PATH)
                .putExtra(FloatingRobotService.EXTRA_ATTACHED_IMAGE_PATH, savedPath)
            )
          }
          finish()
        }
      } else {
        if (Settings.canDrawOverlays(this)) {
          FloatingRobotService.start(this)
        }
        finish()
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)

    if (intent?.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false) == true) {
      pendingEnableWakeWord = intent.getBooleanExtra(EXTRA_ENABLE_WAKE_WORD, false)
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      return
    }

    if (intent?.getBooleanExtra(EXTRA_PICK_IMAGE, false) == true) {
      photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      return
    }

    val forceAccountScreen = intent?.getBooleanExtra(EXTRA_OPEN_ACCOUNT, false) == true
    if (Settings.canDrawOverlays(this) && !forceAccountScreen) {
      FloatingRobotService.start(this)
      finish()
      return
    }

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
    )

    setContent {
      PipBotTheme {
        OverlayPermissionSetupScreen(
          allowExplicitLaunch = forceAccountScreen,
          onPermissionsReady = {
            FloatingRobotService.start(this)
            finish()
          },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    configureAppCheck(this, intent)
    if (intent.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false)) {
      pendingEnableWakeWord = intent.getBooleanExtra(EXTRA_ENABLE_WAKE_WORD, false)
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    } else if (intent.getBooleanExtra(EXTRA_PICK_IMAGE, false)) {
      photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
  }

  private suspend fun copyAndResizeImageToCache(uri: Uri): String? =
    withContext(Dispatchers.IO) {
      runCatching {
        val rawBitmap =
          contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
          } ?: return@withContext null

        val maxDim = 1024f
        val largest = max(rawBitmap.width, rawBitmap.height).toFloat()
        val scale = if (largest > maxDim) maxDim / largest else 1f
        val scaled =
          if (scale < 1f) {
            Bitmap.createScaledBitmap(
              rawBitmap,
              (rawBitmap.width * scale).toInt().coerceAtLeast(1),
              (rawBitmap.height * scale).toInt().coerceAtLeast(1),
              true,
            )
          } else {
            rawBitmap
          }

        val dir = File(cacheDir, "attached_photos").apply { mkdirs() }
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
          scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        if (scaled !== rawBitmap) rawBitmap.recycle()
        file.absolutePath
      }.getOrNull()
    }

  companion object {
    const val EXTRA_REQUEST_MIC_PERMISSION = "extra_request_mic_permission"
    const val EXTRA_ENABLE_WAKE_WORD = "extra_enable_wake_word"
    const val EXTRA_PICK_IMAGE = "extra_pick_image"
    const val EXTRA_OPEN_ACCOUNT = "extra_open_account"
  }
}

@Composable
private fun OverlayPermissionSetupScreen(
  allowExplicitLaunch: Boolean,
  onPermissionsReady: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val firebaseInitialized = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
  val authStateFlow =
    remember(firebaseInitialized) {
      if (firebaseInitialized) GoogleAuthManager.authStateFlow(Firebase.auth) else null
    }
  val currentUser by
    if (authStateFlow != null) {
      authStateFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    } else {
      remember { mutableStateOf(null) }
    }

  var authLoading by remember { mutableStateOf(false) }
  var authError by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(firebaseInitialized) {
    if (firebaseInitialized) {
      GoogleAuthManager.attemptAutoSignIn(context, credentialManager, scope)
    }
  }

  fun checkMicGranted(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  var micGranted by remember { mutableStateOf(checkMicGranted()) }
  var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
  var hasDispatchedReady by remember { mutableStateOf(false) }

  val triggerReadyOnce = {
    overlayGranted = Settings.canDrawOverlays(context)
    if (!allowExplicitLaunch && !hasDispatchedReady && overlayGranted) {
      hasDispatchedReady = true
      onPermissionsReady()
    }
  }

  val runtimePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      micGranted = checkMicGranted()
      triggerReadyOnce()
    }

  val overlaySettingsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      triggerReadyOnce()
    }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    micGranted = checkMicGranted()
    triggerReadyOnce()
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Brush.radialGradient(colors = listOf(Color(0xFF162035), Color(0xFF0A0F1A))))
        .safeDrawingPadding()
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 390.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(28.dp))
          .background(MidnightGlassSurface)
          .border(1.dp, MidnightBorder, RoundedCornerShape(28.dp))
          .padding(horizontal = 24.dp, vertical = 26.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      PipBotView(
        reaction = RobotReaction.HAPPY,
        reactionTrigger = 1,
        isPressed = false,
        dragTiltDegrees = 0f,
        size = 92.dp,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = stringResource(R.string.overlay_permission_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = WarmIvoryText,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text =
          if (allowExplicitLaunch) stringResource(R.string.setup_account_subtitle)
          else stringResource(R.string.overlay_permission_subtitle),
        style = MaterialTheme.typography.bodySmall,
        color = MutedSlateText,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(18.dp))

      if (!overlayGranted) {
        Button(
          onClick = {
            val intent =
              Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
              )
            overlaySettingsLauncher.launch(intent)
          },
          colors =
            ButtonDefaults.buttonColors(
              containerColor = ChampagneGold,
              contentColor = ObsidianVisorBottom,
            ),
          shape = RoundedCornerShape(16.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .testTag("grant_overlay_permission_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Layers,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.overlay_permission_button),
            fontWeight = FontWeight.SemiBold,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (micGranted) Color(0x2238BDF8) else Color(0x18FFFFFF))
            .border(
              1.dp,
              if (micGranted) IceBlueGlow.copy(alpha = 0.5f) else MidnightBorder,
              RoundedCornerShape(14.dp),
            )
            .clickable(enabled = !micGranted) {
              val perms =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS,
                  )
                } else {
                  arrayOf(Manifest.permission.RECORD_AUDIO)
                }
              runtimePermissionLauncher.launch(perms)
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("grant_mic_permission_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = if (micGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Mic,
          contentDescription = null,
          tint = if (micGranted) IceBlueGlow else ChampagneGold,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            stringResource(
              if (micGranted) R.string.mic_permission_granted else R.string.mic_permission_button
            ),
          style = MaterialTheme.typography.labelLarge,
          color = WarmIvoryText,
          fontWeight = FontWeight.Medium,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Google Sign-In / Cloud Sync section via Jetpack Credential Manager
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x16FFFFFF))
            .border(1.dp, MidnightBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        val user = currentUser
        if (user == null) {
          Button(
            onClick = {
              val activity = context as? Activity ?: return@Button
              authError = null
              authLoading = true
              GoogleAuthManager.onGoogleSignInClicked(
                activity = activity,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = { authLoading = false },
                onAuthError = { msg ->
                  authLoading = false
                  authError = msg
                },
                onAuthCancelled = { authLoading = false },
              )
            },
            enabled = !authLoading && firebaseInitialized,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = IceBlueGlow,
                contentColor = ObsidianVisorBottom,
              ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("google_sign_in_button"),
          ) {
            if (authLoading) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = ObsidianVisorBottom,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.sign_in_google),
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.CloudDone,
              contentDescription = null,
              tint = IceBlueGlow,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = user.email ?: user.displayName ?: stringResource(R.string.cloud_synced_status),
              style = MaterialTheme.typography.labelMedium,
              color = WarmIvoryText,
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(
              onClick = {
                GoogleAuthManager.signOut(credentialManager, scope)
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.height(36.dp).testTag("google_sign_out_button"),
            ) {
              Text(
                text = stringResource(R.string.sign_out_google),
                style = MaterialTheme.typography.labelSmall,
                color = ChampagneGold,
              )
            }
          }
        }

        if (authError != null) {
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = authError.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center,
          )
        }
      }

      if (overlayGranted) {
        Spacer(modifier = Modifier.height(14.dp))
        Button(
          onClick = onPermissionsReady,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = ChampagneGold,
              contentColor = ObsidianVisorBottom,
            ),
          shape = RoundedCornerShape(16.dp),
          modifier =
            Modifier.fillMaxWidth().height(48.dp).testTag("launch_floating_pipbot_button"),
        ) {
          Text(
            text = stringResource(R.string.launch_pipbot_button),
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}
