package com.example.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MiAiDao {

  @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
  fun observeMessages(): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC, id DESC LIMIT :limit")
  suspend fun getRecentMessagesDesc(limit: Int): List<ChatMessageEntity>

  @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
  suspend fun getAllMessages(): List<ChatMessageEntity>

  @Query("SELECT * FROM chat_messages WHERE cloudDocId = :cloudDocId LIMIT 1")
  suspend fun findMessageByCloudDocId(cloudDocId: String): ChatMessageEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: ChatMessageEntity): Long

  @Query("DELETE FROM chat_messages")
  suspend fun clearMessages()

  @Query("SELECT * FROM personal_memories ORDER BY approvedAt DESC, id DESC")
  fun observeMemories(): Flow<List<PersonalMemoryEntity>>

  @Query("SELECT * FROM personal_memories ORDER BY approvedAt ASC, id ASC")
  suspend fun getAllMemories(): List<PersonalMemoryEntity>

  @Query("SELECT * FROM personal_memories WHERE id = :id LIMIT 1")
  suspend fun getMemoryById(id: Long): PersonalMemoryEntity?

  @Query("SELECT * FROM personal_memories WHERE cloudDocId = :cloudDocId LIMIT 1")
  suspend fun findMemoryByCloudDocId(cloudDocId: String): PersonalMemoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMemory(memory: PersonalMemoryEntity): Long

  @Query("DELETE FROM personal_memories WHERE id = :id")
  suspend fun deleteMemory(id: Long)

  @Query("DELETE FROM personal_memories WHERE cloudDocId = :cloudDocId")
  suspend fun deleteMemoryByCloudDocId(cloudDocId: String)
}
