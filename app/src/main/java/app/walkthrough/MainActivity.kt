package app.walkthrough

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.walkthrough.ai.CloudConfig
import app.walkthrough.ui.AssignmentsScreen
import app.walkthrough.ui.CardEditorScreen
import app.walkthrough.ui.EndOfVisitScreen
import app.walkthrough.ui.NewAssignmentScreen
import app.walkthrough.ui.RoomsScreen
import app.walkthrough.ui.RoomGridScreen
import app.walkthrough.ui.SignInScreen
import app.walkthrough.ui.WalkthroughTheme
import app.walkthrough.ui.WorkfileEditorScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appScope.launch { CloudConfig.fetchAndActivate() }
        val app = application as WalkthroughApp
        setContent {
            WalkthroughTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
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
                                onOpen = { aid -> navController.navigate("rooms/$aid") },
                                onNew = { navController.navigate("newAssignment") },
                                onSignOut = {
                                    navController.navigate("signin") { popUpTo(0) { inclusive = true } }
                                },
                            )
                        }
                        composable("newAssignment") {
                            NewAssignmentScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                onCreated = { aid ->
                                    navController.navigate("rooms/$aid") {
                                        popUpTo("assignments")
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "rooms/{aid}",
                            arguments = listOf(navArgument("aid") { type = NavType.StringType }),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            RoomsScreen(
                                repo = app.repo,
                                aid = aid,
                                onOpenRoom = { rid -> navController.navigate("room/$aid/$rid") },
                                onEndVisit = { navController.navigate("endOfVisit/$aid") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            "room/{aid}/{rid}",
                            arguments = listOf(
                                navArgument("aid") { type = NavType.StringType },
                                navArgument("rid") { type = NavType.StringType },
                            ),
                        ) { backStackEntry ->
                            val aid = backStackEntry.arguments?.getString("aid").orEmpty()
                            val rid = backStackEntry.arguments?.getString("rid").orEmpty()
                            RoomGridScreen(
                                repo = app.repo,
                                localStore = app.localStore,
                                aid = aid,
                                rid = rid,
                                onOpenCard = { cid -> navController.navigate("card/$aid/$cid") },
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
