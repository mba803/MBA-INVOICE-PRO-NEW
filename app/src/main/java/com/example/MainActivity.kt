package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.BusinessRepository
import com.example.data.sync.FirestoreSyncRepository
import com.example.data.sync.authStateFlow
import com.example.data.sync.signOutUser
import com.example.ui.auth.AppLockScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.navigation.MbaAppNavHost
import com.example.ui.theme.MbaInvoiceProTheme
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContext = applicationContext
        val prefs = PreferencesManager(appContext)
        val db = AppDatabase.getInstance(appContext)

        setContent {
            val uiSizing by prefs.uiSizingSettings.collectAsStateWithLifecycle(initialValue = com.example.data.model.UiSizingSettings())
            val security by prefs.securitySettings.collectAsStateWithLifecycle(initialValue = com.example.data.local.SecuritySettingsState())
            val currentUser by remember { Firebase.auth.authStateFlow() }
                .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val credentialManager = remember { CredentialManager.create(context) }

            var isLocked by remember(security.pinEnabled, security.fingerprintEnabled, currentUser?.uid) {
                mutableStateOf(security.pinEnabled || security.fingerprintEnabled)
            }

            MbaInvoiceProTheme(sizing = uiSizing) {
                val user = currentUser
                if (user == null) {
                    AuthScreen(onAuthSuccess = { /* authStateFlow updates automatically */ })
                } else if (isLocked && (security.pinEnabled || security.fingerprintEnabled)) {
                    AppLockScreen(
                        security = security,
                        onUnlocked = { isLocked = false }
                    )
                } else {
                    val uid = user.uid
                    key(uid) {
                        val vm: MainViewModel = viewModel(
                            key = uid,
                            factory = object : ViewModelProvider.Factory {
                                @Suppress("UNCHECKED_CAST")
                                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                    val syncRepo = FirestoreSyncRepository(appContext, db.appDao(), prefs)
                                    val repo = BusinessRepository(
                                        dao = db.appDao(),
                                        prefs = prefs,
                                        syncRepo = syncRepo,
                                        currentUserId = uid,
                                        currentUserName = user.displayName ?: user.email ?: "Owner"
                                    )
                                    return MainViewModel(
                                        repo = repo,
                                        currentUserId = uid,
                                        currentUserEmail = user.email ?: "",
                                        currentUserName = user.displayName ?: user.email ?: "Owner"
                                    ) as T
                                }
                            }
                        )

                        MbaAppNavHost(
                            vm = vm,
                            onLockAppNow = { isLocked = true },
                            onSignOut = {
                                signOutUser(credentialManager, scope)
                            }
                        )
                    }
                }
            }
        }
    }
}
