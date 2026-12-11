package com.charles.ollama.client.ui.navigation

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.CircularProgressIndicator
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.charles.ollama.client.ads.InterstitialAdManager
import com.charles.ollama.client.ui.chat.ChatScreen
import com.charles.ollama.client.ui.chat.ChatThreadsScreen
import com.charles.ollama.client.ui.models.ModelDetailScreen
import com.charles.ollama.client.ui.models.ModelsScreen
import com.charles.ollama.client.ui.onboarding.FirstRunSetupTutorialSheet
import com.charles.ollama.client.ui.onboarding.LanguageOnboardingSheet
import com.charles.ollama.client.ui.onboarding.LanguageOnboardingViewModel
import com.charles.ollama.client.ui.onboarding.WhatsNewPersonasSheet
import com.charles.ollama.client.ui.premium.PaywallScreen
import com.charles.ollama.client.ui.prompts.PromptLibraryScreen
import com.charles.ollama.client.ui.rewards.RewardsScreen
import com.charles.ollama.client.ui.search.GlobalSearchScreen
import com.charles.ollama.client.ui.rewards.WhatsNewRewardsSheet
import com.charles.ollama.client.ui.servers.ServerListScreen
import com.charles.ollama.client.ui.servers.ServersViewModel
import com.charles.ollama.client.ui.settings.AboutScreen
import com.charles.ollama.client.ui.settings.SettingsScreen
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay

