package ir.farda
import android.content.Context
import androidx.room.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.time.temporal.ChronoUnit

val days = listOf("شنبه","یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه")
val dots = listOf("🔵","🟢","🟣","🟠")

@Entity data class Lesson(
 @PrimaryKey(autoGenerate = true) val id: Int = 0,
 val name: String, val day: Int, val start: String, val end: String,
 val teacher: String = "", val room: String = "", val note: String = "",
 val color: Int = 0, val active: Boolean = true,
 val parity: Int = 0, val remind: Int = 0)

@Dao interface LessonDao {
 @Query("SELECT * FROM Lesson ORDER BY day, start") fun flow(): Flow<List<Lesson>>
 @Query("SELECT * FROM Lesson ORDER BY day, start") suspend fun all(): List<Lesson>
 @Upsert suspend fun save(l: Lesson)
 @Delete suspend fun delete(l: Lesson)
}
@Database(entities = [Lesson::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
 abstract fun dao(): LessonDao
 companion object {
  @Volatile private var i: Db? = null
  fun get(c: Context) = i ?: synchronized(this) { i ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "farda").build().also { i = it } }
 }
}
val Context.ds by preferencesDataStore("settings")
val TIME = stringPreferencesKey("time")
val PERSIST = booleanPreferencesKey("persist")
val HIDE = booleanPreferencesKey("hide")
val FLIP = booleanPreferencesKey("flip")

fun dayIndex(d: LocalDate) = (d.dayOfWeek.value + 1) % 7
fun oddWeek(d: LocalDate, flip: Boolean) =
 (Math.floorDiv(ChronoUnit.DAYS.between(LocalDate.of(2000, 1, 1), d), 7L) % 2 == 0L) != flip
fun List<Lesson>.on(d: LocalDate, flip: Boolean) = filter {
 it.active && it.day == dayIndex(d) && (it.parity == 0 || (it.parity == 1) == oddWeek(d, flip))
}.sortedBy { it.start }
