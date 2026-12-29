package com.example

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Log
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
import com.example.data.GuestLocalRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.FlowStudioRoot
import com.example.ui.theme.FlowStudioTheme
import com.example.viewmodel.FlowStudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val BOOT_LOG_TAG = "FlowStudioBoot"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE any UI or Firebase ops
        configureAppCheck(this, intent)
        logStartupDiagnostics()

        // STEP 2: Enable edge-to-edge rendering
        enableEdgeToEdge()

        // STEP 3: Launch Flow Studio Compose UI
        setContent {
            FlowStudioTheme {
                FlowAppContent()
            }
        }
    }

    private fun logStartupDiagnostics() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val firebaseReady = FirebaseApp.getApps(this).isNotEmpty()
        Log.i(
            BOOT_LOG_TAG,
            "Flow Studio start: appId=${BuildConfig.APPLICATION_ID}, version=${BuildConfig.VERSION_NAME}, debug=${BuildConfig.DEBUG}, firebaseReady=$firebaseReady, internet=$hasInternet, validated=$isValidated",
        )
    }
}

@Composable
private fun FlowAppContent() {
    val context = LocalContext.current
    val isFirebaseReady = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty()
    }
    var currentUser by remember(isFirebaseReady) {
        mutableStateOf(if (isFirebaseReady) Firebase.auth.currentUser else null)
    }
    var isGuestMode by remember(isFirebaseReady) {
        mutableStateOf(
            !isFirebaseReady ||
                (Firebase.auth.currentUser == null && GuestLocalRepository.isGuestSessionActive(context))
        )
    }
    var requestedAdminLogin by remember { mutableStateOf(false) }

    DisposableEffect(isFirebaseReady) {
        if (!isFirebaseReady) {
            Log.w(BOOT_LOG_TAG, "FirebaseApp not initialized (google-services.json missing); opening Guest Mode.")
            onDispose {}
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
                if (auth.currentUser != null) {
                    isGuestMode = false
                    GuestLocalRepository.setGuestSessionActive(context, false)
                }
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    val user = currentUser
    if (user == null && !isGuestMode) {
        AuthScreen(
            onLoginModeSelected = { isAdminFlow ->
                requestedAdminLogin = isAdminFlow
            },
            onAuthSuccess = { isAdminFlow ->
                requestedAdminLogin = isAdminFlow
                isGuestMode = false
                GuestLocalRepository.setGuestSessionActive(context, false)
                currentUser = if (isFirebaseReady) Firebase.auth.currentUser else null
            },
            onContinueAsGuest = {
                requestedAdminLogin = false
                GuestLocalRepository.setGuestSessionActive(context, true)
                isGuestMode = true
            },
        )
    } else if (user == null && isGuestMode) {
        val guestUid = GuestLocalRepository.GUEST_UID
        key(guestUid) {
            val guestRepo = remember { GuestLocalRepository(context) }
            val mediaStore = remember { FlowMediaStore(context) }
            val vm: FlowStudioViewModel = viewModel(
                key = guestUid,
                factory = FlowStudioViewModel.provideFactory(
                    repository = guestRepo,
                    mediaStore = mediaStore,
                    requestedAdminLogin = false,
                ),
            )
            FlowStudioRoot(
                viewModel = vm,
                currentUserUid = guestUid,
                userEmail = null,
                isGuestMode = true,
                onGoogleSignInSuccess = {
                    if (isFirebaseReady) {
                        requestedAdminLogin = false
                        isGuestMode = false
                        GuestLocalRepository.setGuestSessionActive(context, false)
                        currentUser = Firebase.auth.currentUser
                    }
                },
                onSignedOut = {
                    requestedAdminLogin = false
                    GuestLocalRepository.setGuestSessionActive(context, !isFirebaseReady)
                    isGuestMode = !isFirebaseReady
                },
            )
        }
    } else if (user != null) {
        val uid = user.uid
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
                isGuestMode = false,
                onGoogleSignInSuccess = {
                    currentUser = Firebase.auth.currentUser
                },
                onSignedOut = {
                    requestedAdminLogin = false
                    GuestLocalRepository.setGuestSessionActive(context, false)
                    isGuestMode = false
                    currentUser = null
                },
            )
        }
    }
}
