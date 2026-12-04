package ru.avtoschool.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(
    tableName = "study_groups",
    foreignKeys = [
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"]),
        ForeignKey(entity = InstructorEntity::class, parentColumns = ["id"], childColumns = ["instructor_id"])
    ],
    indices = [
        Index("category_id", name = "local_groups_category"),
        Index("instructor_id", name = "local_groups_instructor")
    ]
)
internal data class StudyGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val version: Int,
    val title: String,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "instructor_id") val instructorId: Long,
    @ColumnInfo(name = "start_date") val startDate: String,
    @ColumnInfo(name = "end_date") val endDate: String,
    val capacity: Int
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "title" to title,
        "category_id" to categoryId.toString(),
        "instructor_id" to instructorId.toString(),
        "start_date" to startDate,
        "end_date" to endDate,
        "capacity" to capacity.toString()
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): StudyGroupEntity = StudyGroupEntity(
            id = record.id,
            version = record.version,
            title = record["title"],
            categoryId = record["category_id"].toLong(),
            instructorId = record["instructor_id"].toLong(),
            startDate = record["start_date"],
            endDate = record["end_date"],
            capacity = record["capacity"].toInt()
        )
    }
}
