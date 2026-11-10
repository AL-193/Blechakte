package de.blechakte.data

import androidx.room.withTransaction
import de.blechakte.data.db.AttachmentEntity
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.db.CostEntryEntity
import de.blechakte.data.db.CostLineItemEntity
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.db.newId
import de.blechakte.data.files.AttachmentStore
import de.blechakte.domain.EntryKind
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.OwnerType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Einziger Zugang der App zu Daten und Belegen. Später hängt hier auch der Server-Sync (M5) dran,
 * ohne dass Oberfläche oder Fachlogik angepasst werden müssen.
 */
class BlechakteRepository(
    private val db: BlechakteDatabase,
    private val store: AttachmentStore,
) {
    private val vehicleDao = db.vehicles()
    private val fuelDao = db.fuel()
    private val costDao = db.costs()
    private val attachmentDao = db.attachments()

    // --- Fahrzeuge ---

    fun vehicles(): Flow<List<VehicleEntity>> = vehicleDao.observeAll()

    fun vehicle(id: String): Flow<VehicleEntity?> = vehicleDao.observe(id)

    suspend fun getVehicle(id: String): VehicleEntity? = vehicleDao.get(id)

    suspend fun saveVehicle(vehicle: VehicleEntity) =
        vehicleDao.upsert(vehicle.copy(updatedAt = System.currentTimeMillis()))

    /** Löscht das Fahrzeug samt aller Einträge und Belege. */
    suspend fun deleteVehicle(id: String) {
        val now = System.currentTimeMillis()
        val removedFiles = db.withTransaction {
            val owners = fuelDao.idsForVehicle(id) + costDao.idsForVehicle(id)
            val files = owners.flatMap { softDeleteAttachmentsOf(it, now) }
            fuelDao.softDeleteForVehicle(id, now)
            costDao.softDeleteForVehicle(id, now)
            vehicleDao.softDelete(id, now)
            files
        }
        removedFiles.forEach(store::delete)
    }

    // --- Einträge als gemeinsame Liste ---

    /** Alle Tankungen und Kosten aller Fahrzeuge, inklusive Positionstext und Belegnamen. */
    val ledger: Flow<List<LedgerEntry>> = combine(
        fuelDao.observeAll(),
        costDao.observeAll(),
        costDao.observeAllLineItems(),
        attachmentDao.observeAll(),
    ) { fuel, costs, items, attachments ->
        val attachmentNames = attachments.groupBy({ it.ownerId }, { it.displayName })
        val itemsByEntry = items.groupBy { it.costEntryId }
        fuel.map { it.toLedger(attachmentNames[it.id].orEmpty()) } +
            costs.map { it.toLedger(itemsByEntry[it.id].orEmpty(), attachmentNames[it.id].orEmpty()) }
    }

    fun ledger(vehicleId: String): Flow<List<LedgerEntry>> =
        ledger.map { list -> list.filter { it.vehicleId == vehicleId } }

    // --- Tankungen ---

    suspend fun getFuel(id: String): FuelEntryEntity? = fuelDao.get(id)

    suspend fun latestFuel(vehicleId: String): FuelEntryEntity? = fuelDao.latest(vehicleId)

    suspend fun lastExcludeForCard(card: String): Boolean? =
        if (card.isBlank()) null else fuelDao.lastExcludeForCard(card.trim())

    suspend fun knownFuelCards(): List<String> = fuelDao.knownFuelCards()

    suspend fun lastFuelCard(vehicleId: String): String? = fuelDao.lastFuelCard(vehicleId)

    suspend fun saveFuel(entry: FuelEntryEntity, added: List<AttachmentStore.Staged>, removedIds: Set<String>) =
        saveWithAttachments(OwnerType.FUEL, entry.id, added, removedIds) {
            fuelDao.upsert(entry.copy(updatedAt = System.currentTimeMillis()))
        }

    suspend fun deleteFuel(id: String) = deleteEntry(id) { now -> fuelDao.softDelete(id, now) }

    // --- Kosten ---

    suspend fun getCost(id: String): CostEntryEntity? = costDao.get(id)

    suspend fun lineItems(costEntryId: String): List<CostLineItemEntity> = costDao.lineItems(costEntryId)

    suspend fun knownProviders(): List<String> = costDao.knownProviders()

    suspend fun saveCost(
        entry: CostEntryEntity,
        items: List<CostLineItemEntity>,
        added: List<AttachmentStore.Staged>,
        removedIds: Set<String>,
    ) = saveWithAttachments(OwnerType.COST, entry.id, added, removedIds) {
        costDao.save(entry.copy(updatedAt = System.currentTimeMillis()), items)
    }

    suspend fun deleteCost(id: String) = deleteEntry(id) { now -> costDao.softDelete(id, now) }

    // --- Belege ---

    suspend fun attachmentsOf(ownerId: String): List<AttachmentEntity> = attachmentDao.forOwner(ownerId)

    suspend fun allAttachments(): List<AttachmentEntity> = attachmentDao.all()

    suspend fun attachment(id: String): AttachmentEntity? = attachmentDao.get(id)

    fun fileOf(attachment: AttachmentEntity): File = store.file(attachment.fileName)

    private suspend fun saveWithAttachments(
        ownerType: OwnerType,
        ownerId: String,
        added: List<AttachmentStore.Staged>,
        removedIds: Set<String>,
        saveEntry: suspend () -> Unit,
    ) {
        val now = System.currentTimeMillis()
        // Dateien zuerst übernehmen: schlägt das fehl, wird nichts in die Datenbank geschrieben.
        val newAttachments = added.map { staged ->
            val id = newId()
            AttachmentEntity(
                id = id,
                ownerType = ownerType,
                ownerId = ownerId,
                fileName = store.commit(staged, id),
                displayName = staged.displayName,
                mimeType = staged.mimeType,
                sizeBytes = staged.sizeBytes,
                sha256 = staged.sha256,
                createdAt = now,
            )
        }
        val removedFiles = db.withTransaction {
            saveEntry()
            newAttachments.forEach { attachmentDao.insert(it) }
            removedIds.mapNotNull { id ->
                attachmentDao.get(id)?.also { attachmentDao.softDelete(id, now) }?.fileName
            }
        }
        removedFiles.forEach(store::delete)
    }

    private suspend fun deleteEntry(id: String, softDelete: suspend (Long) -> Unit) {
        val now = System.currentTimeMillis()
        val files = db.withTransaction {
            softDelete(now)
            softDeleteAttachmentsOf(id, now)
        }
        files.forEach(store::delete)
    }

    private suspend fun softDeleteAttachmentsOf(ownerId: String, now: Long): List<String> =
        attachmentDao.forOwner(ownerId).map {
            attachmentDao.softDelete(it.id, now)
            it.fileName
        }
}

