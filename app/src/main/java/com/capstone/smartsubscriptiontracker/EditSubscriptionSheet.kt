@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.capstone.smartsubscriptiontracker

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val FieldShape = RoundedCornerShape(14.dp)
private val PRICE_PATTERN = Regex("""\d{0,8}(\.\d{0,2})?""")

@Composable
fun EditSubscriptionSheet(
    sub: Subscription,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()

    var name by remember { mutableStateOf(sub.serviceName) }
    var priceText by remember { mutableStateOf(priceToText(sub.price)) }
    var cycle by remember { mutableStateOf(sub.billingCycle) }
    var intervalText by remember { mutableStateOf((sub.customInterval ?: 1).toString()) }
    var unit by remember { mutableStateOf(sub.customUnit ?: IntervalUnit.MONTH) }
    var renewDate by remember {
        mutableStateOf(sub.nextRenewalDate.toDate().toInstant().atZone(zone).toLocalDate())
    }
    var showPicker by remember { mutableStateOf(false) }

    val priceValue = priceText.toDoubleOrNull()
    val priceOk = priceValue != null && priceValue > 0 && priceValue < 10_000_000
    val intervalValue = intervalText.toIntOrNull()
    val intervalOk = cycle != BillingCycle.CUSTOM || (intervalValue != null && intervalValue in 1..999)
    val canSave = name.trim().isNotEmpty() && priceOk && intervalOk
    val symbol = if (sub.currency == "USD") "\$" else "\u20B9"

    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Edit subscription",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(100) },
                label = { Text("Name") },
                singleLine = true,
                shape = FieldShape,
                colors = fieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = priceText,
                onValueChange = { raw ->
                    val v = raw.replace(',', '.')
                    if (PRICE_PATTERN.matches(v)) priceText = v
                },
                label = { Text("Price") },
                prefix = { Text(symbol) },
                singleLine = true,
                isError = priceText.isNotEmpty() && !priceOk,
                shape = FieldShape,
                colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            SectionTitle("Billing period")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    BillingCycle.MONTHLY to "Monthly",
                    BillingCycle.QUARTERLY to "Quarterly",
                    BillingCycle.YEARLY to "Yearly",
                    BillingCycle.CUSTOM to "Custom"
                ).forEach { (c, label) ->
                    FilterChip(
                        selected = cycle == c,
                        onClick = { cycle = c },
                        label = { Text(label) },
                        colors = chipColors()
                    )
                }
            }

            if (cycle == BillingCycle.CUSTOM) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Every",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { v -> if (v.length <= 3 && v.all { it.isDigit() }) intervalText = v },
                        singleLine = true,
                        isError = !intervalOk,
                        shape = FieldShape,
                        colors = fieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(96.dp)
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        IntervalUnit.DAY to "Days",
                        IntervalUnit.WEEK to "Weeks",
                        IntervalUnit.MONTH to "Months",
                        IntervalUnit.YEAR to "Years"
                    ).forEach { (u, label) ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u },
                            label = { Text(label) },
                            colors = chipColors()
                        )
                    }
                }
            }

            SectionTitle("Next renewal")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, FieldShape)
                    .clickable { showPicker = true }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = renewDate.format(DateTimeFormatter.ofPattern("d MMM yyyy")),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    AppIcons.Calendar, "Pick a date",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { close() },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        onSave(
                            sub.copy(
                                serviceName = name.trim(),
                                price = priceValue ?: sub.price,
                                billingCycle = cycle,
                                customInterval = if (cycle == BillingCycle.CUSTOM) intervalValue else null,
                                customUnit = if (cycle == BillingCycle.CUSTOM) unit else null,
                                nextRenewalDate = Timestamp(
                                    Date.from(renewDate.atStartOfDay(zone).toInstant())
                                )
                            )
                        )
                        close()
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(25.dp)
                ) { Text("Save", fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = renewDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { ms ->
                            renewDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showPicker = false
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPicker = false },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

// Amber labels are hard to read on white, so focused labels stay dark.
@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.onSurface,
    cursorColor = MaterialTheme.colorScheme.primary
)

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
)

private fun priceToText(p: Double): String =
    if (p % 1.0 == 0.0) p.toLong().toString() else String.format(Locale.US, "%.2f", p)