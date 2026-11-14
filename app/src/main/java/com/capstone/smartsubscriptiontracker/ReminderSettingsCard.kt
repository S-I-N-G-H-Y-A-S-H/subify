package com.capstone.smartsubscriptiontracker

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val STANDARD = ReminderSettings(
    sevenDays = true, threeDays = true, oneDayMorning = true, oneDayEvening = true, renewalDay = false
)
private val MINIMAL = ReminderSettings(
    sevenDays = false, threeDays = false, oneDayMorning = true, oneDayEvening = false, renewalDay = false
)
private val THOROUGH = ReminderSettings(
    sevenDays = true, threeDays = true, oneDayMorning = true, oneDayEvening = true, renewalDay = true
)

private fun ReminderSettings.sameChoicesAs(o: ReminderSettings) =
    sevenDays == o.sevenDays && threeDays == o.threeDays && oneDayMorning == o.oneDayMorning &&
            oneDayEvening == o.oneDayEvening && renewalDay == o.renewalDay

private fun clock(t: LocalTime): String =
    t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

/**
 * Fine-tuning for reminders. Shown only while the main Reminders switch is on.
 * Everything is saved on the phone and the schedule is rebuilt after each change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderOptionsCard(enabled: Boolean) {
    if (!enabled) return
    val context = LocalContext.current
    var s by remember { mutableStateOf(ReminderPrefs.load(context)) }

    fun update(next: ReminderSettings) {
        val saved = next.copy(enabled = true)
        s = saved
        ReminderPrefs.save(context, saved)
        ReminderScheduler.replan(context)
    }

    fun sendTest() {
        val ok = ReminderNotifier.show(
            context, 9001, "Netflix renews tomorrow",
            "₹649 will be charged tomorrow. This is a test reminder."
        )
        if (!ok) Toast.makeText(context, "Notifications are blocked for Subify", Toast.LENGTH_LONG).show()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendTest()
    }

    val shape = RoundedCornerShape(18.dp)
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clip(shape)
            .padding(vertical = 8.dp)
    ) {
        Text(
            "Reminder schedule",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        // Quick presets
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Standard" to STANDARD, "Minimal" to MINIMAL, "Thorough" to THOROUGH).forEach { (label, preset) ->
                FilterChip(
                    selected = s.sameChoicesAs(preset),
                    onClick = {
                        update(
                            s.copy(
                                sevenDays = preset.sevenDays, threeDays = preset.threeDays,
                                oneDayMorning = preset.oneDayMorning, oneDayEvening = preset.oneDayEvening,
                                renewalDay = preset.renewalDay
                            )
                        )
                    },
                    label = { Text(label) },
                    colors = chipColors
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Standard: 7 and 3 days before, and twice the day before.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        ToggleRow("7 days before", "At " + clock(s.morning), s.sevenDays) { update(s.copy(sevenDays = it)) }
        ToggleRow("3 days before", "At " + clock(s.morning), s.threeDays) { update(s.copy(threeDays = it)) }
        ToggleRow("1 day before, morning", "At " + clock(s.morning), s.oneDayMorning) { update(s.copy(oneDayMorning = it)) }
        ToggleRow("1 day before, evening", "At " + clock(s.evening), s.oneDayEvening) { update(s.copy(oneDayEvening = it)) }
        ToggleRow("On the renewal day", "At " + clock(s.morning), s.renewalDay) { update(s.copy(renewalDay = it)) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TimeRow("Morning reminders", s.morning) { picked -> update(s.copy(morning = picked)) }
        TimeRow("Evening reminder", s.evening) { picked -> update(s.copy(evening = picked)) }

        // Plain-language summary of what will happen
        val parts = buildList {
            if (s.sevenDays) add("7 days before (${clock(s.morning)})")
            if (s.threeDays) add("3 days before (${clock(s.morning)})")
            if (s.oneDayMorning) add("1 day before (${clock(s.morning)})")
            if (s.oneDayEvening) add("1 day before (${clock(s.evening)})")
            if (s.renewalDay) add("on the day (${clock(s.morning)})")
        }
        Text(
            text = if (parts.isEmpty()) "No reminders selected, so you won't be notified."
            else "You'll be reminded: " + parts.joinToString(", ") + ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )

        // Blocked notifications warning
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            Text(
                "Notifications are turned off for Subify in your phone settings, so reminders can't appear.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            TextButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.padding(horizontal = 8.dp)
            ) { Text("Open notification settings", fontWeight = FontWeight.SemiBold) }
        }

        OutlinedButton(
            onClick = {
                if (ReminderNotifier.canNotify(context)) sendTest()
                else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        ) { Text("Send a test notification") }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeRow(title: String, time: LocalTime, onPick: (LocalTime) -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Change $title time", role = Role.Button) {
                TimePickerDialog(
                    context,
                    { _, hour, minute -> onPick(LocalTime.of(hour, minute)) },
                    time.hour, time.minute, false
                ).show()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            clock(time),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}