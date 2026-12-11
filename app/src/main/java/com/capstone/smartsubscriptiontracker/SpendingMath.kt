package com.capstone.smartsubscriptiontracker

import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import java.time.temporal.ChronoUnit

/*
 * All the spending maths for the Analytics page lives here as plain functions,
 * with no Android or Firebase types, so it can be unit tested on a laptop.
 *
 * Rules:
 *  - Only ACTIVE, non-hidden subscriptions count (the screen filters them).
 *  - INR and USD are never mixed: the screen runs everything once per currency.
 *  - "Average cost" converts every billing cycle to a monthly figure first.
 *  - "Projected payments" follow the real renewal dates, so a yearly plan shows
 *    up as one big bar in the month it renews.
 */

const val DAYS_PER_MONTH = 30.4375

data class CostItem(
    val id: String,
    val name: String,
    val serviceId: String,
    val category: String,
    val price: Double,
    val currency: String,
    val cycle: BillingCycle,
    val interval: Int,
    val unit: IntervalUnit,
    val nextRenewal: LocalDate,
    val start: LocalDate = nextRenewal,      // day tracking began
    val archivedOn: LocalDate? = null       // last day it counted
)

fun Subscription.toCostItem(zone: ZoneId = ZoneId.systemDefault()): CostItem = CostItem(
    id = id,
    name = serviceName,
    serviceId = serviceId.orEmpty(),
    category = category.orEmpty().ifBlank { "Other" },
    price = price,
    currency = currency,
    cycle = billingCycle,
    interval = customInterval ?: 1,
    unit = customUnit ?: IntervalUnit.MONTH,
    nextRenewal = nextRenewalDate.toDate().toInstant().atZone(zone).toLocalDate(),
    start = startDate.toDate().toInstant().atZone(zone).toLocalDate(),
    archivedOn = archivedAt?.let { it.toDate().toInstant().atZone(zone).toLocalDate() }
)
enum class Period(val label: String, val months: Int) {
    MONTH("Month", 1),
    QUARTER("Quarter", 3),
    YEAR("Year", 12)
}

/** What this subscription costs per month, averaged over its billing cycle. */
fun CostItem.monthlyCost(): Double {
    val n = interval.coerceAtLeast(1)
    return when (cycle) {
        BillingCycle.MONTHLY -> price
        BillingCycle.QUARTERLY -> price / 3.0
        BillingCycle.YEARLY -> price / 12.0
        BillingCycle.CUSTOM -> when (unit) {
            IntervalUnit.DAY -> price * DAYS_PER_MONTH / n
            IntervalUnit.WEEK -> price * (DAYS_PER_MONTH / 7.0) / n
            IntervalUnit.MONTH -> price / n
            IntervalUnit.YEAR -> price / (12.0 * n)
        }
    }
}

fun CostItem.costFor(period: Period): Double = monthlyCost() * period.months

/** Moves [from] forward by [steps] billing cycles. */
private fun CostItem.shift(from: LocalDate, steps: Long): LocalDate = when (cycle) {
    BillingCycle.MONTHLY -> from.plusMonths(steps)
    BillingCycle.QUARTERLY -> from.plusMonths(3 * steps)
    BillingCycle.YEARLY -> from.plusYears(steps)
    BillingCycle.CUSTOM -> {
        val n = interval.coerceAtLeast(1) * steps
        when (unit) {
            IntervalUnit.DAY -> from.plusDays(n)
            IntervalUnit.WEEK -> from.plusWeeks(n)
            IntervalUnit.MONTH -> from.plusMonths(n)
            IntervalUnit.YEAR -> from.plusYears(n)
        }
    }
}

/** Payment dates on or after [from] and before [to], one per billing cycle, counted from start. */
fun CostItem.chargesBetween(from: LocalDate, to: LocalDate): List<LocalDate> {
    val out = mutableListOf<LocalDate>()
    var date = start
    var guard = 0
    while (date < to && guard++ < 5000) {
        if (!date.isBefore(from)) out += date
        date = shift(date, 1)
    }
    return out
}

/** First day this subscription is no longer paid for. */
fun CostItem.endExclusive(today: LocalDate): LocalDate = (archivedOn ?: today).plusDays(1)

/** Estimated total paid: one charge per billing cycle while it was alive. */
fun CostItem.totalSpent(today: LocalDate): Double {
    if (price <= 0.0 || endExclusive(today).isBefore(start)) return 0.0
    return chargesBetween(start, endExclusive(today)).size * price
}

/** How long this subscription has been (or was) running. */
fun CostItem.activeMonths(today: LocalDate): Double {
    val end = archivedOn ?: today
    val days = ChronoUnit.DAYS.between(start, end).coerceAtLeast(0)
    return days / DAYS_PER_MONTH
}

fun CostItem.averageSpentPerMonth(today: LocalDate): Double {
    val months = activeMonths(today)
    return if (months < 1.0) totalSpent(today) else totalSpent(today) / months
}

/**
 * What this subscription contributes to a per-[period] figure.
 * Active subs use their current price. Archived subs use their historical
 * average per month, so a ₹3,999 one-month trial doesn't look like a bill
 * you still pay.
 */
fun CostItem.scopedCostFor(period: Period, today: LocalDate): Double =
    if (archivedOn != null) averageSpentPerMonth(today) * period.months
    else costFor(period)

