package de.blechakte.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import de.blechakte.domain.CostCategory
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.Execution
import de.blechakte.domain.FuelType
import de.blechakte.domain.OwnerType
import de.blechakte.domain.PaymentMethod
import java.time.LocalDate
import java.util.UUID

/*
 * Alle synchronisierbaren Tabellen haben eine UUID als Schlüssel sowie createdAt/updatedAt und
 * deletedAt (weiches Löschen). Damit kann der spätere Server-Sync (M5) Änderungen ohne Umbau abgleichen.
 * Geld: Cent (Long). Preise je Einheit: Tausendstel Euro (Long).
 */

fun newId(): String = UUID.randomUUID().toString()

@Entity(tableName = "vehicle")
data class VehicleEntity(
    @PrimaryKey val id: String = newId(),
    val nickname: String,
    val licensePlate: String = "",
    val vin: String = "",
    val make: String = "",
    val model: String = "",
    val modelYear: Int? = null,
    val firstRegistration: LocalDate? = null,
    val fuelType: FuelType,
    val tankCapacityLiters: Double? = null,
    val batteryCapacityKwh: Double? = null,
    val purchaseDate: LocalDate? = null,
    val purchaseOdometerKm: Int? = null,
    val purchasePriceCents: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "fuel_entry",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId"), Index("date")],
)
data class FuelEntryEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val date: LocalDate,
    val odometerKm: Int,
    val unit: EnergyUnit,
    val quantity: Double,
    val unitPriceMilli: Long? = null,
    val totalCents: Long,
    val fullTank: Boolean = true,
    /** „Vorherige Tankung nicht erfasst“: Verbrauchsintervall davor wird verworfen. */
    val missedPrevious: Boolean = false,
    val stationName: String = "",
    val stationAddress: String = "",
    val paymentMethod: PaymentMethod = PaymentMethod.DEBIT_CARD,
    val fuelCard: String = "",
    val excludeFromCosts: Boolean = false,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "cost_entry",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId"), Index("date")],
)
data class CostEntryEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val date: LocalDate,
    val odometerKm: Int? = null,
    val category: CostCategory,
    val provider: String = "",
    val execution: Execution? = null,
    val totalCents: Long,
    val vatCents: Long? = null,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

/** Rechnungsposition. Gehört fest zu ihrem Kosteneintrag und wird mit ihm zusammen gespeichert. */
@Entity(
    tableName = "cost_line_item",
    foreignKeys = [
        ForeignKey(
            entity = CostEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["costEntryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("costEntryId")],
)
data class CostLineItemEntity(
    @PrimaryKey val id: String = newId(),
    val costEntryId: String,
    val position: Int,
    val description: String,
    val partNumber: String = "",
    val quantity: Double = 1.0,
    val unitPriceCents: Long? = null,
    val totalCents: Long,
)

/** Beleg (Foto oder PDF). Die Datei liegt im app-eigenen Speicher unter [fileName]. */
@Entity(tableName = "attachment", indices = [Index("ownerType", "ownerId")])
data class AttachmentEntity(
    @PrimaryKey val id: String = newId(),
    val ownerType: OwnerType,
    val ownerId: String,
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    /** Wird mit M3 (Texterkennung) befüllt und ist dann durchsuchbar. */
    val ocrText: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)
