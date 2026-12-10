package com.capstone.smartsubscriptiontracker.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.AppIcons
import com.capstone.smartsubscriptiontracker.ServiceLogo
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.Catalogue
import com.capstone.smartsubscriptiontracker.data.IntervalUnit

/**
 * The review screen between voice parsing and saving: shows every item the app
 * understood, lets the user remove mistakes, and offers voice/manual entry for
 * names that were not recognised.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceReviewSheet(
    items: List<VoiceItem>,
    catalogue: Catalogue,
    onDismiss: () -> Unit,
    onRemove: (Int) -> Unit,
    onConfirm: () -> Unit,
    onAddVoice: () -> Unit,
    onAddManually: (VoiceItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxHeight(0.9f)) {
            Text(
                text = "Review voice additions",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Text(
                text = "Check what the app understood. Remove anything that's wrong, then add the rest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(items) { index, item ->
                    ReviewRow(
                        item = item,
                        catalogue = catalogue,
                        onRemove = { onRemove(index) },
                        onAddVoice = onAddVoice,
                        onAddManually = { onAddManually(item) }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding()
            ) {
                Button(
                    onClick = onConfirm,
                    enabled = items.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(
                        if (items.size == 1) "Add 1 subscription" else "Add ${items.size} subscriptions",
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = onAddVoice,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add more by voice") }
            }
        }
    }
}

@Composable
private fun ReviewRow(
    item: VoiceItem,
    catalogue: Catalogue,
    onRemove: () -> Unit,
    onAddVoice: () -> Unit,
    onAddManually: () -> Unit
) {
    val service = catalogue.services.firstOrNull { it.id == item.serviceId && it.id.isNotEmpty() }
    val name = service?.name ?: item.name
    val recognized = service != null
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (recognized) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceLogo(serviceId = service?.id ?: "", name = name, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (recognized) reviewLabel(item) else "Not recognised — add by voice or manually",
                style = MaterialTheme.typography.bodySmall,
                color = if (recognized) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!recognized) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onAddVoice, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Voice", style = MaterialTheme.typography.labelLarge)
                    }
                    TextButton(onClick = onAddManually, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Manual", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        IconButton(onClick = onRemove) {
            Icon(AppIcons.Close, "Remove", modifier = Modifier.size(18.dp))
        }
    }
}

private fun reviewLabel(item: VoiceItem): String {
    val parts = mutableListOf<String>()
    if ((item.price ?: 0.0) > 0.0) {
        val price = item.price!!
        val symbol = if (item.currency == "USD") "$" else "\u20B9"
        parts += symbol + if (price % 1.0 == 0.0) price.toLong().toString()
        else String.format(java.util.Locale.US, "%.2f", price)
        when (item.cycle) {
            BillingCycle.MONTHLY -> parts += "Monthly"
            BillingCycle.QUARTERLY -> parts += "Quarterly"
            BillingCycle.YEARLY -> parts += "Yearly"
            BillingCycle.CUSTOM -> {
                val n = item.customInterval ?: 1
                val unit = when (item.customUnit) {
                    IntervalUnit.DAY -> "day"
                    IntervalUnit.WEEK -> "week"
                    IntervalUnit.MONTH -> "month"
                    IntervalUnit.YEAR -> "year"
                    null -> "period"
                }
                parts += if (n == 1) "Every $unit" else "Every $n ${unit}s"
            }
            null -> parts += "Monthly"
        }
    } else {
        parts += "No price yet — you'll add details after"
    }
    return parts.joinToString(" \u00B7 ")
}