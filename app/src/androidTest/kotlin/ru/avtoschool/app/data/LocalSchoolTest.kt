package ru.avtoschool.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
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
class LocalSchoolTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val demo = context.assets.open("demo.json").bufferedReader().use {
        Gson().fromJson(it, Snapshot::class.java)
    }

    @Test fun snapshotPersistsAcrossReopen() {
        withDatabaseName { name ->
            SchoolDatabase.builder(context, name).build().withLocal { local ->
                assertNull(local.load())
                local.replace(demo)
            }
            SchoolDatabase.builder(context, name).build().withLocal { local ->
                assertEquals(demo, local.load())
            }
        }
    }

    @Test fun roomCreatesAndUpdatesRelatedRecords() {
        inMemory { local ->
            local.replace(demo)
            val withGroup = local.save(Catalog.GROUPS, Change(fields = mapOf(
                "title" to "Б-26/03", "category_id" to "1", "instructor_id" to "2",
                "start_date" to "2026-12-01", "end_date" to "2027-03-01", "capacity" to "15"
            )))
            val group = withGroup[Catalog.GROUPS].single { it["title"] == "Б-26/03" }
            assertTrue(group.id > demo[Catalog.GROUPS].maxOf { it.id })

            val withStudent = local.save(Catalog.STUDENTS, Change(fields = mapOf(
                "name" to "Тестовый Ученик", "phone" to "+79990000301", "group_id" to group.id.toString(),
                "status" to "STUDYING", "enrolled_on" to "2026-12-01"
            )))
            val student = withStudent[Catalog.STUDENTS].single { it["phone"] == "+79990000301" }
            assertEquals(group.id.toString(), student["group_id"])

            val renamed = local.save(Catalog.STUDENTS, Change(student.id, student.version,
                student.fields + ("name" to "Обновлённый Ученик")))
            val updated = renamed.find(Catalog.STUDENTS, student.id.toString())
            assertNotNull(updated)
            assertEquals(student.version + 1, updated!!.version)
            assertEquals("Обновлённый Ученик", updated["name"])
            assertEquals(13, renamed[Catalog.STUDENTS].size)
        }
    }

    @Test fun roomRejectsDuplicatePhoneAndLessonConflict() {
        inMemory { local ->
            local.replace(demo)
            val original = demo[Catalog.STUDENTS].first()
            assertThrows(SchoolDataException::class.java) {
                local.save(Catalog.STUDENTS, Change(fields = original.fields + ("name" to "Другой Ученик")))
            }
            assertThrows(SchoolDataException::class.java) {
                local.save(Catalog.LESSONS, Change(fields = mapOf(
                    "student_id" to "1", "instructor_id" to "2", "car_id" to "2",
                    "starts_at" to "2026-11-24T10:30", "duration_minutes" to "60",
                    "status" to "PLANNED", "note" to ""
                )))
            }
            assertEquals(demo[Catalog.STUDENTS], local.load()!![Catalog.STUDENTS])
            assertEquals(demo[Catalog.LESSONS], local.load()!![Catalog.LESSONS])
        }
    }

    @Test fun completedLessonCannotBeEdited() {
        inMemory { local ->
            local.replace(demo)
            val lesson = demo[Catalog.LESSONS].first { it["status"] == "DONE" }
            assertThrows(SchoolDataException::class.java) {
                local.save(Catalog.LESSONS, Change(lesson.id, lesson.version, lesson.fields + ("note" to "Новая правка")))
            }
            assertEquals(lesson, local.load()!!.find(Catalog.LESSONS, lesson.id.toString()))
        }
    }

    @Test fun missingForeignKeyRollsBackEntireSnapshot() {
        inMemory { local ->
            local.replace(demo)
            val invalidLesson = demo[Catalog.LESSONS].first().let { lesson ->
                lesson.copy(fields = lesson.fields + ("student_id" to Long.MAX_VALUE.toString()))
            }
            val invalidSnapshot = Snapshot("invalid", demo.tables + (Catalog.LESSONS.table to listOf(invalidLesson)))
            assertThrows(SQLiteConstraintException::class.java) { local.replace(invalidSnapshot) }
            assertEquals(demo, local.load())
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
            SchoolDatabase.builder(context, name).build().withLocal { local ->
                assertEquals(demo, local.load())
            }
        }
    }

    private fun inMemory(test: (LocalSchool) -> Unit) {
        Room.inMemoryDatabaseBuilder(context, SchoolDatabase::class.java).build().withLocal(test)
    }

    private fun SchoolDatabase.withLocal(test: (LocalSchool) -> Unit) {
        try {
            test(LocalSchool(this))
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
