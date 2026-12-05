package ir.pinbom.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pins")
data class PinEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val description: String,
    val width: Int,
    val height: Int,
    val createdAt: String,
    val imageUrl: String,
    val authorName: String,
    val authorAvatar: String,
)

@Dao
interface PinDao {
    @Query("SELECT * FROM pins ORDER BY createdAt DESC, id DESC LIMIT 300")
    fun observe(): Flow<List<PinEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<PinEntity>)

    @Query("DELETE FROM pins")
    suspend fun clear()

    @Query("DELETE FROM pins WHERE id NOT IN (SELECT id FROM pins ORDER BY createdAt DESC, id DESC LIMIT 300)")
    suspend fun trim()
}

@Entity(tableName = "chat_conversations_cache")
data class ChatConversationCacheEntity(
    @PrimaryKey val id: String,
    val payload: String,
    val cachedAt: Long,
)

@Entity(
    tableName = "chat_messages_cache",
    primaryKeys = ["conversationId", "messageId"],
    indices = [Index(value = ["conversationId", "createdAt"])],
)
data class ChatMessageCacheEntity(
    val conversationId: String,
    val messageId: String,
    val createdAt: String,
    val payload: String,
    val cachedAt: Long,
)

@Dao
interface ChatCacheDao {
    @Query("SELECT payload FROM chat_conversations_cache ORDER BY cachedAt DESC LIMIT 100")
    suspend fun conversations(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversations(items: List<ChatConversationCacheEntity>)

    @Query("DELETE FROM chat_conversations_cache")
    suspend fun clearConversations()

    @Query("SELECT payload FROM chat_messages_cache WHERE conversationId = :conversationId ORDER BY createdAt ASC, messageId ASC")
    suspend fun messages(conversationId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(items: List<ChatMessageCacheEntity>)

    @Query("DELETE FROM chat_messages_cache WHERE conversationId = :conversationId AND messageId = :messageId")
    suspend fun deleteMessage(conversationId: String, messageId: String)

    @Query("DELETE FROM chat_messages_cache WHERE conversationId = :conversationId AND messageId NOT IN (SELECT messageId FROM chat_messages_cache WHERE conversationId = :conversationId ORDER BY createdAt DESC, messageId DESC LIMIT :keep)")
    suspend fun trimMessages(conversationId: String, keep: Int = 500)
}

@Database(
    entities = [PinEntity::class, ChatConversationCacheEntity::class, ChatMessageCacheEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class LocalDb : RoomDatabase() {
    abstract fun pins(): PinDao
    abstract fun chatCache(): ChatCacheDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS chat_conversations_cache (id TEXT NOT NULL, payload TEXT NOT NULL, cachedAt INTEGER NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS chat_messages_cache (conversationId TEXT NOT NULL, messageId TEXT NOT NULL, createdAt TEXT NOT NULL, payload TEXT NOT NULL, cachedAt INTEGER NOT NULL, PRIMARY KEY(conversationId, messageId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_cache_conversationId_createdAt ON chat_messages_cache(conversationId, createdAt)")
            }
        }
    }
}
