package de.hko.kochbuch.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.Incoming

object Routes {
    const val HOME = "home"
    const val DETAIL = "recipe/{id}"
    const val EDIT = "edit/{id}"
    const val COOK = "cook/{id}/{servings}"
    const val IMPORT_URL = "import?url={url}"
    const val SCAN = "scan"
    const val CATEGORIES = "categories"
    const val SETTINGS = "settings"
    const val PLAN = "plan"
    const val SHOPPING = "shopping"
    const val SOURCES = "sources"
    const val SHARING = "sharing"
    const val MEMBERS = "members"
    const val FEED = "feed"
    const val MEMBER = "member/{id}?name={name}"
    const val SHARED = "shared/{id}?owner={owner}"
    const val UPDATE = "update/{id}"
    const val DUPLICATES = "duplicates"
    fun member(id: String, name: String) = "member/$id?name=${Uri.encode(name)}"
    fun shared(id: String, owner: String) = "shared/$id?owner=${Uri.encode(owner)}"
    const val BROWSER = "browser?url={url}"
    fun browser(url: String = "https://www.chefkoch.de/") = "browser?url=${Uri.encode(url)}"
    const val BATCH = "batch?pickPdf={pickPdf}"
    fun batch(pickPdf: Boolean = false) = "batch?pickPdf=$pickPdf"

    fun detail(id: String) = "recipe/$id"
    fun edit(id: String) = "edit/$id"
    fun newFromDraft() = "edit/$NEW"
    fun cook(id: String, servings: Int) = "cook/$id/$servings"
    fun importUrl(url: String = "") = "import?url=${Uri.encode(url)}"

    const val NEW = "new"
}

