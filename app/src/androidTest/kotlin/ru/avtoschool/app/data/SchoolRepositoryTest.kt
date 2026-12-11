package ru.avtoschool.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.Change
import ru.avtoschool.shared.Snapshot
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SchoolRepositoryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val demo = context.assets.open("demo.json").bufferedReader().use {
        Gson().fromJson(it, Snapshot::class.java)
    }

    @Test fun snapshotPersistsAcrossReopen() {
        withDatabaseName { name ->
            SchoolDatabase.builder(context, name).build().withRepository { repository ->
                assertNull(await { repository.load() })
                await { repository.replace(demo) }
            }
            SchoolDatabase.builder(context, name).build().withRepository { repository ->
                assertEquals(demo, await { repository.load() })
            }
        }
    }

    @Test fun roomCreatesAndUpdatesRelatedRecords() {
        inMemory { repository ->
            await { repository.replace(demo) }
            val withGroup = await {
                repository.save(Catalog.GROUPS, Change(fields = mapOf(
                    "title" to "Б-26/03", "category_id" to "1", "instructor_id" to "2",
                    "start_date" to "2026-12-01", "end_date" to "2027-03-01", "capacity" to "15"
                )))
            }
            val group = withGroup[Catalog.GROUPS].single { it["title"] == "Б-26/03" }
            assertTrue(group.id > demo[Catalog.GROUPS].maxOf { it.id })

            val withStudent = await {
                repository.save(Catalog.STUDENTS, Change(fields = mapOf(
                    "name" to "Тестовый Ученик", "phone" to "+79990000301", "group_id" to group.id.toString(),
                    "status" to "STUDYING", "enrolled_on" to "2026-12-01"
                )))
            }
            val student = withStudent[Catalog.STUDENTS].single { it["phone"] == "+79990000301" }
            assertEquals(group.id.toString(), student["group_id"])

            val renamed = await {
                repository.save(Catalog.STUDENTS, Change(student.id, student.version,
                    student.fields + ("name" to "Обновлённый Ученик")))
            }
            val updated = renamed.find(Catalog.STUDENTS, student.id.toString())
            assertNotNull(updated)
            assertEquals(student.version + 1, updated!!.version)
            assertEquals("Обновлённый Ученик", updated["name"])
            assertEquals(13, renamed[Catalog.STUDENTS].size)
        }
    }

    @Test fun roomRejectsDuplicatePhoneAndLessonConflict() {
        inMemory { repository ->
            await { repository.replace(demo) }
            val original = demo[Catalog.STUDENTS].first()
            assertThrows(SchoolDataException::class.java) {
                await { repository.save(Catalog.STUDENTS, Change(fields = original.fields + ("name" to "Другой Ученик"))) }
            }
            assertThrows(SchoolDataException::class.java) {
                await {
                    repository.save(Catalog.LESSONS, Change(fields = mapOf(
                        "student_id" to "1", "instructor_id" to "2", "car_id" to "2",
                        "starts_at" to "2026-11-24T10:30", "duration_minutes" to "60",
                        "status" to "PLANNED", "note" to ""
                    )))
                }
            }
            assertEquals(demo[Catalog.STUDENTS], await { repository.load() }!![Catalog.STUDENTS])
            assertEquals(demo[Catalog.LESSONS], await { repository.load() }!![Catalog.LESSONS])
        }
    }

    @Test fun completedLessonCannotBeEdited() {
        inMemory { repository ->
            await { repository.replace(demo) }
            val lesson = demo[Catalog.LESSONS].first { it["status"] == "DONE" }
            assertThrows(SchoolDataException::class.java) {
                await {
                    repository.save(Catalog.LESSONS,
                        Change(lesson.id, lesson.version, lesson.fields + ("note" to "Новая правка")))
                }
            }
            assertEquals(lesson, await { repository.load() }!!.find(Catalog.LESSONS, lesson.id.toString()))
        }
    }

    @Test fun missingForeignKeyRollsBackEntireSnapshot() {
        inMemory { repository ->
            await { repository.replace(demo) }
            val invalidLesson = demo[Catalog.LESSONS].first().let { lesson ->
                lesson.copy(fields = lesson.fields + ("student_id" to Long.MAX_VALUE.toString()))
            }
            val invalidSnapshot = Snapshot("invalid", demo.tables + (Catalog.LESSONS.table to listOf(invalidLesson)))
            assertThrows(SQLiteConstraintException::class.java) { await { repository.replace(invalidSnapshot) } }
            assertEquals(demo, await { repository.load() })
        }
    }

    @Test fun migrationPreservesExistingSnapshotAndMetadata() {
        withDatabaseName { name ->
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                instrumentation.context.assets.open("school-v1.sql").bufferedReader().useLines { lines ->
                    lines.filter(String::isNotBlank).forEach(db::execSQL)
                }
                for (catalog in Catalog.entries) {
                    for (row in demo[catalog]) {
                        db.insertOrThrow(catalog.table, null, ContentValues().apply {
                            put("id", row.id)
                            put("version", row.version)
                            row.fields.forEach { (key, value) -> put(key, value) }
                        })
                    }
                }
                db.execSQL("INSERT INTO snapshot_meta VALUES (1, ?, ?)", arrayOf(demo.capturedAt, "server"))
                db.version = 1
            }
            val db = SchoolDatabase.builder(context, name).build()
            db.withRepository { repository ->
                assertEquals(demo, await { repository.load() })
                checkCapacityTriggers(db)
            }
        }
    }

    @Test fun newDatabaseEnforcesCapacityOnDirectWrites() {
        withDatabaseName { name ->
            val db = SchoolDatabase.builder(context, name).build()
            db.withRepository { repository ->
                await { repository.replace(demo) }
                checkCapacityTriggers(db)
            }
        }
    }

    private fun checkCapacityTriggers(db: SchoolDatabase) {
        val sql = db.openHelper.writableDatabase
        val dao = db.schoolDao()
        val student = requireNotNull(dao.student(1))
        val group = student.groupId
        val occupied = dao.studentsInGroup(group)
        sql.execSQL("UPDATE study_groups SET capacity = ? WHERE id = ?", arrayOf<Any>(occupied, group))
        val newcomer = student.copy(id = 0, phone = "+79990000999")
        assertThrows(SQLiteConstraintException::class.java) { dao.insertStudent(newcomer) }
        val other = dao.students().first { it.groupId != group }
        assertThrows(SQLiteConstraintException::class.java) { dao.updateStudent(other.copy(groupId = group)) }
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("UPDATE study_groups SET capacity = ? WHERE id = ?", arrayOf<Any>(occupied - 1, group))
        }
        dao.updateStudent(student.copy(name = "Новое имя"))
        assertEquals("Новое имя", dao.student(student.id)?.name)
        assertEquals(other.groupId, dao.student(other.id)?.groupId)
        assertEquals(occupied, dao.group(group)?.capacity)
        assertEquals(occupied, dao.studentsInGroup(group))
        sql.execSQL("UPDATE study_groups SET capacity = ? WHERE id = ?", arrayOf<Any>(occupied + 1, group))
        dao.updateStudent(other.copy(groupId = group))
        assertEquals(occupied + 1, dao.studentsInGroup(group))
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking { block() }

    private fun inMemory(test: (SchoolRepository) -> Unit) {
        Room.inMemoryDatabaseBuilder(context, SchoolDatabase::class.java)
            .addCallback(SchoolDatabase.capacityTriggerCallback).build().withRepository(test)
    }

    private fun SchoolDatabase.withRepository(test: (SchoolRepository) -> Unit) {
        try {
            test(SchoolRepository(this))
        } finally {
            close()
        }
    }

    private fun withDatabaseName(test: (String) -> Unit) {
        val name = "room-test-${UUID.randomUUID()}.db"
        try {
            test(name)
        } finally {
            context.deleteDatabase(name)
        }
    }
}
