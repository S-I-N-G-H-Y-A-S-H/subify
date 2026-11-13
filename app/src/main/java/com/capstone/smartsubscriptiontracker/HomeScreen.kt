package com.capstone.smartsubscriptiontracker

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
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

// TEMPORARY: while true, the + button saves a sample subscription so you can
// see the list working. Set to false to make + a plain placeholder.
private const val DEBUG_ADD_SAMPLE = true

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
    var showInterests by remember { mutableStateOf(false) }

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

    // What the list currently shows.
    val q = query.trim()
    val shown = subs.orEmpty().filter { !it.hidden }
    val matches = shown.filter {
        q.isEmpty() ||
                it.serviceName.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
    }
    val active = matches.filter { it.status == SubscriptionStatus.ACTIVE }.sortedBy { it.nextRenewalDate }
    val inactive = matches.filter { it.status == SubscriptionStatus.INACTIVE }
        .sortedBy { it.serviceName.lowercase() }

    // Selection only ever covers visible items, so a search can't hide a selected one.
    val matchIds = matches.map { it.id }.toSet()
    val selected = selectedIds.intersect(matchIds)
    val selectionMode = selected.isNotEmpty()
    val allSelected = matches.isNotEmpty() && selected.size == matches.size

    BackHandler(enabled = selectionMode) { selectedIds = emptySet() }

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
                            matches.firstOrNull { it.id in selected }?.let { editing = it }
                        },
                        onDelete = { confirmDelete = true }
                    )
                    else -> HomeTopBar(
                        name = displayName,
                        photoData = photoData,
                        query = query,
                        onQueryChange = { query = it },
                        onAvatarClick = { scope.launch { drawerState.open() } }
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
                        if (needsInterests) {
                            showInterests = true
                        } else if (DEBUG_ADD_SAMPLE) {
                            repo.save(sampleSubscription(subs.orEmpty().size))
                                .addOnFailureListener { toast(context, "Could not save") }
                        } else {
                            toast(context, "Add subscription is coming next")
                        }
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
                        hasAny = shown.isNotEmpty(),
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
                        }
                    )
                    HomeTab.ANALYTICS -> EmptyState(
                        icon = AppIcons.Analytics,
                        title = "Analytics",
                        message = "Your spending charts and totals will show up here soon."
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
            },
            onSkip = {
                UserRepository().saveInterests(user.uid, emptyList(), "skipped")
                    .addOnFailureListener { toast(context, "Could not save your choice") }
                showInterests = false
            },
            onDismiss = { showInterests = false }
        )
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
    onAvatarClick: () -> Unit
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
    active: List<Subscription>,
    inactive: List<Subscription>,
    selected: Set<String>,
    selectionMode: Boolean,
    onCardClick: (String) -> Unit,
    onCardLongClick: (String) -> Unit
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
        active.isEmpty() && inactive.isEmpty() -> EmptyState(
            icon = AppIcons.Search,
            title = "No matches",
            message = "Nothing in your list matches \u201C$query\u201D."
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (active.isNotEmpty()) {
                if (inactive.isNotEmpty()) {
                    item(key = "header-active") { SectionLabel("Active \u00B7 ${active.size}") }
                }
                items(active, key = { it.id }) { sub ->
                    SubscriptionCard(
                        sub = sub,
                        dimmed = false,
                        selected = sub.id in selected,
                        onClick = { if (selectionMode) onCardClick(sub.id) },
                        onLongClick = { onCardLongClick(sub.id) }
                    )
                }
            }
            if (inactive.isNotEmpty()) {
                item(key = "header-inactive") { SectionLabel("Inactive \u00B7 ${inactive.size}") }
                items(inactive, key = { it.id }) { sub ->
                    SubscriptionCard(
                        sub = sub,
                        dimmed = true,
                        selected = sub.id in selected,
                        onClick = { if (selectionMode) onCardClick(sub.id) },
                        onLongClick = { onCardLongClick(sub.id) }
                    )
                }
            }
        }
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
    val borderColor = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
    val fill = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    else MaterialTheme.colorScheme.surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.6f else 1f)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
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
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    AppIcons.Check, "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            } else {
                Text(
                    text = sub.serviceName.take(1).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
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
                text = cycleLabel(sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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

/* ------------------- Temporary sample data (demo) ------------------- */

private data class Sample(
    val service: String,
    val category: String,
    val price: Double,
    val currency: String,
    val cycle: BillingCycle,
    val daysToRenewal: Long,
    val interval: Int? = null,
    val unit: IntervalUnit? = null
)

private val SAMPLES = listOf(
    Sample("Netflix", "Entertainment", 649.0, "INR", BillingCycle.MONTHLY, 5),
    Sample("Spotify", "Music", 119.0, "INR", BillingCycle.MONTHLY, 12),
    Sample("YouTube Premium", "Entertainment", 189.0, "INR", BillingCycle.MONTHLY, 1),
    Sample("ChatGPT", "Productivity", 20.0, "USD", BillingCycle.MONTHLY, 20),
    Sample("Notion", "Productivity", 96.0, "USD", BillingCycle.YEARLY, 140),
    Sample("Amazon Prime", "Entertainment", 1499.0, "INR", BillingCycle.YEARLY, 200),
    Sample("Gym", "Health", 3000.0, "INR", BillingCycle.CUSTOM, 45, 6, IntervalUnit.MONTH)
)

private fun sampleSubscription(index: Int): Subscription {
    val s = SAMPLES[index % SAMPLES.size]
    return Subscription(
        serviceName = s.service,
        category = s.category,
        price = s.price,
        currency = s.currency,
        billingCycle = s.cycle,
        customInterval = s.interval,
        customUnit = s.unit,
        startDate = Timestamp.now(),
        nextRenewalDate = Timestamp(Date(System.currentTimeMillis() + s.daysToRenewal * 86_400_000L))
    )
}