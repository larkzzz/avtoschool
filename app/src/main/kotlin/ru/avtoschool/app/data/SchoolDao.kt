package ru.avtoschool.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert

@Dao
internal interface SchoolDao {
    @Query("SELECT * FROM categories ORDER BY id") fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM instructors ORDER BY id") fun instructors(): List<InstructorEntity>
    @Query("SELECT * FROM cars ORDER BY id") fun cars(): List<CarEntity>
    @Query("SELECT * FROM study_groups ORDER BY id") fun groups(): List<StudyGroupEntity>
    @Query("SELECT * FROM students ORDER BY id") fun students(): List<StudentEntity>
    @Query("SELECT * FROM lessons ORDER BY id") fun lessons(): List<LessonEntity>
    @Query("SELECT * FROM snapshot_meta WHERE id = 1 AND source = :source") fun meta(source: String): SnapshotMeta?

    @Insert fun insertCategories(rows: List<CategoryEntity>)
    @Insert fun insertInstructors(rows: List<InstructorEntity>)
    @Insert fun insertCars(rows: List<CarEntity>)
    @Insert fun insertGroups(rows: List<StudyGroupEntity>)
    @Insert fun insertStudents(rows: List<StudentEntity>)
    @Insert fun insertLessons(rows: List<LessonEntity>)
    @Upsert fun upsertMeta(meta: SnapshotMeta)

    @Query("DELETE FROM lessons") fun clearLessons()
    @Query("DELETE FROM students") fun clearStudents()
    @Query("DELETE FROM study_groups") fun clearGroups()
    @Query("DELETE FROM cars") fun clearCars()
    @Query("DELETE FROM instructors") fun clearInstructors()
    @Query("DELETE FROM categories") fun clearCategories()
}
