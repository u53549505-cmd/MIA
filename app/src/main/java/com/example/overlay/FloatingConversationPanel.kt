package com.example.overlay

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.actions.AppLaunchTarget
import com.example.actions.PermissionSnapshot
import com.example.ai.FirebaseMiAiService
import com.example.memory.ChatMessageEntity
import com.example.memory.MiAiUiState
import com.example.memory.PersonalMemoryEntity
import com.example.robot.PipBotView
import com.example.robot.RobotReaction
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.IceBlueGlow
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightGlassSurface
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.ObsidianVisorBottom
import com.example.ui.theme.WarmIvoryText
import com.example.voice.VoiceUiState

private enum class PanelTab {
  CHAT,
  MEMORY,
  APPS,
}

@Composable
fun FloatingConversationPanel(
  uiState: MiAiUiState,
  voiceState: VoiceUiState,
  installedApps: List<AppLaunchTarget>,
  permissionSnapshot: PermissionSnapshot,
  isFlashlightOn: Boolean,
  pendingImagePath: String?,
  onSendMessage: (String) -> Unit,
  onPickPhoto: () -> Unit,
  onClearPendingPhoto: () -> Unit,
  onOpenAccountSync: () -> Unit,
  onRetryLast: () -> Unit,
  onClearChat: () -> Unit,
  onSaveMemory: (String) -> Unit,
  onDismissSuggestedMemory: () -> Unit,
  onDismissActionBanner: () -> Unit,
  onDeleteMemory: (Long) -> Unit,
  onDismissError: () -> Unit,
  onToggleVoiceListening: () -> Unit,
  onToggleWakeWord: () -> Unit,
  onToggleSpeechOutput: () -> Unit,
  onLaunchApp: (AppLaunchTarget) -> Unit,
  onOpenAppPermissions: (AppLaunchTarget) -> Unit,
  onOpenSettingsTarget: (String) -> Unit,
  onOpenQuickPanel: (String) -> Unit,
  onControlMedia: (String) -> Unit,
  onToggleFlashlight: () -> Unit,
  onRequestMicPermission: () -> Unit,
  onMinimize: () -> Unit,
  onHeaderDrag: (dx: Float, dy: Float) -> Unit,
  overlayReaction: RobotReaction = RobotReaction.IDLE,
  overlayReactionTrigger: Int = 0,
  modifier: Modifier = Modifier,
) {
  var activeTab by remember { mutableStateOf(PanelTab.CHAT) }
  var messageDraft by remember { mutableStateOf("") }
  var memoryDraft by remember { mutableStateOf("") }

  val miniBotReaction =
    when {
      overlayReaction == RobotReaction.SURPRISED ||
        overlayReaction == RobotReaction.AGITATED ||
        overlayReaction == RobotReaction.DIZZY -> overlayReaction
      voiceState.isListening -> RobotReaction.EXCITED
      uiState.isThinking -> RobotReaction.CURIOUS
      uiState.errorMessage != null -> RobotReaction.IDLE
      uiState.messages.lastOrNull()?.role == FirebaseMiAiService.ROLE_MODEL -> RobotReaction.HAPPY
      else -> RobotReaction.IDLE
    }

  val shape = RoundedCornerShape(24.dp)

  Column(
    modifier =
      modifier
        .width(334.dp)
        .clip(shape)
        .background(MidnightGlassSurface)
        .border(1.dp, MidnightBorder, shape)
        .testTag("floating_conversation_panel"),
  ) {
    // Draggable header with live mini robot, Cloud Sync button, voice TTS toggle, and Minimize
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
              change.consume()
              onHeaderDrag(dragAmount.x, dragAmount.y)
            }
          }
          .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      PipBotView(
        reaction = miniBotReaction,
        reactionTrigger =
          uiState.messages.size + (if (voiceState.isListening) 1 else 0) + overlayReactionTrigger,
        isPressed = false,
        dragTiltDegrees = 0f,
        size = 38.dp,
      )

      Spacer(modifier = Modifier.width(6.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.mi_ai_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = WarmIvoryText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier =
              Modifier.size(6.dp)
                .clip(CircleShape)
                .background(
                  when {
                    overlayReaction == RobotReaction.SURPRISED ||
                      overlayReaction == RobotReaction.AGITATED -> Color(0xFFF59E0B)
                    voiceState.isListening -> Color(0xFF38BDF8)
                    uiState.isOfflineError -> Color(0xFFF59E0B)
                    uiState.isThinking -> ChampagneGold
                    else -> IceBlueGlow
                  }
                ),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text =
              when {
                overlayReaction == RobotReaction.SURPRISED -> stringResource(R.string.status_surprised)
                overlayReaction == RobotReaction.AGITATED -> stringResource(R.string.status_agitated)
                voiceState.isListening -> stringResource(R.string.status_listening)
                uiState.isOfflineError -> stringResource(R.string.status_offline)
                uiState.isThinking -> stringResource(R.string.status_thinking)
                voiceState.isWakeWordEnabled && voiceState.isWakeWordListening ->
                  stringResource(R.string.status_wake_listening)
                uiState.isCloudSynced -> stringResource(R.string.cloud_synced_status)
                else -> stringResource(R.string.status_ready)
              },
            style = MaterialTheme.typography.labelSmall,
            color = MutedSlateText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      IconButton(
        onClick = onOpenAccountSync,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(36.dp)
            .testTag("cloud_sync_button"),
      ) {
        Icon(
          imageVector =
            if (uiState.isCloudSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
          contentDescription = stringResource(R.string.cloud_sync_title),
          tint = if (uiState.isCloudSynced) IceBlueGlow else MutedSlateText,
          modifier = Modifier.size(18.dp),
        )
      }

      IconButton(
        onClick = onToggleSpeechOutput,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(36.dp)
            .testTag("toggle_tts_button"),
      ) {
        Icon(
          imageVector =
            if (voiceState.isSpeechOutputEnabled) Icons.AutoMirrored.Rounded.VolumeUp
            else Icons.AutoMirrored.Rounded.VolumeOff,
          contentDescription =
            stringResource(
              if (voiceState.isSpeechOutputEnabled) R.string.voice_tts_on
              else R.string.voice_tts_off
            ),
          tint = if (voiceState.isSpeechOutputEnabled) IceBlueGlow else MutedSlateText,
          modifier = Modifier.size(18.dp),
        )
      }

      if (activeTab == PanelTab.CHAT && uiState.messages.isNotEmpty()) {
        IconButton(
          onClick = onClearChat,
          modifier = Modifier.minimumInteractiveComponentSize().size(34.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = stringResource(R.string.clear_chat),
            tint = MutedSlateText,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      IconButton(
        onClick = onMinimize,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(38.dp)
            .testTag("minimize_panel_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = stringResource(R.string.minimize_panel),
          tint = ChampagneGold,
          modifier = Modifier.size(22.dp),
        )
      }
    }

    // Compact 3-tab strip: Chat, Memory, Apps & Controls
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      PanelTabPill(
        label = stringResource(R.string.chat_tab),
        icon = Icons.Rounded.ChatBubbleOutline,
        selected = activeTab == PanelTab.CHAT,
        onClick = { activeTab = PanelTab.CHAT },
        modifier = Modifier.weight(1f).testTag("chat_tab_button"),
      )
      PanelTabPill(
        label =
          if (uiState.memories.isNotEmpty())
            "${stringResource(R.string.memory_tab)} (${uiState.memories.size})"
          else stringResource(R.string.memory_tab),
        icon = Icons.Rounded.Psychology,
        selected = activeTab == PanelTab.MEMORY,
        onClick = { activeTab = PanelTab.MEMORY },
        modifier = Modifier.weight(1.15f).testTag("memory_tab_button"),
      )
      PanelTabPill(
        label = stringResource(R.string.controls_tab),
        icon = Icons.Rounded.Apps,
        selected = activeTab == PanelTab.APPS,
        onClick = { activeTab = PanelTab.APPS },
        modifier = Modifier.weight(1f).testTag("apps_tab_button"),
      )
    }

    HorizontalDivider(color = MidnightBorder, thickness = 1.dp)

    when (activeTab) {
      PanelTab.CHAT ->
        ChatContent(
          uiState = uiState,
          voiceState = voiceState,
          messageDraft = messageDraft,
          pendingImagePath = pendingImagePath,
          onDraftChange = { messageDraft = it },
          onSend = {
            val text = messageDraft.trim()
            if (text.isNotEmpty() || pendingImagePath != null) {
              messageDraft = ""
              onSendMessage(text)
            }
          },
          onPickPhoto = onPickPhoto,
          onClearPendingPhoto = onClearPendingPhoto,
          onQuickPrompt = { prompt -> onSendMessage(prompt) },
          onSaveMemory = onSaveMemory,
          onDismissSuggestedMemory = onDismissSuggestedMemory,
          onDismissActionBanner = onDismissActionBanner,
          onRetryLast = onRetryLast,
          onDismissError = onDismissError,
          onToggleVoiceListening = onToggleVoiceListening,
        )

      PanelTab.MEMORY ->
        MemoryContent(
          memories = uiState.memories,
          cloudUserEmail = uiState.cloudUserEmail,
          isCloudSynced = uiState.isCloudSynced,
          memoryDraft = memoryDraft,
          onDraftChange = { memoryDraft = it },
          onOpenAccountSync = onOpenAccountSync,
          onSaveMemory = {
            val text = memoryDraft.trim()
            if (text.isNotEmpty()) {
              memoryDraft = ""
              onSaveMemory(text)
            }
          },
          onDeleteMemory = onDeleteMemory,
        )

      PanelTab.APPS ->
        ControlsContent(
          installedApps = installedApps,
          permissionSnapshot = permissionSnapshot,
          isFlashlightOn = isFlashlightOn,
          isWakeWordEnabled = voiceState.isWakeWordEnabled,
          onLaunchApp = onLaunchApp,
          onOpenAppPermissions = onOpenAppPermissions,
          onOpenSettingsTarget = onOpenSettingsTarget,
          onOpenQuickPanel = onOpenQuickPanel,
          onControlMedia = onControlMedia,
          onToggleFlashlight = onToggleFlashlight,
          onToggleWakeWord = onToggleWakeWord,
          onRequestMicPermission = onRequestMicPermission,
        )
    }
  }
}

@Composable
private fun PanelTabPill(
  label: String,
  icon: ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .background(if (selected) ChampagneGold.copy(alpha = 0.22f) else Color(0x18FFFFFF))
        .border(
          width = 1.dp,
          color = if (selected) ChampagneGold.copy(alpha = 0.65f) else MidnightBorder,
          shape = RoundedCornerShape(50),
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = if (selected) ChampagneGold else MutedSlateText,
      modifier = Modifier.size(14.dp),
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) WarmIvoryText else MutedSlateText,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatContent(
  uiState: MiAiUiState,
  voiceState: VoiceUiState,
  messageDraft: String,
  pendingImagePath: String?,
  onDraftChange: (String) -> Unit,
  onSend: () -> Unit,
  onPickPhoto: () -> Unit,
  onClearPendingPhoto: () -> Unit,
  onQuickPrompt: (String) -> Unit,
  onSaveMemory: (String) -> Unit,
  onDismissSuggestedMemory: () -> Unit,
  onDismissActionBanner: () -> Unit,
  onRetryLast: () -> Unit,
  onDismissError: () -> Unit,
  onToggleVoiceListening: () -> Unit,
) {
  val listState = rememberLazyListState()
  val totalItems = uiState.messages.size + if (uiState.isThinking) 1 else 0

  LaunchedEffect(totalItems, uiState.streamingReply.length) {
    if (totalItems > 0) {
      listState.animateScrollToItem((totalItems - 1).coerceAtLeast(0))
    }
  }

  Column(modifier = Modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier.fillMaxWidth().heightIn(min = 138.dp, max = 225.dp),
      contentAlignment = Alignment.Center,
    ) {
      if (uiState.messages.isEmpty() && !uiState.isThinking) {
        Column(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = stringResource(R.string.empty_chat_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MutedSlateText,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            val mermaidPrompt = stringResource(R.string.mermaid_story_chip)
            Row(
              modifier =
                Modifier.clip(RoundedCornerShape(50))
                  .background(IceBlueGlow.copy(alpha = 0.16f))
                  .border(1.dp, IceBlueGlow.copy(alpha = 0.45f), RoundedCornerShape(50))
                  .clickable { onQuickPrompt("Tell me a mermaid story starring me") }
                  .padding(horizontal = 10.dp, vertical = 6.dp)
                  .testTag("mermaid_story_chip"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = mermaidPrompt,
                tint = IceBlueGlow,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = mermaidPrompt,
                style = MaterialTheme.typography.labelSmall,
                color = WarmIvoryText,
                fontWeight = FontWeight.Medium,
              )
            }

            val artPrompt = stringResource(R.string.generate_art_chip)
            Row(
              modifier =
                Modifier.clip(RoundedCornerShape(50))
                  .background(ChampagneGold.copy(alpha = 0.16f))
                  .border(1.dp, ChampagneGold.copy(alpha = 0.45f), RoundedCornerShape(50))
                  .clickable {
                    onQuickPrompt("Generate an image of a glowing pearl mermaid robot under the sea")
                  }
                  .padding(horizontal = 10.dp, vertical = 6.dp)
                  .testTag("generate_art_chip"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Brush,
                contentDescription = artPrompt,
                tint = ChampagneGold,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = artPrompt,
                style = MaterialTheme.typography.labelSmall,
                color = WarmIvoryText,
                fontWeight = FontWeight.Medium,
              )
            }
          }
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxWidth().testTag("chat_message_list"),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(items = uiState.messages, key = { it.id }) { msg ->
            val isSaved =
              uiState.memories.any { it.fact.equals(msg.text.trim(), ignoreCase = true) }
            MessageBubble(
              message = msg,
              isSavedToMemory = isSaved,
              onSaveToMemory = { onSaveMemory(msg.text) },
            )
          }

          if (uiState.isThinking) {
            item(key = "streaming_or_thinking") {
              StreamingBubble(streamingText = uiState.streamingReply)
            }
          }
        }
      }
    }

    // Real action confirmation pill
    AnimatedVisibility(visible = uiState.lastActionBanner != null) {
      uiState.lastActionBanner?.let { banner ->
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 3.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(IceBlueGlow.copy(alpha = 0.16f))
              .border(1.dp, IceBlueGlow.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
              .clickable { onDismissActionBanner() }
              .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = banner,
            style = MaterialTheme.typography.labelSmall,
            color = WarmIvoryText,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // 1-tap user-approved personal memory suggestion
    AnimatedVisibility(visible = uiState.suggestedMemory != null) {
      uiState.suggestedMemory?.let { suggestion ->
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 3.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(ChampagneGold.copy(alpha = 0.16f))
              .border(1.dp, ChampagneGold.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
              .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${stringResource(R.string.memory_suggestion_prefix)} $suggestion",
            style = MaterialTheme.typography.labelSmall,
            color = WarmIvoryText,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .background(ChampagneGold)
                .clickable { onSaveMemory(suggestion) }
                .padding(horizontal = 9.dp, vertical = 4.dp)
                .testTag("approve_suggested_memory_button"),
          ) {
            Text(
              text = stringResource(R.string.save_memory),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = ObsidianVisorBottom,
            )
          }
          IconButton(
            onClick = onDismissSuggestedMemory,
            modifier = Modifier.size(26.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.dismiss_action),
              tint = MutedSlateText,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }

    // Live voice transcript or voice error banner
    AnimatedVisibility(visible = voiceState.isListening || voiceState.voiceError != null) {
      val bannerText =
        when {
          voiceState.isListening && voiceState.partialTranscript.isNotBlank() ->
            "\"${voiceState.partialTranscript}\""
          voiceState.isListening -> stringResource(R.string.status_listening)
          else -> voiceState.voiceError.orEmpty()
        }
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              if (voiceState.isListening) Color(0x3338BDF8) else Color(0x33F59E0B)
            )
            .border(
              1.dp,
              if (voiceState.isListening) Color(0x6638BDF8) else Color(0x66FBBF24),
              RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = bannerText,
          style = MaterialTheme.typography.labelSmall,
          color = WarmIvoryText,
          modifier = Modifier.weight(1f),
        )
      }
    }

    AnimatedVisibility(
      visible = uiState.errorMessage != null,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      uiState.errorMessage?.let { error ->
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 4.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0x33EF4444))
              .border(1.dp, Color(0x66F87171), RoundedCornerShape(12.dp))
              .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = error,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFECACA),
            modifier = Modifier.weight(1f).clickable { onDismissError() },
          )
          if (uiState.messages.lastOrNull()?.role == FirebaseMiAiService.ROLE_USER) {
            Spacer(modifier = Modifier.width(6.dp))
            Row(
              modifier =
                Modifier.clip(RoundedCornerShape(50))
                  .background(ChampagneGold.copy(alpha = 0.25f))
                  .clickable { onRetryLast() }
                  .padding(horizontal = 8.dp, vertical = 4.dp)
                  .testTag("retry_button"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.retry_action),
                tint = ChampagneGold,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(3.dp))
              Text(
                text = stringResource(R.string.retry_action),
                style = MaterialTheme.typography.labelSmall,
                color = ChampagneGold,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
      }
    }

    // Pending attached photo preview strip
    AnimatedVisibility(visible = pendingImagePath != null) {
      val bitmap =
        remember(pendingImagePath) {
          pendingImagePath?.let { path -> runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
        }
      if (bitmap != null) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 3.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0x2238BDF8))
              .border(1.dp, IceBlueGlow.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
              .padding(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.photo_attached_label),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.photo_attached_label),
            style = MaterialTheme.typography.labelSmall,
            color = WarmIvoryText,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = onClearPendingPhoto, modifier = Modifier.size(28.dp)) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.remove_attached_photo),
              tint = MutedSlateText,
              modifier = Modifier.size(15.dp),
            )
          }
        }
      }
    }

    // Input bar with Photo Picker + Mic button + Text input + Send button
    Row(
      modifier =
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0x22FFFFFF))
            .border(1.dp, MidnightBorder, CircleShape)
            .clickable { onPickPhoto() }
            .testTag("attach_photo_button"),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.AddPhotoAlternate,
          contentDescription = stringResource(R.string.attach_photo),
          tint = IceBlueGlow,
          modifier = Modifier.size(18.dp),
        )
      }

      Spacer(modifier = Modifier.width(5.dp))

      Box(
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .background(
              if (voiceState.isListening) IceBlueGlow else Color(0x22FFFFFF)
            )
            .border(
              1.dp,
              if (voiceState.isListening) IceBlueGlow else MidnightBorder,
              CircleShape,
            )
            .clickable { onToggleVoiceListening() }
            .testTag("voice_mic_button"),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector =
            if (voiceState.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
          contentDescription =
            stringResource(
              if (voiceState.isListening) R.string.voice_mic_stop else R.string.voice_mic_start
            ),
          tint = if (voiceState.isListening) ObsidianVisorBottom else ChampagneGold,
          modifier = Modifier.size(18.dp),
        )
      }

      Spacer(modifier = Modifier.width(5.dp))

      OverlayTextInput(
        value = messageDraft,
        onValueChange = onDraftChange,
        placeholder = stringResource(R.string.message_placeholder),
        onSubmit = onSend,
        modifier = Modifier.weight(1f).testTag("message_input"),
      )

      Spacer(modifier = Modifier.width(5.dp))

      val canSend = (messageDraft.isNotBlank() || pendingImagePath != null) && !uiState.isThinking
      Box(
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .background(if (canSend) ChampagneGold else Color(0x22FFFFFF))
            .clickable(enabled = canSend) { onSend() }
            .testTag("send_message_button"),
        contentAlignment = Alignment.Center,
      ) {
        if (uiState.isThinking) {
          CircularProgressIndicator(
            modifier = Modifier.size(17.dp),
            color = ChampagneGold,
            strokeWidth = 2.dp,
          )
        } else {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Send,
            contentDescription = stringResource(R.string.send_message),
            tint = if (canSend) ObsidianVisorBottom else MutedSlateText,
            modifier = Modifier.size(17.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlsContent(
  installedApps: List<AppLaunchTarget>,
  permissionSnapshot: PermissionSnapshot,
  isFlashlightOn: Boolean,
  isWakeWordEnabled: Boolean,
  onLaunchApp: (AppLaunchTarget) -> Unit,
  onOpenAppPermissions: (AppLaunchTarget) -> Unit,
  onOpenSettingsTarget: (String) -> Unit,
  onOpenQuickPanel: (String) -> Unit,
  onControlMedia: (String) -> Unit,
  onToggleFlashlight: () -> Unit,
  onToggleWakeWord: () -> Unit,
  onRequestMicPermission: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
    Text(
      text = stringResource(R.string.controls_permissions_title),
      style = MaterialTheme.typography.labelSmall,
      color = ChampagneGold,
      fontWeight = FontWeight.SemiBold,
    )

    Spacer(modifier = Modifier.height(8.dp))

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      QuickControlChip(
        label =
          stringResource(
            if (isWakeWordEnabled) R.string.wake_word_on else R.string.wake_word_off
          ),
        icon = Icons.Rounded.Mic,
        active = isWakeWordEnabled,
        onClick = onToggleWakeWord,
      )
      QuickControlChip(
        label =
          stringResource(
            if (isFlashlightOn) R.string.controls_flashlight_on
            else R.string.controls_flashlight_off
          ),
        icon =
          if (isFlashlightOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
        active = isFlashlightOn,
        onClick = onToggleFlashlight,
      )
      QuickControlChip(
        label = stringResource(R.string.controls_internet_panel),
        icon = Icons.Rounded.Wifi,
        active = false,
        onClick = { onOpenQuickPanel("internet") },
      )
      QuickControlChip(
        label = stringResource(R.string.controls_volume_panel),
        icon = Icons.Rounded.Tune,
        active = false,
        onClick = { onOpenQuickPanel("volume") },
      )
      QuickControlChip(
        label = stringResource(R.string.controls_play_pause),
        icon = Icons.Rounded.PlayArrow,
        active = false,
        onClick = { onControlMedia("play_pause") },
      )
      QuickControlChip(
        label = stringResource(R.string.controls_bluetooth),
        icon = Icons.Rounded.Bluetooth,
        active = false,
        onClick = { onOpenSettingsTarget("bluetooth") },
      )
      QuickControlChip(
        label = stringResource(R.string.controls_app_permissions),
        icon = Icons.Rounded.Security,
        active = false,
        onClick = { onOpenSettingsTarget("permissions") },
      )
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      PermissionStatusBadge(
        label = stringResource(R.string.controls_overlay_perm),
        granted = permissionSnapshot.overlayGranted,
        onClick = { onOpenSettingsTarget("overlay") },
        modifier = Modifier.weight(1f),
      )
      PermissionStatusBadge(
        label = stringResource(R.string.controls_mic_perm),
        granted = permissionSnapshot.micGranted,
        onClick = onRequestMicPermission,
        modifier = Modifier.weight(1f),
      )
    }

    Spacer(modifier = Modifier.height(6.dp))

    PermissionStatusBadge(
      label = stringResource(R.string.controls_accessibility_perm),
      granted = permissionSnapshot.accessibilityGranted,
      icon = Icons.Rounded.AccessibilityNew,
      onClick = { onOpenSettingsTarget("accessibility") },
      modifier = Modifier.fillMaxWidth().testTag("accessibility_perm_badge"),
    )

    Spacer(modifier = Modifier.height(10.dp))

    Text(
      text = stringResource(R.string.controls_apps_title),
      style = MaterialTheme.typography.labelSmall,
      color = ChampagneGold,
      fontWeight = FontWeight.SemiBold,
    )

    Spacer(modifier = Modifier.height(6.dp))

    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp, max = 136.dp)) {
      if (installedApps.isEmpty()) {
        Text(
          text = "No launchable apps detected.",
          style = MaterialTheme.typography.bodySmall,
          color = MutedSlateText,
          modifier = Modifier.align(Alignment.Center),
        )
      } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          items(items = installedApps, key = { it.packageName }) { app ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(Color(0xAA172136))
                  .border(1.dp, MidnightBorder, RoundedCornerShape(12.dp))
                  .clickable { onLaunchApp(app) }
                  .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = app.label,
                style = MaterialTheme.typography.bodySmall,
                color = WarmIvoryText,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              IconButton(
                onClick = { onOpenAppPermissions(app) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Security,
                  contentDescription = "Permissions for ${app.label}",
                  tint = MutedSlateText,
                  modifier = Modifier.size(15.dp),
                )
              }
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open ${app.label}",
                tint = IceBlueGlow,
                modifier = Modifier.padding(end = 6.dp).size(15.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QuickControlChip(
  label: String,
  icon: ImageVector,
  active: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.clip(RoundedCornerShape(50))
        .background(if (active) ChampagneGold.copy(alpha = 0.25f) else Color(0x20FFFFFF))
        .border(
          1.dp,
          if (active) ChampagneGold else MidnightBorder,
          RoundedCornerShape(50),
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = if (active) ChampagneGold else IceBlueGlow,
      modifier = Modifier.size(14.dp),
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = WarmIvoryText,
    )
  }
}

@Composable
private fun PermissionStatusBadge(
  label: String,
  granted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
) {
  Row(
    modifier =
      modifier
        .clip(RoundedCornerShape(12.dp))
        .background(if (granted) Color(0x2238BDF8) else Color(0x22F59E0B))
        .border(
          1.dp,
          if (granted) Color(0x5538BDF8) else Color(0x66F59E0B),
          RoundedCornerShape(12.dp),
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (granted) IceBlueGlow else ChampagneGold,
        modifier = Modifier.size(14.dp),
      )
      Spacer(modifier = Modifier.width(5.dp))
    }
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = WarmIvoryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text =
        stringResource(if (granted) R.string.controls_granted else R.string.controls_grant),
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = if (granted) IceBlueGlow else ChampagneGold,
    )
  }
}

@Composable
private fun MessageBubble(
  message: ChatMessageEntity,
  isSavedToMemory: Boolean,
  onSaveToMemory: () -> Unit,
) {
  val isUser = message.role == FirebaseMiAiService.ROLE_USER
  val bubbleBitmap =
    remember(message.localImagePath) {
      message.localImagePath?.let { path -> runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
    }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    verticalAlignment = Alignment.Bottom,
  ) {
    if (isUser) {
      IconButton(
        onClick = onSaveToMemory,
        enabled = !isSavedToMemory,
        modifier = Modifier.size(28.dp),
      ) {
        Icon(
          imageVector =
            if (isSavedToMemory) Icons.Rounded.BookmarkAdded else Icons.Outlined.BookmarkAdd,
          contentDescription = stringResource(R.string.save_to_memory),
          tint = if (isSavedToMemory) ChampagneGold else MutedSlateText.copy(alpha = 0.7f),
          modifier = Modifier.size(15.dp),
        )
      }
      Spacer(modifier = Modifier.width(2.dp))
    }

    Column(
      modifier =
        Modifier.clip(
            RoundedCornerShape(
              topStart = 16.dp,
              topEnd = 16.dp,
              bottomStart = if (isUser) 16.dp else 4.dp,
              bottomEnd = if (isUser) 4.dp else 16.dp,
            )
          )
          .background(if (isUser) Color(0x33D5B178) else Color(0xCC172136))
          .border(
            width = 1.dp,
            color = if (isUser) Color(0x55D5B178) else Color(0x2838BDF8),
            shape =
              RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp,
              ),
          )
          .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (bubbleBitmap != null) {
        Image(
          bitmap = bubbleBitmap.asImageBitmap(),
          contentDescription = message.text,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 90.dp, max = 165.dp)
              .clip(RoundedCornerShape(10.dp)),
        )
      }
      Text(
        text = message.text,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = WarmIvoryText,
      )
    }
  }
}

