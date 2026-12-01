package ru.avtoschool.app.data

import android.content.Context
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.SchoolRecord
import ru.avtoschool.shared.Snapshot
import java.util.concurrent.Callable

internal class LocalSchool(private val db: SchoolDatabase) {
    constructor(context: Context) : this(SchoolDatabase.open(context))

    private val dao = db.schoolDao()

    fun replace(snapshot: Snapshot, source: String) {
        require(snapshot.capturedAt.isNotBlank() && snapshot.tables.keys == Catalog.entries.map { it.table }.toSet())
        fun rows(catalog: Catalog): List<SchoolRecord> {
            val columns = catalog.columns.toSet()
            return snapshot[catalog].onEach { row ->
                require(row.id > 0 && row.version > 0 && row.fields.keys == columns && columns.all { row.fields[it] != null })
            }
        }

        // Convert transport fields before changing the database.
        val categories = rows(Catalog.CATEGORIES).map {
            CategoryEntity(it.id, it.version, it["code"], it["title"], it["hours"].toInt())
        }
        val instructors = rows(Catalog.INSTRUCTORS).map {
            InstructorEntity(it.id, it.version, it["name"], it["phone"], it["certificate"])
        }
        val cars = rows(Catalog.CARS).map {
            CarEntity(it.id, it.version, it["model"], it["plate"], it["transmission"], it["category_id"].toLong())
        }
        val groups = rows(Catalog.GROUPS).map {
            StudyGroupEntity(it.id, it.version, it["title"], it["category_id"].toLong(), it["instructor_id"].toLong(),
                it["start_date"], it["end_date"], it["capacity"].toInt())
        }
        val students = rows(Catalog.STUDENTS).map {
            StudentEntity(it.id, it.version, it["name"], it["phone"], it["group_id"].toLong(),
                it["status"], it["enrolled_on"])
        }
        val lessons = rows(Catalog.LESSONS).map {
            LessonEntity(it.id, it.version, it["student_id"].toLong(), it["instructor_id"].toLong(),
                it["car_id"].toLong(), it["starts_at"], it["duration_minutes"].toInt(), it["status"], it["note"])
        }

        // Delete children first and insert them last; on failure the old snapshot stays intact.
        db.runInTransaction {
            dao.clearLessons()
            dao.clearStudents()
            dao.clearGroups()
            dao.clearCars()
            dao.clearInstructors()
            dao.clearCategories()
            dao.insertCategories(categories)
            dao.insertInstructors(instructors)
            dao.insertCars(cars)
            dao.insertGroups(groups)
            dao.insertStudents(students)
            dao.insertLessons(lessons)
            dao.upsertMeta(SnapshotMeta(capturedAt = snapshot.capturedAt, source = source))
        }
    }

    fun load(source: String): Snapshot? = db.runInTransaction(Callable {
        val meta = dao.meta(source) ?: return@Callable null
        val tables = mapOf(
            Catalog.CATEGORIES.table to dao.categories().map {
                record(it.id, it.version, "code" to it.code, "title" to it.title, "hours" to it.hours)
            },
            Catalog.INSTRUCTORS.table to dao.instructors().map {
                record(it.id, it.version, "name" to it.name, "phone" to it.phone, "certificate" to it.certificate)
            },
            Catalog.CARS.table to dao.cars().map {
                record(it.id, it.version, "model" to it.model, "plate" to it.plate, "transmission" to it.transmission,
                    "category_id" to it.categoryId)
            },
            Catalog.GROUPS.table to dao.groups().map {
                record(it.id, it.version, "title" to it.title, "category_id" to it.categoryId, "instructor_id" to it.instructorId,
                    "start_date" to it.startDate, "end_date" to it.endDate, "capacity" to it.capacity)
            },
            Catalog.STUDENTS.table to dao.students().map {
                record(it.id, it.version, "name" to it.name, "phone" to it.phone, "group_id" to it.groupId,
                    "status" to it.status, "enrolled_on" to it.enrolledOn)
            },
            Catalog.LESSONS.table to dao.lessons().map {
                record(it.id, it.version, "student_id" to it.studentId, "instructor_id" to it.instructorId,
                    "car_id" to it.carId, "starts_at" to it.startsAt, "duration_minutes" to it.durationMinutes,
                    "status" to it.status, "note" to it.note)
            }
        )
        Snapshot(meta.capturedAt, tables)
    })

    private fun record(id: Long, version: Int, vararg fields: Pair<String, Any>): SchoolRecord =
        SchoolRecord(id, version, fields.associate { (name, value) -> name to value.toString() })
}
