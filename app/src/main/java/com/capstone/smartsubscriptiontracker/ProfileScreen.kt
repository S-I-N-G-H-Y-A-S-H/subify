package com.capstone.smartsubscriptiontracker

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.capstone.smartsubscriptiontracker.data.CatalogueRepository
import com.capstone.smartsubscriptiontracker.data.UserProfile
import com.capstone.smartsubscriptiontracker.data.UserRepository
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class ProfileField { NAME, PHONE }

// Live copy of the signed-in user's profile document (null until it loads).
@Composable
fun rememberUserProfile(uid: String): State<UserProfile?> {
    val repo = remember { UserRepository() }
    return remember(uid) { repo.observeProfile(uid).catch { emit(null) } }
        .collectAsState(initial = null)
}

@Composable
fun ProfileScreen(user: FirebaseUser, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { UserRepository() }
    val profile by rememberUserProfile(user.uid)

    BackHandler(onBack = onBack)

    val email = profile?.email?.takeIf { it.isNotBlank() } ?: user.email.orEmpty()
    val name = profile?.displayName?.takeIf { it.isNotBlank() } ?: user.displayName.orEmpty()
    val phone = profile?.phone.orEmpty()
    val photoData = profile?.photoData
    val memberSince = profile?.createdAt?.toDate()?.toInstant()
        ?.atZone(ZoneId.systemDefault())?.toLocalDate()

    var editing by remember { mutableStateOf<ProfileField?>(null) }
    var showInterests by remember { mutableStateOf(false) }

    val categories = remember { CatalogueRepository.get(context).categories }
    val interestNames = profile?.interests.orEmpty()
        .mapNotNull { id -> categories.firstOrNull { it.id == id }?.name }
    val interestSummary = when {
        interestNames.isEmpty() -> ""
        interestNames.size <= 2 -> interestNames.joinToString(", ")
        else -> interestNames.take(2).joinToString(", ") + " +${interestNames.size - 2}"
    }
    var photoBusy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                photoBusy = true
                val data = AvatarImage.encode(context, uri)
                photoBusy = false
                if (data == null) {
                    toast(context, "Couldn't use that image")
                } else {
                    repo.setPhoto(user.uid, data)
                        .addOnFailureListener { toast(context, "Couldn't save the photo") }
                }
            }
        }
    }
    fun pickPhoto() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Scaffold(topBar = { ProfileTopBar(onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))

            // Photo with camera badge
            Box(contentAlignment = Alignment.BottomEnd) {
                UserAvatar(
                    name = name.ifBlank { email },
                    photoData = photoData,
                    size = 120.dp,
                    onClick = { pickPhoto() },
                    clickLabel = "Change profile photo"
                )
                if (photoBusy) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(MaterialTheme.colorScheme.background, CircleShape)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClickLabel = "Change profile photo", role = Role.Button) { pickPhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Camera, "Change photo",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (photoData != null) {
                TextButton(
                    onClick = {
                        repo.setPhoto(user.uid, null)
                            .addOnFailureListener { toast(context, "Couldn't remove the photo") }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) { Text("Remove photo") }
                Spacer(Modifier.height(8.dp))
            } else {
                Spacer(Modifier.height(28.dp))
            }

            // Details card
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .clip(shape)
            ) {
                InfoRow(
                    label = "Name",
                    value = name,
                    placeholder = "Add your name",
                    onEdit = { editing = ProfileField.NAME }
                )
                RowDivider()
                InfoRow(
                    label = "Phone number",
                    value = phone,
                    placeholder = "Add phone number",
                    onEdit = { editing = ProfileField.PHONE }
                )
                RowDivider()
                InfoRow(label = "Email", value = email)
                if (memberSince != null) {
                    RowDivider()
                    InfoRow(
                        label = "Member since",
                        value = memberSince.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "Preferences",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .clip(shape)
            ) {
                InfoRow(
                    label = "Interests",
                    value = interestSummary,
                    placeholder = "Choose what you're into",
                    onEdit = { showInterests = true }
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "Your email comes from your Google account. Your details are private and only you can see them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (showInterests) {
        InterestsSheet(
            categories = categories,
            initial = profile?.interests.orEmpty(),
            allowSkip = false,
            onConfirm = { picked ->
                repo.saveInterests(user.uid, picked, "completed")
                    .addOnFailureListener { toast(context, "Couldn't save your interests") }
                showInterests = false
            },
            onSkip = { showInterests = false },
            onDismiss = { showInterests = false }
        )
    }

    editing?.let { field ->
        FieldEditDialog(
            field = field,
            initial = if (field == ProfileField.NAME) name else phone,
            onDismiss = { editing = null },
            onSave = { value ->
                val task = if (field == ProfileField.NAME) repo.updateName(user.uid, value)
                else repo.updatePhone(user.uid, value)
                task.addOnFailureListener { toast(context, "Couldn't save your changes") }
                editing = null
            }
        )
    }
}

private fun toast(context: android.content.Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

@Composable
private fun ProfileTopBar(onBack: () -> Unit) {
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
            text = "Profile",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    placeholder: String = "",
    onEdit: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onEdit != null) {
                    Modifier.clickable(onClickLabel = "Edit $label", role = Role.Button) { onEdit() }
                } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (onEdit != null) {
            Icon(
                AppIcons.Edit, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FieldEditDialog(
    field: ProfileField,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val isName = field == ProfileField.NAME
    val trimmed = text.trim()
    val digits = trimmed.count { it.isDigit() }
    val valid = if (isName) trimmed.isNotEmpty() else (trimmed.isEmpty() || digits in 7..15)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isName) "Edit name" else "Phone number") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = if (isName) v.take(60)
                    else v.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(20)
                },
                singleLine = true,
                isError = !valid && (isName || text.isNotEmpty()),
                label = { Text(if (isName) "Name" else "Phone number") },
                placeholder = { Text(if (isName) "Your name" else "e.g. +91 98765 43210") },
                supportingText = {
                    Text(
                        when {
                            !valid && isName -> "Name can't be empty"
                            !valid -> "Enter 7 to 15 digits"
                            isName -> "This is how you appear in the app"
                            else -> "Optional. Only you can see it"
                        }
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    focusedLabelColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = if (isName) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                    keyboardType = if (isName) KeyboardType.Text else KeyboardType.Phone
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(trimmed) },
                enabled = valid,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            ) { Text("Save", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            ) { Text("Cancel") }
        }
    )
}