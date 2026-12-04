package ru.avtoschool.app.data

import android.content.Context
import android.content.res.AssetManager
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.avtoschool.app.validate
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.Change
import ru.avtoschool.shared.SchoolRecord
import ru.avtoschool.shared.Snapshot
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.Callable

internal class SchoolDataException(message: String) : IllegalArgumentException(message)

/** Единственная точка доступа ViewModel к локальным данным и правилам их изменения. */
internal class SchoolRepository private constructor(
    private val db: SchoolDatabase,
    private val assets: AssetManager?,
    private val ioDispatcher: CoroutineDispatcher
) {
    constructor(context: Context) : this(SchoolDatabase.open(context), context.applicationContext.assets, Dispatchers.IO)
    constructor(db: SchoolDatabase) : this(db, null, Dispatchers.IO)

    private val dao = db.schoolDao()
    private val gson = Gson()

    suspend fun loadOrInstallDemo(): Snapshot = withContext(ioDispatcher) {
        loadBlocking() ?: run {
            val input = checkNotNull(assets).open("demo.json")
            val demo = input.bufferedReader(Charsets.UTF_8).use { gson.fromJson(it, Snapshot::class.java) }
            replaceBlocking(demo)
            checkNotNull(loadBlocking())
        }
    }

    suspend fun load(): Snapshot? = withContext(ioDispatcher) { loadBlocking() }

    suspend fun replace(snapshot: Snapshot) = withContext(ioDispatcher) { replaceBlocking(snapshot) }

    /** Сохраняет одну запись и возвращает согласованный снимок, прочитанный из Room. */
    suspend fun save(catalog: Catalog, change: Change): Snapshot = withContext(ioDispatcher) {
        saveBlocking(catalog, change)
    }

    private fun replaceBlocking(snapshot: Snapshot) {
        require(snapshot.capturedAt.isNotBlank() && snapshot.tables.keys == Catalog.entries.map { it.table }.toSet())
        fun rows(catalog: Catalog): List<SchoolRecord> {
            val columns = catalog.columns.toSet()
            return snapshot[catalog].onEach { row ->
                require(row.id > 0 && row.version > 0 && row.fields.keys == columns && columns.all { row.fields[it] != null })
            }
        }

        val categories = rows(Catalog.CATEGORIES).map { CategoryEntity.fromRecord(it) }
        val instructors = rows(Catalog.INSTRUCTORS).map { InstructorEntity.fromRecord(it) }
        val cars = rows(Catalog.CARS).map { CarEntity.fromRecord(it) }
        val groups = rows(Catalog.GROUPS).map { StudyGroupEntity.fromRecord(it) }
        val students = rows(Catalog.STUDENTS).map { StudentEntity.fromRecord(it) }
        val lessons = rows(Catalog.LESSONS).map { LessonEntity.fromRecord(it) }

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

    private fun loadBlocking(): Snapshot? = db.runInTransaction(Callable {
        val meta = dao.meta() ?: return@Callable null
        readSnapshot(meta.capturedAt)
    })

    private fun saveBlocking(catalog: Catalog, change: Change): Snapshot = db.runInTransaction(Callable {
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
            Catalog.CATEGORIES.table to dao.categories().map { it.toRecord() },
            Catalog.INSTRUCTORS.table to dao.instructors().map { it.toRecord() },
            Catalog.CARS.table to dao.cars().map { it.toRecord() },
            Catalog.GROUPS.table to dao.groups().map { it.toRecord() },
            Catalog.STUDENTS.table to dao.students().map { it.toRecord() },
            Catalog.LESSONS.table to dao.lessons().map { it.toRecord() }
        )
        return Snapshot(capturedAt, tables)
    }

    private fun fail(message: String): Nothing = throw SchoolDataException(message)

    private companion object {
        const val SOURCE = "room"
    }
}