@Composable
fun NavGraph(
    navController: NavHostController = rememberNavController(),
    initialThreadId: Long = -1L,
    initialDest: String? = null,
    onDestConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    
    // Get InterstitialAdManager from Hilt
    val interstitialAdManager = remember {
        if (activity != null) {
            val hiltEntryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                InterstitialAdManagerEntryPoint::class.java
            )
            hiltEntryPoint.interstitialAdManager()
        } else {
            null
        }
    }
    
    val serversViewModel: ServersViewModel = hiltViewModel()
    val languageOnboardingViewModel: LanguageOnboardingViewModel = hiltViewModel()
    val defaultServer by serversViewModel.defaultServer.collectAsState()
    val languageOnboardingComplete by languageOnboardingViewModel.complete.collectAsState()
    var setupTutorialFinishedSignal by remember { mutableStateOf(0) }
    
    // Compute the start destination based on defaultServer
    // IMPORTANT: Only compute this when we're ready to create NavHost
    // Don't use remember(defaultServer) because it recomputes, but NavHost's startDestination is only used at creation
    // We'll compute it directly when creating NavHost, using the current value of defaultServer at that moment
    
    // Track if we've waited for defaultServer to load
    // Don't show NavHost until defaultServer has been determined (either it's non-null or we've waited long enough)
    var hasWaitedForDefaultServer by remember { mutableStateOf(false) }
    var hasSeenDefaultServerChange by remember { mutableStateOf(false) }
    
    // Track when defaultServer changes from initial state
    LaunchedEffect(defaultServer) {
        hasSeenDefaultServerChange = true
        
        // If defaultServer is now non-null, we can proceed immediately
        if (defaultServer != null && !hasWaitedForDefaultServer) {
            delay(50) // Small delay to ensure state is stable
            hasWaitedForDefaultServer = true
        }
    }
    
    // Wait for defaultServer to be determined (either it changes, or we wait long enough)
    LaunchedEffect(Unit) {
        delay(150) // Room emits within ~50ms; 150ms is a safe upper bound
        if (!hasWaitedForDefaultServer) {
            hasWaitedForDefaultServer = true
        }
    }
    
    // Track previous route to detect navigation
    var previousRoute by remember { mutableStateOf<String?>(null) }
    
    // Track if we've done the initial navigation based on default server
    var hasInitializedNavigation by remember { mutableStateOf(false) }
    
    // Show ad on navigation (randomly)
    LaunchedEffect(navController.currentBackStackEntry?.destination?.route) {
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        
        if (currentRoute != null && currentRoute != previousRoute && previousRoute != null && activity != null && interstitialAdManager != null) {
            // Navigation occurred, try to show ad
            interstitialAdManager.showAdIfAvailable(activity)
        }
        previousRoute = currentRoute
    }
    
    // Navigate to the correct screen based on whether a default server exists
    // CRITICAL: Only run this AFTER NavHost is created (hasWaitedForDefaultServer is true)
    // This prevents crashes from accessing navController.graph before it's set
    LaunchedEffect(defaultServer, hasWaitedForDefaultServer) {
        // Only navigate if NavHost has been created (graph is set) and we haven't initialized yet
        if (!hasInitializedNavigation && hasWaitedForDefaultServer) {
            val currentRoute = navController.currentBackStackEntry?.destination?.route
            
            if (defaultServer != null) {
                // If default server exists but we started on Servers (because defaultServer was null initially),
                // navigate to ChatThreads
                
                // Skip this override if we deep-linked into a specific chat via the
                // "Resume last chat" shortcut — we want to stay on that chat route.
                if (currentRoute == Screen.Servers.route &&
                    initialThreadId <= 0L
                ) {
                    val startDestinationId = navController.startDestinationIdOrNull()
                    navController.navigate(Screen.ChatThreads.route) {
                        // Clear the back stack and set ChatThreads as the new root
                        if (startDestinationId != null) {
                            popUpTo(startDestinationId) {
                                inclusive = true
                            }
                        }
                    }
                }
                // Mark as initialized after handling defaultServer=true case
                hasInitializedNavigation = true
            } else {
                // If defaultServer is null, mark as initialized
                hasInitializedNavigation = true
            }
        }
    }
    
    // Only show NavHost after we've waited for defaultServer to load
    // Compute startDestination at this moment using the current defaultServer value
    if (hasWaitedForDefaultServer) {
        // Compute startDestination based on current defaultServer value (not remembered).
        // If we got here via the "Resume last chat" launcher shortcut, jump straight
        // to that chat instead of the threads list.
        val startDestination = when {
            initialThreadId > 0L && defaultServer != null ->
                Screen.Chat.createRoute(initialThreadId)
            defaultServer != null -> Screen.ChatThreads.route
            else -> Screen.Servers.route
        }

        // If a NEW shortcut intent arrives while the app is already running
        // (singleTask reuse) navigate to that chat thread.
        LaunchedEffect(initialThreadId) {
            if (initialThreadId > 0L &&
                defaultServer != null &&
                navController.hasRoute(Screen.Chat.route)
            ) {
                val current = navController.currentBackStackEntry?.destination?.route
                val target = Screen.Chat.createRoute(initialThreadId)
                if (current != target) {
                    navController.navigate(target) {
                        launchSingleTop = true
                    }
                }
            }
        }

        // Route launcher-shortcut / widget destinations (New chat / Models / Servers).
        LaunchedEffect(initialDest) {
            val dest = initialDest ?: return@LaunchedEffect
            val targetRoute = when (dest) {
                "models" -> Screen.Models.route
                "servers" -> Screen.Servers.route
                "new_chat" -> Screen.ChatThreads.route
                else -> null
            }
            if (targetRoute != null && navController.hasRoute(targetRoute)) {
                val current = navController.currentBackStackEntry?.destination?.route
                if (current != targetRoute) {
                    navController.navigate(targetRoute) { launchSingleTop = true }
                }
            }
            onDestConsumed()
        }

        NavHost(
            navController = navController,
            startDestination = startDestination
        ) {
        composable(Screen.ChatThreads.route) {
            ChatThreadsScreen(
                onNavigateToChat = { threadId ->
                    navController.navigate(Screen.Chat.createRoute(threadId))
                },
                onNavigateToServers = {
                    navController.navigate(Screen.Servers.route)
                },
                onNavigateToModels = {
                    navController.navigate(Screen.Models.route)
                },
                onNavigateToRewards = {
                    navController.navigate(Screen.Rewards.route)
                },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToSearch = {
                    navController.navigate(Screen.Search.route)
                },
            )
        }

        composable(Screen.Search.route) {
            GlobalSearchScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenThread = { threadId ->
                    navController.navigate(Screen.Chat.createRoute(threadId))
                }
            )
        }

        composable(Screen.Rewards.route) {
            RewardsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToPaywall = { navController.navigate(Screen.Paywall.route) }
            )
        }
        
        composable(
            route = Screen.Chat.route,
            arguments = listOf(navArgument("threadId") { type = NavType.LongType })
        ) { backStackEntry ->
            val threadId = backStackEntry.arguments?.getLong("threadId") ?: 0L
            ChatScreen(
                threadId = threadId,
                onNavigateBack = {
                    navController.popBackStack()
                },
                onNavigateToPromptLibrary = { id ->
                    navController.navigate(Screen.PromptLibrary.createRoute(id))
                }
            )
        }
        
        composable(Screen.Models.route) {
            ModelsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onShowModelDetails = { modelName ->
                    navController.navigate(Screen.ModelDetail.createRoute(modelName))
                }
            )
        }

        composable(
            route = Screen.ModelDetail.route,
            arguments = listOf(navArgument("modelName") { type = NavType.StringType })
        ) {
            ModelDetailScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        
        composable(Screen.Servers.route) {
            ServerListScreen(
                onNavigateToModels = {
                    navController.navigate(Screen.Models.route)
                },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToRewards = {
                    navController.navigate(Screen.Rewards.route)
                },
                onNavigateBack = {
                    if (defaultServer != null) {
                        val popped = navController.popBackStack(Screen.ChatThreads.route, inclusive = false)
                        if (!popped) {
                            navController.navigate(Screen.ChatThreads.route) {
                                launchSingleTop = true
                            }
                        }
                    } else {
                        navController.popBackStack()
                    }
                }
            )
        }
        
        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                },
                onNavigateToAbout = {
                    navController.navigate(Screen.About.route)
                },
                onNavigateToPaywall = {
                    navController.navigate(Screen.Paywall.route)
                },
            )
        }

        composable(Screen.About.route) {
            AboutScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Screen.Paywall.route) {
            PaywallScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Screen.PromptLibrary.route,
            arguments = listOf(navArgument("threadId") { type = NavType.LongType })
        ) {
            PromptLibraryScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        }
        LanguageOnboardingSheet(viewModel = languageOnboardingViewModel)
        if (languageOnboardingComplete) {
            FirstRunSetupTutorialSheet(
                defaultServer = defaultServer,
                onFirstRunTutorialFinished = { setupTutorialFinishedSignal++ },
            )
            WhatsNewRewardsSheet(
                defaultServer = defaultServer,
                setupTutorialFinishedSignal = setupTutorialFinishedSignal,
                onNavigateToRewards = {
                    navController.navigate(Screen.Rewards.route)
                },
            )
            WhatsNewPersonasSheet(
                defaultServer = defaultServer,
                setupTutorialFinishedSignal = setupTutorialFinishedSignal,
            )
        }
    } else {
        // Show loading indicator while waiting for defaultServer to load
        // This prevents the flash of Servers screen
        Box(
            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }
}

private fun NavHostController.startDestinationIdOrNull(): Int? =
    runCatching { graph.startDestinationId }.getOrNull()

private fun NavHostController.hasRoute(route: String): Boolean =
    runCatching { graph.findNode(route) != null }.getOrDefault(false)
