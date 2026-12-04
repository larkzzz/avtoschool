package ru.avtoschool.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(tableName = "instructors")
internal data class InstructorEntity(
    @PrimaryKey val id: Long,
    val version: Int,
    val name: String,
    val phone: String,
    val certificate: String
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "name" to name,
        "phone" to phone,
        "certificate" to certificate
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): InstructorEntity = InstructorEntity(
            id = record.id,
            version = record.version,
            name = record["name"],
            phone = record["phone"],
            certificate = record["certificate"]
        )
    }
}
