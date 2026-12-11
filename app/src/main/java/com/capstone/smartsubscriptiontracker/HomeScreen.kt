package com.capstone.smartsubscriptiontracker

import android.Manifest
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.capstone.smartsubscriptiontracker.data.BillingCycle
import com.capstone.smartsubscriptiontracker.data.CatalogueRepository
import com.capstone.smartsubscriptiontracker.data.IntervalUnit
import com.capstone.smartsubscriptiontracker.data.Subscription
import com.capstone.smartsubscriptiontracker.data.SubscriptionRepository
import com.capstone.smartsubscriptiontracker.data.SubscriptionStatus
import com.capstone.smartsubscriptiontracker.data.UserRepository
import com.capstone.smartsubscriptiontracker.voice.VoiceAction
import com.capstone.smartsubscriptiontracker.voice.VoiceCaptureOverlay
import com.capstone.smartsubscriptiontracker.voice.VoiceItem
import com.capstone.smartsubscriptiontracker.voice.VoiceParser
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import androidx.compose.material3.Button
import com.capstone.smartsubscriptiontracker.data.isArchived

private enum class HomeTab { HOME, ANALYTICS }

@Composable
fun HomeScreen(user: FirebaseUser, onOpenProfile: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val repo = remember { SubscriptionRepository() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(HomeTab.HOME) }
    var loadError by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var editing by remember { mutableStateOf<Subscription?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var archiveTargets by remember { mutableStateOf<List<Subscription>?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    var deleteArchivedTarget by remember { mutableStateOf<Subscription?>(null) }
    var showInterests by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var fillTarget by remember { mutableStateOf<Subscription?>(null) }
    var detailsTarget by remember { mutableStateOf<Subscription?>(null) }
    val catalogue = remember { CatalogueRepository.get(context) }
    var showVoiceUpdate by remember { mutableStateOf(false) }
    // Parsed changes waiting for confirmation, oldest first; one is shown at a time.
    var voiceQueue by remember { mutableStateOf(listOf<Pair<VoiceItem, Subscription>>()) }

    // Creates the user's profile document the first time they sign in.
    LaunchedEffect(user.uid) {
        try {
            UserRepository().ensureProfile(user)
        } catch (e: Exception) {
            // Not fatal for the Home screen.
        }
    }

    val subs by remember {
        repo.observeAll().catch {
            loadError = true
            emit(emptyList())
        }
    }.collectAsState(initial = null)

    val profile by rememberUserProfile(user.uid)
    val displayName = profile?.displayName?.takeIf { it.isNotBlank() }
        ?: user.displayName ?: user.email ?: "Subify user"
    val photoData = profile?.photoData


    // Keep the phone's reminder schedule in step with the subscriptions and the Settings switch.
    val remindersOn = profile?.remindersEnabled
    LaunchedEffect(subs, remindersOn) {
        val list = subs ?: return@LaunchedEffect
        val on = remindersOn ?: return@LaunchedEffect
        val items = list
            .filter { !it.hidden && !it.isArchived && it.status == SubscriptionStatus.ACTIVE && !it.needsDetails }
            .map { it.toCostItem() }
        ReminderScheduler.sync(context, items, ReminderPrefs.load(context).copy(enabled = on))
    }
    // Android 13+ asks the user before notifications can appear.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(remindersOn) {
        if (remindersOn == true && !ReminderNotifier.canNotify(context)) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // What the list currently shows.
    val q = query.trim()
    val shown = subs.orEmpty().filter { !it.hidden && !it.isArchived }
    val archived = subs.orEmpty().filter { !it.hidden && it.isArchived }

    val matches = shown.filter {
        q.isEmpty() ||
                it.serviceName.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
    }
    // Subscriptions added in bulk, still waiting for a price and billing period.
    val incomplete = matches.filter { it.needsDetails }.sortedBy { it.serviceName.lowercase() }
    val active = matches.filter { it.status == SubscriptionStatus.ACTIVE && !it.needsDetails }
        .sortedBy { it.nextRenewalDate }
    val inactive = matches.filter { it.status == SubscriptionStatus.INACTIVE && !it.needsDetails }
        .sortedBy { it.serviceName.lowercase() }

    // Selection only ever covers visible items, so a search can't hide a selected one.
    val matchIds = matches.map { it.id }.toSet()
    val selected = selectedIds.intersect(matchIds)
    val selectionMode = selected.isNotEmpty()
    val allSelected = matches.isNotEmpty() && selected.size == matches.size

    BackHandler(enabled = selectionMode) { selectedIds = emptySet() }
    BackHandler(enabled = !selectionMode && tab == HomeTab.ANALYTICS) { tab = HomeTab.HOME }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            HomeDrawer(
                name = displayName,
                photoData = photoData,
                email = user.email.orEmpty(),
                total = shown.size,
                onAvatarClick = onOpenProfile,
                onEditProfile = onOpenProfile,
                onSettings = onOpenSettings
            )
        }
    ) {
        Scaffold(
            topBar = {
                when {
                    tab != HomeTab.HOME -> Unit
                    selectionMode -> SelectionTopBar(
                        count = selected.size,
                        allSelected = allSelected,
                        canEdit = selected.size == 1,
                        onClose = { selectedIds = emptySet() },
                        onToggleAll = {
                            selectedIds = if (allSelected) emptySet() else matchIds
                        },
                        onEdit = {
                            matches.firstOrNull { it.id in selected }?.let {
                                if (it.needsDetails) fillTarget = it else editing = it
                            }
                        },
                        onArchive = {
                            archiveTargets = matches.filter { it.id in selected }
                        },
                        onDelete = { confirmDelete = true }
                    )
                    else -> HomeTopBar(
                        name = displayName,
                        photoData = photoData,
                        query = query,
                        onQueryChange = { query = it },
                        onAvatarClick = { scope.launch { drawerState.open() } },
                        onVoiceClick = { showVoiceUpdate = true }
                    )
                }
            },
            bottomBar = {
                BottomBar(
                    selected = tab,
                    onHome = { tab = HomeTab.HOME },
                    onAnalytics = {
                        selectedIds = emptySet()
                        tab = HomeTab.ANALYTICS
                    },
                    onAdd = {
                        val p = profile
                        val needsInterests = p != null &&
                                p.interestPromptStatus != "completed" &&
                                p.interestPromptStatus != "skipped"
                        if (needsInterests) showInterests = true else showAdd = true
                    }
                )
            }
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (tab) {
                    HomeTab.HOME -> HomeContent(
                        loading = subs == null,
                        loadError = loadError,
                        query = q,
                        hasAny = subs.orEmpty().any { !it.hidden },
                        archivedCount = archived.size,
                        onOpenArchived = { showArchived = true },
                        incomplete = incomplete,
                        active = active,
                        inactive = inactive,
                        selected = selected,
                        selectionMode = selectionMode,
                        onCardClick = { id ->
                            selectedIds = if (id in selected) selected - id else selected + id
                        },
                        onCardLongClick = { id ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedIds = selected + id
                        },
                        onOpen = { sub ->
                            // One tap: a yellow card opens its form, a finished one shows its details.
                            if (sub.needsDetails) fillTarget = sub else detailsTarget = sub
                        }
                    )
                    HomeTab.ANALYTICS -> AnalyticsScreen(
                        subs = subs,
                        onOpenArchived = { showArchived = true }
                    )
                }
            }
        }
    }

    // Delete confirmation
    if (confirmDelete && selected.isNotEmpty()) {
        val toDelete = matches.filter { it.id in selected }
        val one = toDelete.size == 1
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Text(if (one) "Delete subscription?" else "Delete ${toDelete.size} subscriptions?")
            },
            text = {
                Text(
                    if (one) "\u201C${toDelete.first().serviceName}\u201D will be permanently removed. This can't be undone."
                    else "The ${toDelete.size} selected subscriptions will be permanently removed. This can't be undone."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.deleteMany(toDelete.map { it.id })
                            .addOnFailureListener { toast(context, "Could not delete") }
                        toast(context, if (one) "Subscription deleted" else "${toDelete.size} subscriptions deleted")
                        selectedIds = emptySet()
                        confirmDelete = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) { Text("Cancel") }
            }
        )
    }
    // Archive: keeps the document so Analytics still has the history.
    archiveTargets?.let { toArchive ->
        if (toArchive.isNotEmpty()) {
            val one = toArchive.size == 1
            AlertDialog(
                onDismissRequest = { archiveTargets = null },
                title = {
                    Text(
                        if (one) "Archive \u201C${toArchive.first().serviceName}\u201D?"
                        else "Archive ${toArchive.size} subscriptions?"
                    )
                },
                text = {
                    Text(
                        if (one) "It leaves your active list, but its spending stays in Analytics. You can restore it anytime."
                        else "They leave your active list, but their spending stays in Analytics. You can restore them anytime."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            repo.archiveMany(toArchive.map { it.id })
                                .addOnFailureListener { toast(context, "Could not archive") }
                            toast(
                                context,
                                if (one) "Archived ${toArchive.first().serviceName}"
                                else "${toArchive.size} archived"
                            )
                            selectedIds = emptySet()
                            archiveTargets = null
                        }
                    ) { Text("Archive", fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = {
                    TextButton(onClick = { archiveTargets = null }) { Text("Cancel") }
                }
            )
        }
    }

    // Archived list: restore or delete permanently.
    if (showArchived) {
        ArchivedSubscriptionsSheet(
            archived = archived,
            onDismiss = { showArchived = false },
            onRestore = { sub ->
                val next = defaultRenewalFor(sub.billingCycle, sub.customInterval, sub.customUnit)
                val nextTs = Timestamp(
                    Date.from(next.atStartOfDay(ZoneId.systemDefault()).toInstant())
                )
                repo.restore(sub.id, nextTs)
                    .addOnFailureListener { toast(context, "Could not restore") }
                toast(context, "${sub.serviceName} restored")
            },
            onDelete = { sub ->
                showArchived = false
                deleteArchivedTarget = sub
            }
        )
    }

    // Permanent delete from the archive. Still available, still final.
    deleteArchivedTarget?.let { sub ->
        AlertDialog(
            onDismissRequest = { deleteArchivedTarget = null },
            title = { Text("Delete \u201C${sub.serviceName}\u201D permanently?") },
            text = { Text("Its spending history will be removed from Analytics too. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.deleteMany(listOf(sub.id))
                            .addOnFailureListener { toast(context, "Could not delete") }
                        toast(context, "${sub.serviceName} deleted")
                        deleteArchivedTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteArchivedTarget = null }) { Text("Cancel") }
            }
        )
    }

    // First-time interests prompt (shown on the first tap of +)
    if (showInterests) {
        val categories = remember { CatalogueRepository.get(context).categories }
        InterestsSheet(
            categories = categories,
            initial = profile?.interests.orEmpty(),
            allowSkip = true,
            onConfirm = { picked ->
                UserRepository().saveInterests(user.uid, picked, "completed")
                    .addOnFailureListener { toast(context, "Could not save your interests") }
                showInterests = false
                showAdd = true
            },
            onSkip = {
                UserRepository().saveInterests(user.uid, emptyList(), "skipped")
                    .addOnFailureListener { toast(context, "Could not save your choice") }
                showInterests = false
                showAdd = true
            },
            onDismiss = { showInterests = false }
        )
    }

    // Add sheet (catalogue list, then the details form)
    if (showAdd) {
        AddSubscriptionSheet(
            interests = profile?.interests.orEmpty(),
            onDismiss = { showAdd = false },
            onSave = { newSub ->
                repo.save(newSub).addOnFailureListener { toast(context, "Could not save") }
                toast(context, "${newSub.serviceName} added")
                showAdd = false
            },
            onSaveMany = { many ->
                many.forEach { s ->
                    repo.save(s).addOnFailureListener { toast(context, "Could not save ${s.serviceName}") }
                }
                toast(context, "${many.size} subscriptions added. Tap each yellow card to add its details.")
                showAdd = false
            },
            onSaveVoice = { many ->
                many.forEach { s ->
                    repo.save(s).addOnFailureListener { toast(context, "Could not save ${s.serviceName}") }
                }
                val withPrice = many.count { !it.needsDetails }
                toast(
                    context,
                    when {
                        withPrice == many.size -> "${many.size} subscriptions added"
                        withPrice == 0 -> "${many.size} added as yellow cards — tap each to add details"
                        else -> "${many.size} added — tap the yellow cards to finish their details"
                    }
                )
                showAdd = false
            }
        )
    }

    // Fill in details of a subscription that was added without them
    fillTarget?.let { target ->
        FillDetailsSheet(
            sub = target,
            onDismiss = { fillTarget = null },
            onSave = { filled ->
                repo.save(filled).addOnFailureListener { toast(context, "Could not save details") }
                toast(context, "${filled.serviceName} is ready")
                fillTarget = null
                selectedIds = emptySet()
            }
        )
    }

    // Read-only details of a finished subscription
    detailsTarget?.let { target ->
        SubscriptionDetailsSheet(sub = target, onDismiss = { detailsTarget = null })
    }

    // Edit sheet
    editing?.let { target ->
        EditSubscriptionSheet(
            sub = target,
            onDismiss = { editing = null },
            onSave = { updated ->
                repo.save(updated).addOnFailureListener { toast(context, "Could not save changes") }
                selectedIds = emptySet()
            }
        )
    }

    // Update with voice: capture, parse, then confirm one change at a time.
    if (showVoiceUpdate) {
        VoiceCaptureOverlay(
            title = "Update with voice",
            hint = "Say things like \u201CNetflix ka price 400 kardo\u201D, \u201CNetflix monthly se yearly\u201D or \u201CNetflix band karo\u201D",
            parse = { transcript -> VoiceParser.parse(transcript, catalogue, shown) },
            onParsed = { items ->
                showVoiceUpdate = false
                voiceQueue = resolveVoiceTargets(items, shown)
            },
            onDismiss = { showVoiceUpdate = false },
            fallbackLabel = "edit it manually from the list",
            onFallback = { showVoiceUpdate = false }
        )
    }

    voiceQueue.firstOrNull()?.let { (item, sub) ->
        when (item.action) {
            // Price / cycle / renewal all open the same edit sheet. Apply whatever the
            // voice command provided — the model sometimes labels the action loosely
            // (e.g. UPDATE_PRICE with a cycle attached), so merge every field it sent.
            VoiceAction.UPDATE_PRICE, VoiceAction.UPDATE_CYCLE, VoiceAction.UPDATE_RENEWAL -> {
                val newCycle = item.cycle ?: sub.billingCycle
                val hadNoPrice = sub.price <= 0.0
                var modified = sub.copy(
                    price = item.price ?: sub.price,
                    currency = item.currency ?: sub.currency,
                    billingCycle = newCycle,
                    customInterval = if (newCycle == BillingCycle.CUSTOM) item.customInterval ?: sub.customInterval else null,
                    customUnit = if (newCycle == BillingCycle.CUSTOM) item.customUnit ?: sub.customUnit else null
                )
                modified = when {
                    item.renewalDate != null -> modified.copy(
                        nextRenewalDate = Timestamp(
                            Date.from(item.renewalDate.atStartOfDay(ZoneId.systemDefault()).toInstant())
                        )
                    )
                    // A yellow card getting its details by voice: the renewal becomes
                    // one cycle ahead, not the day the card was created.
                    // A yellow card getting its details by voice: the renewal becomes
                    // one cycle ahead, not the day the card was created.
                    hadNoPrice && (item.price != null || item.cycle != null) -> modified.copy(
                        nextRenewalDate = Timestamp(
                            Date.from(
                                defaultRenewalFor(newCycle, item.customInterval, item.customUnit)
                                    .atStartOfDay(ZoneId.systemDefault()).toInstant()
                            )
                        )
                    )
                    // Cycle changed by voice: the next renewal moves to one full new
                    // cycle ahead, so a Monthly -> Yearly switch doesn't leave a
                    // stale monthly renewal date behind.
                    item.cycle != null && newCycle != sub.billingCycle -> modified.copy(
                        nextRenewalDate = Timestamp(
                            Date.from(
                                defaultRenewalFor(newCycle, item.customInterval, item.customUnit)
                                    .atStartOfDay(ZoneId.systemDefault()).toInstant()
                            )
                        )
                    )
                    else -> modified
                }
                EditSubscriptionSheet(
                    sub = modified,
                    onDismiss = { voiceQueue = voiceQueue.drop(1) },
                    onSave = { updated ->
                        repo.save(updated).addOnFailureListener { toast(context, "Could not save changes") }
                        voiceQueue = voiceQueue.drop(1)
                    }
                )
            }
            VoiceAction.UPDATE_STATUS -> {
                val toStatus = if (item.status == "INACTIVE") SubscriptionStatus.INACTIVE else SubscriptionStatus.ACTIVE
                val label = if (toStatus == SubscriptionStatus.INACTIVE) "inactive" else "active"
                AlertDialog(
                    onDismissRequest = { voiceQueue = voiceQueue.drop(1) },
                    title = { Text("Mark \u201C${sub.serviceName}\u201D as $label?") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                repo.setStatus(sub.id, toStatus)
                                    .addOnFailureListener { toast(context, "Could not update") }
                                voiceQueue = voiceQueue.drop(1)
                            }
                        ) { Text("Yes, mark $label", fontWeight = FontWeight.SemiBold) }
                    },
                    dismissButton = {
                        TextButton(onClick = { voiceQueue = voiceQueue.drop(1) }) { Text("Cancel") }
                    }
                )
            }
            VoiceAction.DELETE -> {
                AlertDialog(
                    onDismissRequest = { voiceQueue = voiceQueue.drop(1) },
                    title = { Text("Delete \u201C${sub.serviceName}\u201D?") },
                    text = { Text("It will be permanently removed. This can't be undone.") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                repo.deleteMany(listOf(sub.id))
                                    .addOnFailureListener { toast(context, "Could not delete") }
                                toast(context, "${sub.serviceName} deleted")
                                voiceQueue = voiceQueue.drop(1)
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Delete", fontWeight = FontWeight.SemiBold) }
                    },
                    dismissButton = {
                        TextButton(onClick = { voiceQueue = voiceQueue.drop(1) }) { Text("Cancel") }
                    }
                )
            }
            VoiceAction.ADD -> {
                toast(context, "New subscriptions are added with the + button")
                voiceQueue = voiceQueue.drop(1)
            }
        }
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun comingSoon(context: Context) = toast(context, "Coming soon")

