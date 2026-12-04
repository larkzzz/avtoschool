package ru.avtoschool.app.data

import android.content.Context
import ru.avtoschool.app.validate
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.Change
import ru.avtoschool.shared.SchoolRecord
import ru.avtoschool.shared.Snapshot
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.Callable

internal class SchoolDataException(message: String) : IllegalArgumentException(message)

internal class LocalSchool(private val db: SchoolDatabase) {
    constructor(context: Context) : this(SchoolDatabase.open(context))

    private val dao = db.schoolDao()

    fun replace(snapshot: Snapshot) {
        require(snapshot.capturedAt.isNotBlank() && snapshot.tables.keys == Catalog.entries.map { it.table }.toSet())
        fun rows(catalog: Catalog): List<SchoolRecord> {
            val columns = catalog.columns.toSet()
            return snapshot[catalog].onEach { row ->
                require(row.id > 0 && row.version > 0 && row.fields.keys == columns && columns.all { row.fields[it] != null })
            }
        }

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

        // Начальное заполнение атомарно: при ошибке старые данные останутся без изменений.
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
            dao.upsertMeta(SnapshotMeta(capturedAt = snapshot.capturedAt, source = SOURCE))
        }
    }

    fun load(): Snapshot? = db.runInTransaction(Callable {
        val meta = dao.meta() ?: return@Callable null
        readSnapshot(meta.capturedAt)
    })

    /** Сохраняет одну запись и возвращает согласованный снимок, прочитанный из Room. */
    fun save(catalog: Catalog, change: Change): Snapshot = db.runInTransaction(Callable {
        val fields = checkedFields(catalog, change)
        when (catalog) {
            Catalog.GROUPS -> saveGroup(change.id, change.version, fields)
            Catalog.STUDENTS -> saveStudent(change.id, change.version, fields)
            Catalog.LESSONS -> saveLesson(change.id, change.version, fields)
            else -> fail("Этот справочник доступен только для просмотра.")
        }
        val capturedAt = Instant.now().toString()
        dao.upsertMeta(SnapshotMeta(capturedAt = capturedAt, source = SOURCE))
        readSnapshot(capturedAt)
    })

    private fun checkedFields(catalog: Catalog, change: Change): Map<String, String> {
        if (!catalog.editable || change.fields.keys != catalog.columns.toSet()) fail("Неверный набор полей формы.")
        val id = change.id
        if (id == null) {
            if (change.version != null) fail("Для новой записи версия не указывается.")
        } else if (id <= 0 || (change.version ?: 0) <= 0) {
            fail("Неверный номер или версия записи.")
        }
        val result = validate(catalog, change.fields)
        if (result.error != null) fail(result.error)
        return result.fields
    }

    private fun saveGroup(id: Long?, version: Int?, fields: Map<String, String>) {
        val current = id?.let { dao.group(it) ?: fail("Группа не найдена. Откройте список заново.") }
        checkVersion(current?.version, version, "Группа уже изменилась. Откройте карточку заново.")
        val title = fields.getValue("title")
        val categoryId = fields.getValue("category_id").toLong()
        val instructorId = fields.getValue("instructor_id").toLong()
        val capacity = fields.getValue("capacity").toInt()
        if (dao.category(categoryId) == null || dao.instructor(instructorId) == null) {
            fail("Выбранные категория или инструктор не найдены.")
        }
        if (current != null && current.categoryId != categoryId) fail("Категорию существующей группы изменить нельзя.")
        if (dao.groupTitleCount(title, current?.id ?: 0) > 0) fail("Группа с таким названием уже существует.")
        if (current != null && dao.studentsInGroup(current.id) > capacity) {
            fail("В группе уже больше учеников, чем указано мест.")
        }
        val row = StudyGroupEntity(
            id = current?.id ?: 0,
            version = (current?.version ?: 0) + 1,
            title = title,
            categoryId = categoryId,
            instructorId = instructorId,
            startDate = fields.getValue("start_date"),
            endDate = fields.getValue("end_date"),
            capacity = capacity
        )
        if (current == null) dao.insertGroup(row) else dao.updateGroup(row)
    }

    private fun saveStudent(id: Long?, version: Int?, fields: Map<String, String>) {
        val current = id?.let { dao.student(it) ?: fail("Ученик не найден. Откройте список заново.") }
        checkVersion(current?.version, version, "Карточка ученика уже изменилась. Откройте её заново.")
        val groupId = fields.getValue("group_id").toLong()
        val group = dao.group(groupId) ?: fail("Выбранная группа не найдена.")
        val phone = fields.getValue("phone")
        if (dao.studentPhoneCount(phone, current?.id ?: 0) > 0) fail("Ученик с таким телефоном уже существует.")
        if (current == null || current.groupId != groupId) {
            if (current != null && dao.lessonsOfStudent(current.id) > 0) {
                fail("Ученик с занятиями не может быть переведён в другую группу.")
            }
            if (dao.studentsInGroup(groupId) >= group.capacity) fail("В выбранной группе нет свободных мест.")
        }
        val row = StudentEntity(
            id = current?.id ?: 0,
            version = (current?.version ?: 0) + 1,
            name = fields.getValue("name"),
            phone = phone,
            groupId = groupId,
            status = fields.getValue("status"),
            enrolledOn = fields.getValue("enrolled_on")
        )
        if (current == null) dao.insertStudent(row) else dao.updateStudent(row)
    }

    private fun saveLesson(id: Long?, version: Int?, fields: Map<String, String>) {
        val current = id?.let { dao.lesson(it) ?: fail("Занятие не найдено. Откройте список заново.") }
        checkVersion(current?.version, version, "Занятие уже изменилось. Откройте карточку заново.")
        if (current != null && current.status != "PLANNED") {
            fail("Проведённое или отменённое занятие уже нельзя изменить.")
        }
        val status = fields.getValue("status")
        if (current == null && status != "PLANNED") fail("Новое занятие должно быть запланировано.")
        val studentId = fields.getValue("student_id").toLong()
        val instructorId = fields.getValue("instructor_id").toLong()
        val carId = fields.getValue("car_id").toLong()
        val student = dao.student(studentId) ?: fail("Выбранный ученик не найден.")
        val group = dao.group(student.groupId) ?: fail("Группа выбранного ученика не найдена.")
        val car = dao.car(carId) ?: fail("Выбранный автомобиль не найден.")
        if (dao.instructor(instructorId) == null) fail("Выбранный инструктор не найден.")
        if (group.categoryId != car.categoryId) {
            fail("Категория автомобиля не совпадает с категорией группы ученика.")
        }
        val startsAt = LocalDateTime.parse(fields.getValue("starts_at"))
        val duration = fields.getValue("duration_minutes").toInt()
        if (status != "CANCELED") {
            val endsAt = startsAt.plusMinutes(duration.toLong())
            val conflict = dao.lessons().any { other ->
                if (other.id == current?.id || other.status == "CANCELED") return@any false
                val otherStart = LocalDateTime.parse(other.startsAt)
                val otherEnd = otherStart.plusMinutes(other.durationMinutes.toLong())
                val sameResource = other.studentId == studentId || other.instructorId == instructorId || other.carId == carId
                sameResource && startsAt < otherEnd && otherStart < endsAt
            }
            if (conflict) fail("В это время ученик, инструктор или автомобиль уже занят.")
        }
        val row = LessonEntity(
            id = current?.id ?: 0,
            version = (current?.version ?: 0) + 1,
            studentId = studentId,
            instructorId = instructorId,
            carId = carId,
            startsAt = fields.getValue("starts_at"),
            durationMinutes = duration,
            status = status,
            note = fields.getValue("note")
        )
        if (current == null) dao.insertLesson(row) else dao.updateLesson(row)
    }

    private fun checkVersion(current: Int?, supplied: Int?, message: String) {
        if (current != null && current != supplied) fail(message)
    }

    private fun readSnapshot(capturedAt: String): Snapshot {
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
        return Snapshot(capturedAt, tables)
    }

    private fun record(id: Long, version: Int, vararg fields: Pair<String, Any>): SchoolRecord =
        SchoolRecord(id, version, fields.associate { (name, value) -> name to value.toString() })

    private fun fail(message: String): Nothing = throw SchoolDataException(message)

    private companion object {
        const val SOURCE = "room"
    }
}
