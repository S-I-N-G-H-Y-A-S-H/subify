package com.capstone.smartsubscriptiontracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.capstone.smartsubscriptiontracker.ui.theme.SmartSubscriptionTrackerTheme
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import androidx.compose.runtime.saveable.rememberSaveable

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartSubscriptionTrackerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppRoot()
                }
            }
        }
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showProfile by rememberSaveable { mutableStateOf(false) }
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
        if (showProfile) {
            ProfileScreen(user = currentUser, onBack = { showProfile = false })
        } else {
            HomeScreen(
                user = currentUser,
                onOpenProfile = { showProfile = true },
                onSignOut = {
                    scope.launch {
                        auth.signOut()
                        CredentialManager.create(context)
                            .clearCredentialState(ClearCredentialStateRequest())
                        showProfile = false
                        user = null
                    }
                }
            )
        }
    }
}