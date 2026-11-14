package com.capstone.smartsubscriptiontracker

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Pure planning logic for renewal reminders (no Android or Firebase types),
 * so it can be unit tested. The Android side (ReminderEngine.kt) only turns the
 * planned events into scheduled notifications.
 *
 * Default pattern:
 *   7 days before  -> 9:00 AM
 *   3 days before  -> 9:00 AM
 *   1 day before   -> 9:00 AM and 5:00 PM
 * Every part can be switched off, and the two times can be changed in Settings.
 */

data class ReminderSettings(
    val enabled: Boolean = true,
    val sevenDays: Boolean = true,
    val threeDays: Boolean = true,
    val oneDayMorning: Boolean = true,
    val oneDayEvening: Boolean = true,
    val renewalDay: Boolean = false,
    val morning: LocalTime = LocalTime.of(9, 0),
    val evening: LocalTime = LocalTime.of(17, 0)
)

enum class ReminderKind(val daysBefore: Long, val usesEvening: Boolean) {
    SEVEN_DAYS(7, false),
    THREE_DAYS(3, false),
    ONE_DAY_MORNING(1, false),
    ONE_DAY_EVENING(1, true),
    RENEWAL_DAY(0, false)
}

fun ReminderSettings.isOn(kind: ReminderKind): Boolean = when (kind) {
    ReminderKind.SEVEN_DAYS -> sevenDays
    ReminderKind.THREE_DAYS -> threeDays
    ReminderKind.ONE_DAY_MORNING -> oneDayMorning
    ReminderKind.ONE_DAY_EVENING -> oneDayEvening
    ReminderKind.RENEWAL_DAY -> renewalDay
}

fun ReminderSettings.timeFor(kind: ReminderKind): LocalTime =
    if (kind.usesEvening) evening else morning

data class ReminderEvent(
    val item: CostItem,
    val renewal: LocalDate,
    val kind: ReminderKind,
    val at: LocalDateTime
) {
    /** Unique and stable, used for de-duplication and as the work name. */
    val key: String get() = "${item.id}|$renewal|${kind.name}"

    fun title(): String = when (kind) {
        ReminderKind.SEVEN_DAYS -> "${item.name} renews in 7 days"
        ReminderKind.THREE_DAYS -> "${item.name} renews in 3 days"
        ReminderKind.ONE_DAY_MORNING -> "${item.name} renews tomorrow"
        ReminderKind.ONE_DAY_EVENING -> "Last reminder: ${item.name} renews tomorrow"
        ReminderKind.RENEWAL_DAY -> "${item.name} renews today"
    }

    fun body(): String =
        formatMoney(item.price, item.currency) + " on " +
                renewal.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
}

/**
 * Every reminder that should still happen, soonest first.
 *
 * @param graceMinutes events up to this long in the past are still included, so a
 *   reminder that was only delayed by the phone is not lost when the schedule is rebuilt.
 * @param horizonDays how far ahead to plan. The schedule is rebuilt every time the app
 *   opens and twice a day in the background, so this only has to cover the gap.
 * @param limit cap on the number of scheduled events.
 */
fun planReminders(
    items: List<CostItem>,
    settings: ReminderSettings,
    now: LocalDateTime,
    graceMinutes: Long = 0,
    horizonDays: Long = 45,
    limit: Int = 200
): List<ReminderEvent> {
    if (!settings.enabled) return emptyList()
    val earliest = now.minusMinutes(graceMinutes)
    val latest = now.plusDays(horizonDays)
    val today = now.toLocalDate()
    val kinds = ReminderKind.entries.filter { settings.isOn(it) }
    if (kinds.isEmpty()) return emptyList()

    val events = mutableListOf<ReminderEvent>()
    for (item in items) {
        // Renewals from today (and a little before, for the grace window) onwards.
        val renewals = item.renewalsBetween(today.minusDays(1), today.plusDays(horizonDays + 8))
        for (renewal in renewals) {
            for (kind in kinds) {
                val at = renewal.minusDays(kind.daysBefore).atTime(settings.timeFor(kind))
                if (at.isAfter(earliest) && at.isBefore(latest)) {
                    events += ReminderEvent(item, renewal, kind, at)
                }
            }
        }
    }
    return events.sortedWith(compareBy({ it.at }, { it.item.name })).take(limit)
}