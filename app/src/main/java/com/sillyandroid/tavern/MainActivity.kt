package com.sillyandroid.tavern

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sillyandroid.tavern.data.ThemeMode
import com.sillyandroid.tavern.ui.characters.CharacterEditorScreen
import com.sillyandroid.tavern.ui.characters.CharactersScreen
import com.sillyandroid.tavern.ui.characters.GroupEditorScreen
import com.sillyandroid.tavern.ui.chat.ChatScreen
import com.sillyandroid.tavern.ui.discover.OnlineImportScreen
import com.sillyandroid.tavern.ui.home.ChatsScreen
import com.sillyandroid.tavern.ui.onboarding.SetupGuideScreen
import com.sillyandroid.tavern.ui.settings.AppearanceScreen
import com.sillyandroid.tavern.ui.settings.ConnectionsScreen
import com.sillyandroid.tavern.ui.settings.ExtensionsScreen
import com.sillyandroid.tavern.ui.settings.LocalImageGenScreen
import com.sillyandroid.tavern.ui.settings.LorebookEditorScreen
import com.sillyandroid.tavern.ui.settings.LorebooksScreen
import com.sillyandroid.tavern.ui.settings.PersonasScreen
import com.sillyandroid.tavern.ui.settings.PresetsScreen
import com.sillyandroid.tavern.ui.settings.SettingsScreen
import com.sillyandroid.tavern.ui.theme.TavernMotion
import com.sillyandroid.tavern.ui.theme.TavernTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by Services.repo.settings.collectAsState()
            val dark = when (settings.appearance.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
                onDispose {}
            }
            TavernTheme(settings.appearance) {
                TavernRoot()
            }
        }
    }
}

