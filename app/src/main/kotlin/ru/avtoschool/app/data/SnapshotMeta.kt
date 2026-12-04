package ru.avtoschool.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "snapshot_meta")
internal data class SnapshotMeta(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "captured_at") val capturedAt: String,
    val source: String
)
