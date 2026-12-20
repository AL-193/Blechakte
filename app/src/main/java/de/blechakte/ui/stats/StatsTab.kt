package de.blechakte.ui.stats

import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.CostGroup
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.MonthBucket
import de.blechakte.domain.Statistics
import de.blechakte.domain.StatsFilter
import de.blechakte.ui.common.Period
import de.blechakte.ui.common.SwitchRow
import de.blechakte.ui.theme.ChartColors
import java.time.format.DateTimeFormatter
import java.util.Locale

fun CostGroup.color(): Color = when (this) {
    CostGroup.FUEL -> ChartColors.fuel
    CostGroup.MAINTENANCE -> ChartColors.maintenance
    CostGroup.FIXED -> ChartColors.fixed
    CostGroup.ACCIDENT -> ChartColors.accident
    CostGroup.OTHER -> ChartColors.other
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsTab(entries: List<LedgerEntry>, vehicle: VehicleEntity?) {
    var period by rememberSaveable { mutableStateOf(Period.LAST_12_MONTHS) }
    var groups by rememberSaveable { mutableStateOf(CostGroup.entries.toSet()) }
    var includeExcluded by rememberSaveable { mutableStateOf(false) }
    val (from, to) = period.range()
    val filter = StatsFilter(from = from, to = to, groups = groups, includeExcluded = includeExcluded)
    val result = remember(entries, filter) { Statistics.compute(entries, filter) }
    val hasExcluded = remember(entries) { entries.any { it.excludeFromCosts } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Period.entries.forEach { p -> FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label) }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CostGroup.entries.forEach { g ->
                FilterChip(
                    selected = g in groups,
                    onClick = { groups = if (g in groups && groups.size > 1) groups - g else groups + g },
                    label = { Text(g.label) },
                    leadingIcon = { Box(Modifier.size(10.dp).background(g.color(), CircleShape)) },
                )
            }
        }
        if (hasExcluded) {
            SwitchRow(
                "Ausgeschlossene Tankkarten-Kosten einbeziehen", includeExcluded, { includeExcluded = it },
                supporting = "Zeigt die vollen Kosten des Fahrzeugs",
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 2,
        ) {
            result.consumptionPer100Km.forEach { (unit, value) ->
                val trailer = result.trailerConsumption[unit]
                Kpi(
                    "Verbrauch", "${Formats.decimal(value, 1)} ${unit.consumptionLabel}",
                    trailer?.withoutPer100Km?.let { "ohne Anhänger ${Formats.decimal(it, 1)}" },
                )
                if (trailer != null) {
                    val extra = trailer.extraPer100Km
                    Kpi(
                        "Mit Anhänger", "${Formats.decimal(trailer.withPer100Km, 1)} ${unit.consumptionLabel}",
                        detail = Formats.km(trailer.withKm),
                        emphasis = extra?.let { (if (it >= 0) "+" else "−") + "${Formats.decimal(kotlin.math.abs(it), 1)} ${unit.consumptionLabel}" },
                    )
                }
            }
            if (result.consumptionPer100Km.isEmpty() && CostGroup.FUEL in groups) {
                Kpi("Verbrauch", "–", "braucht zwei Volltankungen")
            }
            result.energyCostPer100KmCents?.let { Kpi("Spritkosten", "${Formats.euro(it.toLong())} / 100 km") }
            result.totalCostPerKmCents?.let { Kpi("Kosten je km", "${Formats.decimal(it / 100.0, 2)} €/km") }
            result.distanceKm?.let { Kpi("Gefahren", Formats.km(it)) }
            Kpi("Summe", Formats.euro(result.totalCents))
            result.mostExpensiveMonth?.let { Kpi("Teuerster Monat", Formats.month(it.month), Formats.euro(it.totalCents)) }
        }

        if (result.months.isNotEmpty()) {
            Text("Kosten je Monat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            MonthlyChart(result.months, groups)
        } else {
            Text("Im gewählten Zeitraum gibt es keine Kosten.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (CostGroup.FIXED in groups && entries.any { it.periodEnd != null }) {
            Text(
                "Versicherung und Kfz-Steuer sind anteilig auf die Monate ihres Zeitraums verteilt und zählen bis heute.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (vehicle?.purchasePriceCents != null) {
            Text(
                "Kaufpreis ${Formats.euro(vehicle.purchasePriceCents)} ist in den Kosten nicht enthalten.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.FlowRowScope.Kpi(
    label: String,
    value: String,
    detail: String? = null,
    /** Hervorgehobener Teil vor [detail], z. B. der Mehrverbrauch mit Anhänger. */
    emphasis: String? = null,
) {
    Card(Modifier.weight(1f)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
            if (detail != null || emphasis != null) {
                val error = MaterialTheme.colorScheme.error
                Text(
                    buildAnnotatedString {
                        if (emphasis != null) {
                            withStyle(SpanStyle(color = error)) { append(emphasis) }
                            if (detail != null) append(" · ")
                        }
                        if (detail != null) append(detail)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val monthLabel = DateTimeFormatter.ofPattern("MMM", Locale.GERMANY)

/** Gestapelte Monatsbalken je Kostengruppe. Antippen zeigt die Werte des Monats. */
@Composable
private fun MonthlyChart(months: List<MonthBucket>, groups: Set<CostGroup>) {
    var selected by remember(months) { mutableStateOf(months.lastIndex) }
    val slot = 36.dp
    val chartHeight = 180.dp
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val measurer = rememberTextMeasurer()
    val scroll = rememberScrollState()
    LaunchedEffect(months.size) { scroll.scrollTo(scroll.maxValue) }
    // Höhe nach den positiven Anteilen: eine Erstattung (negativ) darf den Balken nicht über das Diagramm schieben.
    val maxCents = months.maxOf { m -> m.centsByGroup.filterKeys { it in groups }.values.filter { it > 0 }.sum() }.coerceAtLeast(1)
    val slotPx = with(LocalDensity.current) { slot.toPx() }
    val order = CostGroup.entries.filter { it in groups }

    Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
        Canvas(
            Modifier
                .width(slot * months.size)
                .height(chartHeight + 32.dp)
                .pointerInput(months) {
                    detectTapGestures { pos -> selected = (pos.x / slotPx).toInt().coerceIn(0, months.lastIndex) }
                },
        ) {
            val chartH = chartHeight.toPx()
            val barW = slotPx * 0.6f
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            listOf(0.5f, 1f).forEach { f ->
                val y = chartH - chartH * f
                drawLine(axisColor, Offset(0f, y), Offset(size.width, y), pathEffect = dash)
            }
            drawLine(axisColor, Offset(0f, chartH), Offset(size.width, chartH))
            months.forEachIndexed { i, m ->
                val x = i * slotPx
                if (i == selected) drawRect(highlight, Offset(x, 0f), Size(slotPx, chartH))
                var top = chartH
                order.forEach { g ->
                    val cents = m.centsByGroup[g] ?: 0L
                    if (cents > 0) {
                        val h = chartH * cents / maxCents
                        drawRect(g.color(), Offset(x + (slotPx - barW) / 2, top - h), Size(barW, h))
                        top -= h
                    }
                }
                val label = if (m.month.monthValue == 1 || i == 0) "${m.month.format(monthLabel)}\n${m.month.year % 100}" else m.month.format(monthLabel)
                val layout = measurer.measure(label, TextStyle(fontSize = 10.sp, color = labelColor))
                drawText(layout, topLeft = Offset(x + (slotPx - layout.size.width) / 2, chartH + 4.dp.toPx()))
            }
        }
    }
    Text(
        "Gestrichelte Linie oben: ${Formats.euro(maxCents)}, Mitte: ${Formats.euro(maxCents / 2)}",
        style = MaterialTheme.typography.bodySmall,
        color = labelColor,
    )

    months.getOrNull(selected)?.let { m ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text(Formats.month(m.month), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(Formats.euro(m.totalCents), style = MaterialTheme.typography.titleSmall)
                }
                order.forEach { g ->
                    Row {
                        Box(Modifier.padding(top = 5.dp, end = 8.dp).size(10.dp).background(g.color(), CircleShape))
                        Text(g.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(Formats.euro(m.centsByGroup[g] ?: 0L), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
