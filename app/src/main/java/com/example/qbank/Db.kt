package com.example.qbank

import android.content.Context
import androidx.room.*

fun normalize(s: String): String =
    s.lowercase().replace(Regex("[\\s\\p{Punct}，。！？；：、“”‘’（）【】《》·…—]"), "")

@Entity(tableName = "questions")
data class Question(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val question: String,
    val answer: String,
    val norm: String
)

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions WHERE norm LIKE '%' || :kw || '%' LIMIT 50")
    fun searchLike(kw: String): List<Question>

    @Query("SELECT * FROM questions")
    fun all(): List<Question>

    @Insert
    fun insertAll(list: List<Question>)

    @Query("DELETE FROM questions")
    fun clear()

    @Query("SELECT COUNT(*) FROM questions")
    fun count(): Int
}

@Database(entities = [Question::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun questionDao(): QuestionDao

    companion object {
        fun build(ctx: Context): AppDatabase =
            Room.databaseBuilder(ctx, AppDatabase::class.java, "qbank.db")
                .allowMainThreadQueries()
                .build()
    }
}

class QuestionRepository(private val dao: QuestionDao) {
    @Volatile private var cache: List<Question>? = null

    fun count() = dao.count()

    fun import(list: List<Question>) {
        dao.insertAll(list)
        cache = null
    }

    fun clear() {
        dao.clear()
        cache = null
    }

    fun search(input: String, limit: Int = 5): List<Question> {
        val kw = normalize(input)
        if (kw.length < 2) return emptyList()

        val direct = dao.searchLike(kw)
        if (direct.isNotEmpty()) return direct.take(limit)

        val all = cache ?: dao.all().also { cache = it }
        return all
            .map { it to sim(kw, it.norm) }
            .filter { it.second >= 0.45 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun sim(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val ga = grams(a); val gb = grams(b)
        var inter = 0
        for (g in ga) if (g in gb) inter++
        return 2.0 * inter / (ga.size + gb.size)
    }

    private fun grams(s: String): Set<String> =
        if (s.length < 2) setOf(s)
        else (0 until s.length - 1).map { s.substring(it, it + 2) }.toSet()
}
