package de.blechakte.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import de.blechakte.domain.AccidentStatus
import de.blechakte.domain.CostCategory
import de.blechakte.domain.Coverage
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.Execution
import de.blechakte.domain.Fault
import de.blechakte.domain.FuelType
import de.blechakte.domain.OwnerType
import de.blechakte.domain.PaymentInterval
import de.blechakte.domain.PaymentMethod
import de.blechakte.domain.ReminderType
import de.blechakte.domain.TrailerUse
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
    /** Seit Datenbankversion 4: Das Fahrzeug zieht manchmal einen Anhänger; das Tankformular fragt dann danach. */
    @ColumnInfo(defaultValue = "0")
    val towsTrailer: Boolean = false,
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
    /** Seit Datenbankversion 4: Anteil der Strecke seit der vorigen Tankung, der mit Anhänger gefahren wurde. */
    @ColumnInfo(defaultValue = "NONE")
    val trailer: TrailerUse = TrailerUse.NONE,
)

@Entity(
    tableName = "cost_entry",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId"), Index("date"), Index("accidentId")],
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
    /** Zugeordneter Unfall (seit Datenbankversion 2). Die Kosten zählen dann zur Gruppe „Unfall“. */
    val accidentId: String? = null,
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
    /** Per Texterkennung gelesener Text, durchsuchbar. null = (noch) nicht gelesen, "" = gelesen, aber kein Text. */
    val ocrText: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
    /** Seit Datenbankversion 3: gescheiterte Leseversuche. Nach [MAX_OCR_ATTEMPTS] gibt die App auf und zeigt einen Hinweis. */
    @ColumnInfo(defaultValue = "0")
    val ocrAttempts: Int = 0,
) {
    /** Texterkennung endgültig gescheitert: kein Text und keine automatischen Versuche mehr. */
    val ocrFailed: Boolean get() = ocrText == null && ocrAttempts >= MAX_OCR_ATTEMPTS

    companion object {
        /** Erster Versuch beim Anhängen, zweiter beim nächsten App-Start im Hintergrund. */
        const val MAX_OCR_ATTEMPTS = 2
    }
}

// --- Seit Datenbankversion 2 (Meilenstein 2) ---

/** Versicherungsvertrag für einen Zeitraum. Der Beitrag gilt für den gesamten Zeitraum. */
@Entity(
    tableName = "insurance",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId")],
)
data class InsuranceEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val insurer: String = "",
    val contractNumber: String = "",
    val coverage: Coverage,
    /** Schadenfreiheitsklassen als Text, z. B. „SF 12“ oder „SF ½“. */
    val sfLiability: String = "",
    val sfComprehensive: String = "",
    val deductiblePartialCents: Long? = null,
    val deductibleFullCents: Long? = null,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val paymentInterval: PaymentInterval = PaymentInterval.YEARLY,
    val premiumCents: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

/** Kfz-Steuer für einen Zeitraum (in der Regel ein Jahr). */
@Entity(
    tableName = "vehicle_tax",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId")],
)
data class VehicleTaxEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val amountCents: Long,
    val noticeDate: LocalDate? = null,
    /** Kassenzeichen des Hauptzollamts. */
    val reference: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

/**
 * Unfall als Vorgang. Fotos, Gutachten und Schriftverkehr hängen als Belege daran; Reparaturrechnungen
 * sind Kosten-Einträge mit [CostEntryEntity.accidentId]. Die Erstattung zählt als Gutschrift.
 */
@Entity(
    tableName = "accident",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId")],
)
data class AccidentEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val date: LocalDate,
    val odometerKm: Int? = null,
    val location: String = "",
    val description: String = "",
    val fault: Fault = Fault.UNCLEAR,
    val opponentName: String = "",
    val opponentPlate: String = "",
    val opponentInsurer: String = "",
    val policeReference: String = "",
    val claimNumber: String = "",
    /** Schadenshöhe laut Gutachten oder Kostenvoranschlag. */
    val damageCents: Long? = null,
    val reimbursedCents: Long? = null,
    val reimbursedOn: LocalDate? = null,
    val status: AccidentStatus = AccidentStatus.OPEN,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

/** Termin, fällig nach Datum und/oder km-Stand, optional wiederkehrend. */
@Entity(
    tableName = "reminder",
    foreignKeys = [ForeignKey(entity = VehicleEntity::class, parentColumns = ["id"], childColumns = ["vehicleId"])],
    indices = [Index("vehicleId")],
)
data class ReminderEntity(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val type: ReminderType,
    val title: String,
    val dueDate: LocalDate? = null,
    val dueOdometerKm: Int? = null,
    val repeatMonths: Int? = null,
    val repeatKm: Int? = null,
    /** So viele Tage vor dem Datum gilt der Termin als „bald fällig“ und es wird benachrichtigt. */
    val notifyDaysBefore: Int = 14,
    val note: String = "",
    /** Zeitpunkt der Erledigung; null = offen. */
    val doneAt: Long? = null,
    /** Eintrag, aus dem der Termin automatisch entstand (z. B. Versicherung für die Kündigungsfrist). */
    val sourceId: String? = null,
    /** Schon benachrichtigt: 0 = nein, 1 = „bald fällig“, 2 = „überfällig“. Nur gerätelokal von Belang. */
    val notifiedStage: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)