@Composable
fun AppNavigation(container: AppContainer) {
    val nav = rememberNavController()
    val incoming by container.incoming.collectAsState()

    // Geteilte Links/Fotos aus anderen Apps
    LaunchedEffect(incoming) {
        when (val inc = incoming) {
            is Incoming.Link -> nav.navigate(Routes.importUrl(inc.url))
            is Incoming.Images -> {
                container.pendingScanImages.value = inc.uris
                nav.navigate(Routes.SCAN)
            }
            is Incoming.Pdfs -> {
                container.pendingBatchPdfs.value = inc.uris
                nav.navigate(Routes.batch())
            }
            Incoming.OpenShared -> nav.navigate(Routes.FEED) { launchSingleTop = true }
            null -> Unit
        }
        container.incoming.value = null
    }

    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                container = container,
                onOpen = { nav.navigate(Routes.detail(it)) },
                onNew = {
                    container.pendingDraft.value = null
                    nav.navigate(Routes.newFromDraft())
                },
                onImportUrl = { nav.navigate(Routes.importUrl()) },
                onScan = {
                    container.pendingScanImages.value = emptyList()
                    nav.navigate(Routes.SCAN)
                },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onPlan = { nav.navigate(Routes.PLAN) },
                onBatch = { nav.navigate(Routes.batch()) },
                onPdf = { nav.navigate(Routes.batch(pickPdf = true)) },
                onMembers = { nav.navigate(Routes.FEED) },
                onDuplicates = { nav.navigate(Routes.DUPLICATES) },
            )
        }
        composable(
            Routes.BATCH,
            arguments = listOf(navArgument("pickPdf") { type = NavType.BoolType; defaultValue = false }),
        ) { entry ->
            BatchImportScreen(
                container = container,
                pickPdfOnStart = entry.arguments?.getBoolean("pickPdf") ?: false,
                onBack = { nav.popBackStack() },
                onOpenRecipe = { nav.navigate(Routes.detail(it)) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onBrowser = { nav.navigate(Routes.browser()) },
            )
        }
        composable(Routes.PLAN) {
            PlanScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onOpenRecipe = { nav.navigate(Routes.detail(it)) },
                onShoppingList = { nav.navigate(Routes.SHOPPING) },
            )
        }
        composable(
            Routes.BROWSER,
            arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "https://www.chefkoch.de/" }),
        ) { entry ->
            BrowserImportScreen(
                container = container,
                startUrl = entry.arguments?.getString("url") ?: "https://www.chefkoch.de/",
                onBack = { nav.popBackStack() },
                onImportStarted = {
                    nav.navigate(Routes.batch()) { popUpTo(Routes.HOME) }
                },
            )
        }
        composable(Routes.SHOPPING) {
            ShoppingListScreen(container = container, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            RecipeDetailScreen(
                container = container,
                recipeId = id,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.edit(id)) },
                onShowUpdate = { nav.navigate("update/$id") },
                onCook = { servings -> nav.navigate(Routes.cook(id, servings)) },
            )
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            EditRecipeScreen(
                container = container,
                recipeId = id.takeIf { it != Routes.NEW },
                onDone = { savedId ->
                    if (id == Routes.NEW) {
                        // Nach dem Anlegen direkt zum Rezept, Import-Bildschirme überspringen
                        nav.navigate(Routes.detail(savedId)) {
                            popUpTo(Routes.HOME)
                        }
                    } else {
                        nav.popBackStack()
                    }
                },
                onCancel = { nav.popBackStack() },
                onManageCategories = { nav.navigate(Routes.CATEGORIES) },
            )
        }
        composable(
            Routes.COOK,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("servings") { type = NavType.IntType },
            ),
        ) { entry ->
            CookModeScreen(
                container = container,
                recipeId = entry.arguments?.getString("id").orEmpty(),
                initialServings = entry.arguments?.getInt("servings") ?: 0,
                onBack = { nav.popBackStack() },
            )
        }
        composable(
            Routes.IMPORT_URL,
            arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            ImportUrlScreen(
                container = container,
                initialUrl = entry.arguments?.getString("url").orEmpty(),
                onBack = { nav.popBackStack() },
                onImported = { nav.navigate(Routes.newFromDraft()) },
            )
        }
        composable(Routes.SCAN) {
            ScanScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onScanned = { nav.navigate(Routes.newFromDraft()) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.CATEGORIES) {
            CategoriesScreen(container = container, onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onImportPdfs = { nav.navigate(Routes.batch(pickPdf = true)) },
                onImportBrowser = { nav.navigate(Routes.browser()) },
                onManageCategories = { nav.navigate(Routes.CATEGORIES) },
                onManageSources = { nav.navigate(Routes.SOURCES) },
                onSharing = { nav.navigate(Routes.SHARING) },
                onDuplicates = { nav.navigate(Routes.DUPLICATES) },
            )
        }
        composable(Routes.SHARING) {
            SharingScreen(container = container, onBack = { nav.popBackStack() }, onMembers = { nav.navigate(Routes.MEMBERS) })
        }
        composable(Routes.FEED) {
            SharedFeedScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onMembers = { nav.navigate(Routes.MEMBERS) },
                onOpen = { remoteId, owner -> nav.navigate(Routes.shared(remoteId, owner)) },
            )
        }
        composable(Routes.MEMBERS) {
            MembersScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onOpenMember = { id, name -> nav.navigate(Routes.member(id, name)) },
            )
        }
        composable(
            Routes.MEMBER,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("name") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val name = entry.arguments?.getString("name").orEmpty()
            MemberRecipesScreen(
                container = container,
                memberId = entry.arguments?.getString("id").orEmpty(),
                memberName = name,
                onBack = { nav.popBackStack() },
                onOpen = { remoteId -> nav.navigate(Routes.shared(remoteId, name)) },
            )
        }
        composable(
            Routes.SHARED,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("owner") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            SharedRecipeScreen(
                container = container,
                remoteId = entry.arguments?.getString("id").orEmpty(),
                ownerName = entry.arguments?.getString("owner").orEmpty(),
                onBack = { nav.popBackStack() },
                onOpenLocal = { nav.navigate(Routes.detail(it)) },
            )
        }
        composable(Routes.UPDATE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            RecipeUpdateScreen(
                container = container,
                recipeId = entry.arguments?.getString("id").orEmpty(),
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.DUPLICATES) {
            DuplicatesScreen(container = container, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.detail(it)) })
        }
        composable(Routes.SOURCES) {
            SourcesScreen(container = container, onBack = { nav.popBackStack() })
        }
    }
}
