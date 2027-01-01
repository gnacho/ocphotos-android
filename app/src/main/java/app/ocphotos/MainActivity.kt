package app.ocphotos

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.ui.RequestLocalNetworkPermission
import app.ocphotos.ui.SessionGate
import app.ocphotos.ui.sessionGate
import app.ocphotos.ui.albums.AlbumsScreen
import app.ocphotos.ui.albums.AlbumsViewModel
import app.ocphotos.ui.components.AssetGridScreen
import app.ocphotos.ui.components.LocalRepository
import app.ocphotos.ui.components.SignOutDialog
import app.ocphotos.ui.duplicates.DuplicatesScreen
import app.ocphotos.ui.duplicates.DuplicatesViewModel
import app.ocphotos.ui.explore.ExploreScreen
import app.ocphotos.ui.explore.ExploreViewModel
import app.ocphotos.ui.folders.FoldersScreen
import app.ocphotos.ui.folders.FoldersViewModel
import app.ocphotos.ui.list.FlowAssetsViewModel
import app.ocphotos.ui.list.LoadAssetsViewModel
import app.ocphotos.ui.login.LoginScreen
import app.ocphotos.ui.login.LoginViewModel
import app.ocphotos.ui.map.MapScreen
import app.ocphotos.ui.map.MapViewModel
import app.ocphotos.ui.memories.MemoriesScreen
import app.ocphotos.ui.memories.MemoriesViewModel
import app.ocphotos.ui.settings.SettingsScreen
import app.ocphotos.ui.settings.SettingsViewModel
import app.ocphotos.ui.summary.SummaryScreen
import app.ocphotos.ui.summary.SummaryTile
import app.ocphotos.ui.summary.SummaryViewModel
import app.ocphotos.ui.tags.TagsScreen
import app.ocphotos.ui.tags.TagsViewModel
import app.ocphotos.ui.theme.OcphotosTheme
import app.ocphotos.ui.timeline.TimelineScreen
import app.ocphotos.ui.timeline.TimelineViewModel
import app.ocphotos.ui.viewer.ViewerScreen
import app.ocphotos.ui.viewer.ViewerSets
import app.ocphotos.ui.viewer.viewerRoute
import app.ocphotos.ui.viewer.ViewerViewModel
import app.ocphotos.update.InstallPermissionDialog
import app.ocphotos.update.UpdateDialog
import app.ocphotos.update.UpdateMessage
import app.ocphotos.update.UpdateViewModel
import kotlinx.coroutines.launch
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.ocphotos.R

private data class Section(val route: String, @StringRes val labelRes: Int, val icon: ImageVector)
private data class SectionGroup(@StringRes val headerRes: Int, val items: List<Section>)

private val sectionGroups = listOf(
    SectionGroup(R.string.section_library, listOf(
        Section("timeline", R.string.nav_photos, Icons.Filled.PhotoLibrary),
        Section("favorites", R.string.nav_favorites, Icons.Filled.Favorite),
        Section("archive", R.string.nav_archive, Icons.Filled.Archive),
    )),
    SectionGroup(R.string.section_organize, listOf(
        Section("tags", R.string.nav_tags, Icons.Filled.Sell),
        Section("albums", R.string.nav_albums, Icons.Filled.PhotoAlbum),
        Section("folders", R.string.nav_folders, Icons.Filled.Folder),
        Section("duplicates", R.string.nav_duplicates, Icons.Filled.ContentCopy),
    )),
    SectionGroup(R.string.section_discover, listOf(
        Section("memories", R.string.nav_memories, Icons.Filled.CalendarMonth),
        Section("explore", R.string.nav_explore, Icons.Filled.Search),
        Section("map", R.string.nav_map, Icons.Filled.Map),
    )),
)

private val sections = sectionGroups.flatMap { it.items }

/** Start destination: back from any section lands here, back from here leaves the app (#100). */
internal const val HOME_ROUTE = "summary"

/** Every drawer section plus Settings, Photos first, as tiles on the Summary. */
internal val summaryTiles: List<SummaryTile> =
    sections.map { SummaryTile(it.route, it.labelRes, it.icon) } +
        SummaryTile("settings", R.string.nav_settings, Icons.Filled.Settings)

internal val drawerRoutes: List<String> = sections.map { it.route }