/* ---------------------------- Top bars ---------------------------- */

@Composable
private fun HomeTopBar(
    name: String,
    photoData: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onAvatarClick: () -> Unit,
    onVoiceClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        UserAvatar(name = name, photoData = photoData, size = 44.dp, onClick = onAvatarClick, clickLabel = "Open menu")
        SearchField(query = query, onQueryChange = onQueryChange, modifier = Modifier.weight(1f))
        MicButton(onClick = onVoiceClick)
    }
}

@Composable
private fun MicButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Update with voice") { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            AppIcons.Mic, "Update with voice",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    canEdit: Boolean,
    onClose: () -> Unit,
    onToggleAll: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .height(68.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(AppIcons.Close, "Cancel selection", modifier = Modifier.size(22.dp))
        }
        Text(
            text = "$count selected",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        SelectAllToggle(checked = allSelected, onToggle = onToggleAll)
        if (canEdit) {
            IconButton(onClick = onEdit) {
                Icon(AppIcons.Edit, "Edit subscription", modifier = Modifier.size(22.dp))
            }
        }
        IconButton(onClick = onArchive) {
            Icon(
                AppIcons.Archive, "Archive",
                modifier = Modifier.size(22.dp)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                AppIcons.Delete, "Delete",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SelectAllToggle(checked: Boolean, onToggle: () -> Unit) {
    val boxShape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(if (checked) MaterialTheme.colorScheme.primary else Color.Transparent, boxShape)
                .border(
                    2.dp,
                    if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    boxShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    AppIcons.Check, null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = "All",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(23.dp)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier.height(46.dp),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                    .padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search subscriptions",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    innerTextField()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            AppIcons.Close, "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            AppIcons.Search, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    )
}


/* ---------------------------- Drawer ---------------------------- */

@Composable
private fun HomeDrawer(
    name: String,
    photoData: String?,
    email: String,
    total: Int,
    onAvatarClick: () -> Unit,
    onEditProfile: () -> Unit,
    onSettings: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.background,
        drawerTonalElevation = 0.dp
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp)) {
            UserAvatar(name = name, photoData = photoData, size = 72.dp, onClick = onAvatarClick, clickLabel = "Open profile")
            Spacer(Modifier.height(16.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (email.isNotEmpty()) {
                Text(
                    text = email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total subscriptions",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = total.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Spacer(Modifier.height(8.dp))
        DrawerRow(AppIcons.Edit, "Edit profile", onEditProfile)
        DrawerRow(AppIcons.Settings, "Settings", onSettings)
    }
}

@Composable
private fun DrawerRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        selected = false,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        colors = NavigationDrawerItemDefaults.colors(
            unselectedContainerColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onSurface,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.padding(horizontal = 12.dp)
    )
}

/* -------------------------- Bottom bar -------------------------- */

@Composable
private fun BottomBar(
    selected: HomeTab,
    onHome: () -> Unit,
    onAnalytics: () -> Unit,
    onAdd: () -> Unit
) {
    Column(
        Modifier
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            NavIcon(AppIcons.Home, "Home", selected == HomeTab.HOME, onHome)
            AddButton(onAdd)
            NavIcon(AppIcons.Analytics, "Analytics", selected == HomeTab.ANALYTICS, onAnalytics)
        }
    }
}

@Composable
private fun NavIcon(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 88.dp, height = 56.dp)
            .clickable(role = Role.Tab) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 34.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    RoundedCornerShape(17.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClickLabel = "Add subscription", role = Role.Button) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            AppIcons.Add, "Add subscription",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(28.dp)
        )
    }
}

