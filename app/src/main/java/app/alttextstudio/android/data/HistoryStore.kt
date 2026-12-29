package app.alttextstudio.android.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history_items")
data class HistoryEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val describeText: String,
    val longDescription: String?,
    val isLikelyDecorative: Boolean,
    val detectedSubjectsJson: String,
    val composerKind: String,
    val lengthPreset: String,
    val confidence: String,
    val thumbnailJpeg: ByteArray?,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_items ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM history_items WHERE id = :id)")
    fun observeExists(id: String): Flow<Boolean>

    @Query("SELECT * FROM history_items ORDER BY createdAt DESC")
    suspend fun getAll(): List<HistoryEntity>

    @Insert
    suspend fun insert(item: HistoryEntity)

    @Query("DELETE FROM history_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM history_items")
    suspend fun clear()
}

@Database(entities = [HistoryEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "alt_text_intelligence.db",
                ).build().also { instance = it }
            }
    }
}
