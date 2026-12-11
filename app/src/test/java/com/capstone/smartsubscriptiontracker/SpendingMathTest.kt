package com.capstone.smartsubscriptiontracker

import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpendingMathTest {

    private fun item(
        price: Double,
        cycle: BillingCycle = BillingCycle.MONTHLY,
        interval: Int = 1,
        unit: IntervalUnit = IntervalUnit.MONTH,
        renewal: LocalDate = LocalDate.of(2026, 11, 20),
        category: String = "Entertainment",
        name: String = "Test",
        start: LocalDate = renewal,
        archivedOn: LocalDate? = null
    ) = CostItem(
        id = name, name = name, serviceId = "", category = category,
        price = price, currency = "INR", cycle = cycle,
        interval = interval, unit = unit, nextRenewal = renewal,
        start = start, archivedOn = archivedOn
    )
    // ---- monthly cost for every billing cycle ----

    @Test fun monthly_isThePrice() =
        assertEquals(649.0, item(649.0).monthlyCost(), 0.001)

    @Test fun quarterly_isOneThird() =
        assertEquals(100.0, item(300.0, BillingCycle.QUARTERLY).monthlyCost(), 0.001)

    @Test fun yearly_isOneTwelfth() =
        assertEquals(100.0, item(1200.0, BillingCycle.YEARLY).monthlyCost(), 0.001)

    @Test fun custom_everySixMonths() =
        assertEquals(500.0, item(3000.0, BillingCycle.CUSTOM, 6, IntervalUnit.MONTH).monthlyCost(), 0.001)

    @Test fun custom_everyTwoWeeks() =
        assertEquals(217.41, item(100.0, BillingCycle.CUSTOM, 2, IntervalUnit.WEEK).monthlyCost(), 0.01)

    @Test fun custom_every30Days() =
        assertEquals(101.458, item(100.0, BillingCycle.CUSTOM, 30, IntervalUnit.DAY).monthlyCost(), 0.01)

    @Test fun custom_everyTwoYears() =
        assertEquals(50.0, item(1200.0, BillingCycle.CUSTOM, 2, IntervalUnit.YEAR).monthlyCost(), 0.001)

    @Test fun period_scalesTheMonthlyCost() {
        val yearly = item(1200.0, BillingCycle.YEARLY)
        assertEquals(100.0, yearly.costFor(Period.MONTH), 0.001)
        assertEquals(300.0, yearly.costFor(Period.QUARTER), 0.001)
        assertEquals(1200.0, yearly.costFor(Period.YEAR), 0.001)
    }

    // ---- renewal dates ----

    @Test fun monthlyRenewals_clampToMonthEnd() {
        val i = item(100.0, renewal = LocalDate.of(2026, 1, 31))
        val dates = i.renewalsBetween(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 1))
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)
            ),
            dates
        )
    }

    @Test fun oldRenewalDate_isRolledForward() {
        val i = item(100.0, renewal = LocalDate.of(2026, 8, 10))
        val dates = i.renewalsBetween(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1))
        assertEquals(listOf(LocalDate.of(2026, 11, 10)), dates)
    }

    @Test fun renewalsAreNeverInventedBeforeTheSavedDate() {
        val i = item(100.0, renewal = LocalDate.of(2026, 11, 20))
        assertTrue(i.renewalsBetween(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 20)).isEmpty())
    }

    // ---- chart buckets ----

    @Test fun monthBuckets_sixMonthsStartingThisMonth() {
        val today = LocalDate.of(2026, 11, 12)
        val buckets = projectedBuckets(listOf(item(100.0)), Period.MONTH, today)
        assertEquals(6, buckets.size)
        assertEquals(LocalDate.of(2026, 11, 1), buckets.first().start)
        assertTrue(buckets.all { it.total == 100.0 })
    }

    @Test fun passedRenewalThisMonth_stillCountsInThisMonth() {
        val today = LocalDate.of(2026, 11, 12)
        val buckets = projectedBuckets(
            listOf(item(100.0, renewal = LocalDate.of(2026, 11, 3))), Period.MONTH, today
        )
        assertEquals(100.0, buckets.first().total, 0.001)
    }

    @Test fun yearlyPlan_showsUpOnlyInItsRenewalMonth() {
        val today = LocalDate.of(2026, 11, 12)
        val yearly = item(1200.0, BillingCycle.YEARLY, renewal = LocalDate.of(2026, 3, 15))
        val buckets = projectedBuckets(listOf(yearly), Period.YEAR, today)
        assertEquals(12, buckets.size)
        // Nov, Dec, Jan, Feb, Mar -> March 2027 is index 4
        assertEquals(1200.0, buckets[4].total, 0.001)
        assertEquals(1200.0, buckets.sumOf { it.total }, 0.001)
    }

    @Test fun quarterBuckets_groupThreeMonths() {
        val today = LocalDate.of(2026, 11, 12)
        val buckets = projectedBuckets(listOf(item(100.0)), Period.QUARTER, today)
        assertEquals(4, buckets.size)
        assertTrue(buckets.all { it.total == 300.0 })
    }

    @Test fun noSubscriptions_giveZeroBuckets() {
        val buckets = projectedBuckets(emptyList(), Period.YEAR, LocalDate.of(2026, 11, 12))
        assertEquals(12, buckets.size)
        assertTrue(buckets.all { it.total == 0.0 })
    }

    // ---- breakdown, ranking, upcoming ----

    @Test fun categories_areSummedAndSortedBiggestFirst() {
        val items = listOf(
            item(100.0, category = "Music", name = "A"),
            item(250.0, category = "Entertainment", name = "B"),
            item(200.0, category = "Music", name = "C")
        )
        val slices = categoryBreakdown(items, Period.MONTH)
        assertEquals(listOf("Music", "Entertainment"), slices.map { it.name })
        assertEquals(300.0, slices[0].amount, 0.001)
        assertEquals(2, slices[0].count)
    }

    @Test fun topSpenders_useMonthlyAverage() {
        val cheapMonthly = item(100.0, name = "Cheap")
        val bigYearly = item(1800.0, BillingCycle.YEARLY, name = "Yearly") // 150 / month
        assertEquals(listOf("Yearly", "Cheap"), topSpenders(listOf(cheapMonthly, bigYearly), Period.MONTH).map { it.name })
    }

    @Test fun upcoming_onlyNext30Days_soonestFirst() {
        val today = LocalDate.of(2026, 11, 12)
        val soon = item(100.0, renewal = LocalDate.of(2026, 11, 20), name = "Soon")
        val today0 = item(100.0, renewal = today, name = "Today")
        val later = item(100.0, renewal = LocalDate.of(2027, 1, 5), name = "Later")
        val result = upcomingRenewals(listOf(soon, later, today0), today)
        assertEquals(listOf("Today", "Soon"), result.map { it.item.name })
    }

    // ---- formatting ----

    @Test fun compactAmounts() {
        assertEquals("₹850", formatCompact(850.0, "INR"))
        assertEquals("₹1.2k", formatCompact(1200.0, "INR"))
        assertEquals("₹2k", formatCompact(2000.0, "INR"))
        assertEquals("₹1.5L", formatCompact(150000.0, "INR"))
        assertEquals("$9", formatCompact(9.5, "USD"))
    }

    // ---- lifetime spend / history ----

    @Test fun activeMonthly_countsChargesFromStartUntilToday() {
        val today = LocalDate.of(2026, 4, 4)
        val i = item(100.0, renewal = LocalDate.of(2026, 1, 5), start = LocalDate.of(2026, 1, 5))
        // Jan 5, Feb 5, Mar 5 — Apr 5 has not happened yet
        assertEquals(300.0, i.totalSpent(today), 0.001)
    }

    @Test fun chargeOnToday_counts() {
        val today = LocalDate.of(2026, 4, 5)
        val i = item(100.0, renewal = LocalDate.of(2026, 1, 5), start = LocalDate.of(2026, 1, 5))
        assertEquals(400.0, i.totalSpent(today), 0.001)
    }

    @Test fun archived_stopsAtArchiveDate() {
        val today = LocalDate.of(2026, 6, 1)
        val i = item(
            100.0, renewal = LocalDate.of(2026, 1, 5),
            start = LocalDate.of(2026, 1, 5), archivedOn = LocalDate.of(2026, 3, 20)
        )
        // Jan 5, Feb 5, Mar 5 — nothing in April or May
        assertEquals(300.0, i.totalSpent(today), 0.001)
    }

    @Test fun yearly_countsOneChargePerYear() {
        val today = LocalDate.of(2025, 12, 1)
        val i = item(
            1200.0, BillingCycle.YEARLY,
            renewal = LocalDate.of(2024, 1, 5), start = LocalDate.of(2024, 1, 5)
        )
        assertEquals(2400.0, i.totalSpent(today), 0.001)
    }

    @Test fun archivedBeforeStart_spendsNothing() {
        val i = item(
            100.0, renewal = LocalDate.of(2026, 1, 5),
            start = LocalDate.of(2026, 1, 5), archivedOn = LocalDate.of(2025, 12, 1)
        )
        assertEquals(0.0, i.totalSpent(LocalDate.of(2026, 6, 1)), 0.001)
    }

    @Test fun historyBuckets_countOnlyPastCharges() {
        val today = LocalDate.of(2026, 4, 10)
        val i = item(100.0, renewal = LocalDate.of(2026, 1, 1), start = LocalDate.of(2026, 1, 1))
        val buckets = historyBuckets(listOf(i), 4, today)
        assertEquals(listOf(100.0, 100.0, 100.0, 100.0), buckets.map { it.total })
    }

    @Test fun historyBuckets_stopForArchived() {
        val today = LocalDate.of(2026, 4, 10)
        val i = item(
            100.0, renewal = LocalDate.of(2026, 1, 1),
            start = LocalDate.of(2026, 1, 1), archivedOn = LocalDate.of(2026, 3, 15)
        )
        val buckets = historyBuckets(listOf(i), 4, today)
        assertEquals(listOf(100.0, 100.0, 100.0, 0.0), buckets.map { it.total })
    }

    @Test fun archived_keepsChargesBeforeArchiveOnly() {
        val today = LocalDate.of(2026, 6, 1)
        val i = item(
            100.0, renewal = LocalDate.of(2026, 1, 1),
            start = LocalDate.of(2026, 1, 1), archivedOn = LocalDate.of(2026, 3, 15)
        )
        val charges = i.chargesBetween(LocalDate.of(2026, 1, 1), i.endExclusive(today))
        assertEquals(
            listOf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1)),
            charges
        )
    }
}