package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.configureAppCheck
import com.example.data.FlowMediaStore
import com.example.data.FlowRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.FlowStudioRoot
import com.example.ui.theme.FlowStudioTheme
import com.example.viewmodel.FlowStudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE any UI or Firebase ops
        configureAppCheck(this, intent)

        // STEP 2: Enable edge-to-edge rendering
        enableEdgeToEdge()

        // STEP 3: Launch Flow Studio Compose UI
        setContent {
            FlowStudioTheme {
                FlowAppContent()
            }
        }
    }
}

@Composable
private fun FlowAppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var requestedAdminLogin by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onLoginModeSelected = { isAdminFlow ->
                requestedAdminLogin = isAdminFlow
            },
            onAuthSuccess = { isAdminFlow ->
                requestedAdminLogin = isAdminFlow
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = user.uid
        val context = LocalContext.current
        key(uid) {
            val repository = remember(uid) { FlowRepository(context) }
            val mediaStore = remember(uid) { FlowMediaStore(context) }
            val vm: FlowStudioViewModel = viewModel(
                key = uid,
                factory = FlowStudioViewModel.provideFactory(
                    repository = repository,
                    mediaStore = mediaStore,
                    requestedAdminLogin = requestedAdminLogin,
                ),
            )
            FlowStudioRoot(
                viewModel = vm,
                currentUserUid = uid,
                userEmail = user.email,
                onSignedOut = {
                    requestedAdminLogin = false
                    currentUser = null
                },
            )
        }
    }
}
