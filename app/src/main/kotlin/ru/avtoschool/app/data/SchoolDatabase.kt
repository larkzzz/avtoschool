package ru.avtoschool.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "categories")
internal data class CategoryEntity(
    @PrimaryKey val id: Long,
    val version: Int,
    val code: String,
    val title: String,
    val hours: Int
)

@Entity(tableName = "instructors")
internal data class InstructorEntity(
    @PrimaryKey val id: Long,
    val version: Int,
    val name: String,
    val phone: String,
    val certificate: String
)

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
)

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
)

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
)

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
)

@Entity(tableName = "snapshot_meta")
internal data class SnapshotMeta(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "captured_at") val capturedAt: String,
    val source: String
)

@Database(
    entities = [
        CategoryEntity::class, InstructorEntity::class, CarEntity::class, StudyGroupEntity::class,
        StudentEntity::class, LessonEntity::class, SnapshotMeta::class
    ],
    version = 3
)
internal abstract class SchoolDatabase : RoomDatabase() {
    abstract fun schoolDao(): SchoolDao

    companion object {
        @Volatile private var instance: SchoolDatabase? = null

        fun open(context: Context): SchoolDatabase = instance ?: synchronized(this) {
            instance ?: builder(context, "school.db").build().also { instance = it }
        }

        fun builder(context: Context, name: String): Builder<SchoolDatabase> =
            Room.databaseBuilder(context.applicationContext, SchoolDatabase::class.java, name)
                .addMigrations(SchoolMigration1To2, SchoolMigration2To3)
    }
}
