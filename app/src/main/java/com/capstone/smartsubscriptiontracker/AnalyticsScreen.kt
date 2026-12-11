package com.capstone.smartsubscriptiontracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.data.Subscription
import com.capstone.smartsubscriptiontracker.data.SubscriptionStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import com.capstone.smartsubscriptiontracker.data.isArchived

// Category colours. Every colour is also named in the legend, so colour is never the only clue.
private val ChartColors = listOf(
    Color(0xFFFFB22E), // amber
    Color(0xFF4F8EF7), // blue
    Color(0xFF2BB5A0), // teal
    Color(0xFF8B7BE8), // violet
    Color(0xFFE86A92), // pink
    Color(0xFFC77D3A)  // copper
)
private val OthersColor = Color(0xFF94A3B8)

private fun Period.noun() = when (this) {
    Period.MONTH -> "month"
    Period.QUARTER -> "quarter"
    Period.YEAR -> "year"
}

private fun Period.suffix() = when (this) {
    Period.MONTH -> "/mo"
    Period.QUARTER -> "/qtr"
    Period.YEAR -> "/yr"
}

@Composable
fun AnalyticsScreen(subs: List<Subscription>?, onOpenArchived: () -> Unit) {
    if (subs == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    var currencyPref by rememberSaveable { mutableStateOf("") }
    var includeArchived by rememberSaveable { mutableStateOf(false) }

    // Only active, visible subscriptions cost money right now.
    // Only active, visible, non-archived subscriptions cost money right now.
    val live = remember(subs) {
        subs.filter {
            !it.hidden && !it.isArchived &&
                    it.status == SubscriptionStatus.ACTIVE && !it.needsDetails
        }
    }
    // Archived ones keep their history but are no longer charged.
    val archived = remember(subs) {
        subs.filter { !it.hidden && it.isArchived && !it.needsDetails }
    }
    val inactiveCount = subs.count { !it.hidden && it.status == SubscriptionStatus.INACTIVE && !it.isArchived }
    val pendingCount = subs.count { !it.hidden && it.needsDetails && !it.isArchived }

    val currencies = remember(live, archived) {
        (live + archived).map { it.currency }.distinct().sortedBy { if (it == "INR") 0 else 1 }
    }
    val currency = currencyPref.takeIf { it in currencies } ?: currencies.firstOrNull() ?: "INR"
    val today = remember { LocalDate.now() }
    val items = remember(live, currency) {
        live.filter { it.currency == currency }.map { it.toCostItem() }
    }
    val archivedItems = remember(archived, currency) {
        archived.filter { it.currency == currency }.map { it.toCostItem() }
    }
    val scopedItems = if (includeArchived) items + archivedItems else items
    val costOf: (CostItem) -> Double = { it.scopedCostFor(period, today) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Analytics",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            if (currencies.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencies.forEach { c ->
                        FilterChip(
                            selected = c == currency,
                            onClick = { currencyPref = c },
                            label = { Text(currencySymbol(c) + " " + c) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        }

        if (archived.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ScopeSelector(
                includeArchived = includeArchived,
                archivedCount = archived.size,
                onChange = { includeArchived = it }
            )
        }
        Spacer(Modifier.height(14.dp))

        if (items.isEmpty()) {
            if (archivedItems.isEmpty()) {
                EmptyAnalytics(
                    hasInactive = inactiveCount > 0,
                    hasPending = pendingCount > 0,
                    hasArchived = archived.isNotEmpty()
                )
                return@Column
            }
            if (!includeArchived) {
                ArchivedOnlyAnalytics(
                    count = archivedItems.size,
                    total = archivedItems.sumOf { it.totalSpent(today) },
                    currency = currency,
                    onInclude = { includeArchived = true }
                )
                return@Column
            }
        }

        if (scopedItems.isNotEmpty()) {
            PeriodSelector(selected = period, onSelect = { period = it })
            Spacer(Modifier.height(14.dp))

            val total = scopedItems.sumOf(costOf)
            val ranked = topSpenders(scopedItems, costOf)
            val upcoming = remember(items) { upcomingRenewals(items, today) }

            HeroCard(
                period = period,
                total = total,
                count = scopedItems.size,
                currency = currency,
                inactiveCount = inactiveCount,
                pendingCount = pendingCount,
                archivedCount = if (includeArchived) archivedItems.size else 0
            )
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val top = ranked.first()
                StatTile(
                    label = "Highest cost",
                    value = top.name,
                    detail = formatMoney(costOf(top), currency) + period.suffix(),
                    modifier = Modifier.weight(1f)
                )
                val next = upcoming.firstOrNull()
                StatTile(
                    label = "Next renewal",
                    value = next?.item?.name ?: "None soon",
                    detail = if (next != null) relativeDay(today, next.date) else "Nothing in 30 days",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))

            // ---- Upcoming payments chart ----
            val buckets = remember(items, period) { projectedBuckets(items, period, today) }
            var selectedBar by remember(period) { mutableStateOf(0) }
            val bucketTitle = when (period) {
                Period.MONTH -> "Next 6 months"
                Period.QUARTER -> "Next 4 quarters"
                Period.YEAR -> "Next 12 months"
            }
            SectionCard(
                title = "Payments ahead",
                subtitle = "$bucketTitle, based on your renewal dates" +
                        if (items.isEmpty()) " · no active subscriptions" else ""
            ) {
                if (items.isEmpty()) {
                    Text(
                        "Archived subscriptions don't renew, so there is nothing to project ahead.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val b = buckets[selectedBar.coerceIn(0, buckets.lastIndex)]
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = b.label + " " + b.start.year,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatMoney(b.total, currency),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    BarChart(
                        buckets = buckets,
                        currency = currency,
                        selected = selectedBar,
                        onSelect = { selectedBar = it }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Tap a bar to see that period. Yearly plans show up in the month they renew.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- Category breakdown ----
            // ---- Category breakdown ----
            val slices = groupSmallCategories(categoryBreakdown(scopedItems, costOf))
            SectionCard(
                title = "By category",
                subtitle = "Share of your spending per " + period.noun() +
                        if (includeArchived) " · archived at historical average" else ""
            ) {
                CategoryBreakdown(slices = slices, total = total, currency = currency)
            }
            Spacer(Modifier.height(12.dp))

            // ---- Top subscriptions ----
            SectionCard(title = "Biggest subscriptions", subtitle = "Cost per " + period.noun()) {
                val topFive = ranked.take(5)
                val maxCost = costOf(topFive.first()).coerceAtLeast(0.0001)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    topFive.forEach { item ->
                        TopRow(
                            item = item,
                            fraction = (costOf(item) / maxCost).toFloat(),
                            amount = formatMoney(costOf(item), currency) + period.suffix()
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // ---- Upcoming renewals ----
            val due = upcoming.sumOf { it.item.price }
            SectionCard(
                title = "Renewing in 30 days",
                subtitle = if (upcoming.isEmpty()) "Nothing is due" else formatMoney(due, currency) + " due across " + upcoming.size +
                        if (upcoming.size == 1) " renewal" else " renewals"
            ) {
                if (upcoming.isEmpty()) {
                    Text(
                        "You have no renewals in the next 30 days.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        upcoming.take(8).forEach { u -> UpcomingRow(u, today, currency) }
                        if (upcoming.size > 8) {
                            Text(
                                "+ ${upcoming.size - 8} more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ---- Total spent so far (active + archived history) ----
        val archivedLifetime = archivedItems.sumOf { it.totalSpent(today) }
        TotalSpentCard(
            total = scopedItems.sumOf { it.totalSpent(today) },
            activeCount = items.size,
            archivedCount = if (includeArchived) archivedItems.size else 0,
            archivedTotal = archivedLifetime,
            currency = currency
        )
        Spacer(Modifier.height(12.dp))

        // ---- Past spending ----
            val history = remember(scopedItems, includeArchived) {
                historyBuckets(scopedItems, 6, today)
            }
        var historySelected by rememberSaveable { mutableStateOf(5) }
        SectionCard(
            title = "Past spending",
            subtitle = ("Estimated from your billing cycles, last 6 months" +
                    if (includeArchived) " · archived included" else "")
        ) {
            val hb = history[historySelected.coerceIn(0, history.lastIndex)]
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = hb.label + " " + hb.start.year,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatMoney(hb.total, currency),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(12.dp))
            BarChart(
                buckets = history,
                currency = currency,
                selected = historySelected,
                onSelect = { historySelected = it }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Tap a bar for the exact amount. Archived subscriptions stop at their archive date.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))

        // ---- Archived subscriptions ----
        if (archivedItems.isNotEmpty()) {
            SectionCard(
                title = "Archived subscriptions",
                subtitle = if (includeArchived)
                    "${archivedItems.size} kept for your records"
                else
                    "Not counted — switch to \"Include archived\" to add them"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    archivedItems.forEach { ArchivedSpendRow(item = it, today = today, currency = currency) }
                }
                TextButton(onClick = onOpenArchived) { Text("Manage archived") }
            }
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(24.dp))
    }
}

/* ----------------------------- Building blocks ----------------------------- */

@Composable
private fun EmptyAnalytics(hasInactive: Boolean, hasPending: Boolean, hasArchived: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                AppIcons.Analytics, null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Nothing to analyse yet",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                hasPending -> "Add the price and billing period to your subscriptions and they will show up here."
                hasArchived -> "Only archived subscriptions found. Use \"Include archived\" above to see their spending."
                hasInactive -> "Only inactive subscriptions found. Active ones show up here."
                else -> "Add a subscription and your spending charts will appear here."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PeriodSelector(selected: Period, onSelect: (Period) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        Period.entries.forEach { p ->
            val isSelected = p == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(p) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = p.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


@Composable
private fun ScopeSelector(
    includeArchived: Boolean,
    archivedCount: Int,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        listOf(
            false to "Active only",
            true to "Include archived ($archivedCount)"
        ).forEach { (value, label) ->
            val selected = includeArchived == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                    )
                    .clickable(role = Role.Tab) { onChange(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TotalSpentCard(
    total: Double,
    activeCount: Int,
    archivedCount: Int,
    archivedTotal: Double,
    currency: String
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .padding(20.dp)
    ) {
        Text(
            text = "Total spent so far",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatMoney(total, currency),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Across $activeCount active" +
                    (if (archivedCount > 0) " and $archivedCount archived" else "") +
                    " subscriptions. Estimate: past charges use today's price.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (archivedCount > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Archived history: " + formatMoney(archivedTotal, currency),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArchivedOnlyAnalytics(
    count: Int,
    total: Double,
    currency: String,
    onInclude: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                AppIcons.Archive, null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Only archived subscriptions",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "You have $count archived with about ${formatMoney(total, currency)} of recorded spending.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onInclude, shape = RoundedCornerShape(16.dp)) {
            Text("Include archived", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ArchivedSpendRow(item: CostItem, today: LocalDate, currency: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceLogo(serviceId = item.serviceId, name = item.name, size = 38.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.activePeriod(today),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatMoney(item.totalSpent(today), currency),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = formatMoney(item.averageSpentPerMonth(today), currency) + "/mo",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HeroCard(
    period: Period,
    total: Double,
    count: Int,
    currency: String,
    inactiveCount: Int,
    pendingCount: Int,
    archivedCount: Int = 0
)  {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(20.dp))
            .padding(20.dp)
    ) {
        Text(
            text = "Average spend per " + period.noun(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatMoney(total, currency),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.height(6.dp))
        val noun = when {
            archivedCount > 0 -> if (count == 1) "subscription" else "subscriptions"
            count == 1 -> "active subscription"
            else -> "active subscriptions"
        }
        Text(
            text = "$count $noun · about " + formatMoney(total / count, currency) + " each",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Billing cycles are averaged, so a yearly plan is spread over 12 months." +
                    (if (archivedCount > 0) " $archivedCount archived counted at their historical average." else "") +
                    (if (inactiveCount > 0) " $inactiveCount inactive not counted." else "") +
                    (if (pendingCount > 0) " $pendingCount waiting for details." else ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, detail: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .padding(14.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .padding(16.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        content()
    }
}

/* --------------------------------- Charts --------------------------------- */

@Composable
private fun BarChart(buckets: List<Bucket>, currency: String, selected: Int, onSelect: (Int) -> Unit) {
    val max = (buckets.maxOfOrNull { it.total } ?: 0.0).coerceAtLeast(1.0)
    val showValues = buckets.size <= 6
    val barArea = 130.dp

    Row(
        modifier = Modifier.fillMaxWidth().height(barArea + 60.dp),
        horizontalArrangement = Arrangement.spacedBy(if (showValues) 10.dp else 4.dp)
    ) {
        buckets.forEachIndexed { i, b ->
            val isSelected = i == selected
            val fraction = (b.total / max).toFloat()
            val barHeight = if (b.total > 0) maxOf(barArea * fraction, 6.dp) else 2.dp
            val barColor = when {
                b.total <= 0.0 -> MaterialTheme.colorScheme.outlineVariant
                isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = "Show " + b.label) { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                if (showValues) {
                    Text(
                        text = if (b.total > 0) formatCompact(b.total, currency) else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (showValues) 0.7f else 0.8f)
                        .height(barHeight)
                        .background(barColor, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = b.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

/** Keeps the five biggest categories and folds the rest into "Others". */
private fun groupSmallCategories(slices: List<Slice>): List<Slice> {
    if (slices.size <= 6) return slices
    val top = slices.take(5)
    val rest = slices.drop(5)
    return top + Slice("Others", rest.sumOf { it.amount }, rest.sumOf { it.count })
}

@Composable
private fun CategoryBreakdown(slices: List<Slice>, total: Double, currency: String) {
    fun colorAt(i: Int, s: Slice) = if (s.name == "Others") OthersColor else ChartColors[i % ChartColors.size]
    val safeTotal = total.coerceAtLeast(0.0001)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 24.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2, stroke / 2)
                val gap = if (slices.size > 1) 3f else 0f
                var start = -90f
                slices.forEachIndexed { i, s ->
                    val sweep = (s.amount / safeTotal * 360.0).toFloat()
                    if (sweep > gap) {
                        drawArc(
                            color = colorAt(i, s),
                            startAngle = start + gap / 2,
                            sweepAngle = sweep - gap,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke)
                        )
                    }
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${slices.size}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (slices.size == 1) "category" else "categories",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            slices.forEachIndexed { i, s ->
                val pct = (s.amount / safeTotal * 100).roundToInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(colorAt(i, s), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        s.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    // Exact amounts per category, for anyone who wants the numbers.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        slices.forEach { s ->
            Row {
                Text(
                    s.name + " (" + s.count + ")",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    formatMoney(s.amount, currency),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TopRow(item: CostItem, fraction: Float, amount: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ServiceLogo(serviceId = item.serviceId, name = item.name, size = 38.dp)
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        }
        Text(
            amount,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun relativeDay(today: LocalDate, date: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days <= 0L -> "Today"
        days == 1L -> "Tomorrow"
        else -> "In $days days"
    }
}

@Composable
private fun UpcomingRow(u: Upcoming, today: LocalDate, currency: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ServiceLogo(serviceId = u.item.serviceId, name = u.item.name, size = 38.dp)
        Column(Modifier.weight(1f)) {
            Text(
                u.item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                u.date.format(DateTimeFormatter.ofPattern("EEE, d MMM")) + " · " + relativeDay(today, u.date),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            formatMoney(u.item.price, currency),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}