package de.blechakte.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.blechakte.domain.EntryKind
import de.blechakte.ui.attachments.AttachmentViewerScreen
import de.blechakte.ui.entries.CostEditScreen
import de.blechakte.ui.entries.FuelEditScreen
import de.blechakte.ui.export.ExportScreen
import de.blechakte.ui.records.AccidentEditScreen
import de.blechakte.ui.records.InsuranceEditScreen
import de.blechakte.ui.records.TaxEditScreen
import de.blechakte.ui.reminders.ReminderEditScreen
import de.blechakte.ui.search.SearchScreen
import de.blechakte.ui.settings.SettingsScreen
import de.blechakte.ui.vehicles.VehicleDetailScreen
import de.blechakte.ui.vehicles.VehicleEditScreen
import de.blechakte.ui.vehicles.VehicleListScreen
import kotlinx.serialization.Serializable

@Serializable object VehicleListRoute
@Serializable data class VehicleEditRoute(val vehicleId: String? = null)
/** @param tab 0 = Einträge, 1 = Termine, 2 = Statistik */
@Serializable data class VehicleDetailRoute(val vehicleId: String, val tab: Int = 0)
@Serializable data class ReminderEditRoute(val vehicleId: String, val reminderId: String? = null)
@Serializable data class FuelEditRoute(val vehicleId: String, val entryId: String? = null)
@Serializable data class CostEditRoute(val vehicleId: String, val entryId: String? = null, val accidentId: String? = null)
@Serializable data class AccidentEditRoute(val vehicleId: String, val entryId: String? = null)
@Serializable data class InsuranceEditRoute(val vehicleId: String, val entryId: String? = null)
@Serializable data class TaxEditRoute(val vehicleId: String, val entryId: String? = null)
@Serializable data class AttachmentRoute(val attachmentId: String)
@Serializable data class SearchRoute(val vehicleId: String? = null)
@Serializable object ExportRoute
@Serializable object SettingsRoute

/**
 * @param openVehicleId Fahrzeug, dessen Termine geöffnet werden sollen (aus einer Benachrichtigung).
 * @param openFuelVehicleId Fahrzeug, für das das Tankformular geöffnet werden soll (aus dem Widget).
 */
@Composable
fun BlechakteNavHost(
    openVehicleId: String? = null,
    onOpened: () -> Unit = {},
    openFuelVehicleId: String? = null,
    onFuelOpened: () -> Unit = {},
) {
    val nav = rememberNavController()
    LaunchedEffect(openVehicleId) {
        if (openVehicleId != null) {
            nav.navigate(VehicleDetailRoute(openVehicleId, tab = 1)) { launchSingleTop = true }
            onOpened()
        }
    }
    LaunchedEffect(openFuelVehicleId) {
        if (openFuelVehicleId != null) {
            // Erst die Fahrzeugansicht, darüber das Formular: „Zurück“ landet in der Fahrzeugansicht.
            nav.navigate(VehicleDetailRoute(openFuelVehicleId)) { launchSingleTop = true }
            nav.navigate(FuelEditRoute(openFuelVehicleId))
            onFuelOpened()
        }
    }
    val back: () -> Unit = { nav.popBackStack() }
    val openEntry: (de.blechakte.domain.LedgerEntry) -> Unit = { e ->
        when (e.kind) {
            EntryKind.FUEL -> nav.navigate(FuelEditRoute(e.vehicleId, e.id))
            EntryKind.COST -> nav.navigate(CostEditRoute(e.vehicleId, e.id))
            EntryKind.INSURANCE -> nav.navigate(InsuranceEditRoute(e.vehicleId, e.id))
            EntryKind.TAX -> nav.navigate(TaxEditRoute(e.vehicleId, e.id))
            // Die Erstattung gehört zum Unfall und wird dort bearbeitet.
            EntryKind.ACCIDENT, EntryKind.REIMBURSEMENT -> nav.navigate(AccidentEditRoute(e.vehicleId, e.accidentId))
        }
    }

    NavHost(navController = nav, startDestination = VehicleListRoute) {
        composable<VehicleListRoute> {
            VehicleListScreen(
                onOpen = { nav.navigate(VehicleDetailRoute(it)) },
                onAdd = { nav.navigate(VehicleEditRoute()) },
                onSearch = { nav.navigate(SearchRoute()) },
                onExport = { nav.navigate(ExportRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<VehicleEditRoute> {
            VehicleEditScreen(
                onBack = back,
                onSaved = { id ->
                    // Neues Fahrzeug: direkt in die Detailansicht; bearbeitetes: zurück.
                    if (!nav.popBackStack(VehicleDetailRoute(id), inclusive = false)) {
                        nav.navigate(VehicleDetailRoute(id)) { popUpTo(VehicleListRoute) }
                    }
                },
                onDeleted = { nav.popBackStack(VehicleListRoute, inclusive = false) },
            )
        }
        composable<VehicleDetailRoute> {
            VehicleDetailScreen(
                onBack = back,
                onEditVehicle = { nav.navigate(VehicleEditRoute(it)) },
                onAddFuel = { nav.navigate(FuelEditRoute(it)) },
                onAddCost = { nav.navigate(CostEditRoute(it)) },
                onAddInsurance = { nav.navigate(InsuranceEditRoute(it)) },
                onAddTax = { nav.navigate(TaxEditRoute(it)) },
                onAddAccident = { nav.navigate(AccidentEditRoute(it)) },
                onAddReminder = { nav.navigate(ReminderEditRoute(it)) },
                onOpenReminder = { vehicleId, reminderId -> nav.navigate(ReminderEditRoute(vehicleId, reminderId)) },
                onOpenEntry = openEntry,
                onSearch = { nav.navigate(SearchRoute(it)) },
            )
        }
        composable<FuelEditRoute> {
            FuelEditScreen(onBack = back, onOpenAttachment = { nav.navigate(AttachmentRoute(it)) })
        }
        composable<CostEditRoute> {
            CostEditScreen(onBack = back, onOpenAttachment = { nav.navigate(AttachmentRoute(it)) })
        }
        composable<InsuranceEditRoute> {
            InsuranceEditScreen(onBack = back, onOpenAttachment = { nav.navigate(AttachmentRoute(it)) })
        }
        composable<TaxEditRoute> {
            TaxEditScreen(onBack = back, onOpenAttachment = { nav.navigate(AttachmentRoute(it)) })
        }
        composable<AccidentEditRoute> {
            AccidentEditScreen(
                onBack = back,
                onOpenAttachment = { nav.navigate(AttachmentRoute(it)) },
                onAddCost = { vehicleId, accidentId -> nav.navigate(CostEditRoute(vehicleId, accidentId = accidentId)) },
                onOpenCost = { vehicleId, costId -> nav.navigate(CostEditRoute(vehicleId, costId)) },
            )
        }
        composable<ReminderEditRoute> { ReminderEditScreen(onBack = back) }
        composable<AttachmentRoute> { AttachmentViewerScreen(onBack = back) }
        composable<SearchRoute> { SearchScreen(onBack = back, onOpenEntry = openEntry) }
        composable<ExportRoute> { ExportScreen(onBack = back) }
        composable<SettingsRoute> { SettingsScreen(onBack = back) }
    }
}
