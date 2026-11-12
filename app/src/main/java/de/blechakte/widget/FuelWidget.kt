package de.blechakte.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import de.blechakte.BlechakteApp
import de.blechakte.MainActivity
import de.blechakte.R
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Startbildschirm-Widget „Schnell tanken“: ein Tipp öffnet das Tankformular des zuletzt getankten Fahrzeugs. */
class FuelWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Datenbankzugriff nicht auf dem Hauptthread: Broadcast offen halten, bis fertig.
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                update(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Intent-Extra: Fahrzeug, dessen Tankformular geöffnet werden soll. */
        const val EXTRA_FUEL_VEHICLE_ID = "de.blechakte.extra.FUEL_VEHICLE_ID"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Alle platzierten Widgets neu zeichnen (z. B. nach dem Anlegen oder Umbenennen eines Fahrzeugs). */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, FuelWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch { runCatching { update(app, manager, ids) } }
        }

        /** Jüngste Tankung (Datum, bei Gleichstand höherer km-Stand); sonst das erste Fahrzeug; ohne Fahrzeuge null. */
        fun pickVehicle(vehicles: List<VehicleEntity>, latestFuel: Map<String, FuelEntryEntity>): VehicleEntity? =
            vehicles.filter { it.id in latestFuel }
                .maxWithOrNull(
                    compareBy<VehicleEntity>({ latestFuel.getValue(it.id).date }, { latestFuel.getValue(it.id).odometerKm }),
                )
                ?: vehicles.firstOrNull()

        private suspend fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val repository = (context.applicationContext as BlechakteApp).container.repository
            val vehicles = repository.vehicles().first()
            val latest = vehicles.mapNotNull { v -> repository.latestFuel(v.id)?.let { v.id to it } }.toMap()
            val vehicle = pickVehicle(vehicles, latest)
            val views = build(context, vehicle)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun build(context: Context, vehicle: VehicleEntity?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_fuel)
            val open = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (vehicle == null) {
                views.setTextViewText(R.id.widget_title, "Blechakte")
                views.setTextViewText(R.id.widget_subtitle, "Fahrzeug anlegen")
            } else {
                views.setTextViewText(R.id.widget_title, "Tanken")
                views.setTextViewText(R.id.widget_subtitle, vehicle.nickname)
                // Eigene Daten-URI je Fahrzeug, damit die PendingIntents (und ihre Extras) nicht verwechselt werden.
                open.putExtra(EXTRA_FUEL_VEHICLE_ID, vehicle.id)
                    .setData(Uri.parse("blechakte://widget/fuel/${Uri.encode(vehicle.id)}"))
            }
            val pending = PendingIntent.getActivity(
                context, vehicle?.id?.hashCode() ?: 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}
