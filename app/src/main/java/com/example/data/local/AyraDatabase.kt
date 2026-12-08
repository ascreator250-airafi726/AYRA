package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String, // "user" or "assistant"
    val content: String,
    val source: String = "voice", // "voice" or "text"
    val tokenUsage: String? = null,
    val actionNote: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey val factKey: String,
    val factValue: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface AyraDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestConversation(): ConversationEntity?

    @Insert
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateConversationMeta(id: Long, title: String, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun clearAllConversations()

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(conversationId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE role = 'user' ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentUserSnippets(limit: Int): List<MessageEntity>

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Query("SELECT * FROM memory_facts ORDER BY updatedAt DESC")
    fun observeMemoryFacts(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts ORDER BY updatedAt DESC LIMIT 12")
    suspend fun getTopMemoryFacts(): List<MemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryFact(fact: MemoryFactEntity)

    @Query("DELETE FROM memory_facts WHERE factKey = :key")
    suspend fun deleteMemoryFact(key: String)

    @Query("DELETE FROM memory_facts")
    suspend fun clearAllMemoryFacts()
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MemoryFactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AyraDatabase : RoomDatabase() {
    abstract fun ayraDao(): AyraDao

    companion object {
        @Volatile
        private var INSTANCE: AyraDatabase? = null

        fun getInstance(context: Context): AyraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AyraDatabase::class.java,
                    "ayra_ai_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class ConversationRepository(private val dao: AyraDao) {
    val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()
    val memoryFacts: Flow<List<MemoryFactEntity>> = dao.observeMemoryFacts()

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    suspend fun ensureActiveConversation(): Long {
        val latest = dao.getLatestConversation()
        if (latest != null) return latest.id
        return dao.insertConversation(ConversationEntity(title = "নতুন কথোপকথন"))
    }

    suspend fun createNewConversation(title: String = "নতুন কথোপকথন"): Long {
        return dao.insertConversation(ConversationEntity(title = title))
    }

    suspend fun addMessage(
        conversationId: Long,
        role: String,
        content: String,
        source: String,
        tokenUsage: String? = null,
        actionNote: String? = null
    ) {
        val now = System.currentTimeMillis()
        dao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                content = content,
                source = source,
                tokenUsage = tokenUsage,
                actionNote = actionNote,
                timestamp = now
            )
        )
        if (role == "user") {
            val existing = dao.getRecentMessages(conversationId, 3)
            val title = if (existing.size <= 1) {
                content.trim().take(34).ifEmpty { "নতুন কথোপকথন" }
            } else {
                existing.lastOrNull { it.role == "user" }?.content?.trim()?.take(34)
                    ?: "কথোপকথন"
            }
            dao.updateConversationMeta(conversationId, title, now)
        }
    }

    suspend fun getContextHistory(conversationId: Long, limit: Int = 14): List<MessageEntity> {
        return dao.getRecentMessages(conversationId, limit).reversed()
    }

    suspend fun getMemorySummaryForPrompt(): String {
        val facts = dao.getTopMemoryFacts()
        if (facts.isEmpty()) return ""
        return facts.joinToString("\n") { "- ${it.factKey}: ${it.factValue}" }
    }

    suspend fun saveMemoryFact(key: String, value: String) {
        dao.upsertMemoryFact(MemoryFactEntity(factKey = key.trim(), factValue = value.trim()))
    }

    suspend fun deleteMemoryFact(key: String) = dao.deleteMemoryFact(key)

    suspend fun clearAllMemory() = dao.clearAllMemoryFacts()

    suspend fun deleteConversation(id: Long) = dao.deleteConversation(id)

    suspend fun clearAllHistory() = dao.clearAllConversations()
}
