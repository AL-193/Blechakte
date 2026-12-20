package de.blechakte.data

import androidx.room.withTransaction
import de.blechakte.data.db.AccidentEntity
import de.blechakte.data.db.AttachmentEntity
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.db.CostEntryEntity
import de.blechakte.data.db.CostLineItemEntity
import de.blechakte.data.db.ChargingPoint
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.InsuranceEntity
import de.blechakte.data.db.ReminderEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.db.VehicleTaxEntity
import de.blechakte.data.db.newId
import de.blechakte.data.files.AttachmentStore
import de.blechakte.domain.EntryKind
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.OwnerType
import de.blechakte.domain.ReminderLogic
import de.blechakte.domain.ReminderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File
import java.time.LocalDate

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
    private val insuranceDao = db.insurance()
    private val taxDao = db.taxes()
    private val accidentDao = db.accidents()
    private val reminderDao = db.reminders()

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
            val owners = fuelDao.idsForVehicle(id) + costDao.idsForVehicle(id) +
                insuranceDao.idsForVehicle(id) + taxDao.idsForVehicle(id) + accidentDao.forVehicle(id).map { it.id }
            val files = owners.flatMap { softDeleteAttachmentsOf(it, now) }
            fuelDao.softDeleteForVehicle(id, now)
            costDao.softDeleteForVehicle(id, now)
            insuranceDao.softDeleteForVehicle(id, now)
            taxDao.softDeleteForVehicle(id, now)
            accidentDao.softDeleteForVehicle(id, now)
            reminderDao.softDeleteForVehicle(id, now)
            vehicleDao.softDelete(id, now)
            files
        }
        removedFiles.forEach(store::delete)
    }

    // --- Einträge als gemeinsame Liste ---

    private val fixedAndAccidents = combine(
        insuranceDao.observeAll(),
        taxDao.observeAll(),
        accidentDao.observeAll(),
    ) { insurance, taxes, accidents -> Triple(insurance, taxes, accidents) }

    /** Alle Einträge aller Fahrzeuge als eine Liste, inklusive Positionstext und Belegnamen. */
    val ledger: Flow<List<LedgerEntry>> = combine(
        fuelDao.observeAll(),
        costDao.observeAll(),
        costDao.observeAllLineItems(),
        attachmentDao.observeAll(),
        fixedAndAccidents,
    ) { fuel, costs, items, attachments, (insurance, taxes, accidents) ->
        val attachmentNames = attachments.groupBy({ it.ownerId }, { it.displayName })
        val attachmentText = attachments.filter { !it.ocrText.isNullOrBlank() }
            .groupBy({ it.ownerId }, { it.ocrText.orEmpty() }).mapValues { it.value.joinToString("\n") }
        val ocrFailed = attachments.filter { it.ocrFailed }.map { it.ownerId }.toSet()
        val itemsByEntry = items.groupBy { it.costEntryId }
        val entries = fuel.map { it.toLedger(attachmentNames[it.id].orEmpty()) } +
            costs.map { it.toLedger(itemsByEntry[it.id].orEmpty(), attachmentNames[it.id].orEmpty()) } +
            insurance.map { it.toLedger(attachmentNames[it.id].orEmpty()) } +
            taxes.map { it.toLedger(attachmentNames[it.id].orEmpty()) } +
            accidents.flatMap { it.toLedger(attachmentNames[it.id].orEmpty()) }
        // Erstattungen teilen sich die ID mit ihrem Unfall nicht; der Belegtext hängt am Eintrag mit der Besitzer-ID.
        entries.map { e ->
            e.copy(attachmentText = attachmentText[e.id] ?: e.attachmentText, ocrFailed = e.id in ocrFailed)
        }
    }

    /** IDs der Belege, bei denen die Texterkennung endgültig gescheitert ist (für den Hinweis im Formular). */
    val ocrFailedAttachmentIds: Flow<Set<String>> =
        attachmentDao.observeAll().map { list -> list.filter { it.ocrFailed }.map { it.id }.toSet() }

    fun ledger(vehicleId: String): Flow<List<LedgerEntry>> =
        ledger.map { list -> list.filter { it.vehicleId == vehicleId } }

    // --- Tankungen ---

    suspend fun getFuel(id: String): FuelEntryEntity? = fuelDao.get(id)

    suspend fun latestFuel(vehicleId: String): FuelEntryEntity? = fuelDao.latest(vehicleId)

    suspend fun lastExcludeForCard(card: String): Boolean? =
        if (card.isBlank()) null else fuelDao.lastExcludeForCard(card.trim())

    suspend fun knownFuelCards(): List<String> = fuelDao.knownFuelCards()

    /** Bekannte Ladepunkte (Name + Adresse) mit dem Preis der jeweils neuesten Ladung. */
    /** Bekannte Tankstellen (Name + Adresse) aus früheren Tankungen in Litern, neueste zuerst. Der Preis wird nicht vorgeschlagen. */
    suspend fun knownFuelStations(): List<ChargingPoint> =
        fuelDao.fuelStationEntries().distinctBy { it.stationName.trim().lowercase() to it.stationAddress.trim().lowercase() }

    suspend fun knownChargingPoints(): List<ChargingPoint> =
        fuelDao.chargingEntries().distinctBy { it.stationName to it.stationAddress }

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

    // --- Versicherung ---

    suspend fun getInsurance(id: String): InsuranceEntity? = insuranceDao.get(id)

    suspend fun latestInsurance(vehicleId: String): InsuranceEntity? = insuranceDao.latest(vehicleId)

    suspend fun knownInsurers(): List<String> = insuranceDao.knownInsurers()

    suspend fun hasCancellationReminder(insuranceId: String): Boolean = reminderDao.openForSource(insuranceId) != null

    /**
     * @param remindCancellation legt einen Termin zur Kündigungsfrist an (ein Monat vor Vertragsende,
     * bei Laufzeit bis 31.12. also der 30.11.) bzw. hält ihn aktuell; false entfernt ihn.
     */
    suspend fun saveInsurance(
        entry: InsuranceEntity,
        added: List<AttachmentStore.Staged>,
        removedIds: Set<String>,
        remindCancellation: Boolean,
    ) = saveWithAttachments(OwnerType.INSURANCE, entry.id, added, removedIds) {
        val now = System.currentTimeMillis()
        insuranceDao.upsert(entry.copy(updatedAt = now))
        val existing = reminderDao.openForSource(entry.id)
        if (remindCancellation) {
            val due = entry.periodEnd.minusMonths(1)
            val base = existing ?: ReminderEntity(
                vehicleId = entry.vehicleId, type = ReminderType.INSURANCE, title = "", sourceId = entry.id, notifyDaysBefore = 14,
            )
            reminderDao.upsert(
                base.copy(
                    title = listOf("Kündigungsfrist Versicherung", entry.insurer).filter { it.isNotBlank() }.joinToString(" "),
                    dueDate = due,
                    // Neues Datum: wieder benachrichtigen.
                    notifiedStage = if (existing?.dueDate == due) base.notifiedStage else 0,
                    updatedAt = now,
                ),
            )
        } else if (existing != null) {
            reminderDao.softDelete(existing.id, now)
        }
    }

    suspend fun deleteInsurance(id: String) = deleteEntry(id) { now ->
        insuranceDao.softDelete(id, now)
        reminderDao.softDeleteOpenForSource(id, now)
    }

    // --- Kfz-Steuer ---

    suspend fun getTax(id: String): VehicleTaxEntity? = taxDao.get(id)

    suspend fun latestTax(vehicleId: String): VehicleTaxEntity? = taxDao.latest(vehicleId)

    suspend fun saveTax(entry: VehicleTaxEntity, added: List<AttachmentStore.Staged>, removedIds: Set<String>) =
        saveWithAttachments(OwnerType.TAX, entry.id, added, removedIds) {
            taxDao.upsert(entry.copy(updatedAt = System.currentTimeMillis()))
        }

    suspend fun deleteTax(id: String) = deleteEntry(id) { now -> taxDao.softDelete(id, now) }

    // --- Unfälle ---

    suspend fun getAccident(id: String): AccidentEntity? = accidentDao.get(id)

    suspend fun accidentsOf(vehicleId: String): List<AccidentEntity> = accidentDao.forVehicle(vehicleId)

    /** Rechnungen, die dem Unfall zugeordnet sind. */
    fun costsOfAccident(accidentId: String): Flow<List<CostEntryEntity>> = costDao.observeForAccident(accidentId)

    suspend fun saveAccident(entry: AccidentEntity, added: List<AttachmentStore.Staged>, removedIds: Set<String>) =
        saveWithAttachments(OwnerType.ACCIDENT, entry.id, added, removedIds) {
            accidentDao.upsert(entry.copy(updatedAt = System.currentTimeMillis()))
        }

    /** Löscht den Unfall mit seinen Belegen. Zugeordnete Rechnungen bleiben als normale Kosten erhalten. */
    suspend fun deleteAccident(id: String) = deleteEntry(id) { now ->
        accidentDao.softDelete(id, now)
        costDao.unlinkAccident(id, now)
    }

    // --- Termine ---

    val reminders: Flow<List<ReminderEntity>> = reminderDao.observeAll()

    fun reminders(vehicleId: String): Flow<List<ReminderEntity>> =
        reminders.map { list -> list.filter { it.vehicleId == vehicleId } }

    suspend fun getReminder(id: String): ReminderEntity? = reminderDao.get(id)

    suspend fun openReminders(): List<ReminderEntity> = reminderDao.allOpen()

    suspend fun saveReminder(reminder: ReminderEntity) {
        val old = reminderDao.get(reminder.id)
        // Geänderte Fälligkeit: wieder benachrichtigen.
        val dueChanged = old == null || old.dueDate != reminder.dueDate || old.dueOdometerKm != reminder.dueOdometerKm ||
            old.notifyDaysBefore != reminder.notifyDaysBefore
        reminderDao.upsert(
            reminder.copy(notifiedStage = if (dueChanged) 0 else reminder.notifiedStage, updatedAt = System.currentTimeMillis()),
        )
    }

    suspend fun setReminderNotified(id: String, stage: Int) = reminderDao.setNotifiedStage(id, stage)

    suspend fun deleteReminder(id: String) = reminderDao.softDelete(id, System.currentTimeMillis())

    /**
     * Hakt einen Termin ab. Wiederkehrende Termine erzeugen dabei den nächsten.
     * @return der neu angelegte Folgetermin, falls es einen gibt
     */
    suspend fun completeReminder(id: String, completedOn: LocalDate = LocalDate.now()): ReminderEntity? = db.withTransaction {
        val reminder = reminderDao.get(id) ?: return@withTransaction null
        if (reminder.doneAt != null) return@withTransaction null
        val now = System.currentTimeMillis()
        reminderDao.upsert(reminder.copy(doneAt = now, updatedAt = now))
        val next = ReminderLogic.next(
            reminder.type, reminder.dueDate, reminder.dueOdometerKm, reminder.repeatMonths, reminder.repeatKm,
            completedOn, currentOdometer(reminder.vehicleId),
        ) ?: return@withTransaction null
        ReminderEntity(
            vehicleId = reminder.vehicleId,
            type = reminder.type,
            title = reminder.title,
            dueDate = next.dueDate,
            dueOdometerKm = next.dueOdometerKm,
            repeatMonths = reminder.repeatMonths,
            repeatKm = reminder.repeatKm,
            notifyDaysBefore = reminder.notifyDaysBefore,
            note = reminder.note,
        ).also { reminderDao.upsert(it) }
    }

    /** Macht das Abhaken rückgängig (der Folgetermin bleibt bestehen und kann gelöscht werden). */
    suspend fun reopenReminder(id: String) {
        val reminder = reminderDao.get(id) ?: return
        reminderDao.upsert(reminder.copy(doneAt = null, updatedAt = System.currentTimeMillis()))
    }

    /** Höchster bekannter km-Stand eines Fahrzeugs aus Tankungen, Kosten, Unfällen und dem Kauf. */
    suspend fun currentOdometer(vehicleId: String): Int? = listOfNotNull(
        fuelDao.maxOdometer(vehicleId),
        costDao.maxOdometer(vehicleId),
        accidentDao.maxOdometer(vehicleId),
        vehicleDao.get(vehicleId)?.purchaseOdometerKm,
    ).maxOrNull()

    // --- Belege ---

    suspend fun attachmentsOf(ownerId: String): List<AttachmentEntity> = attachmentDao.forOwner(ownerId)

    suspend fun allAttachments(): List<AttachmentEntity> = attachmentDao.all()

    suspend fun attachment(id: String): AttachmentEntity? = attachmentDao.get(id)

    fun fileOf(attachment: AttachmentEntity): File = store.file(attachment.fileName)

    suspend fun attachmentsWithoutOcrText(): List<AttachmentEntity> = attachmentDao.withoutOcrText()

    suspend fun setOcrText(attachmentId: String, text: String) =
        attachmentDao.setOcrText(attachmentId, text, System.currentTimeMillis())

    /** Ein gescheiterter Leseversuch; nach [AttachmentEntity.MAX_OCR_ATTEMPTS] zeigt die App einen Hinweis. */
    suspend fun recordOcrFailure(attachmentId: String) =
        attachmentDao.recordOcrFailure(attachmentId, System.currentTimeMillis())

    /** Hinweis ausblenden: Der Beleg gilt als gelesen, ohne Text. */
    suspend fun dismissOcrFailure(attachmentId: String) = setOcrText(attachmentId, "")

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
                ocrText = staged.ocrText,
                ocrAttempts = if (staged.ocrFailed) 1 else 0,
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
    trailer = trailer,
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
    accidentId = accidentId,
)

