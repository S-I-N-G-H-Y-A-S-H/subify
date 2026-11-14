package com.capstone.smartsubscriptiontracker

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.capstone.smartsubscriptiontracker.data.SubscriptionRepository
import com.capstone.smartsubscriptiontracker.data.UserRepository
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate

// Shown in the About card. Change to your own name.
private const val BUILT_BY = "Yash Singh and Vishaka Singh"

@Composable
fun SettingsScreen(
    user: FirebaseUser,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onLogOut: () -> Unit,
    onAccountDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userRepo = remember { UserRepository() }
    val subRepo = remember { SubscriptionRepository() }
    val profile by rememberUserProfile(user.uid)
    val webClientId = stringResource(R.string.default_web_client_id)

    var showTerms by remember { mutableStateOf(false) }
    var showLogOut by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    BackHandler(enabled = !deleting, onBack = onBack)
    BackHandler(enabled = deleting) { /* ignore back while deleting */ }

    val remindersOn = profile?.remindersEnabled ?: true
    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                exporting = true
                try {
                    val json = DataExport.build(user, userRepo, subRepo)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use {
                            it.write(json.toByteArray())
                        }
                    }
                    toast(context, "Your data was saved")
                } catch (e: Exception) {
                    toast(context, "Couldn't export your data")
                } finally {
                    exporting = false
                }
            }
        }
    }

    Scaffold(topBar = { SettingsTopBar(onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            SectionHeader("Appearance")
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ThemeTile(
                        label = "Light", icon = AppIcons.Sun, selected = !darkTheme,
                        onClick = { onDarkThemeChange(false) },
                        modifier = Modifier.weight(1f)
                    )
                    ThemeTile(
                        label = "Dark", icon = AppIcons.Moon, selected = darkTheme,
                        onClick = { onDarkThemeChange(true) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SectionHeader("Notifications")
            SettingsCard {
                SettingsRow(
                    icon = AppIcons.Bell,
                    title = "Renewal reminders",
                    subtitle = "Get notified before a subscription renews",
                    role = Role.Switch,
                    onClick = {
                        ReminderScheduler.setEnabled(context, !remindersOn)
                        userRepo.setRemindersEnabled(user.uid, !remindersOn)
                            .addOnFailureListener { toast(context, "Couldn't save that setting") }
                    }
                ) {
                    Switch(checked = remindersOn, onCheckedChange = null)
                }
            }
            if (remindersOn) {
                Spacer(Modifier.height(12.dp))
                ReminderOptionsCard(enabled = true)
            }

            SectionHeader("Account")
            SettingsCard {
                SettingsRow(
                    icon = AppIcons.Download,
                    title = "Download my data",
                    subtitle = "Save your account and subscriptions as a file",
                    onClick = {
                        if (!exporting) exportLauncher.launch("subify-data-${LocalDate.now()}.json")
                    }
                ) {
                    if (exporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else Chevron()
                }
                RowDivider()
                SettingsRow(
                    icon = AppIcons.Document,
                    title = "Terms & Conditions",
                    onClick = { showTerms = true }
                ) { Chevron() }
                RowDivider()
                SettingsRow(
                    icon = AppIcons.SignOut,
                    title = "Log out",
                    onClick = { showLogOut = true }
                )
                RowDivider()
                SettingsRow(
                    icon = AppIcons.Delete,
                    title = "Delete account",
                    subtitle = "Permanently delete your account and all data",
                    destructive = true,
                    onClick = { showDelete = true }
                )
            }

            SectionHeader("About")
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    Image(
                        painter = painterResource(if (isDark) R.drawable.logo_dark else R.drawable.logo_light),
                        contentDescription = "Subify",
                        modifier = Modifier.width(84.dp).aspectRatio(881f / 1093f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "An MCA Semester 1 capstone project",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Subify keeps every subscription in one place. Add what you pay for, see your " +
                                "monthly and yearly spending at a glance, and get reminded before each renewal. " +
                                "Prices are always entered by you, never looked up or guessed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Built with Kotlin, Jetpack Compose and Firebase.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Version $version \u00B7 Built by $BUILT_BY",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    // Terms placeholder
    if (showTerms) {
        AlertDialog(
            onDismissRequest = { showTerms = false },
            title = { Text("Terms & Conditions") },
            text = { Text("The full terms and conditions will be added here soon.") },
            confirmButton = {
                TextButton(
                    onClick = { showTerms = false },
                    colors = dialogTextButtonColors()
                ) { Text("OK") }
            }
        )
    }

    // Log out confirmation
    if (showLogOut) {
        AlertDialog(
            onDismissRequest = { showLogOut = false },
            title = { Text("Log out?") },
            text = { Text("You'll need to sign in with Google again. Your data stays safe in your account.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogOut = false
                        ReminderScheduler.cancelAll(context)
                        onLogOut()
                    },
                    colors = dialogTextButtonColors()
                ) { Text("Log out", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showLogOut = false }, colors = dialogTextButtonColors()) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete account confirmation
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete your account?") },
            text = {
                Text(
                    "This permanently deletes your profile and every subscription you've added. " +
                            "This can't be undone. You'll be asked to confirm with Google first."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDelete = false
                        scope.launch {
                            deleting = true
                            try {
                                // 1. Confirm it's really the account owner.
                                val credential = requestGoogleAuthCredential(context, webClientId)
                                if (credential == null) {
                                    toast(context, "Couldn't confirm your account")
                                    return@launch
                                }
                                user.reauthenticate(credential).await()
                                // 2. Delete the data, then the sign-in account itself.
                                userRepo.deleteAccountData(user.uid)
                                user.delete().await()
                                ReminderScheduler.cancelAll(context)
                                CredentialManager.create(context)
                                    .clearCredentialState(ClearCredentialStateRequest())
                                onAccountDeleted()
                            } catch (e: GetCredentialCancellationException) {
                                // They closed the Google picker: nothing was deleted.
                            } catch (e: Exception) {
                                toast(context, "Couldn't delete your account. Check your connection and try again.")
                            } finally {
                                deleting = false
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete account", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }, colors = dialogTextButtonColors()) {
                    Text("Cancel")
                }
            }
        )
    }

    // Progress while deleting (cannot be dismissed)
    if (deleting) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Deleting your account") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("Please keep the app open.")
                }
            },
            confirmButton = {}
        )
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

@Composable
private fun dialogTextButtonColors() =
    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(AppIcons.Back, "Back", modifier = Modifier.size(24.dp))
        }
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clip(shape),
        content = content
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 70.dp)
    )
}

@Composable
private fun Chevron() {
    Icon(
        AppIcons.Chevron, null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onPrimaryContainer
    val tile = if (destructive) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.primaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(role = role) { onClick() } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(tile, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (destructive) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun ThemeTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape
            )
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else Color.Transparent,
                shape
            )
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}   