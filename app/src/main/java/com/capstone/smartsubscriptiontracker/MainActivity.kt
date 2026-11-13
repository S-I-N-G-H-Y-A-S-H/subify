package com.capstone.smartsubscriptiontracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.capstone.smartsubscriptiontracker.data.CatalogueRepository
import com.capstone.smartsubscriptiontracker.ui.theme.SmartSubscriptionTrackerTheme
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private enum class Screen { HOME, PROFILE, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var darkTheme by remember { mutableStateOf(ThemePrefs.isDark(this@MainActivity)) }
            SmartSubscriptionTrackerTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppRoot(
                        darkTheme = darkTheme,
                        onDarkThemeChange = { dark ->
                            darkTheme = dark
                            ThemePrefs.setDark(this@MainActivity, dark)
                        }
                    )
                }
            }
        }
        android.util.Log.d("CATALOGUE", "services = ${CatalogueRepository.get(this).services.size}")
    }
}

@Composable
fun AppRoot(darkTheme: Boolean, onDarkThemeChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val webClientId = stringResource(R.string.default_web_client_id)

    val currentUser = user
    if (currentUser == null) {
        LoginScreen(
            loading = loading,
            errorMessage = error,
            onGoogleSignIn = {
                scope.launch {
                    loading = true
                    error = null
                    try {
                        val option = GetGoogleIdOption.Builder()
                            .setFilterByAuthorizedAccounts(false)
                            .setServerClientId(webClientId)
                            .build()
                        val request = GetCredentialRequest.Builder()
                            .addCredentialOption(option)
                            .build()
                        val result = CredentialManager.create(context)
                            .getCredential(context, request)
                        val credential = result.credential
                        if (credential is CustomCredential &&
                            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                        ) {
                            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                            user = auth.signInWithCredential(firebaseCredential).await().user
                        } else {
                            error = "Something went wrong. Please try again."
                        }
                    } catch (e: GetCredentialCancellationException) {
                        // User closed the account picker: no error message needed.
                    } catch (e: Exception) {
                        error = "Sign-in failed. Check your connection and try again."
                    } finally {
                        loading = false
                    }
                }
            }
        )
    } else {
        when (screen) {
            Screen.HOME -> HomeScreen(
                user = currentUser,
                onOpenProfile = { screen = Screen.PROFILE },
                onOpenSettings = { screen = Screen.SETTINGS }
            )
            Screen.PROFILE -> ProfileScreen(
                user = currentUser,
                onBack = { screen = Screen.HOME }
            )
            Screen.SETTINGS -> SettingsScreen(
                user = currentUser,
                darkTheme = darkTheme,
                onDarkThemeChange = onDarkThemeChange,
                onBack = { screen = Screen.HOME },
                onLogOut = {
                    scope.launch {
                        auth.signOut()
                        CredentialManager.create(context)
                            .clearCredentialState(ClearCredentialStateRequest())
                        screen = Screen.HOME
                        user = null
                    }
                },
                onAccountDeleted = {
                    screen = Screen.HOME
                    user = null
                }
            )
        }
    }
}