/** e.g. "Jan 2024 – Mar 2025" */
fun CostItem.activePeriod(today: LocalDate): String {
    val fmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
    val end = archivedOn ?: today
    return start.format(fmt) + " – " + end.format(fmt)
}

/** The k-th renewal date, counted from the saved next renewal (k = 0 is that date). */
/** The k-th renewal date, counted from the saved next renewal (k = 0 is that date). */
private fun CostItem.renewalNumber(k: Long): LocalDate = shift(nextRenewal, k)

/** Renewal dates d with from <= d < to. Dates before the saved renewal are never invented. */
fun CostItem.renewalsBetween(from: LocalDate, to: LocalDate): List<LocalDate> {
    val out = mutableListOf<LocalDate>()
    var k = 0L
    while (k < 5000) {
        val d = renewalNumber(k)
        if (!d.isBefore(to)) break
        if (!d.isBefore(from)) out += d
        k++
    }
    return out
}

data class Bucket(val label: String, val start: LocalDate, val end: LocalDate, val total: Double)

/**
 * Projected payments grouped for the chart.
 * Month: next 6 months. Quarter: next 4 quarters. Year: next 12 months.
 * The first bucket starts on the 1st of the current month.
 */
fun projectedBuckets(items: List<CostItem>, period: Period, today: LocalDate): List<Bucket> {
    val monthsPerBucket = if (period == Period.QUARTER) 3 else 1
    val count = when (period) {
        Period.MONTH -> 6
        Period.QUARTER -> 4
        Period.YEAR -> 12
    }
    val first = today.withDayOfMonth(1)
    val monthFmt = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
    return List(count) { i ->
        val start = first.plusMonths((i * monthsPerBucket).toLong())
        val end = start.plusMonths(monthsPerBucket.toLong())
        val total = items.sumOf { it.price * it.renewalsBetween(start, end).size }
        val label = if (monthsPerBucket == 1) start.format(monthFmt)
        else start.format(monthFmt) + "–" + end.minusMonths(1).format(monthFmt)
        Bucket(label, start, end, total)
    }
}

/**
 * Estimated payments per month for the [months] months ending with the current one.
 * Archived subscriptions stop at their archive date; nothing after today is counted.
 */
fun historyBuckets(items: List<CostItem>, months: Int, today: LocalDate): List<Bucket> {
    val first = today.withDayOfMonth(1).minusMonths((months - 1).toLong())
    val fmt = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
    return List(months) { i ->
        val start = first.plusMonths(i.toLong())
        val end = start.plusMonths(1)
        val total = items.sumOf { item ->
            val cutoff = minOf(end, item.endExclusive(today))
            item.chargesBetween(start, cutoff).size * item.price
        }
        Bucket(start.format(fmt), start, end, total)
    }
}

data class Slice(val name: String, val amount: Double, val count: Int)

/** Spending per category for the chosen period, biggest first. */
/** Spending per category using a custom cost function, biggest first. */
fun categoryBreakdown(items: List<CostItem>, amount: (CostItem) -> Double): List<Slice> =
    items.groupBy { it.category }
        .map { (name, list) -> Slice(name, list.sumOf(amount), list.size) }
        .sortedByDescending { it.amount }

/** Spending per category for the chosen period, biggest first. */
fun categoryBreakdown(items: List<CostItem>, period: Period): List<Slice> =
    categoryBreakdown(items) { it.costFor(period) }

/** Subscriptions ordered by a custom cost function. */
fun topSpenders(items: List<CostItem>, amount: (CostItem) -> Double): List<CostItem> =
    items.sortedByDescending(amount)

/** Subscriptions ordered by what they cost for the chosen period. */
fun topSpenders(items: List<CostItem>, period: Period): List<CostItem> =
    topSpenders(items) { it.costFor(period) }
data class Upcoming(val item: CostItem, val date: LocalDate)

/** Renewals falling on today or in the next [days] days, soonest first. */
fun upcomingRenewals(items: List<CostItem>, today: LocalDate, days: Long = 30): List<Upcoming> =
    items.mapNotNull { item ->
        item.renewalsBetween(today, today.plusDays(days + 1)).firstOrNull()?.let { Upcoming(item, it) }
    }.sortedBy { it.date }

/* ----------------------------- Formatting ----------------------------- */

private fun localeFor(currency: String): Locale =
    if (currency == "USD") Locale.US else Locale.forLanguageTag("en-IN")

fun currencySymbol(currency: String): String = if (currency == "USD") "$" else "₹"

/** Full amount, e.g. ₹1,499 or $9.99. Whole numbers and big amounts drop the decimals. */
fun formatMoney(amount: Double, currency: String): String {
    val whole = amount % 1.0 == 0.0 || abs(amount) >= 1000
    val format = NumberFormat.getNumberInstance(localeFor(currency)).apply {
        minimumFractionDigits = if (whole) 0 else 2
        maximumFractionDigits = if (whole) 0 else 2
    }
    return currencySymbol(currency) + format.format(amount)
}

/** Short amount for chart labels, e.g. ₹1.2k. */
fun formatCompact(amount: Double, currency: String): String {
    val symbol = currencySymbol(currency)
    return when {
        amount >= 100_000 -> symbol + trim(amount / 100_000) + "L"
        amount >= 1000 -> symbol + trim(amount / 1000) + "k"
        else -> symbol + amount.toLong()
    }
}

private fun trim(v: Double): String {
    val s = String.format(Locale.US, "%.1f", v)
    return if (s.endsWith(".0")) s.dropLast(2) else s
}