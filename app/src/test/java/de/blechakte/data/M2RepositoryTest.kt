package de.blechakte.data

import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.AccidentEntity
import de.blechakte.data.db.CostEntryEntity
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.InsuranceEntity
import de.blechakte.data.db.ReminderEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.db.VehicleTaxEntity
import de.blechakte.domain.CostCategory
import de.blechakte.domain.CostGroup
import de.blechakte.domain.Coverage
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.EntryKind
import de.blechakte.domain.FuelType
import de.blechakte.domain.ReminderType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class M2RepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val repository = app.container.repository
    private val vehicle = VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL, purchaseOdometerKm = 90_000)

    @Before
    fun setUp() = runBlocking { repository.saveVehicle(vehicle) }

    @Test
    fun `Versicherung und Steuer erscheinen mit Zeitraum in der Liste`() = runBlocking {
        val insurance = InsuranceEntity(
            vehicleId = vehicle.id, insurer = "HUK", coverage = Coverage.COMPREHENSIVE, sfLiability = "SF 12",
            periodStart = LocalDate.of(2026, 1, 1), periodEnd = LocalDate.of(2026, 12, 31), premiumCents = 60_000,
        )
        repository.saveInsurance(insurance, emptyList(), emptySet(), remindCancellation = true)
        repository.saveTax(
            VehicleTaxEntity(
                vehicleId = vehicle.id, periodStart = LocalDate.of(2026, 3, 1), periodEnd = LocalDate.of(2027, 2, 28),
                amountCents = 28_400, reference = "K123",
            ),
            emptyList(), emptySet(),
        )
        val ledger = repository.ledger.first()
        val ins = ledger.single { it.kind == EntryKind.INSURANCE }
        assertEquals(CostGroup.FIXED, ins.group)
        assertEquals(LocalDate.of(2026, 12, 31), ins.periodEnd)
        assertEquals("Vollkasko · SF 12 (Haftpflicht)", ins.lineItemsText)
        assertEquals("Kassenzeichen K123", ledger.single { it.kind == EntryKind.TAX }.lineItemsText)

        // Kündigungsfrist: ein Monat vor Vertragsende
        val reminder = repository.openReminders().single()
        assertEquals(LocalDate.of(2026, 11, 30), reminder.dueDate)
        assertEquals("Kündigungsfrist Versicherung HUK", reminder.title)
        assertTrue(repository.hasCancellationReminder(insurance.id))

        // Neuer Zeitraum verschiebt den Termin statt einen zweiten anzulegen; Abwählen entfernt ihn.
        repository.saveInsurance(insurance.copy(periodEnd = LocalDate.of(2027, 6, 30)), emptyList(), emptySet(), remindCancellation = true)
        assertEquals(LocalDate.of(2027, 5, 30), repository.openReminders().single().dueDate)
        repository.saveInsurance(insurance, emptyList(), emptySet(), remindCancellation = false)
        assertTrue(repository.openReminders().isEmpty())
    }

    @Test
    fun `Unfall mit zugeordneter Rechnung und Erstattung`() = runBlocking {
        val accident = AccidentEntity(
            vehicleId = vehicle.id, date = LocalDate.of(2026, 5, 3), location = "A2 bei Lehrte", opponentInsurer = "Allianz",
            reimbursedCents = 220_000, reimbursedOn = LocalDate.of(2026, 6, 2),
        )
        repository.saveAccident(accident, emptyList(), emptySet())
        val repair = CostEntryEntity(
            vehicleId = vehicle.id, date = LocalDate.of(2026, 5, 20), category = CostCategory.REPAIR,
            provider = "Karosserie Meier", totalCents = 250_000, accidentId = accident.id,
        )
        repository.saveCost(repair, emptyList(), emptyList(), emptySet())

        val ledger = repository.ledger.first()
        assertEquals(
            setOf(EntryKind.ACCIDENT, EntryKind.REIMBURSEMENT, EntryKind.COST),
            ledger.map { it.kind }.toSet(),
        )
        assertTrue(ledger.all { it.group == CostGroup.ACCIDENT })
        assertEquals(30_000L, ledger.sumOf { it.amountCents }) // Eigenanteil
        assertEquals(listOf(repair.id), repository.costsOfAccident(accident.id).first().map { it.id })

        // Unfall löschen: Rechnung bleibt als normale Reparatur erhalten.
        repository.deleteAccident(accident.id)
        val after = repository.ledger.first().single()
        assertEquals(EntryKind.COST, after.kind)
        assertEquals(CostGroup.MAINTENANCE, after.group)
        assertNull(repository.getCost(repair.id)!!.accidentId)
    }

    @Test
    fun `Termin abhaken erzeugt den Folgetermin`() = runBlocking {
        repository.saveFuel(
            FuelEntryEntity(
                vehicleId = vehicle.id, date = LocalDate.of(2026, 11, 1), odometerKm = 120_500,
                unit = EnergyUnit.LITER, quantity = 40.0, totalCents = 6000,
            ),
            emptyList(), emptySet(),
        )
        assertEquals(120_500, repository.currentOdometer(vehicle.id))

        val service = ReminderEntity(
            vehicleId = vehicle.id, type = ReminderType.SERVICE, title = "Inspektion",
            dueDate = LocalDate.of(2026, 10, 1), dueOdometerKm = 120_000, repeatMonths = 12, repeatKm = 15_000,
        )
        repository.saveReminder(service)
        val next = repository.completeReminder(service.id, completedOn = LocalDate.of(2026, 11, 11))
        assertNotNull(next)
        assertEquals(LocalDate.of(2027, 11, 11), next!!.dueDate)
        assertEquals(135_500, next.dueOdometerKm)
        assertEquals(listOf(next.id), repository.openReminders().map { it.id })
        assertNotNull(repository.getReminder(service.id)!!.doneAt)

        // Einmaliger Termin: kein Folgetermin, zweites Abhaken ändert nichts.
        val once = ReminderEntity(vehicleId = vehicle.id, type = ReminderType.CUSTOM, title = "Vignette kaufen", dueDate = LocalDate.of(2026, 12, 1))
        repository.saveReminder(once)
        assertNull(repository.completeReminder(once.id))
        assertNull(repository.completeReminder(once.id))
    }

    @Test
    fun `Fahrzeug loeschen entfernt auch Versicherung, Unfaelle und Termine`() = runBlocking {
        repository.saveInsurance(
            InsuranceEntity(
                vehicleId = vehicle.id, coverage = Coverage.LIABILITY, periodStart = LocalDate.of(2026, 1, 1),
                periodEnd = LocalDate.of(2026, 12, 31), premiumCents = 30_000,
            ),
            emptyList(), emptySet(), remindCancellation = true,
        )
        repository.saveAccident(AccidentEntity(vehicleId = vehicle.id, date = LocalDate.of(2026, 5, 3)), emptyList(), emptySet())
        repository.deleteVehicle(vehicle.id)
        assertTrue(repository.ledger.first().isEmpty())
        assertTrue(repository.openReminders().isEmpty())
    }
}
