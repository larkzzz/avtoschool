package ru.avtoschool.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(tableName = "categories")
internal data class CategoryEntity(
    @PrimaryKey val id: Long,
    val version: Int,
    val code: String,
    val title: String,
    val hours: Int
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "code" to code,
        "title" to title,
        "hours" to hours.toString()
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): CategoryEntity = CategoryEntity(
            id = record.id,
            version = record.version,
            code = record["code"],
            title = record["title"],
            hours = record["hours"].toInt()
        )
    }
}
