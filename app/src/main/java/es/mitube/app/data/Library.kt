package es.mitube.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.PrimaryKey
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Clave estable de un vídeo:
 *  - YouTube: "yt:<videoId>" (así la misma Video aparece una sola vez aunque cambie la URL).
 *  - Resto: la propia URL.
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val mediaKey: String,
    val url: String,
    val addedAt: Long
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val mediaKey: String,
    val url: String,
    val watchedAt: Long
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT COUNT(*) FROM favorites WHERE mediaKey = :key")
    suspend fun count(key: String): Int

    @Upsert
    suspend fun upsert(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaKey = :key")
    suspend fun delete(key: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Upsert
    suspend fun upsert(entity: HistoryEntity)

    @Query("DELETE FROM history WHERE mediaKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query(
        "DELETE FROM history WHERE mediaKey NOT IN " +
            "(SELECT mediaKey FROM history ORDER BY watchedAt DESC LIMIT :keep)"
    )
    suspend fun trim(keep: Int)
}

@Database(
    entities = [FavoriteEntity::class, HistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MiTubeDatabase : RoomDatabase() {

    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao

    companion object {
        fun create(context: Context): MiTubeDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                MiTubeDatabase::class.java,
                "mitube.db"
            ).build()
    }
}

/** Punto único de acceso a favoritos e historial. */
class LibraryRepository(private val db: MiTubeDatabase) {

    private val favoriteDao = db.favoriteDao()
    private val historyDao = db.historyDao()

    val favorites: Flow<List<FavoriteEntity>> = favoriteDao.observeAll()
    val history: Flow<List<HistoryEntity>> = historyDao.observeAll()

    /** Devuelve true si tras la llamada el vídeo queda guardado. */
    suspend fun toggleFavorite(key: String, url: String): Boolean {
        return if (favoriteDao.count(key) > 0) {
            favoriteDao.delete(key)
            false
        } else {
            favoriteDao.upsert(FavoriteEntity(key, url, System.currentTimeMillis()))
            true
        }
    }

    suspend fun removeFavorite(key: String) = favoriteDao.delete(key)

    /** Un vídeo aparece una sola vez: reproducirlo de nuevo lo sube al principio. */
    suspend fun recordPlay(key: String, url: String) {
        historyDao.upsert(HistoryEntity(key, url, System.currentTimeMillis()))
        historyDao.trim(MAX_HISTORY)
    }

    suspend fun removeHistory(key: String) = historyDao.delete(key)

    suspend fun clearHistory() = historyDao.clear()

    companion object {
        const val MAX_HISTORY = 500
    }
}
