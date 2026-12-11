package ru.avtoschool.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryEntity::class, InstructorEntity::class, CarEntity::class, StudyGroupEntity::class,
        StudentEntity::class, LessonEntity::class, SnapshotMeta::class
    ],
    version = 4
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
                .addMigrations(SchoolMigration1To2, SchoolMigration2To3, SchoolMigration3To4)
                .addCallback(capacityTriggerCallback)

        internal val capacityTriggerCallback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = installGroupCapacityTriggers(db)
        }
    }
}
