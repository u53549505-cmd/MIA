package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.actions.DeviceActionExecutor
import com.example.ai.FirebaseMiAiService
import com.example.memory.MiAiDatabase
import com.example.memory.MiAiRepository
import com.example.memory.MiAiUiState
import kotlinx.coroutines.flow.StateFlow

class MiAiViewModel(application: Application) : AndroidViewModel(application) {

  private val actionExecutor = DeviceActionExecutor(application)

  private val repository =
    MiAiRepository(
      dao = MiAiDatabase.getInstance(application).miAiDao(),
      aiService = FirebaseMiAiService(application, actionExecutor),
      scope = viewModelScope,
      seedOwnerIdentity = true,
      intentActionService = actionExecutor,
    )

  val uiState: StateFlow<MiAiUiState> = repository.uiState

  fun sendMessage(prompt: String, onResponseCompleted: ((String) -> Unit)? = null) {
    repository.sendMessage(prompt, onResponseCompleted = onResponseCompleted)
  }

  fun retryLastMessage(onResponseCompleted: ((String) -> Unit)? = null) {
    repository.retryLastMessage(onResponseCompleted)
  }

  fun clearConversation() {
    repository.clearConversation()
  }

  fun approveAndSaveMemory(fact: String) {
    repository.approveAndSaveMemory(fact)
  }

  fun dismissSuggestedMemory() {
    repository.dismissSuggestedMemory()
  }

  fun dismissActionBanner() {
    repository.dismissActionBanner()
  }

  fun deleteMemory(id: Long) {
    repository.deleteMemory(id)
  }

  fun dismissError() {
    repository.dismissError()
  }
}