private fun FuelEntryEntity.toLedger(attachments: List<String>) = LedgerEntry(
    id = id,
    vehicleId = vehicleId,
    kind = EntryKind.FUEL,
    date = date,
    odometerKm = odometerKm,
    title = stationName,
    amountCents = totalCents,
    quantity = quantity,
    unit = unit,
    unitPriceMilli = unitPriceMilli,
    fullTank = fullTank,
    missedPrevious = missedPrevious,
    paymentMethod = paymentMethod,
    fuelCard = fuelCard,
    excludeFromCosts = excludeFromCosts,
    note = listOf(stationAddress, note).filter { it.isNotBlank() }.joinToString(" · "),
    attachmentNames = attachments,
)

private fun CostEntryEntity.toLedger(items: List<CostLineItemEntity>, attachments: List<String>) = LedgerEntry(
    id = id,
    vehicleId = vehicleId,
    kind = EntryKind.COST,
    date = date,
    odometerKm = odometerKm,
    title = provider,
    amountCents = totalCents,
    category = category,
    execution = execution,
    note = note,
    lineItemsText = items.joinToString(" | ") { item ->
        buildString {
            if (item.quantity != 1.0) append(Formats.decimal(item.quantity, if (item.quantity % 1.0 == 0.0) 0 else 2)).append(" × ")
            append(item.description)
            if (item.partNumber.isNotBlank()) append(" (").append(item.partNumber).append(")")
            append(": ").append(Formats.centsPlain(item.totalCents)).append(" €")
        }
    },
    attachmentNames = attachments,
)
