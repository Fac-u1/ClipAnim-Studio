package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.configureAppCheck
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.theme.ClipAnimTheme
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.StudioEditorViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_PROJECTS = "projects"
const val ROUTE_EDITOR = "editor/{projectId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // App Check MUST be configured with launch intent before any Compose UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ClipAnimTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedStudioNavHost(user = user)
        }
    }
}

@Composable
private fun AuthenticatedStudioNavHost(user: FirebaseUser) {
    val context = LocalContext.current
    val db = remember(context) {
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))
    }
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_PROJECTS
    ) {
        composable(ROUTE_PROJECTS) {
            val projectsVm: ProjectsViewModel = viewModel(
                key = "projects_${user.uid}",
                factory = ProjectsViewModel.provideFactory(db, user.uid)
            )
            ProjectsScreen(
                user = user,
                viewModel = projectsVm,
                onOpenProject = { projectId ->
                    navController.navigate("editor/$projectId")
                }
            )
        }

        composable(
            route = ROUTE_EDITOR,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId").orEmpty()
            val editorVm: StudioEditorViewModel = viewModel(
                key = "editor_${user.uid}_$projectId",
                factory = StudioEditorViewModel.provideFactory(db, user.uid, projectId)
            )
            EditorScreen(
                viewModel = editorVm,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
