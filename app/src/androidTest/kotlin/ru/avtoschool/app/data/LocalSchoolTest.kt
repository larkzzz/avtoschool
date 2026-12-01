package ru.avtoschool.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.Snapshot
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocalSchoolTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val demo = context.assets.open("demo.json").bufferedReader().use {
        Gson().fromJson(it, Snapshot::class.java)
    }

    @Test fun snapshotPersistsAcrossReopenAndIsScopedToItsSource() {
        withDatabaseName { name ->
            SchoolDatabase.builder(context, name).build().withLocal { local ->
                assertNull(local.load("demo"))
                local.replace(demo, "demo")
            }
            SchoolDatabase.builder(context, name).build().withLocal { local ->
                assertEquals(demo, local.load("demo"))
                assertNull(local.load("server"))
                local.replace(demo.copy(capturedAt = "new"), "server")
                assertEquals(demo.copy(capturedAt = "new"), local.load("server"))
                assertNull(local.load("demo"))
            }
        }
    }

    @Test fun missingForeignKeyRollsBackEntireSnapshot() {
        Room.inMemoryDatabaseBuilder(context, SchoolDatabase::class.java).build().withLocal { local ->
            local.replace(demo, "demo")
            val invalidLesson = demo[Catalog.LESSONS].first().let { lesson ->
                lesson.copy(fields = lesson.fields + ("student_id" to Long.MAX_VALUE.toString()))
            }
            val invalidSnapshot = Snapshot("invalid", demo.tables + (Catalog.LESSONS.table to listOf(invalidLesson)))
            assertThrows(SQLiteConstraintException::class.java) { local.replace(invalidSnapshot, "server") }
            assertEquals(demo, local.load("demo"))
            assertNull(local.load("server"))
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
                assertEquals(demo, local.load("server"))
                assertNull(local.load("demo"))
            }
        }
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
