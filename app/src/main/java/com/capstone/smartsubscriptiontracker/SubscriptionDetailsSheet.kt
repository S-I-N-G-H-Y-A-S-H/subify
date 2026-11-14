package com.capstone.smartsubscriptiontracker

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import com.capstone.smartsubscriptiontracker.data.SubscriptionStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Read-only summary of a completed subscription (a single tap on its card). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionDetailsSheet(sub: Subscription, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val item = remember(sub) { sub.toCostItem() }
    val today = remember { LocalDate.now() }
    // The saved renewal date may be in the past, so show the next one that is still to come.
    val nextRenewal = remember(item) {
        item.renewalsBetween(today, today.plusYears(5)).firstOrNull() ?: item.nextRenewal
    }
    val days = ChronoUnit.DAYS.between(today, nextRenewal)
    val relative = when {
        days <= 0L -> "today"
        days == 1L -> "tomorrow"
        else -> "in $days days"
    }
    val active = sub.status == SubscriptionStatus.ACTIVE

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ServiceLogo(serviceId = item.serviceId, name = item.name, size = 56.dp)
                Column {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.category,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                DetailRow("Price", formatMoney(item.price, item.currency))
                DetailDivider()
                DetailRow("Billing period", billingText(item.cycle, item.interval, item.unit))
                DetailDivider()
                DetailRow(
                    "Next renewal",
                    nextRenewal.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")) + " · " + relative
                )
                DetailDivider()
                DetailRow("Average per month", formatMoney(item.monthlyCost(), item.currency))
                DetailDivider()
                DetailRow("Average per year", formatMoney(item.monthlyCost() * 12, item.currency))
                DetailDivider()
                DetailRow("Status", if (active) "Active" else "Inactive")
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "To change anything, hold this subscription on the Home screen and tap Edit.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun billingText(cycle: BillingCycle, interval: Int, unit: IntervalUnit): String = when (cycle) {
    BillingCycle.MONTHLY -> "Monthly"
    BillingCycle.QUARTERLY -> "Every 3 months"
    BillingCycle.YEARLY -> "Yearly"
    BillingCycle.CUSTOM -> {
        val name = when (unit) {
            IntervalUnit.DAY -> "day"
            IntervalUnit.WEEK -> "week"
            IntervalUnit.MONTH -> "month"
            IntervalUnit.YEAR -> "year"
        }
        if (interval <= 1) "Every $name" else "Every $interval ${name}s"
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DetailDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}