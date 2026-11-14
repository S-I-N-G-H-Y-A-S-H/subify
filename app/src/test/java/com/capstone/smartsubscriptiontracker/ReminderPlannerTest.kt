package com.capstone.smartsubscriptiontracker

import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ReminderPlannerTest {

    private fun item(
        name: String = "Netflix",
        renewal: LocalDate = LocalDate.of(2026, 11, 20),
        cycle: BillingCycle = BillingCycle.MONTHLY
    ) = CostItem(
        id = name, name = name, serviceId = "", category = "Entertainment",
        price = 649.0, currency = "INR", cycle = cycle,
        interval = 1, unit = IntervalUnit.MONTH, nextRenewal = renewal
    )

    private val now = LocalDateTime.of(2026, 11, 12, 10, 0)

    private fun LocalDateTime.summary() = "${toLocalDate()} ${toLocalTime()}"

    @Test fun defaultPattern_sevenThreeAndTwiceTheDayBefore() {
        val events = planReminders(listOf(item()), ReminderSettings(), now, horizonDays = 20)
        // Renewal is 20 Nov. Next month's renewal (20 Dec) is beyond 20 days.
        assertEquals(
            listOf(
                "2026-11-13 09:00",
                "2026-11-17 09:00",
                "2026-11-19 09:00",
                "2026-11-19 17:00"
            ),
            events.map { it.at.summary() }
        )
        assertEquals(
            listOf(
                ReminderKind.SEVEN_DAYS, ReminderKind.THREE_DAYS,
                ReminderKind.ONE_DAY_MORNING, ReminderKind.ONE_DAY_EVENING
            ),
            events.map { it.kind }
        )
    }

    @Test fun masterSwitchOff_plansNothing() {
        assertTrue(planReminders(listOf(item()), ReminderSettings(enabled = false), now).isEmpty())
    }

    @Test fun allSlotsOff_plansNothing() {
        val s = ReminderSettings(
            sevenDays = false, threeDays = false, oneDayMorning = false,
            oneDayEvening = false, renewalDay = false
        )
        assertTrue(planReminders(listOf(item()), s, now).isEmpty())
    }

    @Test fun renewalInTwoDays_skipsTheAlreadyPassedSlots() {
        val soon = item(renewal = LocalDate.of(2026, 11, 14))
        val events = planReminders(listOf(soon), ReminderSettings(), now, horizonDays = 5)
        assertEquals(listOf("2026-11-13 09:00", "2026-11-13 17:00"), events.map { it.at.summary() })
    }

    @Test fun timeAlreadyPassedToday_isSkipped() {
        val renewsTomorrow = item(renewal = LocalDate.of(2026, 11, 13))
        val afternoon = LocalDateTime.of(2026, 11, 12, 12, 0)
        val events = planReminders(listOf(renewsTomorrow), ReminderSettings(), afternoon, horizonDays = 5)
        // 9:00 AM today has gone, 5:00 PM today is still to come.
        assertEquals(listOf("2026-11-12 17:00"), events.map { it.at.summary() })
    }

    @Test fun graceWindow_keepsAReminderThatWasOnlyDelayed() {
        val renewsTomorrow = item(renewal = LocalDate.of(2026, 11, 13))
        val delayed = LocalDateTime.of(2026, 11, 12, 9, 30)
        val without = planReminders(listOf(renewsTomorrow), ReminderSettings(), delayed, horizonDays = 5)
        val with = planReminders(listOf(renewsTomorrow), ReminderSettings(), delayed, graceMinutes = 120, horizonDays = 5)
        assertEquals(listOf("2026-11-12 17:00"), without.map { it.at.summary() })
        assertEquals(listOf("2026-11-12 09:00", "2026-11-12 17:00"), with.map { it.at.summary() })
    }

    @Test fun customTimes_areUsed() {
        val s = ReminderSettings(
            sevenDays = false, threeDays = false,
            morning = LocalTime.of(8, 30), evening = LocalTime.of(20, 15)
        )
        val events = planReminders(listOf(item()), s, now, horizonDays = 20)
        assertEquals(listOf("2026-11-19 08:30", "2026-11-19 20:15"), events.map { it.at.summary() })
    }

    @Test fun renewalDayReminder_isOptional() {
        val s = ReminderSettings(
            sevenDays = false, threeDays = false, oneDayMorning = false,
            oneDayEvening = false, renewalDay = true
        )
        val events = planReminders(listOf(item()), s, now, horizonDays = 20)
        assertEquals(listOf("2026-11-20 09:00"), events.map { it.at.summary() })
    }

    @Test fun passedRenewalDate_isRolledForwardToTheNextCharge() {
        val old = item(renewal = LocalDate.of(2026, 10, 20)) // monthly, so next is 20 Nov
        val events = planReminders(listOf(old), ReminderSettings(), now, horizonDays = 20)
        assertEquals(4, events.size)
        assertEquals(LocalDate.of(2026, 11, 20), events.first().renewal)
    }

    @Test fun severalSubscriptions_areSortedByTime() {
        val a = item(name = "A", renewal = LocalDate.of(2026, 11, 22))
        val b = item(name = "B", renewal = LocalDate.of(2026, 11, 20))
        val events = planReminders(listOf(a, b), ReminderSettings(), now, horizonDays = 20)
        assertEquals(events.sortedBy { it.at }.map { it.key }, events.map { it.key })
    }

    @Test fun limitCapsTheNumberOfEvents() {
        val many = List(100) { item(name = "S$it") }
        assertEquals(50, planReminders(many, ReminderSettings(), now, limit = 50).size)
    }

    @Test fun keysAreUniquePerReminder() {
        val events = planReminders(listOf(item()), ReminderSettings(), now, horizonDays = 20)
        assertEquals(events.size, events.map { it.key }.toSet().size)
    }

    @Test fun messagesNameTheSubscriptionAndWhen() {
        val events = planReminders(listOf(item()), ReminderSettings(), now, horizonDays = 20)
        assertEquals("Netflix renews in 7 days", events[0].title())
        assertEquals("Netflix renews in 3 days", events[1].title())
        assertEquals("Netflix renews tomorrow", events[2].title())
        assertEquals("Last reminder: Netflix renews tomorrow", events[3].title())
        assertTrue(events[0].body().startsWith("₹649 on "))
    }
}