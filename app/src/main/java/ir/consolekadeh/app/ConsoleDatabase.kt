package ir.consolekadeh.app

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val system: String,
    val extension: String,
    @ColumnInfo(defaultValue = "''") val discUris: String = "",
    val coverUri: String? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0") val manualSystem: Boolean = false,
    val customName: String? = null,
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "''") val collection: String = "",
    @ColumnInfo(defaultValue = "'NONE'") val status: String = "NONE",
    @ColumnInfo(defaultValue = "0") val rating: Int = 0,
    @ColumnInfo(defaultValue = "0") val playTimeMinutes: Long = 0L,
    val lastPlayedAt: Long? = null
)

fun mergeBackupLibrary(existing: List<GameEntity>, imported: List<GameEntity>): List<GameEntity> {
    val merged = linkedMapOf<String, GameEntity>()
    existing.forEach { merged[it.uri] = it }
    imported.forEach { merged.putIfAbsent(it.uri, it) }
    return merged.values.toList()
}

@Entity(tableName = "game_launches", indices = [Index(value = ["gameUri"])])
data class GameLaunchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameUri: String,
    val launchedAt: Long
)

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<GameEntity>

    @Insert
    suspend fun insertLaunch(launch: GameLaunchEntity)

    @Query("SELECT * FROM game_launches ORDER BY launchedAt DESC")
    suspend fun getLaunchHistory(): List<GameLaunchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(games: List<GameEntity>)

    @Query("DELETE FROM games WHERE uri = :gameUri")
    suspend fun deleteGame(gameUri: String)

    @Query("DELETE FROM games")
    suspend fun deleteAll()

    @Query("UPDATE games SET coverUri = :coverUri WHERE uri = :gameUri")
    suspend fun updateCover(gameUri: String, coverUri: String?)

    @Query("UPDATE games SET favorite = :favorite WHERE uri = :gameUri")
    suspend fun updateFavorite(gameUri: String, favorite: Boolean)

    @Query("UPDATE games SET system = :system, manualSystem = 1 WHERE uri = :gameUri")
    suspend fun updateSystem(gameUri: String, system: String)

    @Query("UPDATE games SET system = :system, manualSystem = 1 WHERE uri IN (:gameUris)")
    suspend fun updateSystems(gameUris: List<String>, system: String)

    @Query("UPDATE games SET customName = :customName WHERE uri = :gameUri")
    suspend fun updateCustomName(gameUri: String, customName: String?)

    @Query("UPDATE games SET notes = :notes WHERE uri = :gameUri")
    suspend fun updateNotes(gameUri: String, notes: String)

    @Query("UPDATE games SET collection = :collection WHERE uri = :gameUri")
    suspend fun updateCollection(gameUri: String, collection: String)

    @Query("UPDATE games SET status = :status WHERE uri = :gameUri")
    suspend fun updateGameStatus(gameUri: String, status: String)

    @Query("UPDATE games SET rating = :rating WHERE uri = :gameUri")
    suspend fun updateRating(gameUri: String, rating: Int)

    @Query("UPDATE games SET playTimeMinutes = :minutes WHERE uri = :gameUri")
    suspend fun updatePlayTime(gameUri: String, minutes: Long)

    @Query("UPDATE games SET lastPlayedAt = :timestamp WHERE uri = :gameUri")
    suspend fun updateLastPlayed(gameUri: String, timestamp: Long)

    @Transaction
    suspend fun replaceLibrary(games: List<GameEntity>) {
        deleteAll()
        replaceAll(games)
    }
}

@Database(entities = [GameEntity::class, GameLaunchEntity::class], version = 11, exportSchema = false)
abstract class ConsoleDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS game_launches (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, gameUri TEXT NOT NULL, launchedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_game_launches_gameUri ON game_launches(gameUri)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN rating INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE games ADD COLUMN playTimeMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE games ADD COLUMN lastPlayedAt INTEGER")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN status TEXT NOT NULL DEFAULT 'NONE'")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN collection TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN customName TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN manualSystem INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN coverUri TEXT")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN discUris TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
