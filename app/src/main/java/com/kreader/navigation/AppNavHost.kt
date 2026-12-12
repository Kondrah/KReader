package com.kreader.navigation

import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kreader.AppContainer
import com.kreader.data.settings.AppSettings
import com.kreader.knowledge.ui.KnowledgeScreen
import com.kreader.library.ImportException
import com.kreader.library.LibraryScreen
import com.kreader.reader.ReaderScreen
import com.kreader.settings.SettingsScreen
import kotlinx.coroutines.flow.filterNotNull

object Routes {
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val READER = "reader/{bookId}"
    const val KNOWLEDGE = "knowledge/{bookId}"
    fun reader(bookId: String) = "reader/$bookId"
    fun knowledge(bookId: String) = "knowledge/$bookId"
}

@Composable
fun AppNavHost(
    container: AppContainer,
    settings: AppSettings,
    isDark: Boolean,
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    var restored by rememberSaveable { mutableStateOf(false) }

    // Reopen the book that was being read when the app was closed.
    LaunchedEffect(Unit) {
        if (restored) return@LaunchedEffect
        restored = true
        val id = settings.lastReadingBookId ?: return@LaunchedEffect
        if (container.library.getBook(id) != null) nav.navigate(Routes.reader(id))
    }

    // "Abrir com KReader" from other apps: import, then open directly.
    LaunchedEffect(Unit) {
        container.pendingOpen.filterNotNull().collect { uri ->
            container.pendingOpen.value = null
            try {
                val book = container.library.import(uri)
                nav.navigate(Routes.reader(book.id)) {
                    popUpTo(Routes.LIBRARY)
                    launchSingleTop = true
                }
            } catch (e: ImportException) {
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Não foi possível abrir o arquivo.", Toast.LENGTH_LONG).show()
            }
        }
    }

    NavHost(
        navController = nav,
        startDestination = Routes.LIBRARY,
        enterTransition = { fadeIn(tween(220)) },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(180)) },
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                container = container,
                onOpenBook = { id -> nav.navigate(Routes.reader(id)) { launchSingleTop = true } },
                onOpenKnowledge = { id -> nav.navigate(Routes.knowledge(id)) { launchSingleTop = true } },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
        }
        composable(
            Routes.READER,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            ReaderScreen(
                container = container,
                bookId = bookId,
                settings = settings,
                isDark = isDark,
                onBack = { if (!nav.popBackStack(Routes.LIBRARY, inclusive = false)) nav.navigate(Routes.LIBRARY) },
            )
        }
        composable(
            Routes.KNOWLEDGE,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            KnowledgeScreen(
                container = container,
                bookId = bookId,
                onBack = { nav.popBackStack() },
                onOpenInReader = {
                    nav.navigate(Routes.reader(bookId)) {
                        popUpTo(Routes.LIBRARY)
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                repo = container.settings,
                settings = settings,
                onBack = { nav.popBackStack() },
            )
        }
    }
}