@Composable
private fun StreamingBubble(streamingText: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
    Box(
      modifier =
        Modifier.clip(
            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
          )
          .background(Color(0xCC172136))
          .border(
            width = 1.dp,
            color = Color(0x4038BDF8),
            shape =
              RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = 4.dp,
                bottomEnd = 16.dp,
              ),
          )
          .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
      Text(
        text =
          if (streamingText.isNotEmpty()) "$streamingText▍"
          else stringResource(R.string.status_thinking),
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = if (streamingText.isNotEmpty()) WarmIvoryText else IceBlueGlow,
      )
    }
  }
}

@Composable
private fun MemoryContent(
  memories: List<PersonalMemoryEntity>,
  cloudUserEmail: String?,
  isCloudSynced: Boolean,
  memoryDraft: String,
  onDraftChange: (String) -> Unit,
  onOpenAccountSync: () -> Unit,
  onSaveMemory: () -> Unit,
  onDeleteMemory: (Long) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(if (isCloudSynced) Color(0x2238BDF8) else Color(0x18FFFFFF))
          .border(
            1.dp,
            if (isCloudSynced) IceBlueGlow.copy(alpha = 0.45f) else MidnightBorder,
            RoundedCornerShape(12.dp),
          )
          .clickable(onClick = onOpenAccountSync)
          .padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = if (isCloudSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
        contentDescription = stringResource(R.string.cloud_sync_title),
        tint = if (isCloudSynced) IceBlueGlow else ChampagneGold,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text =
          if (isCloudSynced)
            "${stringResource(R.string.cloud_synced_status)} · ${cloudUserEmail.orEmpty()}"
          else stringResource(R.string.cloud_local_only_status),
        style = MaterialTheme.typography.labelSmall,
        color = WarmIvoryText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    }

    Spacer(modifier = Modifier.height(8.dp))

    Text(
      text = stringResource(R.string.memory_header_note),
      style = MaterialTheme.typography.labelSmall,
      color = MutedSlateText,
    )

    Spacer(modifier = Modifier.height(8.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OverlayTextInput(
        value = memoryDraft,
        onValueChange = onDraftChange,
        placeholder = stringResource(R.string.memory_placeholder),
        onSubmit = onSaveMemory,
        modifier = Modifier.weight(1f).testTag("memory_input"),
      )
      Spacer(modifier = Modifier.width(8.dp))
      val canSave = memoryDraft.isNotBlank()
      Box(
        modifier =
          Modifier.clip(RoundedCornerShape(50))
            .background(if (canSave) ChampagneGold else Color(0x22FFFFFF))
            .clickable(enabled = canSave) { onSaveMemory() }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("save_memory_button"),
      ) {
        Text(
          text = stringResource(R.string.save_memory),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = if (canSave) ObsidianVisorBottom else MutedSlateText,
        )
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 148.dp)) {
      if (memories.isEmpty()) {
        Text(
          text = stringResource(R.string.empty_memory_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MutedSlateText,
          modifier = Modifier.align(Alignment.Center),
        )
      } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          items(items = memories, key = { it.id }) { item ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(Color(0xAA172136))
                  .border(1.dp, MidnightBorder, RoundedCornerShape(12.dp))
                  .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = item.fact,
                style = MaterialTheme.typography.bodySmall,
                color = WarmIvoryText,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { onDeleteMemory(item.id) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = stringResource(R.string.delete_memory),
                  tint = MutedSlateText,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OverlayTextInput(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  onSubmit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(20.dp))
        .background(Color(0xCC0B1220))
        .border(1.dp, MidnightBorder, RoundedCornerShape(20.dp))
        .padding(horizontal = 12.dp, vertical = 9.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    if (value.isEmpty()) {
      Text(
        text = placeholder,
        style = MaterialTheme.typography.bodySmall,
        color = MutedSlateText.copy(alpha = 0.7f),
        maxLines = 1,
      )
    }
    BasicTextField(
      value = value,
      onValueChange = onValueChange,
      singleLine = true,
      textStyle = TextStyle(color = WarmIvoryText, fontSize = 13.sp),
      cursorBrush = SolidColor(ChampagneGold),
      keyboardOptions =
        KeyboardOptions(
          capitalization = KeyboardCapitalization.Sentences,
          imeAction = ImeAction.Send,
        ),
      keyboardActions = KeyboardActions(onSend = { onSubmit() }),
      modifier = Modifier.fillMaxWidth(),
    )
  }
}
