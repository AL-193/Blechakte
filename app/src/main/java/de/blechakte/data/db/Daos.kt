package de.blechakte.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicle WHERE deletedAt IS NULL ORDER BY nickname COLLATE NOCASE")
    fun observeAll(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicle WHERE id = :id")
    fun observe(id: String): Flow<VehicleEntity?>

    @Query("SELECT * FROM vehicle WHERE id = :id")
    suspend fun get(id: String): VehicleEntity?

    @Upsert
    suspend fun upsert(vehicle: VehicleEntity)

    @Query("UPDATE vehicle SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

/** Ladepunkt aus früheren kWh-Einträgen mit dem zuletzt bezahlten Preis (keine Tabelle). */
data class ChargingPoint(val stationName: String, val stationAddress: String, val unitPriceMilli: Long?)

@Dao
interface FuelDao {
    @Query("SELECT * FROM fuel_entry WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<FuelEntryEntity>>

    @Query("SELECT * FROM fuel_entry WHERE id = :id")
    suspend fun get(id: String): FuelEntryEntity?

    @Query(
        "SELECT * FROM fuel_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL " +
            "ORDER BY odometerKm DESC, date DESC LIMIT 1",
    )
    suspend fun latest(vehicleId: String): FuelEntryEntity?

    /** Letzte Einstellung „aus Kosten ausschließen“ für eine Tankkarte, als Vorschlag. */
    @Query(
        "SELECT excludeFromCosts FROM fuel_entry WHERE fuelCard = :card COLLATE NOCASE AND deletedAt IS NULL " +
            "ORDER BY date DESC, updatedAt DESC LIMIT 1",
    )
    suspend fun lastExcludeForCard(card: String): Boolean?

    /** Zuletzt genutzte Tankkarte eines Fahrzeugs, als Vorschlag beim nächsten Tanken. */
    @Query(
        "SELECT fuelCard FROM fuel_entry WHERE vehicleId = :vehicleId AND fuelCard != '' AND deletedAt IS NULL " +
            "ORDER BY date DESC, odometerKm DESC LIMIT 1",
    )
    suspend fun lastFuelCard(vehicleId: String): String?

    @Query("SELECT DISTINCT fuelCard FROM fuel_entry WHERE fuelCard != '' AND deletedAt IS NULL ORDER BY fuelCard")
    suspend fun knownFuelCards(): List<String>

    /** Alle kWh-Einträge mit Ladepunkt, neueste zuerst; je Name und Adresse zählt der erste Treffer (siehe Repository). */
    @Query(
        "SELECT stationName, stationAddress, unitPriceMilli FROM fuel_entry " +
            "WHERE unit = 'KWH' AND deletedAt IS NULL AND stationName != '' ORDER BY date DESC, odometerKm DESC, updatedAt DESC",
    )
    suspend fun chargingEntries(): List<ChargingPoint>

    /** Tankungen in Litern mit Tankstellenname, neueste zuerst (für Namensvorschläge im Tankformular). */
    @Query(
        "SELECT stationName, stationAddress, unitPriceMilli FROM fuel_entry " +
            "WHERE unit = 'LITER' AND deletedAt IS NULL AND stationName != '' ORDER BY date DESC, odometerKm DESC, updatedAt DESC",
    )
    suspend fun fuelStationEntries(): List<ChargingPoint>

    @Query("SELECT id FROM fuel_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun idsForVehicle(vehicleId: String): List<String>

    @Query("SELECT MAX(odometerKm) FROM fuel_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun maxOdometer(vehicleId: String): Int?

    @Upsert
    suspend fun upsert(entry: FuelEntryEntity)

    @Query("UPDATE fuel_entry SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE fuel_entry SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

@Dao
interface CostDao {
    @Query("SELECT * FROM cost_entry WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<CostEntryEntity>>

    @Query("SELECT * FROM cost_line_item ORDER BY costEntryId, position")
    fun observeAllLineItems(): Flow<List<CostLineItemEntity>>

    @Query("SELECT * FROM cost_entry WHERE id = :id")
    suspend fun get(id: String): CostEntryEntity?

    @Query("SELECT * FROM cost_line_item WHERE costEntryId = :costEntryId ORDER BY position")
    suspend fun lineItems(costEntryId: String): List<CostLineItemEntity>

    @Query("SELECT DISTINCT provider FROM cost_entry WHERE provider != '' AND deletedAt IS NULL ORDER BY provider")
    suspend fun knownProviders(): List<String>

    @Query("SELECT id FROM cost_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun idsForVehicle(vehicleId: String): List<String>

    @Query("SELECT MAX(odometerKm) FROM cost_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun maxOdometer(vehicleId: String): Int?

    @Query("SELECT * FROM cost_entry WHERE accidentId = :accidentId AND deletedAt IS NULL ORDER BY date")
    fun observeForAccident(accidentId: String): Flow<List<CostEntryEntity>>

    /** Löst die Zuordnung, wenn ein Unfall gelöscht wird; die Rechnungen bleiben als normale Kosten erhalten. */
    @Query("UPDATE cost_entry SET accidentId = NULL, updatedAt = :now WHERE accidentId = :accidentId")
    suspend fun unlinkAccident(accidentId: String, now: Long)

    @Upsert
    suspend fun upsert(entry: CostEntryEntity)

    @Query("DELETE FROM cost_line_item WHERE costEntryId = :costEntryId")
    suspend fun deleteLineItems(costEntryId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLineItems(items: List<CostLineItemEntity>)

    @Transaction
    suspend fun save(entry: CostEntryEntity, items: List<CostLineItemEntity>) {
        upsert(entry)
        deleteLineItems(entry.id)
        if (items.isNotEmpty()) insertLineItems(items)
    }

    @Query("UPDATE cost_entry SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE cost_entry SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachment WHERE deletedAt IS NULL ORDER BY createdAt")
    fun observeAll(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachment WHERE deletedAt IS NULL ORDER BY createdAt")
    suspend fun all(): List<AttachmentEntity>

    @Query("SELECT * FROM attachment WHERE id = :id")
    suspend fun get(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachment WHERE ownerId = :ownerId AND deletedAt IS NULL ORDER BY createdAt")
    suspend fun forOwner(ownerId: String): List<AttachmentEntity>

    @Insert
    suspend fun insert(attachment: AttachmentEntity)

    /** Belege ohne gelesenen Text, die noch einen automatischen Versuch haben (ältere Versionen, gescheiterte Versuche). */
    @Query("SELECT * FROM attachment WHERE deletedAt IS NULL AND ocrText IS NULL AND ocrAttempts < :maxAttempts ORDER BY createdAt")
    suspend fun withoutOcrText(maxAttempts: Int = AttachmentEntity.MAX_OCR_ATTEMPTS): List<AttachmentEntity>

    @Query("UPDATE attachment SET ocrAttempts = ocrAttempts + 1, updatedAt = :now WHERE id = :id")
    suspend fun recordOcrFailure(id: String, now: Long)

    @Query("UPDATE attachment SET ocrText = :text, updatedAt = :now WHERE id = :id")
    suspend fun setOcrText(id: String, text: String, now: Long)

    @Query("UPDATE attachment SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface InsuranceDao {
    @Query("SELECT * FROM insurance WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<InsuranceEntity>>

    @Query("SELECT * FROM insurance WHERE id = :id")
    suspend fun get(id: String): InsuranceEntity?

    @Query("SELECT * FROM insurance WHERE vehicleId = :vehicleId AND deletedAt IS NULL ORDER BY periodEnd DESC LIMIT 1")
    suspend fun latest(vehicleId: String): InsuranceEntity?

    @Query("SELECT id FROM insurance WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun idsForVehicle(vehicleId: String): List<String>

    @Query("SELECT DISTINCT insurer FROM insurance WHERE insurer != '' AND deletedAt IS NULL ORDER BY insurer")
    suspend fun knownInsurers(): List<String>

    @Upsert
    suspend fun upsert(entry: InsuranceEntity)

    @Query("UPDATE insurance SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE insurance SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

@Dao
interface VehicleTaxDao {
    @Query("SELECT * FROM vehicle_tax WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<VehicleTaxEntity>>

    @Query("SELECT * FROM vehicle_tax WHERE id = :id")
    suspend fun get(id: String): VehicleTaxEntity?

    @Query("SELECT * FROM vehicle_tax WHERE vehicleId = :vehicleId AND deletedAt IS NULL ORDER BY periodEnd DESC LIMIT 1")
    suspend fun latest(vehicleId: String): VehicleTaxEntity?

    @Query("SELECT id FROM vehicle_tax WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun idsForVehicle(vehicleId: String): List<String>

    @Upsert
    suspend fun upsert(entry: VehicleTaxEntity)

    @Query("UPDATE vehicle_tax SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE vehicle_tax SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

@Dao
interface AccidentDao {
    @Query("SELECT * FROM accident WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<AccidentEntity>>

    @Query("SELECT * FROM accident WHERE id = :id")
    suspend fun get(id: String): AccidentEntity?

    @Query("SELECT * FROM accident WHERE vehicleId = :vehicleId AND deletedAt IS NULL ORDER BY date DESC")
    suspend fun forVehicle(vehicleId: String): List<AccidentEntity>

    @Query("SELECT MAX(odometerKm) FROM accident WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun maxOdometer(vehicleId: String): Int?

    @Upsert
    suspend fun upsert(entry: AccidentEntity)

    @Query("UPDATE accident SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE accident SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder WHERE deletedAt IS NULL")
    fun observeAll(): Flow<List<ReminderEntity>>

    /** Offene Termine nicht gelöschter Fahrzeuge, für die Benachrichtigungsprüfung. */
    @Query(
        "SELECT r.* FROM reminder r JOIN vehicle v ON v.id = r.vehicleId " +
            "WHERE r.deletedAt IS NULL AND r.doneAt IS NULL AND v.deletedAt IS NULL",
    )
    suspend fun allOpen(): List<ReminderEntity>

    @Query("SELECT * FROM reminder WHERE id = :id")
    suspend fun get(id: String): ReminderEntity?

    @Query("SELECT * FROM reminder WHERE sourceId = :sourceId AND doneAt IS NULL AND deletedAt IS NULL LIMIT 1")
    suspend fun openForSource(sourceId: String): ReminderEntity?

    @Upsert
    suspend fun upsert(reminder: ReminderEntity)

    @Query("UPDATE reminder SET notifiedStage = :stage WHERE id = :id")
    suspend fun setNotifiedStage(id: String, stage: Int)

    @Query("UPDATE reminder SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE reminder SET deletedAt = :now, updatedAt = :now WHERE sourceId = :sourceId AND doneAt IS NULL AND deletedAt IS NULL")
    suspend fun softDeleteOpenForSource(sourceId: String, now: Long)

    @Query("UPDATE reminder SET deletedAt = :now, updatedAt = :now WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun softDeleteForVehicle(vehicleId: String, now: Long)
}

/** Was seit einem Zeitpunkt geändert wurde; Grundlage der Backup-Erinnerung. */
@Dao
interface BackupStateDao {
    /**
     * Älteste Änderung nach [since]; null ohne Änderung oder ohne Fahrzeug. Neue Einträge zählen ab dem Anlegen, auch wenn
     * sie später bearbeitet wurden. Bei Belegen zählt nur das Anlegen, weil die Texterkennung `updatedAt` von selbst ändert.
     */
    @Query(
        "SELECT MIN(t) FROM (" +
            "SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM vehicle WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM fuel_entry WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM cost_entry WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM insurance WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM vehicle_tax WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM accident WHERE updatedAt > :since " +
            "UNION ALL SELECT CASE WHEN createdAt > :since THEN createdAt ELSE updatedAt END AS t FROM reminder WHERE updatedAt > :since " +
            "UNION ALL SELECT createdAt AS t FROM attachment WHERE createdAt > :since" +
            ") WHERE EXISTS (SELECT 1 FROM vehicle WHERE deletedAt IS NULL)",
    )
    fun oldestChangeAfter(since: Long): Flow<Long?>
}
