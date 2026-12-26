package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import android.content.Context
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notification_logs")
data class NotificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val source: String,
    val channelId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    val targetUrl: String? = null
)

@Dao
interface NotificationLogDao {
    @Query("SELECT * FROM notification_logs ORDER BY created_at DESC LIMIT 30")
    fun observeRecent(): Flow<List<NotificationLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: NotificationLogEntity)

    @Query("DELETE FROM notification_logs")
    suspend fun clearAll()

    @Query("DELETE FROM notification_logs WHERE id NOT IN (SELECT id FROM notification_logs ORDER BY created_at DESC LIMIT 50)")
    suspend fun trimOldEntries()
}

@Database(
    entities = [NotificationLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SmartBotDatabase : RoomDatabase() {
    abstract fun notificationLogDao(): NotificationLogDao

    companion object {
        @Volatile
        private var instance: SmartBotDatabase? = null

        fun getInstance(context: Context): SmartBotDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmartBotDatabase::class.java,
                    "smartbot_ai.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
