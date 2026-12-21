package de.blechakte.data.db

import android.content.Context
import androidx.room.AutoMigration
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
        InsuranceEntity::class,
        VehicleTaxEntity::class,
        AccidentEntity::class,
        ReminderEntity::class,
    ],
    version = 4,
    exportSchema = true,
    // Version 2: Versicherung, Kfz-Steuer, Unfälle, Termine und cost_entry.accidentId.
    // Version 3: attachment.ocrAttempts (gescheiterte Leseversuche der Texterkennung).
    // Version 4: fuel_entry.trailer (Fahrt mit Anhänger) und vehicle.towsTrailer.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
@TypeConverters(Converters::class)
abstract class BlechakteDatabase : RoomDatabase() {
    abstract fun vehicles(): VehicleDao
    abstract fun fuel(): FuelDao
    abstract fun costs(): CostDao
    abstract fun attachments(): AttachmentDao
    abstract fun insurance(): InsuranceDao
    abstract fun taxes(): VehicleTaxDao
    abstract fun accidents(): AccidentDao
    abstract fun reminders(): ReminderDao
    abstract fun backupState(): BackupStateDao

    companion object {
        const val FILE_NAME = "blechakte.db"

        fun open(context: Context): BlechakteDatabase =
            Room.databaseBuilder(context, BlechakteDatabase::class.java, FILE_NAME).build()
    }
}
