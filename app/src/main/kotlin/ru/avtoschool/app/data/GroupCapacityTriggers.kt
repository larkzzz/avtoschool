package ru.avtoschool.app.data

import androidx.sqlite.db.SupportSQLiteDatabase

/** Установка на новой базе и при переходе с версии 3 выполняет один и тот же SQL. */
internal fun installGroupCapacityTriggers(db: SupportSQLiteDatabase) {
    db.execSQL("""
        CREATE TRIGGER check_enrollment_capacity
        BEFORE INSERT ON students
        WHEN (SELECT COUNT(*) FROM students WHERE group_id = NEW.group_id)
             >= (SELECT capacity FROM study_groups WHERE id = NEW.group_id)
        BEGIN
            SELECT RAISE(ABORT, 'В выбранной группе нет свободных мест.');
        END
    """.trimIndent())

    db.execSQL("""
        CREATE TRIGGER check_transfer_capacity
        BEFORE UPDATE OF group_id ON students
        WHEN NEW.group_id <> OLD.group_id
             AND (SELECT COUNT(*) FROM students WHERE group_id = NEW.group_id)
                 >= (SELECT capacity FROM study_groups WHERE id = NEW.group_id)
        BEGIN
            SELECT RAISE(ABORT, 'В выбранной группе нет свободных мест.');
        END
    """.trimIndent())

    db.execSQL("""
        CREATE TRIGGER check_group_capacity
        BEFORE UPDATE OF capacity ON study_groups
        WHEN NEW.capacity < (SELECT COUNT(*) FROM students WHERE group_id = OLD.id)
        BEGIN
            SELECT RAISE(ABORT, 'В группе уже больше учеников, чем указано мест.');
        END
    """.trimIndent())
}
