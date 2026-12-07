package app.walkthrough

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.walkthrough.ui.ModelSettingsScreen
import app.walkthrough.ui.AssignmentsScreen
import app.walkthrough.ui.CardEditorScreen
import app.walkthrough.ui.EndOfVisitScreen
import app.walkthrough.ui.NewAssignmentScreen
import app.walkthrough.ui.WalkScreen
import app.walkthrough.ui.SignInScreen
import app.walkthrough.ui.WalkthroughTheme
import app.walkthrough.ui.WorkfileEditorScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Headers are box green in both themes, so status-bar icons are always light.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as WalkthroughApp
        setContent {
            WalkthroughTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                    val navController = rememberNavController()
                    val start = if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null) {
                        "assignments"
                    } else {
                        "signin"
                    }
                    NavHost(navController = navController, startDestination = start) {
                        composable("signin") {
                            SignInScreen(
                                onSignedIn = {
                                    navController.navigate("assignments") {
                                        popUpTo("signin") { inclusive = true }
                                    }
                                },
                            )
                        }
                        composable("assignments") {
                            AssignmentsScreen(
                                repo = app.repo,
                                onOpen = { aid -> navController.navigate("walk/$aid") },
                                onNew = { navController.navigate("newAssignment") },
                                onAiSettings = { navController.navigate("aiSettings") },
                                onSignOut = {
                                    navController.navigate("signin") { popUpTo(0) { inclusive = true } }
                                },
                            )
                        }
                        composable("aiSettings") {
                            ModelSettingsScreen(store = app.modelStore, onBack = { navController.popBackStack() })
                        }
                        composable("newAssignment") {
                            NewAssignmentScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                onCreated = { aid ->
                                    navController.navigate("walk/$aid") {
                                        popUpTo("assignments")
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "walk/{aid}",
                            arguments = listOf(navArgument("aid") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            WalkScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                aid = aid,
                                onOpenCard = { cid -> navController.navigate("card/$aid/$cid") },
                                onEndVisit = { navController.navigate("endOfVisit/$aid") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "card/{aid}/{cid}",
                            arguments = listOf(
                                navArgument("aid") { type = NavType.StringType },
                                navArgument("cid") { type = NavType.StringType },
                            ),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            val cid = backStackEntry.arguments?.getString("cid").orEmpty()
                            CardEditorScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                aid = aid,
                                cid = cid,
                                router = app.modelRouter,
                                onAiSettings = { navController.navigate("aiSettings") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "endOfVisit/{aid}",
                            arguments = listOf(navArgument("aid") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            EndOfVisitScreen(
                                repo = app.repo,
                                router = app.modelRouter,
                                aid = aid,
                                onDone = { navController.navigate("workfile/$aid") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "workfile/{aid}",
                            arguments = listOf(navArgument("aid") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            WorkfileEditorScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                aid = aid,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
