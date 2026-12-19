package ir.consolekadeh.app

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val system: String,
    val extension: String
)

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<GameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(games: List<GameEntity>)

    @Query("DELETE FROM games")
    suspend fun deleteAll()
}

@Database(entities = [GameEntity::class], version = 1, exportSchema = false)
abstract class ConsoleDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
}