private fun InsuranceEntity.toLedger(attachments: List<String>) = LedgerEntry(
    id = id,
    vehicleId = vehicleId,
    kind = EntryKind.INSURANCE,
    date = periodStart,
    periodEnd = periodEnd,
    odometerKm = null,
    title = insurer,
    amountCents = premiumCents,
    note = note,
    lineItemsText = listOfNotNull(
        coverage.label,
        sfLiability.takeIf { it.isNotBlank() }?.let { "$it (Haftpflicht)" },
        sfComprehensive.takeIf { it.isNotBlank() }?.let { "$it (Vollkasko)" },
        contractNumber.takeIf { it.isNotBlank() }?.let { "Vertrag $it" },
    ).joinToString(" · "),
    attachmentNames = attachments,
)

private fun VehicleTaxEntity.toLedger(attachments: List<String>) = LedgerEntry(
    id = id,
    vehicleId = vehicleId,
    kind = EntryKind.TAX,
    date = periodStart,
    periodEnd = periodEnd,
    odometerKm = null,
    title = "",
    amountCents = amountCents,
    note = note,
    lineItemsText = reference.takeIf { it.isNotBlank() }?.let { "Kassenzeichen $it" }.orEmpty(),
    attachmentNames = attachments,
)

/** Der Unfall selbst (ohne Betrag) und, falls erstattet wurde, die Erstattung als Gutschrift. */
private fun AccidentEntity.toLedger(attachments: List<String>): List<LedgerEntry> {
    val accident = LedgerEntry(
        id = id,
        vehicleId = vehicleId,
        kind = EntryKind.ACCIDENT,
        date = date,
        odometerKm = odometerKm,
        title = location,
        amountCents = 0,
        note = listOf(description, note).filter { it.isNotBlank() }.joinToString(" · "),
        lineItemsText = listOfNotNull(
            status.label,
            fault.label,
            opponentName.takeIf { it.isNotBlank() }?.let { "Gegner $it" },
            opponentPlate.takeIf { it.isNotBlank() },
            claimNumber.takeIf { it.isNotBlank() }?.let { "Schaden-Nr. $it" },
            policeReference.takeIf { it.isNotBlank() }?.let { "Az. $it" },
        ).joinToString(" · "),
        attachmentNames = attachments,
        accidentId = id,
    )
    val refund = reimbursedCents?.takeIf { it > 0 }?.let { cents ->
        LedgerEntry(
            id = "$id:erstattung",
            vehicleId = vehicleId,
            kind = EntryKind.REIMBURSEMENT,
            date = reimbursedOn ?: date,
            odometerKm = null,
            title = opponentInsurer,
            amountCents = -cents,
            lineItemsText = "zum Unfall vom ${Formats.date(date)}",
            accidentId = id,
        )
    }
    return listOfNotNull(accident, refund)
}