/** Drawer width: at most 80% of the screen, and never wider than the Material maximum. */
internal const val DRAWER_MAX_WIDTH_DP = 360f
internal const val DRAWER_WIDTH_FRACTION = 0.8f

internal fun drawerWidthDp(screenWidthDp: Float): Float =
    minOf(screenWidthDp * DRAWER_WIDTH_FRACTION, DRAWER_MAX_WIDTH_DP)

@StringRes
internal fun titleFor(route: String?): Int = when {
    route == null -> R.string.app_name
    route == HOME_ROUTE -> R.string.nav_summary
    route.startsWith("viewer") -> R.string.app_name
    route.startsWith("tag/") -> R.string.title_tag
    route.startsWith("album/") -> R.string.title_album
    route == "settings" -> R.string.nav_settings
    else -> sections.firstOrNull { it.route == route }?.labelRes ?: R.string.app_name
}

/**
 * Sections sit one level above the Summary: going to one replaces whatever section
 * was open, so back always returns to the Summary and back from there leaves the app.
 */
internal fun NavHostController.navigateToSection(route: String) {
    navigate(route) {
        popUpTo(HOME_ROUTE) { inclusive = false }
        launchSingleTop = true
    }
}

class MainActivity : ComponentActivity() {

    private val repository get() = (application as PhotosApplication).container.repository
    private val settingsStore get() = (application as PhotosApplication).container.settingsStore
    private val mediaStore get() = (application as PhotosApplication).container.mediaStoreSource