private enum class TopTab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    CHATS("tab_chats", "Chats", Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    LIBRARY("tab_library", "Library", Icons.Outlined.CollectionsBookmark, Icons.Filled.CollectionsBookmark),
    SETTINGS("tab_settings", "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
}

@Composable
private fun TavernRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = TopTab.entries.any { it.route == currentRoute }
    val startDestination = remember {
        if (Services.repo.settings.value.guideCompleted) TopTab.CHATS.route else "setup_guide"
    }

    fun openChat(chatId: String) {
        nav.navigate("chat/$chatId") {
            launchSingleTop = true
        }
    }

    fun openOnlineImport(tab: String = "characters") {
        nav.navigate("online_import?tab=$tab") {
            launchSingleTop = true
        }
    }

    fun switchTab(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val tabRoutes = remember { TopTab.entries.map { it.route }.toSet() }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(140)),
            ) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    TopTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { switchTab(tab.route) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().let { if (showBottomBar) it.padding(bottom = padding.calculateBottomPadding()) else it }) {
            NavHost(
                navController = nav,
                startDestination = startDestination,
                enterTransition = {
                    val isTabSwitch = initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
                    if (isTabSwitch) {
                        fadeIn(tween(TavernMotion.TAB_FADE_MS, easing = FastOutSlowInEasing))
                    } else {
                        slideInHorizontally(tween(TavernMotion.SCREEN_ENTER_MS, easing = FastOutSlowInEasing)) { it / 6 } +
                            fadeIn(tween(TavernMotion.SCREEN_ENTER_MS))
                    }
                },
                exitTransition = {
                    val isTabSwitch = initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
                    if (isTabSwitch) {
                        fadeOut(tween(140, easing = FastOutSlowInEasing))
                    } else {
                        slideOutHorizontally(tween(TavernMotion.SCREEN_EXIT_MS, easing = FastOutSlowInEasing)) { -it / 10 } +
                            fadeOut(tween(TavernMotion.SCREEN_EXIT_MS))
                    }
                },
                popEnterTransition = {
                    slideInHorizontally(tween(TavernMotion.SCREEN_ENTER_MS, easing = FastOutSlowInEasing)) { -it / 10 } +
                        fadeIn(tween(TavernMotion.SCREEN_ENTER_MS))
                },
                popExitTransition = {
                    slideOutHorizontally(tween(TavernMotion.SCREEN_EXIT_MS, easing = FastOutSlowInEasing)) { it / 6 } +
                        fadeOut(tween(TavernMotion.SCREEN_EXIT_MS))
                },
            ) {
                composable("setup_guide") {
                    SetupGuideScreen(
                        onFinishHome = {
                            nav.navigate(TopTab.CHATS.route) {
                                popUpTo("setup_guide") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onFinishOpenChat = { chatId ->
                            nav.navigate(TopTab.CHATS.route) {
                                popUpTo("setup_guide") { inclusive = true }
                                launchSingleTop = true
                            }
                            nav.navigate("chat/$chatId") { launchSingleTop = true }
                        },
                        onFinishBrowseOnline = {
                            nav.navigate(TopTab.CHATS.route) {
                                popUpTo("setup_guide") { inclusive = true }
                                launchSingleTop = true
                            }
                            nav.navigate("online_import?tab=characters") { launchSingleTop = true }
                        },
                    )
                }

                composable(TopTab.CHATS.route) {
                    ChatsScreen(
                        onOpenChat = ::openChat,
                        onOpenConnections = { nav.navigate("connections") },
                        onGoToCharacters = { switchTab(TopTab.LIBRARY.route) },
                    )
                }
                composable(TopTab.LIBRARY.route) {
                    CharactersScreen(
                        onOpenChat = ::openChat,
                        onOpenOnlineImport = { openOnlineImport("characters") },
                        onNewCharacter = { nav.navigate("character_edit?id=") },
                        onEditCharacter = { id -> nav.navigate("character_edit?id=$id") },
                        onNewGroup = { nav.navigate("group_edit?id=") },
                        onEditGroup = { id -> nav.navigate("group_edit?id=$id") },
                    )
                }
                composable(TopTab.SETTINGS.route) {
                    SettingsScreen(
                        onOpenConnections = { nav.navigate("connections") },
                        onOpenPresets = { nav.navigate("presets") },
                        onOpenExtensions = { nav.navigate("extensions") },
                        onOpenImageGen = { nav.navigate("local_image_gen") },
                        onOpenPersonas = { nav.navigate("personas") },
                        onOpenLorebooks = { nav.navigate("lorebooks") },
                        onOpenAppearance = { nav.navigate("appearance") },
                        onOpenOnlineImport = { openOnlineImport("characters") },
                        onOpenSetupGuide = { nav.navigate("setup_guide") },
                    )
                }

                composable(
                    route = "online_import?tab={tab}",
                    arguments = listOf(navArgument("tab") { type = NavType.StringType; defaultValue = "characters" }),
                ) { entry ->
                    val tab = entry.arguments?.getString("tab") ?: "characters"
                    OnlineImportScreen(
                        initialTab = tab,
                        onBack = { nav.popBackStack() },
                        onOpenChat = ::openChat,
                    )
                }

                composable(
                    route = "chat/{chatId}",
                    arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
                ) { entry ->
                    val chatId = entry.arguments?.getString("chatId").orEmpty()
                    ChatScreen(
                        chatId = chatId,
                        onBack = { nav.popBackStack() },
                        onOpenChat = { newId ->
                            nav.navigate("chat/$newId") {
                                popUpTo("chat/$chatId") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onEditCharacter = { id -> nav.navigate("character_edit?id=$id") },
                        onEditGroup = { id -> nav.navigate("group_edit?id=$id") },
                        onOpenConnections = { nav.navigate("connections") },
                        onOpenPresets = { nav.navigate("presets") },
                        onOpenImageGen = { nav.navigate("local_image_gen") },
                    )
                }

                composable(
                    route = "character_edit?id={id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" }),
                ) { entry ->
                    val id = entry.arguments?.getString("id")?.takeIf { it.isNotBlank() }
                    CharacterEditorScreen(
                        characterId = id,
                        onBack = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                    )
                }

                composable(
                    route = "group_edit?id={id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" }),
                ) { entry ->
                    val id = entry.arguments?.getString("id")?.takeIf { it.isNotBlank() }
                    GroupEditorScreen(
                        groupId = id,
                        onBack = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                    )
                }

                composable("connections") { ConnectionsScreen(onBack = { nav.popBackStack() }) }
                composable("presets") {
                    PresetsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenOnlineImport = { openOnlineImport("presets") },
                    )
                }
                composable("extensions") { ExtensionsScreen(onBack = { nav.popBackStack() }) }
                composable("local_image_gen") { LocalImageGenScreen(onBack = { nav.popBackStack() }) }
                composable("personas") { PersonasScreen(onBack = { nav.popBackStack() }) }
                composable("lorebooks") {
                    LorebooksScreen(
                        onBack = { nav.popBackStack() },
                        onEditLorebook = { id -> nav.navigate("lorebook_edit/$id") },
                        onOpenOnlineImport = { openOnlineImport("lorebooks") },
                    )
                }
                composable(
                    route = "lorebook_edit/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    LorebookEditorScreen(lorebookId = id, onBack = { nav.popBackStack() })
                }
                composable("appearance") { AppearanceScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
}
