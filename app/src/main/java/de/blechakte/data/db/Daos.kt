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

    @Query("SELECT id FROM fuel_entry WHERE vehicleId = :vehicleId AND deletedAt IS NULL")
    suspend fun idsForVehicle(vehicleId: String): List<String>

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

    @Query("UPDATE attachment SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}
