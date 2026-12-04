package ru.avtoschool.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.avtoschool.shared.SchoolRecord

@Entity(
    tableName = "cars",
    foreignKeys = [ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["category_id"])],
    indices = [Index("category_id", name = "local_cars_category")]
)
internal data class CarEntity(
    @PrimaryKey val id: Long,
    val version: Int,
    val model: String,
    val plate: String,
    val transmission: String,
    @ColumnInfo(name = "category_id") val categoryId: Long
) {
    fun toRecord(): SchoolRecord = SchoolRecord(id, version, mapOf(
        "model" to model,
        "plate" to plate,
        "transmission" to transmission,
        "category_id" to categoryId.toString()
    ))

    companion object {
        fun fromRecord(record: SchoolRecord): CarEntity = CarEntity(
            id = record.id,
            version = record.version,
            model = record["model"],
            plate = record["plate"],
            transmission = record["transmission"],
            categoryId = record["category_id"].toLong()
        )
    }
}
