package com.resq.sos.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.resq.sos.container
import com.resq.sos.data.Role
import com.resq.sos.ui.auth.LoginScreen
import com.resq.sos.ui.auth.RegisterScreen
import com.resq.sos.ui.citizen.CitizenScreen
import com.resq.sos.ui.dashboard.CitizenDashboardScreen
import com.resq.sos.ui.dashboard.FamilyDashboardScreen
import com.resq.sos.ui.dashboard.StaffDashboardScreen
import com.resq.sos.ui.home.HomeScreen
import com.resq.sos.ui.home.HomeViewModel
import com.resq.sos.ui.theme.ResqTheme

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container.retryPendingAlerts()

        setContent {
            ResqTheme {
                ResqNavigation()
            }
        }

        requestMissingPermissions()
    }

    private fun requestMissingPermissions() {
        val missing = REQUIRED_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }

    private companion object {
        val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }
}

@Composable
private fun ResqNavigation() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val prefs = remember { context.container.prefs }

    // A phone that already signed in opens the dashboard for its role.
    val start = remember {
        when {
            prefs.session != null -> "dashboard"
            prefs.hasChosenRole && prefs.role == Role.CITIZEN -> "home"
            else -> "login"
        }
    }

    NavHost(navController = nav, startDestination = start) {
        composable("login") {
            LoginScreen(
                onSignedIn = { _ ->
                    // an account opens its own role dashboard; "continue without an account"
                    // (no session) stays on the anonymous device-id home
                    val destination = if (prefs.session != null) "dashboard" else "home"
                    nav.navigate(destination) { popUpTo(0) }
                },
                onCreateAccount = { nav.navigate("register") },
            )
        }
        composable("register") {
            RegisterScreen(
                onRegistered = { nav.navigate("dashboard") { popUpTo(0) } },
                onBackToSignIn = { nav.popBackStack() },
            )
        }
        composable("dashboard") {
            val role = prefs.session?.let { Role.fromWire(it.role) }
            if (role == null) {
                LaunchedEffect(Unit) { nav.navigate("login") { popUpTo(0) } }
                return@composable
            }
            when (role) {
                Role.CITIZEN -> CitizenDashboardScreen(
                    onSignedOut = { nav.navigate("login") { popUpTo(0) } },
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenProfile = { nav.navigate("citizen") },
                    onOpenAlerts = { nav.navigate("alerts") },
                    onOpenHospitals = { nav.navigate("hospitals") },
                )
                Role.FAMILY -> FamilyDashboardScreen(
                    onSignedOut = { nav.navigate("login") { popUpTo(0) } },
                    onOpenSettings = { nav.navigate("settings") },
                )
                Role.AMBULANCE, Role.POLICE, Role.HOSPITAL_ADMIN -> StaffDashboardScreen(
                    role = role,
                    onSignedOut = { nav.navigate("login") { popUpTo(0) } },
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenHospitals = { nav.navigate("hospitals") },
                )
            }
        }
        composable("home") {
            val viewModel: HomeViewModel = viewModel()
            HomeScreen(
                viewModel = viewModel,
                onOpenHospitals = { nav.navigate("hospitals") },
                onOpenContacts = { nav.navigate("contacts") },
                onOpenSettings = { nav.navigate("settings") },
                onOpenAlerts = { nav.navigate("alerts") },
                onOpenCitizen = { nav.navigate("citizen") },
            )
        }
        composable("citizen") {
            CitizenScreen(onBack = { nav.popBackStack() })
        }
        composable("hospitals") {
            HospitalsScreen(onBack = { nav.popBackStack() })
        }
        composable("contacts") {
            ContactsScreen(onBack = { nav.popBackStack() })
        }
        composable("settings") {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onSwitchRole = { nav.navigate("login") { popUpTo(0) } },
            )
        }
        composable("alerts") {
            MyAlertsScreen(onBack = { nav.popBackStack() })
        }
    }
}

