package com.capstone.smartsubscriptiontracker

import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.Catalogue
import com.capstone.smartsubscriptiontracker.data.CatalogueRepository
import com.capstone.smartsubscriptiontracker.data.CatalogueService
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import com.capstone.smartsubscriptiontracker.voice.VoiceAction
import com.capstone.smartsubscriptiontracker.voice.VoiceCaptureOverlay
import com.capstone.smartsubscriptiontracker.voice.VoiceItem
import com.capstone.smartsubscriptiontracker.voice.VoiceParser
import com.capstone.smartsubscriptiontracker.voice.VoiceReviewSheet
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date

/**
 * Subscriptions added in bulk start without a price. They stay "incomplete" (yellow card
 * on Home) until the user fills in the price and billing period.
 */
val Subscription.needsDetails: Boolean get() = price <= 0.0

/* ------------------------------ Logo tile ------------------------------ */

private val logoCache = LruCache<String, ImageBitmap>(80)

/**
 * Shows assets/logos/<serviceId>.png when it exists, otherwise a letter tile.
 */
@Composable
fun ServiceLogo(serviceId: String, name: String, size: Dp = 44.dp) {
    val context = LocalContext.current
    // The state is keyed by serviceId, so a reused row never keeps another service's logo.
    var bitmap by remember(serviceId) {
        mutableStateOf<ImageBitmap?>(if (serviceId.isEmpty()) null else logoCache.get(serviceId))
    }
    LaunchedEffect(serviceId) {
        if (serviceId.isNotEmpty() && bitmap == null) {
            bitmap = withContext(Dispatchers.IO) {
                try {
                    context.assets.open("logos/$serviceId.png").use {
                        BitmapFactory.decodeStream(it)?.asImageBitmap()
                    }?.also { logoCache.put(serviceId, it) }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val shape = RoundedCornerShape(size * 0.3f)
    val img = bitmap
    if (img != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(androidx.compose.ui.graphics.Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .padding(size * 0.16f),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(MaterialTheme.colorScheme.primaryContainer, shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.trim().take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

/* ------------------------------ Add sheet ------------------------------ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSubscriptionSheet(
    interests: List<String>,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit,
    onSaveMany: (List<Subscription>) -> Unit,
    onSaveVoice: (List<Subscription>) -> Unit = onSaveMany
) {
    val context = LocalContext.current
    val catalogue = remember { CatalogueRepository.get(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(listOf<String>()) }
    var picked by remember { mutableStateOf<CatalogueService?>(null) }
    var showVoice by remember { mutableStateOf(false) }
    var voicePrefill by remember { mutableStateOf<VoiceItem?>(null) }
    // Subscriptions understood from speech, waiting on the review screen.
    var reviewItems by remember { mutableStateOf(listOf<VoiceItem>()) }

    BackHandler(enabled = picked != null) { picked = null }
    // The form needs room, so open the sheet fully once a service is chosen.
    LaunchedEffect(picked) { if (picked != null) sheetState.expand() }

    // Add with voice: capture Hinglish/English speech, parse it with Gemini, then
    // collect the result on the review screen — nothing is saved before that.
    if (showVoice) {
        VoiceCaptureOverlay(
            title = "Add with voice",
            hint = "Say things like \u201CNetflix add kardo 300 rs per month\u201D or \u201CNetflix aur spotify add karo\u201D",
            parse = { transcript -> VoiceParser.parse(transcript, catalogue) },
            onParsed = { items ->
                showVoice = false
                val adds = items.filter { it.action == VoiceAction.ADD && it.name.isNotBlank() }
                if (adds.isEmpty()) {
                    Toast.makeText(context, "No new subscription was recognised", Toast.LENGTH_SHORT).show()
                } else {
                    reviewItems = reviewItems + adds
                }
            },
            onDismiss = { showVoice = false },
            fallbackLabel = "add the subscription manually",
            onFallback = { showVoice = false }
        )
    }

    // Review screen: every voice result lands here before anything is saved.
    if (reviewItems.isNotEmpty() && picked == null) {
        VoiceReviewSheet(
            items = reviewItems,
            catalogue = catalogue,
            onDismiss = { reviewItems = emptyList() },
            onRemove = { index ->
                reviewItems = reviewItems.filterIndexed { i, _ -> i != index }
            },
            onConfirm = {
                val subs = reviewItems.map {
                    if ((it.price ?: 0.0) > 0.0) completeForVoice(it, catalogue)
                    else draftForVoice(it, catalogue)
                }
                reviewItems = emptyList()
                onSaveVoice(subs)
            },
            onAddVoice = { showVoice = true },
            onAddManually = { item ->
                reviewItems = reviewItems - item
                voicePrefill = item
                picked = serviceForVoice(item, catalogue)
            }
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val current = picked
        if (current == null) {
            ServiceList(
                query = query,
                onQueryChange = { query = it },
                interests = interests,
                selectedIds = selectedIds,
                onToggle = { id ->
                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                },
                onManual = { typed ->
                    voicePrefill = null
                    picked = CatalogueService(
                        id = "", name = typed, category = "", domain = "", description = ""
                    )
                },
                onConfirm = {
                    val chosen = selectedIds.mapNotNull { id -> catalogue.services.firstOrNull { it.id == id } }
                    when {
                        // One service: fill in its details right now.
                        chosen.size == 1 -> {
                            voicePrefill = null
                            picked = chosen.first()
                        }
                        // Several: add them all, details are filled in later from Home.
                        chosen.size > 1 -> onSaveMany(chosen.map { placeholderFor(it, catalogue) })
                    }
                },
                onVoice = { showVoice = true }
            )
        } else {
            val categoryLabel =
                if (current.category.isEmpty()) "Other" else catalogue.categoryName(current.category)
            DetailsForm(
                service = current,
                categoryLabel = categoryLabel,
                onBack = { picked = null; voicePrefill = null },
                onSave = onSave,
                voice = voicePrefill
            )
        }
    }
}

/** A subscription with no price yet. */
private fun placeholderFor(s: CatalogueService, catalogue: Catalogue): Subscription = Subscription(
    serviceId = s.id,
    serviceName = s.name,
    category = catalogue.categoryName(s.category),
    price = 0.0,
    currency = "INR",
    billingCycle = BillingCycle.MONTHLY,
    startDate = Timestamp.now(),
    nextRenewalDate = Timestamp.now()
)

@Composable
private fun ServiceList(
    query: String,
    onQueryChange: (String) -> Unit,
    interests: List<String>,
    selectedIds: List<String>,
    onToggle: (String) -> Unit,
    onManual: (String) -> Unit,
    onConfirm: () -> Unit,
    onVoice: () -> Unit
) {
    val context = LocalContext.current
    val catalogue = remember { CatalogueRepository.get(context) }
    val q = query.trim()

    val recommended = if (q.isEmpty() && interests.isNotEmpty()) catalogue.recommended(interests) else emptyList()
    val rest = when {
        q.isNotEmpty() -> catalogue.search(q)
        interests.isNotEmpty() -> catalogue.others(interests)
        else -> catalogue.alphabetical()
    }

    Column(Modifier.fillMaxHeight(0.92f)) {
        Text(
            text = "Add subscription",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Text(
            text = "Tap services to select them. Pick one to add its details now, or several to add them together.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { onQueryChange(it.take(60)) },
            singleLine = true,
            placeholder = { Text("Search services") },
            leadingIcon = { Icon(AppIcons.Search, null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(AppIcons.Close, "Clear search", modifier = Modifier.size(20.dp))
                    }
                }
            },
            shape = RoundedCornerShape(23.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(12.dp))

        // Add with voice entry point, right under the search field.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                .clickable(onClickLabel = "Add with voice", role = Role.Button) { onVoice() }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(AppIcons.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Add with voice",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Hinglish works too",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, bottom = 16.dp
            )
        ) {
            if (recommended.isNotEmpty()) {
                item(key = "h-rec") { ListHeader("Recommended for you") }
                items(recommended, key = { "r-" + it.id }) { s ->
                    ServiceRow(s, selected = s.id in selectedIds) { onToggle(s.id) }
                }
                item(key = "h-all") { ListHeader("All services") }
            } else if (q.isEmpty()) {
                item(key = "h-all") { ListHeader("All services") }
            }
            items(rest, key = { "a-" + it.id }) { s ->
                ServiceRow(s, selected = s.id in selectedIds) { onToggle(s.id) }
            }

            if (q.isNotEmpty() && rest.isEmpty()) {
                item(key = "none") {
                    Text(
                        text = "No service matches \u201C$q\u201D.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp, horizontal = 6.dp)
                    )
                }
            }
            item(key = "manual") {
                ManualRow(
                    label = if (q.isEmpty()) "Can't find it? Add manually" else "Add \u201C$q\u201D manually",
                    onClick = { onManual(q) }
                )
            }
        }

        if (selectedIds.isNotEmpty()) {
            val n = selectedIds.size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding()
            ) {
                Text(
                    text = if (n == 1) "Next, you'll enter its price and billing period."
                    else "You'll add the price and billing period for each one from the Home screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(
                        if (n == 1) "Continue" else "Add $n subscriptions",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ListHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun ServiceRow(service: CatalogueService, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                else Color.Transparent
            )
            .clickable(
                onClickLabel = (if (selected) "Deselect " else "Select ") + service.name,
                role = Role.Checkbox
            ) { onClick() }
            .padding(vertical = 8.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ServiceLogo(serviceId = service.id, name = service.name, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = service.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = service.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SelectBadge(selected)
    }
}

/** A plus in an outlined circle, which turns into a filled circle with a tick when selected. */
@Composable
private fun SelectBadge(selected: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(if (selected) primary else Color.Transparent, CircleShape)
            .border(2.dp, primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (selected) AppIcons.Check else AppIcons.Add, null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PlusBadge() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            AppIcons.Add, null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ManualRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button) { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        PlusBadge()
    }
}

/* ----------------------------- Details form ----------------------------- */

private val CYCLES = listOf(
    BillingCycle.MONTHLY to "Monthly",
    BillingCycle.QUARTERLY to "Quarterly",
    BillingCycle.YEARLY to "Yearly",
    BillingCycle.CUSTOM to "Custom"
)

private val UNITS = listOf(
    IntervalUnit.DAY to "Days",
    IntervalUnit.WEEK to "Weeks",
    IntervalUnit.MONTH to "Months",
    IntervalUnit.YEAR to "Years"
)

private fun defaultRenewal(cycle: BillingCycle, interval: Int, unit: IntervalUnit): LocalDate {
    val today = LocalDate.now()
    return when (cycle) {
        BillingCycle.MONTHLY -> today.plusMonths(1)
        BillingCycle.QUARTERLY -> today.plusMonths(3)
        BillingCycle.YEARLY -> today.plusYears(1)
        BillingCycle.CUSTOM -> {
            val n = interval.coerceAtLeast(1).toLong()
            when (unit) {
                IntervalUnit.DAY -> today.plusDays(n)
                IntervalUnit.WEEK -> today.plusWeeks(n)
                IntervalUnit.MONTH -> today.plusMonths(n)
                IntervalUnit.YEAR -> today.plusYears(n)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DetailsForm(
    service: CatalogueService,
    categoryLabel: String,
    onBack: () -> Unit,
    onSave: (Subscription) -> Unit,
    existing: Subscription? = null,
    saveLabel: String = "Add subscription",
    voice: VoiceItem? = null
) {
    val isManual = service.id.isEmpty()
    var name by remember { mutableStateOf(service.name) }
    var priceText by remember {
        mutableStateOf(voice?.price?.takeIf { it > 0.0 }?.let(::priceTextOf) ?: "")
    }
    var currency by remember { mutableStateOf(voice?.currency ?: "INR") }
    var cycle by remember { mutableStateOf(voice?.cycle ?: BillingCycle.MONTHLY) }
    var intervalText by remember { mutableStateOf((voice?.customInterval ?: 1).toString()) }
    var unit by remember { mutableStateOf(voice?.customUnit ?: IntervalUnit.MONTH) }
    var chosenDate by remember { mutableStateOf(voice?.renewalDate) }
    var showDate by remember { mutableStateOf(false) }

    val interval = intervalText.toIntOrNull() ?: 0
    val price = priceText.toDoubleOrNull() ?: 0.0
    val renewal = chosenDate ?: defaultRenewal(cycle, interval, unit)
    val valid = name.trim().isNotEmpty() && price > 0.0 &&
            (cycle != BillingCycle.CUSTOM || interval >= 1)

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
    )
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        cursorColor = MaterialTheme.colorScheme.primary
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .padding(bottom = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(AppIcons.Back, "Back to services", modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            ServiceLogo(serviceId = service.id, name = name.ifBlank { "?" }, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = if (isManual && existing == null) "New subscription" else service.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = categoryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        if (isManual) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                singleLine = true,
                label = { Text("Service name") },
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = priceText,
            onValueChange = { v ->
                val cleaned = v.filter { it.isDigit() || it == '.' }
                val dot = cleaned.indexOf('.')
                val ok = dot < 0 || (cleaned.count { it == '.' } == 1 && cleaned.length - dot - 1 <= 2)
                if (ok && cleaned.length <= 10) priceText = cleaned
            },
            singleLine = true,
            label = { Text("Price") },
            prefix = { Text(if (currency == "USD") "$ " else "₹ ") },
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = currency == "INR", onClick = { currency = "INR" },
                label = { Text("₹ INR") }, colors = chipColors
            )
            FilterChip(
                selected = currency == "USD", onClick = { currency = "USD" },
                label = { Text("$ USD") }, colors = chipColors
            )
        }

        Spacer(Modifier.height(20.dp))
        Text("Billing period", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CYCLES.forEach { (c, label) ->
                FilterChip(
                    selected = cycle == c, onClick = { cycle = c },
                    label = { Text(label) }, colors = chipColors
                )
            }
        }

        if (cycle == BillingCycle.CUSTOM) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    label = { Text("Every") },
                    isError = interval < 1,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp)
                )
                Spacer(Modifier.width(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    UNITS.forEach { (u, label) ->
                        FilterChip(
                            selected = unit == u, onClick = { unit = u },
                            label = { Text(label) }, colors = chipColors
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Next renewal date", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clickable(onClickLabel = "Change renewal date", role = Role.Button) { showDate = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Calendar, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                text = renewal.format(DateTimeFormatter.ofPattern("d MMM yyyy")),
                style = MaterialTheme.typography.bodyLarge
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                val built =
                    Subscription(
                        serviceId = service.id,
                        serviceName = name.trim(),
                        category = categoryLabel,
                        price = price,
                        currency = currency,
                        billingCycle = cycle,
                        customInterval = if (cycle == BillingCycle.CUSTOM) interval else null,
                        customUnit = if (cycle == BillingCycle.CUSTOM) unit else null,
                        startDate = Timestamp.now(),
                        nextRenewalDate = Timestamp(
                            Date.from(renewal.atStartOfDay(ZoneId.systemDefault()).toInstant())
                        )
                    )
                // Filling in an existing subscription keeps its id, status and hidden flag.
                onSave(
                    existing?.let {
                        built.copy(
                            id = it.id, createdAt = it.createdAt, status = it.status,
                            hidden = it.hidden, archivedAt = it.archivedAt,
                            startDate = it.startDate
                        )
                    } ?: built
                )
            },
            enabled = valid,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text(saveLabel, fontWeight = FontWeight.SemiBold) }
    }

    if (showDate) {
        val todayUtc = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = renewal.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let {
                            chosenDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showDate = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) { Text("OK", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDate = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) { Text("Cancel") }
            }
        ) { DatePicker(state = state) }
    }
}

/** Opens the details form for a subscription that was added without a price. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FillDetailsSheet(
    sub: Subscription,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        DetailsForm(
            service = CatalogueService(
                id = sub.serviceId.orEmpty(), name = sub.serviceName,
                category = "", domain = "", description = ""
            ),
            categoryLabel = sub.category.orEmpty().ifBlank { "Other" },
            onBack = onDismiss,
            onSave = onSave,
            existing = sub,
            saveLabel = "Save details"
        )
    }
}

/* ------------------------- Voice add helpers ------------------------- */

private fun priceTextOf(p: Double): String =
    if (p % 1.0 == 0.0) p.toLong().toString() else String.format(java.util.Locale.US, "%.2f", p)

/** Catalogue match for a spoken name, or a "manual" service when nothing matched. */
private fun serviceForVoice(item: VoiceItem, catalogue: Catalogue): CatalogueService =
    catalogue.services.firstOrNull { it.id == item.serviceId && it.id.isNotEmpty() }
        ?: CatalogueService(id = "", name = item.name.trim(), category = "", domain = "", description = "")

/** A finished subscription built from a reviewed voice item that had a price. */
private fun completeForVoice(item: VoiceItem, catalogue: Catalogue): Subscription {
    val service = serviceForVoice(item, catalogue)
    val cycle = item.cycle ?: BillingCycle.MONTHLY
    var renewal = item.renewalDate
        ?: defaultRenewal(cycle, item.customInterval ?: 1, item.customUnit ?: IntervalUnit.MONTH)
    // Ignore any past date the model may have produced.
    if (renewal.isBefore(LocalDate.now())) {
        renewal = defaultRenewal(cycle, item.customInterval ?: 1, item.customUnit ?: IntervalUnit.MONTH)
    }
    return Subscription(
        serviceId = service.id,
        serviceName = service.name.ifBlank { item.name.trim() },
        category = if (service.category.isEmpty()) "Other" else catalogue.categoryName(service.category),
        price = item.price ?: 0.0,
        currency = item.currency ?: "INR",
        billingCycle = cycle,
        customInterval = if (cycle == BillingCycle.CUSTOM) item.customInterval else null,
        customUnit = if (cycle == BillingCycle.CUSTOM) item.customUnit else null,
        startDate = Timestamp.now(),
        nextRenewalDate = Timestamp(
            Date.from(renewal.atStartOfDay(ZoneId.systemDefault()).toInstant())
        )
    )
}

private fun draftForVoice(item: VoiceItem, catalogue: Catalogue): Subscription {
    val service = serviceForVoice(item, catalogue)
    return Subscription(
        serviceId = service.id,
        serviceName = service.name.ifBlank { item.name.trim() },
        category = if (service.category.isEmpty()) "Other" else catalogue.categoryName(service.category),
        price = 0.0, // yellow card: the user confirms details from Home, one by one
        currency = item.currency ?: "INR",
        billingCycle = item.cycle ?: BillingCycle.MONTHLY,
        customInterval = item.customInterval,
        customUnit = item.customUnit,
        startDate = Timestamp.now(),
        nextRenewalDate = Timestamp.now()
    )
}