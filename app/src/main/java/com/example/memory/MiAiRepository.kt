package com.example.memory

import android.graphics.BitmapFactory
import android.util.Log
import com.example.actions.IntentActionService
import com.example.ai.FirebaseMiAiService
import com.example.ai.MiAiEvent
import com.example.ai.MiAiService
import com.example.ai.OfflineException
import com.example.cloud.CloudSyncRepository
import com.example.cloud.GoogleAuthManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class MiAiUiState(
  val messages: List<ChatMessageEntity> = emptyList(),
  val memories: List<PersonalMemoryEntity> = emptyList(),
  val streamingReply: String = "",
  val isThinking: Boolean = false,
  val errorMessage: String? = null,
  val isOfflineError: Boolean = false,
  val suggestedMemory: String? = null,
  val lastActionBanner: String? = null,
  val cloudUserEmail: String? = null,
  val isCloudSynced: Boolean = false,
  val cloudSyncError: String? = null,
)

class MiAiRepository(
  private val dao: MiAiDao,
  private val aiService: MiAiService,
  private val scope: CoroutineScope,
  seedOwnerIdentity: Boolean = false,
  private val intentActionService: IntentActionService? = null,
  private val cloudSync: CloudSyncRepository? = null,
) {
  private val _streamingReply = MutableStateFlow("")
  private val _isThinking = MutableStateFlow(false)
  private val _errorState = MutableStateFlow<Pair<String?, Boolean>>(null to false)
  private val _suggestedMemory = MutableStateFlow<String?>(null)
  private val _lastActionBanner = MutableStateFlow<String?>(null)
  private val _cloudStatus =
    MutableStateFlow<Triple<String?, Boolean, String?>>(Triple(null, false, null))
  private val _uiState = MutableStateFlow(MiAiUiState())
  val uiState: StateFlow<MiAiUiState> = _uiState.asStateFlow()

  private var activeGenerationJob: Job? = null
  private var cloudSyncJobs: Job? = null
  private var activeCloudUid: String? = null

  init {
    if (seedOwnerIdentity) {
      scope.launch {
        if (dao.getAllMemories().isEmpty()) {
          val docId = CloudSyncRepository.deterministicMemoryId(OWNER_IDENTITY_MEMORY)
          dao.insertMemory(
            PersonalMemoryEntity(fact = OWNER_IDENTITY_MEMORY, cloudDocId = docId)
          )
        }
      }
    }

    if (cloudSync != null) {
      observeCloudAuth(Firebase.auth)
    }

    scope.launch {
      combine(
          dao.observeMessages(),
          dao.observeMemories(),
          _streamingReply,
          _isThinking,
          _errorState,
        ) { messages, memories, streaming, thinking, (error, offline) ->
          MiAiUiState(
            messages = messages,
            memories = memories,
            streamingReply = streaming,
            isThinking = thinking,
            errorMessage = error,
            isOfflineError = offline,
          )
        }
        .combine(_suggestedMemory) { state, suggested -> state.copy(suggestedMemory = suggested) }
        .combine(_lastActionBanner) { state, banner -> state.copy(lastActionBanner = banner) }
        .combine(_cloudStatus) { state, (email, synced, cloudErr) ->
          state.copy(
            cloudUserEmail = email,
            isCloudSynced = synced,
            cloudSyncError = cloudErr,
          )
        }
        .collect { state -> _uiState.value = state }
    }
  }

  private fun observeCloudAuth(auth: FirebaseAuth) {
    val syncRepo = cloudSync ?: return
    scope.launch {
      GoogleAuthManager.authStateFlow(auth).collect { user ->
        val uid = user?.uid
        if (uid.isNullOrBlank()) {
          activeCloudUid = null
          cloudSyncJobs?.cancel()
          cloudSyncJobs = null
          _cloudStatus.value = Triple(null, false, null)
        } else if (activeCloudUid != uid) {
          activeCloudUid = uid
          cloudSyncJobs?.cancel()
          _cloudStatus.value = Triple(user.email ?: user.displayName ?: "Signed in", true, null)
          cloudSyncJobs = startBidirectionalCloudSync(syncRepo, uid)
        }
      }
    }
  }

  private fun startBidirectionalCloudSync(syncRepo: CloudSyncRepository, uid: String): Job {
    return scope.launch {
      // Push existing local records up once signed in
      try {
        dao.getAllMemories().forEach { localMem ->
          val docId =
            localMem.cloudDocId ?: CloudSyncRepository.deterministicMemoryId(localMem.fact)
          if (localMem.cloudDocId == null) {
            dao.insertMemory(localMem.copy(cloudDocId = docId))
          }
          syncRepo.saveMemory(docId, localMem.fact, localMem.approvedAt)
        }
        dao.getAllMessages().forEach { localMsg ->
          val docId =
            localMsg.cloudDocId
              ?: CloudSyncRepository.deterministicMessageId(
                localMsg.role,
                localMsg.timestamp,
                localMsg.text,
              )
          if (localMsg.cloudDocId == null) {
            dao.insertMessage(localMsg.copy(cloudDocId = docId))
          }
          syncRepo.addMessage(
            docId = docId,
            role = localMsg.role,
            text = localMsg.text,
            hasImage = localMsg.localImagePath != null,
            timestampMs = localMsg.timestamp,
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Initial cloud push skipped: ${e.message}")
      }

      launch {
        syncRepo
          .observeCloudMemories(uid)
          .catch { err ->
            if (err is CancellationException) throw err
            _cloudStatus.value =
              Triple(
                _cloudStatus.value.first,
                false,
                err.localizedMessage ?: "Cloud memory sync error",
              )
          }
          .collect { remoteList ->
            remoteList.forEach { remote ->
              val existingById = dao.findMemoryByCloudDocId(remote.id)
              val existingByFact =
                dao.getAllMemories().firstOrNull {
                  it.fact.equals(remote.fact, ignoreCase = true)
                }
              if (existingById == null && existingByFact == null) {
                dao.insertMemory(
                  PersonalMemoryEntity(
                    fact = remote.fact,
                    approvedAt = remote.approvedAtMs,
                    cloudDocId = remote.id,
                  )
                )
              } else if (existingByFact != null && existingByFact.cloudDocId == null) {
                dao.insertMemory(existingByFact.copy(cloudDocId = remote.id))
              }
            }
          }
      }

      launch {
        syncRepo
          .observeCloudMessages(uid)
          .catch { err ->
            if (err is CancellationException) throw err
            _cloudStatus.value =
              Triple(
                _cloudStatus.value.first,
                false,
                err.localizedMessage ?: "Cloud chat sync error",
              )
          }
          .collect { remoteMessages ->
            remoteMessages.forEach { remote ->
              val existing = dao.findMessageByCloudDocId(remote.id)
              val nearDup =
                dao.getAllMessages().firstOrNull {
                  it.role == remote.role &&
                    it.text == remote.text &&
                    kotlin.math.abs(it.timestamp - remote.timestampMs) < 3_000L
                }
              if (existing == null && nearDup == null) {
                dao.insertMessage(
                  ChatMessageEntity(
                    role = remote.role,
                    text = remote.text,
                    timestamp = remote.timestampMs,
                    cloudDocId = remote.id,
                  )
                )
              } else if (nearDup != null && nearDup.cloudDocId == null) {
                dao.insertMessage(nearDup.copy(cloudDocId = remote.id))
              }
            }
          }
      }
    }
  }

  fun sendMessage(
    rawPrompt: String,
    attachedImagePath: String? = null,
    onResponseCompleted: ((String) -> Unit)? = null,
  ) {
    val prompt =
      rawPrompt.trim().ifEmpty {
        if (attachedImagePath != null) "Describe and analyze this image for me." else ""
      }
    if (prompt.isEmpty() || _isThinking.value) return

    activeGenerationJob?.cancel()
    activeGenerationJob =
      scope.launch {
        _errorState.value = null to false
        _isThinking.value = true
        _streamingReply.value = ""
        _lastActionBanner.value = null

        try {
          val priorHistory = dao.getRecentMessagesDesc(MAX_CONTEXT_MESSAGES).reversed()
          val memories = dao.getAllMemories()
          val attachedBitmap =
            attachedImagePath?.let { path ->
              runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }

          val userTs = System.currentTimeMillis()
          val userDocId =
            CloudSyncRepository.deterministicMessageId(FirebaseMiAiService.ROLE_USER, userTs, prompt)
          dao.insertMessage(
            ChatMessageEntity(
              role = FirebaseMiAiService.ROLE_USER,
              text = prompt,
              timestamp = userTs,
              localImagePath = attachedImagePath,
              cloudDocId = userDocId,
            )
          )
          if (activeCloudUid != null) {
            cloudSync?.addMessage(
              docId = userDocId,
              role = FirebaseMiAiService.ROLE_USER,
              text = prompt,
              hasImage = attachedImagePath != null,
              timestampMs = userTs,
            )
          }

          var finalReply = ""
          var generatedImageHandled = false
          aiService.streamReply(priorHistory, memories, prompt, attachedBitmap).collect { event ->
            when (event) {
              is MiAiEvent.TextChunk -> {
                finalReply = event.accumulatedText
                _streamingReply.value = event.accumulatedText
              }

              is MiAiEvent.ActionExecuted -> {
                _lastActionBanner.value = event.summary
              }

              is MiAiEvent.MemorySuggested -> {
                val alreadySaved =
                  dao.getAllMemories().any { it.fact.equals(event.fact, ignoreCase = true) }
                if (!alreadySaved) {
                  _suggestedMemory.value = event.fact
                }
              }

              is MiAiEvent.ImageGenerated -> {
                generatedImageHandled = true
                val caption = finalReply.trim().ifBlank { event.caption }
                val modelTs = System.currentTimeMillis()
                val docId =
                  CloudSyncRepository.deterministicMessageId(
                    FirebaseMiAiService.ROLE_MODEL,
                    modelTs,
                    caption,
                  )
                dao.insertMessage(
                  ChatMessageEntity(
                    role = FirebaseMiAiService.ROLE_MODEL,
                    text = caption,
                    timestamp = modelTs,
                    localImagePath = event.localImagePath,
                    cloudDocId = docId,
                  )
                )
                if (activeCloudUid != null) {
                  cloudSync?.addMessage(
                    docId = docId,
                    role = FirebaseMiAiService.ROLE_MODEL,
                    text = caption,
                    hasImage = true,
                    timestampMs = modelTs,
                  )
                }
                finalReply = ""
                onResponseCompleted?.invoke(caption)
              }
            }
          }

          if (finalReply.isNotBlank() && !generatedImageHandled) {
            val cleanReply = finalReply.trim()
            val modelTs = System.currentTimeMillis()
            val docId =
              CloudSyncRepository.deterministicMessageId(
                FirebaseMiAiService.ROLE_MODEL,
                modelTs,
                cleanReply,
              )
            dao.insertMessage(
              ChatMessageEntity(
                role = FirebaseMiAiService.ROLE_MODEL,
                text = cleanReply,
                timestamp = modelTs,
                cloudDocId = docId,
              )
            )
            if (activeCloudUid != null) {
              cloudSync?.addMessage(
                docId = docId,
                role = FirebaseMiAiService.ROLE_MODEL,
                text = cleanReply,
                hasImage = false,
                timestampMs = modelTs,
              )
            }
            onResponseCompleted?.invoke(cleanReply)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: OfflineException) {
          val localResult = intentActionService?.tryHandleDirectIntentCommand(prompt)
          if (localResult != null) {
            _lastActionBanner.value = localResult.message
            val modelTs = System.currentTimeMillis()
            dao.insertMessage(
              ChatMessageEntity(
                role = FirebaseMiAiService.ROLE_MODEL,
                text = localResult.message,
                timestamp = modelTs,
              )
            )
            onResponseCompleted?.invoke(localResult.message)
          } else {
            Log.w(TAG, "Offline while sending prompt", e)
            _errorState.value = (e.message ?: "You appear to be offline.") to true
          }
        } catch (e: IOException) {
          Log.e(TAG, "Network/timeout error", e)
          _errorState.value =
            (e.message ?: "Connection issue while reaching Gemini. Please retry.") to false
        } catch (e: Exception) {
          Log.e(TAG, "Unexpected error from Gemini", e)
          _errorState.value =
            (e.localizedMessage ?: "Unable to reach Gemini right now.") to false
        } finally {
          _streamingReply.value = ""
          _isThinking.value = false
        }
      }
  }

  fun retryLastMessage(onResponseCompleted: ((String) -> Unit)? = null) {
    if (_isThinking.value) return

    activeGenerationJob?.cancel()
    activeGenerationJob =
      scope.launch {
        val lastMessage = dao.getRecentMessagesDesc(1).firstOrNull() ?: return@launch
        if (lastMessage.role != FirebaseMiAiService.ROLE_USER) return@launch

        _errorState.value = null to false
        _isThinking.value = true
        _streamingReply.value = ""

        try {
          val allPrior =
            dao.getRecentMessagesDesc(MAX_CONTEXT_MESSAGES + 1)
              .reversed()
              .dropLast(1)
          val memories = dao.getAllMemories()
          val attachedBitmap =
            lastMessage.localImagePath?.let { path ->
              runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }

          var finalReply = ""
          aiService.streamReply(allPrior, memories, lastMessage.text, attachedBitmap).collect { event ->
            when (event) {
              is MiAiEvent.TextChunk -> {
                finalReply = event.accumulatedText
                _streamingReply.value = event.accumulatedText
              }

              is MiAiEvent.ActionExecuted -> {
                _lastActionBanner.value = event.summary
              }

              is MiAiEvent.MemorySuggested -> {
                val alreadySaved =
                  dao.getAllMemories().any { it.fact.equals(event.fact, ignoreCase = true) }
                if (!alreadySaved) {
                  _suggestedMemory.value = event.fact
                }
              }

              is MiAiEvent.ImageGenerated -> {
                val caption = finalReply.trim().ifBlank { event.caption }
                dao.insertMessage(
                  ChatMessageEntity(
                    role = FirebaseMiAiService.ROLE_MODEL,
                    text = caption,
                    localImagePath = event.localImagePath,
                  )
                )
                finalReply = ""
                onResponseCompleted?.invoke(caption)
              }
            }
          }

          if (finalReply.isNotBlank()) {
            val cleanReply = finalReply.trim()
            val modelTs = System.currentTimeMillis()
            val docId =
              CloudSyncRepository.deterministicMessageId(
                FirebaseMiAiService.ROLE_MODEL,
                modelTs,
                cleanReply,
              )
            dao.insertMessage(
              ChatMessageEntity(
                role = FirebaseMiAiService.ROLE_MODEL,
                text = cleanReply,
                timestamp = modelTs,
                cloudDocId = docId,
              )
            )
            if (activeCloudUid != null) {
              cloudSync?.addMessage(
                docId = docId,
                role = FirebaseMiAiService.ROLE_MODEL,
                text = cleanReply,
                hasImage = false,
                timestampMs = modelTs,
              )
            }
            onResponseCompleted?.invoke(cleanReply)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: OfflineException) {
          _errorState.value = (e.message ?: "You appear to be offline.") to true
        } catch (e: Exception) {
          Log.e(TAG, "Retry failed", e)
          _errorState.value =
            (e.localizedMessage ?: "Unable to reach Gemini right now.") to false
        } finally {
          _streamingReply.value = ""
          _isThinking.value = false
        }
      }
  }

  fun approveAndSaveMemory(rawFact: String) {
    val fact = rawFact.trim()
    if (fact.isEmpty()) return
    scope.launch {
      val existing = dao.getAllMemories().any { it.fact.equals(fact, ignoreCase = true) }
      if (!existing) {
        val approvedAt = System.currentTimeMillis()
        val docId = CloudSyncRepository.deterministicMemoryId(fact)
        dao.insertMemory(
          PersonalMemoryEntity(fact = fact, approvedAt = approvedAt, cloudDocId = docId)
        )
        if (activeCloudUid != null) {
          cloudSync?.saveMemory(docId, fact, approvedAt)
        }
      }
      if (_suggestedMemory.value?.equals(fact, ignoreCase = true) == true) {
        _suggestedMemory.value = null
      }
    }
  }

  fun dismissSuggestedMemory() {
    _suggestedMemory.value = null
  }

  fun dismissActionBanner() {
    _lastActionBanner.value = null
  }

  fun deleteMemory(id: Long) {
    scope.launch {
      val target = dao.getMemoryById(id)
      dao.deleteMemory(id)
      val docId = target?.cloudDocId
      if (activeCloudUid != null && !docId.isNullOrBlank()) {
        cloudSync?.deleteMemory(docId)
      }
    }
  }

  fun clearConversation() {
    if (_isThinking.value) {
      activeGenerationJob?.cancel()
    }
    scope.launch {
      _errorState.value = null to false
      _streamingReply.value = ""
      _suggestedMemory.value = null
      _lastActionBanner.value = null
      dao.clearMessages()
      if (activeCloudUid != null) {
        cloudSync?.clearMessages()
      }
    }
  }

  fun dismissError() {
    _errorState.value = null to false
  }

  companion object {
    private const val TAG = "MiAiRepository"
    private const val MAX_CONTEXT_MESSAGES = 24
    const val OWNER_IDENTITY_MEMORY =
      "User's name is Rrandom, and Rrandom is PipBot's owner and creator."
  }
}
