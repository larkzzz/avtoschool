package ru.avtoschool.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(
    tableName = "students",
    foreignKeys = [ForeignKey(entity = StudyGroupEntity::class, parentColumns = ["id"], childColumns = ["group_id"])],
    indices = [Index("group_id", name = "local_students_group")]
)
internal data class StudentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val version: Int,
    val name: String,
    val phone: String,
    @ColumnInfo(name = "group_id") val groupId: Long,
    val status: String,
    @ColumnInfo(name = "enrolled_on") val enrolledOn: String
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "name" to name,
        "phone" to phone,
        "group_id" to groupId.toString(),
        "status" to status,
        "enrolled_on" to enrolledOn
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): StudentEntity = StudentEntity(
            id = record.id,
            version = record.version,
            name = record["name"],
            phone = record["phone"],
            groupId = record["group_id"].toLong(),
            status = record["status"],
            enrolledOn = record["enrolled_on"]
        )
    }
}