/* ------------------------- Home content ------------------------- */

@Composable
private fun HomeContent(
    loading: Boolean,
    loadError: Boolean,
    query: String,
    hasAny: Boolean,
    archivedCount: Int,
    incomplete: List<Subscription>,
    active: List<Subscription>,
    inactive: List<Subscription>,
    selected: Set<String>,
    selectionMode: Boolean,
    onCardClick: (String) -> Unit,
    onCardLongClick: (String) -> Unit,
    onOpen: (Subscription) -> Unit,
    onOpenArchived: () -> Unit
) {
    if (loadError) {
        EmptyState(
            icon = AppIcons.Receipt,
            title = "Couldn't load your subscriptions",
            message = "Check your connection and try again."
        )
        return
    }
    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    when {
        !hasAny -> EmptyState(
            icon = AppIcons.Receipt,
            title = "No subscriptions yet",
            message = "Tap the + button below to add the first subscription you want to track."
        )
        incomplete.isEmpty() && active.isEmpty() && inactive.isEmpty() -> {
            if (archivedCount > 0 && query.isBlank()) {
                ArchivedOnlyState(count = archivedCount, onOpenArchived = onOpenArchived)
            } else {
                EmptyState(
                    icon = AppIcons.Search,
                    title = "No matches",
                    message = "Nothing in your list matches \u201C$query\u201D."
                )
            }
        }
        else -> {
            // Section titles only help when there is more than one section.
            val showHeaders = listOf(incomplete, active, inactive).count { it.isNotEmpty() } > 1
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (incomplete.isNotEmpty()) {
                    if (showHeaders) {
                        item(key = "header-incomplete") { SectionLabel("Needs details \u00B7 ${incomplete.size}") }
                    }
                    subscriptionItems(incomplete, false, selected, selectionMode, onCardClick, onCardLongClick, onOpen)
                }
                if (active.isNotEmpty()) {
                    if (showHeaders) {
                        item(key = "header-active") { SectionLabel("Active \u00B7 ${active.size}") }
                    }
                    subscriptionItems(active, false, selected, selectionMode, onCardClick, onCardLongClick, onOpen)
                }
                if (inactive.isNotEmpty()) {
                    if (showHeaders) {
                        item(key = "header-inactive") { SectionLabel("Inactive \u00B7 ${inactive.size}") }
                    }
                    subscriptionItems(inactive, true, selected, selectionMode, onCardClick, onCardLongClick, onOpen)
                }
                if (archivedCount > 0) {
                    item(key = "archived-entry") {
                        ArchivedRow(count = archivedCount, onClick = onOpenArchived)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.subscriptionItems(
    list: List<Subscription>,
    dimmed: Boolean,
    selected: Set<String>,
    selectionMode: Boolean,
    onCardClick: (String) -> Unit,
    onCardLongClick: (String) -> Unit,
    onOpen: (Subscription) -> Unit
) {
    items(list, key = { it.id }) { sub ->
        SubscriptionCard(
            sub = sub,
            dimmed = dimmed,
            selected = sub.id in selected,
            onClick = { if (selectionMode) onCardClick(sub.id) else onOpen(sub) },
            onLongClick = { onCardLongClick(sub.id) }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

@Composable
private fun SubscriptionCard(
    sub: Subscription,
    dimmed: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val needs = sub.needsDetails
    val borderColor = when {
        selected || needs -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val fill = when {
        selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        needs -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.6f else 1f)
            .border(if (selected) 2.dp else if (needs) 1.5.dp else 1.dp, borderColor, shape)
            .background(fill, shape)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = "Select"
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.Check, "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        } else {
            ServiceLogo(serviceId = sub.serviceId.orEmpty(), name = sub.serviceName, size = 46.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = sub.serviceName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (needs) "Add price and billing period" else cycleLabel(sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (needs) {
            Text(
                text = "Add details",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        } else {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = formatPrice(sub),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (dimmed) {
                    Text(
                        "Inactive",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    RenewalTag(sub.nextRenewalDate)
                }
            }
        }
    }
}

@Composable
private fun RenewalTag(date: Timestamp) {
    val zone = ZoneId.systemDefault()
    val renewal = date.toDate().toInstant().atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(LocalDate.now(zone), renewal)
    val label = when {
        days < 0 -> "Renewal passed"
        days == 0L -> "Renews today"
        days == 1L -> "Renews tomorrow"
        days <= 30 -> "Renews in $days days"
        else -> "Renews " + renewal.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    }
    if (days in 0..7) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    } else {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ArchivedOnlyState(count: Int, onOpenArchived: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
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
            text = "Nothing active right now",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (count == 1) {
                "You have 1 archived subscription. Its spending history is kept in Analytics."
            } else {
                "You have $count archived subscriptions. Their spending history is kept in Analytics."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onOpenArchived, shape = RoundedCornerShape(16.dp)) {
            Text("View archived", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ArchivedRow(count: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "Open archived subscriptions") { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                AppIcons.Archive, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = "Archived",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (count == 1) "1 subscription kept for history"
                else "$count subscriptions kept for history",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            AppIcons.Chevron, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/* --------------------------- Formatting --------------------------- */

private fun cycleLabel(s: Subscription): String = when (s.billingCycle) {
    BillingCycle.MONTHLY -> "Monthly"
    BillingCycle.QUARTERLY -> "Quarterly"
    BillingCycle.YEARLY -> "Yearly"
    BillingCycle.CUSTOM -> {
        val n = s.customInterval ?: 1
        val unit = when (s.customUnit) {
            IntervalUnit.DAY -> "day"
            IntervalUnit.WEEK -> "week"
            IntervalUnit.MONTH -> "month"
            IntervalUnit.YEAR -> "year"
            null -> "period"
        }
        if (n == 1) "Every $unit" else "Every $n ${unit}s"
    }
}

private fun formatPrice(s: Subscription): String {
    val usd = s.currency == "USD"
    val symbol = if (usd) "\$" else "\u20B9"
    val locale = if (usd) Locale.US else Locale.forLanguageTag("en-IN")
    val whole = s.price % 1.0 == 0.0
    val format = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = if (whole) 0 else 2
        maximumFractionDigits = 2
    }
    return symbol + format.format(s.price)
}

/* ------------------------ Update with voice ------------------------ */

/** Pairs each spoken command with the subscription it targets (doc id, then name match). */
private fun resolveVoiceTargets(
    items: List<VoiceItem>,
    subs: List<Subscription>
): List<Pair<VoiceItem, Subscription>> =
    items.mapNotNull { item ->
        val sub = subs.firstOrNull { item.serviceId.isNotBlank() && it.id == item.serviceId }
            ?: subs.firstOrNull { it.serviceName.equals(item.name, ignoreCase = true) }
            ?: subs.firstOrNull {
                it.serviceName.contains(item.name, ignoreCase = true) ||
                        item.name.contains(it.serviceName, ignoreCase = true)
            }
        sub?.let { item to it }
    }

/** One cycle ahead from today — used when a yellow card gets its details by voice. */
private fun defaultRenewalFor(
    cycle: BillingCycle,
    interval: Int?,
    unit: IntervalUnit?
): LocalDate {
    val today = LocalDate.now()
    return when (cycle) {
        BillingCycle.MONTHLY -> today.plusMonths(1)
        BillingCycle.QUARTERLY -> today.plusMonths(3)
        BillingCycle.YEARLY -> today.plusYears(1)
        BillingCycle.CUSTOM -> {
            val n = (interval ?: 1).coerceAtLeast(1).toLong()
            when (unit ?: IntervalUnit.MONTH) {
                IntervalUnit.DAY -> today.plusDays(n)
                IntervalUnit.WEEK -> today.plusWeeks(n)
                IntervalUnit.MONTH -> today.plusMonths(n)
                IntervalUnit.YEAR -> today.plusYears(n)
            }
        }
    }
}