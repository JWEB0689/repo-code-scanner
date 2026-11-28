package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthScreen
import com.example.data.configureAppCheck
import com.example.data.github.GitHubOAuthManager
import com.example.ui.MainShell
import com.example.ui.theme.DiffCraftTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingOAuthCallbackUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        captureOAuthCallbackIfPresent(intent)

        enableEdgeToEdge()

        setContent {
            var isDarkTheme by rememberSaveable { mutableStateOf(true) }
            val callbackUri by pendingOAuthCallbackUri.collectAsStateWithLifecycle()

            DiffCraftTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent(
                        pendingOAuthCallbackUri = callbackUri,
                        onOAuthCallbackConsumed = { pendingOAuthCallbackUri.value = null },
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = { isDarkTheme = !isDarkTheme }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOAuthCallbackIfPresent(intent)
    }

    private fun captureOAuthCallbackIfPresent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == GitHubOAuthManager.REDIRECT_SCHEME && data.host == GitHubOAuthManager.REDIRECT_HOST) {
            pendingOAuthCallbackUri.value = data
        }
    }
}

@Composable
fun AppContent(
    pendingOAuthCallbackUri: Uri?,
    onOAuthCallbackConsumed: () -> Unit,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val firebaseAuth = remember { runCatching { Firebase.auth }.getOrNull() }
    var currentUser by remember { mutableStateOf(runCatching { firebaseAuth?.currentUser }.getOrNull()) }
    var useLocalMode by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(firebaseAuth) {
        if (firebaseAuth == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
                if (auth.currentUser != null) {
                    useLocalMode = false
                }
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose { firebaseAuth.removeAuthStateListener(listener) }
        }
    }

    val user = currentUser
    if (user == null && !useLocalMode) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = runCatching { firebaseAuth?.currentUser }.getOrNull()
                useLocalMode = false
            },
            onContinueLocally = {
                useLocalMode = true
            }
        )
    } else {
        val sessionKey = user?.uid ?: "local_device_user"
        key(sessionKey) {
            MainShell(
                currentUser = user,
                pendingOAuthCallbackUri = pendingOAuthCallbackUri,
                onOAuthCallbackConsumed = onOAuthCallbackConsumed,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                onSignedOut = {
                    currentUser = null
                    useLocalMode = false
                }
            )
        }
    }
}