    private val loginViewModel: LoginViewModel by viewModels {
        LoginViewModel.factory(repository)
    }
    private val settingsViewModel: SettingsViewModel by viewModels {
        SettingsViewModel.factory(settingsStore, repository, mediaStore)
    }
    private val updateViewModel: UpdateViewModel by viewModels {
        val container = (application as PhotosApplication).container
        UpdateViewModel.factory(
            container.updateRepository,
            container.updateInstaller,
            BuildConfig.VERSION_CODE.toLong(),
            container.updateChannels,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RequestLocalNetworkPermission()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val darkTheme = when (settings.theme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // Edge-to-edge (targetSdk 35+): the app background sits under the
            // system bars, so their icons must follow the effective theme.
            LaunchedEffect(darkTheme) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            OcphotosTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(LocalRepository provides repository) {
                    val gate by remember { sessionGate(repository.session) }
                        .collectAsStateWithLifecycle(initialValue = SessionGate.Loading)
                    when (gate) {
                        // Blank themed surface until the stored session is read, so the
                        // sign-in form never flashes on a cold start (#92).
                        SessionGate.Loading -> Surface(Modifier.fillMaxSize()) {}
                        SessionGate.SignedOut -> {
                            val state by loginViewModel.state.collectAsStateWithLifecycle()
                            LoginScreen(
                                state = state,
                                onServerUrlChange = loginViewModel::onServerUrlChange,
                                onUsernameChange = loginViewModel::onUsernameChange,
                                onTokenChange = loginViewModel::onTokenChange,
                                onLogin = loginViewModel::login,
                            )
                        }
                        is SessionGate.SignedIn -> AppNavHost()
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AppNavHost() {
        val navController = rememberNavController()
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val backStack by navController.currentBackStackEntryAsState()
        val currentRoute = backStack?.destination?.route
        val isViewer = currentRoute?.startsWith("viewer") == true
        var confirmSignOut by remember { mutableStateOf(false) }
        val updateState by updateViewModel.state.collectAsStateWithLifecycle()

        // Announce a newer release on start (at most once a day) and report what an
        // on-demand check found.
        LaunchedEffect(Unit) { updateViewModel.checkOnStart() }
        LaunchedEffect(updateState.message) {
            val message = updateState.message ?: return@LaunchedEffect
            val text = when (message) {
                UpdateMessage.UpToDate -> getString(R.string.update_up_to_date)
                is UpdateMessage.RateLimited -> getString(R.string.update_rate_limited)
                UpdateMessage.CheckFailed -> getString(R.string.update_check_failed)
                UpdateMessage.DownloadFailed -> getString(R.string.update_download_failed)
            }
            Toast.makeText(this@MainActivity, text, Toast.LENGTH_LONG).show()
            updateViewModel.messageShown()
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            // The drawer's horizontal drag would steal pinch and pan from the map, so on
            // the map it only opens from the menu button (it can still be swiped closed).
            gesturesEnabled = !isViewer && (currentRoute != "map" || drawerState.isOpen),
            drawerContent = {
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                ModalDrawerSheet(modifier = Modifier.width(drawerWidthDp(screenWidthDp.toFloat()).dp)) {
                    // The sheet does not scroll on its own: with ten sections plus
                    // Settings and Sign out the list is taller than a phone and
                    // stopped at Explore, leaving the last two rows unreachable (#69).
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(16.dp),
                        )
                        HorizontalDivider()
                        NavigationDrawerItem(
                            label = { Text(stringResource(R.string.nav_summary)) },
                            icon = { Icon(Icons.Filled.Dashboard, contentDescription = null) },
                            selected = currentRoute == HOME_ROUTE,
                            onClick = {
                                scope.launch {
                                    navController.navigateToSection(HOME_ROUTE)
                                    drawerState.close()
                                }
                            },
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
                        )
                        sectionGroups.forEach { group ->
                            Text(
                                stringResource(group.headerRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 28.dp, top = 12.dp, bottom = 4.dp),
                            )
                            group.items.forEach { section ->
                                NavigationDrawerItem(
                                    label = { Text(stringResource(section.labelRes)) },
                                    icon = { Icon(section.icon, contentDescription = null) },
                                    selected = currentRoute == section.route,
                                    onClick = {
                                        scope.launch {
                                            navController.navigateToSection(section.route)
                                            drawerState.close()
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                        NavigationDrawerItem(
                            label = { Text(stringResource(R.string.nav_settings)) },
                            icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                            selected = currentRoute == "settings",
                            onClick = {
                                scope.launch {
                                    navController.navigateToSection("settings")
                                    drawerState.close()
                                }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        HorizontalDivider()
                        NavigationDrawerItem(
                            label = { Text(stringResource(R.string.nav_sign_out)) },
                            icon = { Icon(Icons.Filled.Logout, contentDescription = null) },
                            selected = false,
                            onClick = {
                                confirmSignOut = true
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            },
        ) {
            Scaffold(
                topBar = {
                    if (!isViewer) {
                        TopAppBar(
                            title = { Text(stringResource(titleFor(currentRoute))) },
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.cd_menu))
                                }
                            },
                        )
                    }
                },
            ) { padding ->
                val contentPadding = if (isViewer) PaddingValues(0.dp) else padding
                NavHost(
                    navController = navController,
                    startDestination = HOME_ROUTE,
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                ) {
                    composable(HOME_ROUTE) {
                        val vm: SummaryViewModel = viewModel(factory = SummaryViewModel.factory(repository))
                        val state by vm.state.collectAsStateWithLifecycle()
                        SummaryScreen(
                            state = state,
                            tiles = summaryTiles,
                            onOpenSection = { navController.navigateToSection(it) },
                            onOpenAsset = { navController.navigate("viewer/$it") },
                            onRetry = vm::load,
                        )
                    }
                    composable("timeline") {
                        val vm: TimelineViewModel = viewModel(factory = TimelineViewModel.factory(repository))
                        val sections by vm.sections.collectAsStateWithLifecycle()
                        val syncing by vm.syncing.collectAsStateWithLifecycle()
                        val syncError by vm.syncError.collectAsStateWithLifecycle()
                        val sessionExpired by vm.sessionExpired.collectAsStateWithLifecycle()
                        TimelineScreen(
                            sections = sections,
                            syncing = syncing,
                            syncError = syncError,
                            onOpen = { navController.navigate("viewer/$it") },
                            onToggleFavorite = vm::toggleFavorite,
                            onSync = vm::sync,
                            onRescan = vm::rescan,
                            sessionExpired = sessionExpired,
                            onSignIn = {
                                scope.launch {
                                    repository.logout()
                                    loginViewModel.reset()
                                }
                            },
                        )
                    }
                    composable("memories") {
                        val vm: MemoriesViewModel = viewModel(factory = MemoriesViewModel.factory(repository))
                        MemoriesScreen(vm) { id, set -> navController.navigate(viewerRoute(id, set)) }
                    }
                    composable("explore") {
                        val vm: ExploreViewModel = viewModel(factory = ExploreViewModel.factory(repository))
                        ExploreScreen(vm) { id, set -> navController.navigate(viewerRoute(id, set)) }
                    }
                    composable("map") {
                        val vm: MapViewModel = viewModel(factory = MapViewModel.factory(repository))
                        MapScreen(vm) { id, set -> navController.navigate(viewerRoute(id, set)) }
                    }
                    composable("favorites") {
                        val vm: FlowAssetsViewModel = viewModel(
                            factory = viewModelFactory { initializer { FlowAssetsViewModel(repository.favorites) } },
                        )
                        val assets by vm.assets.collectAsStateWithLifecycle()
                        AssetGridScreen(
                            assets = assets,
                            loading = false,
                            error = null,
                            emptyLabel = R.string.empty_favorites,
                            onOpen = { navController.navigate(viewerRoute(it, assets)) },
                        )
                    }
                    composable("archive") {
                        val vm: FlowAssetsViewModel = viewModel(
                            factory = viewModelFactory { initializer { FlowAssetsViewModel(repository.archived) } },
                        )
                        val assets by vm.assets.collectAsStateWithLifecycle()
                        AssetGridScreen(
                            assets = assets,
                            loading = false,
                            error = null,
                            emptyLabel = R.string.empty_archive,
                            onOpen = { navController.navigate(viewerRoute(it, assets)) },
                        )
                    }
                    composable("tags") {
                        val vm: TagsViewModel = viewModel(factory = TagsViewModel.factory(repository))
                        val tags by vm.tags.collectAsStateWithLifecycle()
                        val loading by vm.loading.collectAsStateWithLifecycle()
                        val error by vm.error.collectAsStateWithLifecycle()
                        TagsScreen(tags, loading, error) { navController.navigate("tag/$it") }
                    }
                    composable(
                        "tag/{tag}",
                        arguments = listOf(navArgument("tag") { type = NavType.StringType }),
                    ) { entry ->
                        val tag = entry.arguments?.getString("tag") ?: ""
                        val vm: LoadAssetsViewModel = viewModel(
                            key = "tag-$tag",
                            factory = viewModelFactory { initializer { LoadAssetsViewModel { repository.tagAssets(tag) } } },
                        )
                        val assets by vm.assets.collectAsStateWithLifecycle()
                        val loading by vm.loading.collectAsStateWithLifecycle()
                        val error by vm.error.collectAsStateWithLifecycle()
                        AssetGridScreen(
                            assets = assets,
                            loading = loading,
                            error = error,
                            emptyLabel = R.string.empty_tag_photos,
                            onOpen = { navController.navigate(viewerRoute(it, assets)) },
                            onRetry = vm::reload,
                        )
                    }
                    composable("albums") {
                        val vm: AlbumsViewModel = viewModel(factory = AlbumsViewModel.factory(repository))
                        val albums by vm.albums.collectAsStateWithLifecycle()
                        AlbumsScreen(
                            albums = albums,
                            onOpen = { navController.navigate("album/$it") },
                            onCreate = vm::create,
                            onRename = vm::rename,
                            onDelete = vm::delete,
                        )
                    }
                    composable(
                        "album/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: 0L
                        val vm: LoadAssetsViewModel = viewModel(
                            key = "album-$id",
                            factory = viewModelFactory { initializer { LoadAssetsViewModel { repository.albumAssets(id) } } },
                        )
                        val assets by vm.assets.collectAsStateWithLifecycle()
                        val loading by vm.loading.collectAsStateWithLifecycle()
                        val error by vm.error.collectAsStateWithLifecycle()
                        AssetGridScreen(
                            assets = assets,
                            loading = loading,
                            error = error,
                            emptyLabel = R.string.empty_album,
                            onOpen = { navController.navigate(viewerRoute(it, assets)) },
                            onRetry = vm::reload,
                        )
                    }
                    composable("folders") {
                        val vm: FoldersViewModel = viewModel(factory = FoldersViewModel.factory(repository))
                        val folders by vm.folders.collectAsStateWithLifecycle()
                        val assets by vm.assets.collectAsStateWithLifecycle()
                        val loading by vm.loading.collectAsStateWithLifecycle()
                        val error by vm.error.collectAsStateWithLifecycle()
                        val stack by vm.pathStack.collectAsStateWithLifecycle()
                        FoldersScreen(
                            folders = folders,
                            assets = assets,
                            loading = loading,
                            error = error,
                            canGoUp = stack.size > 1,
                            onOpenFolder = vm::openFolder,
                            onUp = vm::up,
                            onOpenAsset = { navController.navigate(viewerRoute(it, assets)) },
                        )
                    }
                    composable("duplicates") {
                        val vm: DuplicatesViewModel = viewModel(factory = DuplicatesViewModel.factory(repository))
                        DuplicatesScreen(vm) { id, set -> navController.navigate(viewerRoute(id, set)) }
                    }
                    composable("settings") {
                        val settings by settingsViewModel.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
                        val folders by settingsViewModel.folders.collectAsStateWithLifecycle()
                        val backupFolders by settingsViewModel.backupFolders.collectAsStateWithLifecycle()
                        SettingsScreen(
                            settings = settings,
                            onTheme = settingsViewModel::setTheme,
                            onInterval = settingsViewModel::setSyncInterval,
                            onLogout = {
                                scope.launch {
                                    repository.logout()
                                    loginViewModel.reset()
                                }
                            },
                            onRebuildLibrary = { scope.launch { runCatching { repository.resetLocalMirror() } } },
                            updateState = updateState,
                            onCheckUpdates = updateViewModel::checkNow,
                            onShowUpdate = updateViewModel::showAnnouncement,
                            onUpdateChannel = updateViewModel::setChannel,
                            folders = folders,
                            onAddRoot = settingsViewModel::addRoot,
                            onRemoveRoot = settingsViewModel::removeRoot,
                            onAddIgnored = settingsViewModel::addIgnored,
                            onRemoveIgnored = settingsViewModel::removeIgnored,
                            onSaveFolders = settingsViewModel::save,
                            onUseServerFolders = settingsViewModel::useServerDefault,
                            onRetryFolders = settingsViewModel::loadFolders,
                            onOpenBrowse = settingsViewModel::openBrowse,
                            onBrowseInto = settingsViewModel::browseInto,
                            onBrowseUp = settingsViewModel::browseUp,
                            onCloseBrowse = settingsViewModel::closeBrowse,
                            onCameraBackupEnabled = settingsViewModel::setCameraBackupEnabled,
                            onCameraBackupWifiOnly = settingsViewModel::setCameraBackupWifiOnly,
                            onCameraBackupChargingOnly = settingsViewModel::setCameraBackupChargingOnly,
                            onCameraBackupIncludeExisting = settingsViewModel::setCameraBackupIncludeExisting,
                            backupFolders = backupFolders,
                            onAddBackupRule = settingsViewModel::addBackupRule,
                            onRemoveBackupRule = settingsViewModel::removeBackupRule,
                            onChangeBackupRuleDestination = settingsViewModel::changeBackupRuleDestination,
                            onLoadBackupFolders = settingsViewModel::loadBackupFolders,
                            onOpenBackupDestination = settingsViewModel::openBackupDestinationBrowse,
                        )
                    }
                    composable(
                        "viewer/{id}?set={set}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.LongType },
                            navArgument("set") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: 0L
                        val setKey = entry.arguments?.getString("set")
                        val vm: ViewerViewModel = viewModel(
                            key = "viewer-$id-${setKey.orEmpty()}",
                            factory = ViewerViewModel.factory(repository, id, ViewerSets.get(setKey)),
                        )
                        ViewerScreen(viewModel = vm, onClose = { navController.popBackStack() })
                    }
                }
            }
        }

        if (confirmSignOut) {
            SignOutDialog(
                onConfirm = {
                    confirmSignOut = false
                    scope.launch {
                        repository.logout()
                        loginViewModel.reset()
                    }
                },
                onDismiss = { confirmSignOut = false },
            )
        }

        if (updateState.update != null && !updateState.announced) {
            UpdateDialog(
                state = updateState,
                onDownload = updateViewModel::download,
                onInstall = updateViewModel::install,
                onOpenRelease = { url ->
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, url.toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onLater = updateViewModel::dismissAnnouncement,
                onSkip = updateViewModel::skip,
                onCancelDownload = updateViewModel::cancelDownload,
            )
        }
        if (updateState.needsInstallPermission) {
            InstallPermissionDialog(
                onAllow = updateViewModel::openInstallSettings,
                onDismiss = updateViewModel::installPermissionHandled,
            )
        }
    }
}
