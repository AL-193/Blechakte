package de.blechakte.data

import android.Manifest
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.ReminderEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import de.blechakte.domain.ReminderType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderNotifierTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val repository = app.container.repository
    private val notifier = app.container.reminderNotifier
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val vehicle = VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL)
    private val hu = ReminderEntity(
        vehicleId = vehicle.id, type = ReminderType.INSPECTION, title = "HU/AU",
        dueDate = LocalDate.of(2026, 12, 1), notifyDaysBefore = 14,
    )

    @Before
    fun setUp() = runBlocking {
        repository.saveVehicle(vehicle)
        repository.saveReminder(hu)
        repository.saveReminder(
            ReminderEntity(vehicleId = vehicle.id, type = ReminderType.SERVICE, title = "Inspektion", dueDate = LocalDate.of(2027, 6, 1)),
        )
    }

    private fun texts() = notifications.allNotifications.map {
        "${it.extras.getCharSequence("android.title")} | ${it.extras.getCharSequence("android.text")}"
    }

    @Test
    fun `ohne Erlaubnis keine Benachrichtigung und nichts als gemeldet vermerkt`() = runBlocking {
        assertEquals(0, notifier.check(LocalDate.of(2026, 11, 20)))
        assertTrue(notifications.allNotifications.isEmpty())
        assertEquals(0, repository.getReminder(hu.id)!!.notifiedStage)

        // Sobald die Erlaubnis da ist, wird nachgeholt.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(1, notifier.check(LocalDate.of(2026, 11, 20)))
    }

    @Test
    fun `je Termin einmal bei bald faellig und einmal bei ueberfaellig`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        assertEquals(0, notifier.check(LocalDate.of(2026, 11, 1))) // noch 30 Tage
        assertEquals(1, notifier.check(LocalDate.of(2026, 11, 20))) // 11 Tage vorher
        assertEquals(listOf("Bulli: HU/AU | Fällig in 11 Tagen (01.12.2026)"), texts())
        assertEquals(0, notifier.check(LocalDate.of(2026, 11, 21))) // nicht täglich wiederholen

        assertEquals(1, notifier.check(LocalDate.of(2026, 12, 3)))
        assertEquals(listOf("Bulli: HU/AU | Überfällig: seit 2 Tagen überfällig (01.12.2026)"), texts())
        assertEquals(0, notifier.check(LocalDate.of(2026, 12, 10)))

        // Verschobenes Datum: wieder von vorn.
        repository.saveReminder(repository.getReminder(hu.id)!!.copy(dueDate = LocalDate.of(2027, 1, 15)))
        assertEquals(0, repository.getReminder(hu.id)!!.notifiedStage)
        assertEquals(1, notifier.check(LocalDate.of(2027, 1, 10)))
    }

    @Test
    fun `Termin nach km-Stand und erledigte Termine`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val oil = ReminderEntity(vehicleId = vehicle.id, type = ReminderType.CUSTOM, title = "Ölwechsel", dueOdometerKm = 120_000)
        repository.saveReminder(oil)
        assertEquals(0, notifier.check(LocalDate.of(2026, 6, 1))) // km-Stand unbekannt

        repository.saveFuel(
            FuelEntryEntity(
                vehicleId = vehicle.id, date = LocalDate.of(2026, 6, 2), odometerKm = 119_300,
                unit = EnergyUnit.LITER, quantity = 40.0, totalCents = 6000,
            ),
            emptyList(), emptySet(),
        )
        assertEquals(1, notifier.check(LocalDate.of(2026, 6, 2)))
        assertEquals(listOf("Bulli: Ölwechsel | Fällig in 700 km (bei 120.000 km)"), texts())

        // Abgehakte Termine melden sich nicht mehr.
        repository.completeReminder(hu.id)
        assertEquals(0, notifier.check(LocalDate.of(2026, 12, 24)))
    }
}
