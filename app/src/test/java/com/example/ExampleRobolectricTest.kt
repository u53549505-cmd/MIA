package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.actions.AppLaunchTarget
import com.example.actions.DeviceActionExecutor
import com.example.actions.IntentActionService
import com.example.ai.FirebaseMiAiService
import com.example.ai.MiAiEvent
import com.example.ai.MiAiService
import com.example.ai.OfflineException
import com.example.cloud.CloudSyncRepository
import com.example.memory.ChatMessageEntity
import com.example.memory.MiAiDatabase
import com.example.memory.MiAiRepository
import com.example.memory.PersonalMemoryEntity
import com.example.overlay.FloatingRobotService
import com.example.robot.RobotReaction
import com.example.sensors.ShakeDetector
import com.example.voice.VoiceController
import com.example.voice.WakeParseResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private lateinit var database: MiAiDatabase

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    database =
      Room.inMemoryDatabaseBuilder(context, MiAiDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("M I AI", appName)
  }

  @Test
  fun `tap reaction cycles through all cute states`() {
    var current = RobotReaction.IDLE
    val visited = mutableListOf<RobotReaction>()
    repeat(5) {
      current = current.nextTapReaction()
      visited += current
    }
    assertEquals(
      listOf(
        RobotReaction.HAPPY,
        RobotReaction.WINK,
        RobotReaction.HEART,
        RobotReaction.EXCITED,
        RobotReaction.CURIOUS,
      ),
      visited,
    )
    assertEquals(RobotReaction.HAPPY, current.nextTapReaction())
    assertEquals(RobotReaction.HAPPY, RobotReaction.SURPRISED.nextTapReaction())
    assertEquals(RobotReaction.HAPPY, RobotReaction.AGITATED.nextTapReaction())
  }

  @Test
  fun `main activity stays open for overlay permission when denied and starts service when granted`() {
    ShadowSettings.setCanDrawOverlays(false)
    val deniedController = Robolectric.buildActivity(MainActivity::class.java).create()
    assertFalse(deniedController.get().isFinishing)
    deniedController.destroy()

    ShadowSettings.setCanDrawOverlays(true)
    val grantedController = Robolectric.buildActivity(MainActivity::class.java).create()
    val activity = grantedController.get()
    assertTrue(activity.isFinishing)
    val startedService: Intent? = shadowOf(activity).nextStartedService
    assertNotNull(startedService)
    assertEquals(FloatingRobotService::class.java.name, startedService?.component?.className)
    grantedController.destroy()
  }

  @Test
  fun `system instruction includes only user-approved memories and forbids inventing facts`() {
    val emptyInstruction = FirebaseMiAiService.buildSystemInstruction(emptyList())
    assertTrue(emptyInstruction.contains("PipBot"))
    assertTrue(emptyInstruction.contains("NEVER invent personal facts"))
    assertTrue(emptyInstruction.contains("None saved yet"))

    val memories = listOf(PersonalMemoryEntity(id = 1, fact = "My favorite color is sapphire blue"))
    val populatedInstruction =
      FirebaseMiAiService.buildSystemInstruction(memories, listOf("YouTube", "Chrome"))
    assertTrue(populatedInstruction.contains("My favorite color is sapphire blue"))
    assertTrue(populatedInstruction.contains("YouTube, Chrome"))
  }

  @Test
  fun `repository seeds owner Rrandom and handles suggestions and multi-turn context`() =
    runBlocking {
      val capturedHistories = mutableListOf<List<ChatMessageEntity>>()
      val capturedMemories = mutableListOf<List<PersonalMemoryEntity>>()

      val recordingService =
        object : MiAiService {
          override fun streamReply(
            history: List<ChatMessageEntity>,
            memories: List<PersonalMemoryEntity>,
            userPrompt: String,
            attachedImage: Bitmap?,
          ): Flow<MiAiEvent> = flow {
            capturedHistories += history
            capturedMemories += memories
            if (userPrompt.contains("favorite")) {
              emit(MiAiEvent.MemorySuggested("Likes sapphire blue"))
            }
            emit(MiAiEvent.ActionExecuted("Opened Settings."))
            emit(MiAiEvent.TextChunk("Hello Rrandom! I received: $userPrompt"))
          }
        }

      val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      try {
        val repository =
          MiAiRepository(
            dao = database.miAiDao(),
            aiService = recordingService,
            scope = repoScope,
            seedOwnerIdentity = true,
          )

        val seeded = withTimeout(5_000L) { repository.uiState.first { it.memories.size == 1 } }
        assertTrue(seeded.memories.single().fact.contains("Rrandom"))

        repository.sendMessage("My favorite color is blue")
        val afterFirst =
          withTimeout(5_000L) {
            repository.uiState.first {
              it.messages.size == 2 && !it.isThinking && it.suggestedMemory != null
            }
          }
        assertEquals("Likes sapphire blue", afterFirst.suggestedMemory)
        assertEquals("Opened Settings.", afterFirst.lastActionBanner)
        assertEquals(1, afterFirst.memories.size)

        repository.approveAndSaveMemory("Likes sapphire blue")
        withTimeout(5_000L) {
          repository.uiState.first { it.memories.size == 2 && it.suggestedMemory == null }
        }

        repository.sendMessage("Tell me a mermaid story")
        val finalState =
          withTimeout(5_000L) {
            repository.uiState.first { it.messages.size == 4 && !it.isThinking }
          }

        assertEquals(4, finalState.messages.size)
        assertEquals(2, capturedHistories[1].size)
        assertEquals(2, capturedMemories[1].size)
        assertNull(finalState.errorMessage)
      } finally {
        repoScope.cancel()
      }
    }

  @Test
  fun `repository surfaces offline error and supports retry`() = runBlocking {
    var shouldFailOffline = true
    val flakyService =
      object : MiAiService {
        override fun streamReply(
          history: List<ChatMessageEntity>,
          memories: List<PersonalMemoryEntity>,
          userPrompt: String,
          attachedImage: Bitmap?,
        ): Flow<MiAiEvent> = flow {
          if (shouldFailOffline) {
            throw OfflineException("You appear to be offline.")
          }
          emit(MiAiEvent.TextChunk("Back online!"))
        }
      }

    val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val repository = MiAiRepository(database.miAiDao(), flakyService, repoScope)

      repository.sendMessage("Are you there?")
      val offlineState =
        withTimeout(5_000L) {
          repository.uiState.first { it.isOfflineError && !it.isThinking && it.messages.size == 1 }
        }

      assertTrue(offlineState.isOfflineError)
      assertEquals("You appear to be offline.", offlineState.errorMessage)
      assertEquals(1, offlineState.messages.size)

      shouldFailOffline = false
      repository.retryLastMessage()
      val recoveredState =
        withTimeout(5_000L) {
          repository.uiState.first { it.messages.size == 2 && !it.isThinking }
        }

      assertFalse(recoveredState.isOfflineError)
      assertNull(recoveredState.errorMessage)
      assertEquals(2, recoveredState.messages.size)
      assertEquals("Back online!", recoveredState.messages.last().text)
    } finally {
      repoScope.cancel()
    }
  }

  @Test
  fun `device action executor reads permissions, opens quick panels, and handles audio safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ShadowSettings.setCanDrawOverlays(true)
    val executor = DeviceActionExecutor(context)

    val snapshot = executor.getPermissionSnapshot()
    assertTrue(snapshot.overlayGranted)
    assertFalse(snapshot.accessibilityGranted)

    val wifiResult = executor.openSettings("wifi")
    assertTrue(wifiResult.success)

    assertTrue(executor.openQuickPanel("internet").success)
    assertTrue(executor.openQuickPanel("volume").success)
    assertTrue(executor.adjustAudioAndMedia("volume_up").success)
    assertTrue(executor.adjustAudioAndMedia("play_pause").success)

    val screenOffResult = executor.readScreenContent()
    assertFalse(screenOffResult.success)
    assertTrue(screenOffResult.message.contains("Accessibility"))

    val missingApp = executor.launchApp("NonExistentApp12345")
    assertFalse(missingApp.success)
  }

  @Test
  fun `wake word parser detects hi mia and inline commands like hey mia open my fc`() {
    assertEquals(WakeParseResult.BareWakeWord, VoiceController.parseWakeCommand("Hi Mia"))
    assertEquals(WakeParseResult.BareWakeWord, VoiceController.parseWakeCommand("Hey M I A"))
    assertEquals(
      WakeParseResult.WakeWithCommand("open my fc"),
      VoiceController.parseWakeCommand("Hey Mia open my fc"),
    )
    assertEquals(
      WakeParseResult.WakeWithCommand("tell me a mermaid story"),
      VoiceController.parseWakeCommand("Hi Mia, tell me a mermaid story"),
    )
    assertEquals(
      WakeParseResult.NotWakePhrase,
      VoiceController.parseWakeCommand("What is the weather today"),
    )
  }

  @Test
  fun `smart app matcher resolves spoken abbreviations like my fc and yt`() {
    val installed =
      listOf(
        AppLaunchTarget("Chrome", "com.android.chrome"),
        AppLaunchTarget("EA SPORTS FC™ Mobile", "com.ea.gp.fifamobile"),
        AppLaunchTarget("YouTube", "com.google.android.youtube"),
        AppLaunchTarget("WhatsApp", "com.whatsapp"),
      )

    assertEquals(
      "com.ea.gp.fifamobile",
      DeviceActionExecutor.findBestAppMatch("my fc", installed)?.packageName,
    )
    assertEquals(
      "com.ea.gp.fifamobile",
      DeviceActionExecutor.findBestAppMatch("open my fc app", installed)?.packageName,
    )
    assertEquals(
      "com.google.android.youtube",
      DeviceActionExecutor.findBestAppMatch("yt", installed)?.packageName,
    )
  }

  @Test
  fun `shake detector distinguishes resting gravity from phone shake acceleration`() {
    assertFalse(ShakeDetector.isShakeAcceleration(0f, 9.81f, 0f))
    assertTrue(ShakeDetector.isShakeAcceleration(22f, 12f, 8f))
  }

  @Test
  fun `shake detector registers accelerometer listener, fires on shake event, and unregisters on stop`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val shadowSensorManager = shadowOf(sensorManager) as ShadowSensorManager
    val accel = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
    shadowSensorManager.addSensor(accel)

    var shakeCount = 0
    val detector = ShakeDetector(context) { shakeCount += 1 }

    assertTrue(detector.start())
    assertTrue(detector.isActive())
    assertTrue(shadowSensorManager.hasListener(detector))

    val gentleEvent =
      SensorEventBuilder.newBuilder()
        .setSensor(accel)
        .setValues(floatArrayOf(0f, 9.81f, 0f))
        .build()
    shadowSensorManager.sendSensorEventToListeners(gentleEvent)
    assertEquals(0, shakeCount)

    val shakeEvent =
      SensorEventBuilder.newBuilder()
        .setSensor(accel)
        .setValues(floatArrayOf(24f, 12f, 9f))
        .build()
    shadowSensorManager.sendSensorEventToListeners(shakeEvent)
    assertEquals(1, shakeCount)

    detector.stop()
    assertFalse(detector.isActive())
    assertFalse(shadowSensorManager.hasListener(detector))
  }

  @Test
  fun `floating robot service triggers surprised then agitated sequence on accelerometer shake`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ShadowSettings.setCanDrawOverlays(true)
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val shadowSensorManager = shadowOf(sensorManager) as ShadowSensorManager
    val accel = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
    shadowSensorManager.addSensor(accel)

    val controller = Robolectric.buildService(FloatingRobotService::class.java).create()
    val service = controller.get()
    val detector = service.getShakeDetectorForTest()

    assertTrue(detector.isActive())
    assertTrue(shadowSensorManager.hasListener(detector))
    assertEquals(RobotReaction.IDLE, service.currentReactionForTest())

    val shakeEvent =
      SensorEventBuilder.newBuilder()
        .setSensor(accel)
        .setValues(floatArrayOf(25f, 14f, 10f))
        .build()
    shadowSensorManager.sendSensorEventToListeners(shakeEvent)
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(RobotReaction.SURPRISED, service.currentReactionForTest())

    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550L))
    assertEquals(RobotReaction.AGITATED, service.currentReactionForTest())

    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1450L))
    assertEquals(RobotReaction.IDLE, service.currentReactionForTest())

    controller.destroy()
    assertFalse(detector.isActive())
    assertFalse(shadowSensorManager.hasListener(detector))
  }

  @Test
  fun `cloud deterministic doc ids conform to Firestore id regex`() {
    val validId = Regex("^[a-zA-Z0-9_\\-]+$")
    val memId = CloudSyncRepository.deterministicMemoryId("Owner is Rrandom")
    val msgId = CloudSyncRepository.deterministicMessageId("user", 1700000000L, "Hi Mia!")
    assertTrue(memId.matches(validId))
    assertTrue(msgId.matches(validId))
  }

  @Test
  fun `intent action service triggers common tasks and handles offline direct open commands`() =
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val service: IntentActionService = DeviceActionExecutor(context)

      assertTrue(service.searchWeb("mermaid stories").success)
      assertTrue(service.dialNumber("123-456-7890").success)
      assertTrue(service.setTimer(90, "Tea").success)
      assertTrue(service.composeMessage("5551234", "On my way!").success)

      val offlineService =
        object : MiAiService {
          override fun streamReply(
            history: List<ChatMessageEntity>,
            memories: List<PersonalMemoryEntity>,
            userPrompt: String,
            attachedImage: Bitmap?,
          ): Flow<MiAiEvent> = flow {
            throw OfflineException("You appear to be offline.")
          }
        }

      val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      try {
        val repository =
          MiAiRepository(
            dao = database.miAiDao(),
            aiService = offlineService,
            scope = repoScope,
            intentActionService = service,
          )

        repository.sendMessage("Open wifi")
        val state =
          withTimeout(5_000L) {
            repository.uiState.first {
              it.messages.size == 2 && !it.isThinking && it.lastActionBanner != null
            }
          }

        assertFalse(state.isOfflineError)
        assertEquals("Opened wifi.", state.lastActionBanner)
        assertEquals("Opened wifi.", state.messages.last().text)
      } finally {
        repoScope.cancel()
      }
    }
}
