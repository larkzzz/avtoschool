package ru.avtoschool.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal object SchoolMigration1To2 : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) = recreateTables(db, autoGenerateIds = false)
}

internal object SchoolMigration2To3 : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) = recreateTables(db, autoGenerateIds = true)
}

internal object SchoolMigration3To4 : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) = installGroupCapacityTriggers(db)
}

/** Пересоздание в порядке зависимостей сохраняет строки и работает при включённых внешних ключах. */
private fun recreateTables(db: SupportSQLiteDatabase, autoGenerateIds: Boolean) {
    val tables = listOf("categories", "instructors", "cars", "study_groups", "students", "lessons", "snapshot_meta")
    tables.forEach { db.execSQL("CREATE TEMP TABLE old_$it AS SELECT * FROM $it") }
    tables.asReversed().forEach { db.execSQL("DROP TABLE $it") }
    val generatedKey = if (autoGenerateIds) "INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL" else "INTEGER NOT NULL PRIMARY KEY"
    db.execSQL("CREATE TABLE categories(id INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL, code TEXT NOT NULL, title TEXT NOT NULL, hours INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE instructors(id INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, certificate TEXT NOT NULL)")
    db.execSQL("CREATE TABLE cars(id INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL, model TEXT NOT NULL, plate TEXT NOT NULL, transmission TEXT NOT NULL, category_id INTEGER NOT NULL REFERENCES categories(id))")
    db.execSQL("CREATE TABLE study_groups(id $generatedKey, version INTEGER NOT NULL, title TEXT NOT NULL, category_id INTEGER NOT NULL REFERENCES categories(id), instructor_id INTEGER NOT NULL REFERENCES instructors(id), start_date TEXT NOT NULL, end_date TEXT NOT NULL, capacity INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE students(id $generatedKey, version INTEGER NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, group_id INTEGER NOT NULL REFERENCES study_groups(id), status TEXT NOT NULL, enrolled_on TEXT NOT NULL)")
    db.execSQL("CREATE TABLE lessons(id $generatedKey, version INTEGER NOT NULL, student_id INTEGER NOT NULL REFERENCES students(id), instructor_id INTEGER NOT NULL REFERENCES instructors(id), car_id INTEGER NOT NULL REFERENCES cars(id), starts_at TEXT NOT NULL, duration_minutes INTEGER NOT NULL, status TEXT NOT NULL, note TEXT NOT NULL)")
    db.execSQL("CREATE TABLE snapshot_meta(id INTEGER NOT NULL PRIMARY KEY, captured_at TEXT NOT NULL, source TEXT NOT NULL)")
    tables.forEach {
        db.execSQL("INSERT INTO $it SELECT * FROM temp.old_$it")
        db.execSQL("DROP TABLE temp.old_$it")
    }
    db.execSQL("CREATE INDEX local_cars_category ON cars(category_id)")
    db.execSQL("CREATE INDEX local_groups_category ON study_groups(category_id)")
    db.execSQL("CREATE INDEX local_groups_instructor ON study_groups(instructor_id)")
    db.execSQL("CREATE INDEX local_students_group ON students(group_id)")
    db.execSQL("CREATE INDEX local_lessons_student ON lessons(student_id)")
    db.execSQL("CREATE INDEX local_lessons_instructor ON lessons(instructor_id)")
    db.execSQL("CREATE INDEX local_lessons_car ON lessons(car_id)")
}
