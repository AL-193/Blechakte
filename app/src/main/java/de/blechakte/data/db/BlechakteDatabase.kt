package de.blechakte.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.time.LocalDate

class Converters {
    @TypeConverter
    fun fromLocalDate(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun toLocalDate(epochDay: Long?): LocalDate? = epochDay?.let(LocalDate::ofEpochDay)
}

@Database(
    entities = [
        VehicleEntity::class,
        FuelEntryEntity::class,
        CostEntryEntity::class,
        CostLineItemEntity::class,
        AttachmentEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class BlechakteDatabase : RoomDatabase() {
    abstract fun vehicles(): VehicleDao
    abstract fun fuel(): FuelDao
    abstract fun costs(): CostDao
    abstract fun attachments(): AttachmentDao

    companion object {
        const val FILE_NAME = "blechakte.db"

        fun open(context: Context): BlechakteDatabase =
            Room.databaseBuilder(context, BlechakteDatabase::class.java, FILE_NAME).build()
    }
}
