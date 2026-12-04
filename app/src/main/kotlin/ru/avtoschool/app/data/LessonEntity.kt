package ru.avtoschool.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(
    tableName = "lessons",
    foreignKeys = [
        ForeignKey(entity = StudentEntity::class, parentColumns = ["id"], childColumns = ["student_id"]),
        ForeignKey(entity = InstructorEntity::class, parentColumns = ["id"], childColumns = ["instructor_id"]),
        ForeignKey(entity = CarEntity::class, parentColumns = ["id"], childColumns = ["car_id"])
    ],
    indices = [
        Index("student_id", name = "local_lessons_student"),
        Index("instructor_id", name = "local_lessons_instructor"),
        Index("car_id", name = "local_lessons_car")
    ]
)
internal data class LessonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val version: Int,
    @ColumnInfo(name = "student_id") val studentId: Long,
    @ColumnInfo(name = "instructor_id") val instructorId: Long,
    @ColumnInfo(name = "car_id") val carId: Long,
    @ColumnInfo(name = "starts_at") val startsAt: String,
    @ColumnInfo(name = "duration_minutes") val durationMinutes: Int,
    val status: String,
    val note: String
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "student_id" to studentId.toString(),
        "instructor_id" to instructorId.toString(),
        "car_id" to carId.toString(),
        "starts_at" to startsAt,
        "duration_minutes" to durationMinutes.toString(),
        "status" to status,
        "note" to note
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): LessonEntity = LessonEntity(
            id = record.id,
            version = record.version,
            studentId = record["student_id"].toLong(),
            instructorId = record["instructor_id"].toLong(),
            carId = record["car_id"].toLong(),
            startsAt = record["starts_at"],
            durationMinutes = record["duration_minutes"].toInt(),
            status = record["status"],
            note = record["note"]
        )
    }
}
