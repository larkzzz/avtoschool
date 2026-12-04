package ru.avtoschool.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

@Dao
internal interface SchoolDao {
    @Query("SELECT * FROM categories ORDER BY id") fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM instructors ORDER BY id") fun instructors(): List<InstructorEntity>
    @Query("SELECT * FROM cars ORDER BY id") fun cars(): List<CarEntity>
    @Query("SELECT * FROM study_groups ORDER BY id") fun groups(): List<StudyGroupEntity>
    @Query("SELECT * FROM students ORDER BY id") fun students(): List<StudentEntity>
    @Query("SELECT * FROM lessons ORDER BY id") fun lessons(): List<LessonEntity>
    @Query("SELECT * FROM snapshot_meta WHERE id = 1") fun meta(): SnapshotMeta?

    @Query("SELECT * FROM categories WHERE id = :id") fun category(id: Long): CategoryEntity?
    @Query("SELECT * FROM instructors WHERE id = :id") fun instructor(id: Long): InstructorEntity?
    @Query("SELECT * FROM cars WHERE id = :id") fun car(id: Long): CarEntity?
    @Query("SELECT * FROM study_groups WHERE id = :id") fun group(id: Long): StudyGroupEntity?
    @Query("SELECT * FROM students WHERE id = :id") fun student(id: Long): StudentEntity?
    @Query("SELECT * FROM lessons WHERE id = :id") fun lesson(id: Long): LessonEntity?

    @Query("SELECT COUNT(*) FROM study_groups WHERE title = :title AND id <> :excludedId")
    fun groupTitleCount(title: String, excludedId: Long): Int

    @Query("SELECT COUNT(*) FROM students WHERE phone = :phone AND id <> :excludedId")
    fun studentPhoneCount(phone: String, excludedId: Long): Int

    @Query("SELECT COUNT(*) FROM students WHERE group_id = :groupId")
    fun studentsInGroup(groupId: Long): Int

    @Query("SELECT COUNT(*) FROM lessons WHERE student_id = :studentId")
    fun lessonsOfStudent(studentId: Long): Int

    @Insert fun insertCategories(rows: List<CategoryEntity>)
    @Insert fun insertInstructors(rows: List<InstructorEntity>)
    @Insert fun insertCars(rows: List<CarEntity>)
    @Insert fun insertGroups(rows: List<StudyGroupEntity>)
    @Insert fun insertStudents(rows: List<StudentEntity>)
    @Insert fun insertLessons(rows: List<LessonEntity>)

    @Insert fun insertGroup(row: StudyGroupEntity): Long
    @Insert fun insertStudent(row: StudentEntity): Long
    @Insert fun insertLesson(row: LessonEntity): Long

    @Update fun updateGroup(row: StudyGroupEntity)
    @Update fun updateStudent(row: StudentEntity)
    @Update fun updateLesson(row: LessonEntity)

    @Upsert fun upsertMeta(meta: SnapshotMeta)

    @Query("DELETE FROM lessons") fun clearLessons()
    @Query("DELETE FROM students") fun clearStudents()
    @Query("DELETE FROM study_groups") fun clearGroups()
    @Query("DELETE FROM cars") fun clearCars()
    @Query("DELETE FROM instructors") fun clearInstructors()
    @Query("DELETE FROM categories") fun clearCategories()
}
