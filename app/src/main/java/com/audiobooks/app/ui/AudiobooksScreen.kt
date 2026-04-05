package com.audiobooks.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import android.content.Intent
import androidx.activity.ComponentActivity
import com.audiobooks.app.BookDetailActivity
import com.audiobooks.app.MainActivity
import com.audiobooks.app.BuildConfig
import com.audiobooks.app.R
import com.audiobooks.app.catalog.CatalogBook
import com.audiobooks.app.catalog.CatalogCycle
import com.audiobooks.app.library.AudiobookTrack
import com.audiobooks.app.search.SearchHistoryRepository
import com.audiobooks.app.recent.RecentEntry
import com.audiobooks.app.player.PlaybackState
import com.audiobooks.app.player.PlayerViewModel

private val CardShape = RoundedCornerShape(16.dp)

private enum class Tab { OnDevice, Catalog }

private enum class CatalogView { All, Cycles }

private fun expandSearchAliases(rawQuery: String): Set<String> {
    val q = rawQuery.trim().lowercase()
    if (q.isBlank()) return emptySet()

    val out = linkedSetOf(q)
    // Custom aliases (so the Steve Jobs book is findable by user slang).
    if (q.contains("хуйс")) {
        out.add(q.replace("хуйс", "джобс"))
        out.add(q.replace("хуйс", "jobs"))
    }
    if (q.contains("стив")) out.add(q.replace("стив", "steve"))
    if (q.contains("джобс")) out.add(q.replace("джобс", "jobs"))

    // Also search by individual tokens.
    q.split(' ', '\t', '\n')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .forEach { token ->
            out.add(token)
            if (token == "хуйс") {
                out.add("джобс")
                out.add("jobs")
            }
            if (token == "стив") out.add("steve")
            if (token == "джобс") out.add("jobs")
        }

    return out
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun AudiobooksScreen(
    viewModel: PlayerViewModel,
    intentNavigationKey: Int = 0,
) {
    LaunchedEffect(Unit) { viewModel.loadLibrary() }
    val tracks by viewModel.tracks.collectAsState()
    val playbackState by viewModel.playbackState.observeAsState(PlaybackState())
    val catalogUrl by viewModel.catalogUrl.collectAsState()
    val catalogBooks by viewModel.catalogBooks.collectAsState()
    val catalogCycles by viewModel.catalogCycles.collectAsState()
    val catalogLoading by viewModel.catalogLoading.collectAsState()
    val catalogError by viewModel.catalogError.collectAsState()
    val recentList by viewModel.recentList.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var catalogSearchQuery by remember { mutableStateOf("") }
    var catalogView by remember { mutableStateOf(CatalogView.All) }
    var selectedTab by remember { mutableStateOf(Tab.OnDevice) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(isRefreshing, selectedTab, catalogLoading) {
        if (!isRefreshing) return@LaunchedEffect
        when (selectedTab) {
            Tab.OnDevice -> { delay(600); isRefreshing = false }
            Tab.Catalog -> if (!catalogLoading) isRefreshing = false
        }
    }
    val context = LocalContext.current
    var onDeviceSearchHistory by remember {
        mutableStateOf(SearchHistoryRepository.getOnDeviceHistory(context))
    }
    var catalogSearchHistory by remember {
        mutableStateOf(SearchHistoryRepository.getCatalogHistory(context))
    }

    var onDeviceSearchFocused by remember { mutableStateOf(false) }
    var catalogSearchFocused by remember { mutableStateOf(false) }
    var onDeviceDropdownForceClosed by remember { mutableStateOf(false) }
    var catalogDropdownForceClosed by remember { mutableStateOf(false) }

    val activityForIntent = LocalContext.current as? ComponentActivity
    LaunchedEffect(intentNavigationKey) {
        val act = activityForIntent ?: return@LaunchedEffect
        val q = act.intent?.getStringExtra(MainActivity.EXTRA_CATALOG_SEARCH) ?: return@LaunchedEffect
        if (q.isBlank()) return@LaunchedEffect
        catalogSearchQuery = q
        selectedTab = Tab.Catalog
        catalogView = CatalogView.All
        act.intent.removeExtra(MainActivity.EXTRA_CATALOG_SEARCH)
    }

    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let { msg ->
            val canRetry = playbackState.currentTrack != null
            val result = snackbarHostState.showSnackbar(
                msg,
                actionLabel = if (canRetry) "Повторить" else null,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && canRetry) viewModel.retryPlayback()
        }
    }
    val filteredTracks = remember(tracks, searchQuery) {
        val qs = expandSearchAliases(searchQuery)
        if (qs.isEmpty()) tracks
        else tracks.filter { track ->
            val title = track.title.lowercase()
            val artist = track.artist?.lowercase()
            qs.any { q -> title.contains(q) || (artist?.contains(q) == true) }
        }
    }
    val filteredCatalogBooks = remember(catalogBooks, catalogSearchQuery) {
        val qs = expandSearchAliases(catalogSearchQuery)
        if (qs.isEmpty()) catalogBooks
        else catalogBooks.filter { book ->
            val title = book.title.lowercase()
            val author = book.author.lowercase()
            val narrator = book.narrator?.trim()?.lowercase().orEmpty()
            qs.any { q ->
                title.contains(q) || author.contains(q) || narrator.contains(q)
            }
        }
    }
    val filteredCatalogCycles = remember(catalogCycles, catalogSearchQuery) {
        val qs = expandSearchAliases(catalogSearchQuery)
        if (qs.isEmpty()) catalogCycles
        else catalogCycles.mapNotNull { cycle ->
            val nameLower = cycle.name.lowercase()
            val nameMatch = qs.any { q -> nameLower.contains(q) }
            val books = cycle.books.filter { book ->
                val title = book.title.lowercase()
                val author = book.author.lowercase()
                val narrator = book.narrator?.trim()?.lowercase().orEmpty()
                qs.any { q -> title.contains(q) || author.contains(q) || narrator.contains(q) }
            }
            when {
                nameMatch -> cycle
                books.isNotEmpty() -> CatalogCycle(name = cycle.name, books = books)
                else -> null
            }
        }
    }

    val onDeviceSuggestions = remember(searchQuery, onDeviceSearchHistory, tracks) {
        val q = searchQuery.trim()
        if (q.isBlank()) return@remember emptyList()
        val qs = expandSearchAliases(searchQuery)
        val qLower = q.lowercase()

        val historyMatches = onDeviceSearchHistory.filter { h ->
            val hl = h.lowercase()
            qs.any { alias -> hl.contains(alias) } || hl.contains(qLower)
        }

        val contentMatches = tracks
            .filter { track ->
                val title = track.title.lowercase()
                val artist = track.artist?.lowercase()
                qs.any { alias -> title.contains(alias) || (artist?.contains(alias) == true) }
            }
            .map { it.title }
            .distinct()
            .take(5)

        val out = ArrayList<String>(8)
        for (item in historyMatches + contentMatches) {
            if (!out.contains(item)) out.add(item)
        }
        out.take(7)
    }

    val catalogSuggestions = remember(catalogSearchQuery, catalogSearchHistory, catalogBooks) {
        val q = catalogSearchQuery.trim()
        if (q.isBlank()) return@remember emptyList()
        val qs = expandSearchAliases(catalogSearchQuery)
        val qLower = q.lowercase()

        val historyMatches = catalogSearchHistory.filter { h ->
            val hl = h.lowercase()
            qs.any { alias -> hl.contains(alias) } || hl.contains(qLower)
        }

        val contentMatches = catalogBooks
            .filter { book ->
                val title = book.title.lowercase()
                val author = book.author.lowercase()
                val narrator = book.narrator?.trim()?.lowercase().orEmpty()
                qs.any { alias ->
                    title.contains(alias) || author.contains(alias) || narrator.contains(alias)
                }
            }
            .map { it.title }
            .distinct()
            .take(5)

        val out = ArrayList<String>(8)
        for (item in historyMatches + contentMatches) {
            if (!out.contains(item)) out.add(item)
        }
        out.take(7)
    }
    LaunchedEffect(selectedTab) {
        if (selectedTab == Tab.Catalog) viewModel.loadCatalog()
        if (selectedTab == Tab.OnDevice) viewModel.loadRecent()
    }
    if (showSettingsDialog) {
        SettingsDialog(
            currentUrl = catalogUrl,
            themeMode = viewModel.themeMode.collectAsState().value,
            wifiOnlyDownloads = viewModel.wifiOnlyDownloads.collectAsState().value,
            offlineOnlyPlayback = viewModel.offlineOnlyPlayback.collectAsState().value,
            autoResumeLastBook = viewModel.autoResumeLastBook.collectAsState().value,
            autoAdvanceChapters = viewModel.autoAdvanceChapters.collectAsState().value,
            onDismiss = { showSettingsDialog = false },
            onSaveUrl = { url ->
                if (viewModel.setCatalogUrl(url)) {
                    viewModel.loadCatalog()
                    showSettingsDialog = false
                    true
                } else {
                    false
                }
            },
            onThemeModeChange = { viewModel.setThemeMode(it) },
            onWifiOnlyDownloadsChange = { viewModel.setWifiOnlyDownloads(it) },
            onOfflineOnlyPlaybackChange = { viewModel.setOfflineOnlyPlayback(it) },
            onAutoResumeLastBookChange = { viewModel.setAutoResumeLastBook(it) },
            onAutoAdvanceChaptersChange = { viewModel.setAutoAdvanceChapters(it) },
            onClearListeningHistory = { viewModel.clearListeningHistory() },
        )
    }
    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    text = "Меню",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.List, contentDescription = null) },
                    label = { Text("Хочу прочесть") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        context.startActivity(Intent(context, com.audiobooks.app.WantToReadActivity::class.java))
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Download, contentDescription = null) },
                    label = { Text("Скачанное") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        context.startActivity(Intent(context, com.audiobooks.app.DownloadsActivity::class.java))
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                    label = { Text("История прослушивания") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        context.startActivity(
                            Intent(context, com.audiobooks.app.ListeningHistoryActivity::class.java),
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Настройки") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        showSettingsDialog = true
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                    label = { Text("О приложении") },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        showAboutDialog = true
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = "Меню",
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Библиотека",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedTab == Tab.OnDevice,
                onClick = { selectedTab = Tab.OnDevice },
                label = { Text("На устройстве") },
            )
            FilterChip(
                selected = selectedTab == Tab.Catalog,
                onClick = { selectedTab = Tab.Catalog },
                label = { Text("Каталог с сервера") },
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            val pullRefreshState = rememberPullRefreshState(
                refreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    if (selectedTab == Tab.OnDevice) viewModel.loadLibrary()
                    else viewModel.loadCatalog()
                },
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pullRefresh(pullRefreshState),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
        if (selectedTab == Tab.OnDevice) {
            if (recentList.isNotEmpty()) {
                Text(
                    text = "Недавно слушанные",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recentList, key = { "${it.type}:${it.id}" }) { entry ->
                        RecentEntryItem(
                            entry = entry,
                            onClick = {
                                when (entry.type) {
                                    RecentEntry.Type.LIBRARY -> {
                                        tracks.find { it.id == entry.id }?.let { viewModel.play(it) }
                                    }
                                    RecentEntry.Type.CATALOG -> {
                                        context.startActivity(
                                            Intent(context, BookDetailActivity::class.java)
                                                .putExtra(BookDetailActivity.EXTRA_BOOK_ID, entry.id)
                                        )
                                    }
                                }
                            },
                            onRemoveFromRecent = { viewModel.removeRecentEntry(entry) },
                        )
                    }
                }
            }
            if (tracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.outline,
                            )
                        }
                        Text(
                            text = "Пока пусто",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Добавьте аудиофайлы в папку Music\nили загрузите их на устройство",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            } else {
            if (tracks.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            onDeviceDropdownForceClosed = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { st ->
                                onDeviceSearchFocused = st.isFocused
                                if (st.isFocused) {
                                    onDeviceDropdownForceClosed = false
                                } else {
                                    val q = searchQuery.trim()
                                    if (q.isNotBlank()) {
                                        SearchHistoryRepository.addOnDeviceQuery(context, q)
                                        onDeviceSearchHistory = SearchHistoryRepository.getOnDeviceHistory(context)
                                    }
                                    onDeviceDropdownForceClosed = true
                                }
                            },
                        placeholder = { Text("Поиск по названию или автору") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = {
                                    searchQuery = ""
                                    onDeviceDropdownForceClosed = false
                                }) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = "Очистить",
                                        tint = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                            unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )

                    DropdownMenu(
                        expanded = onDeviceSearchFocused &&
                            searchQuery.isNotBlank() &&
                            onDeviceSuggestions.isNotEmpty() &&
                            !onDeviceDropdownForceClosed,
                        onDismissRequest = { onDeviceDropdownForceClosed = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        onDeviceSuggestions.forEach { suggestion ->
                            DropdownMenuItem(
                                text = { Text(suggestion) },
                                onClick = {
                                    searchQuery = suggestion
                                    SearchHistoryRepository.addOnDeviceQuery(context, suggestion)
                                    onDeviceSearchHistory = SearchHistoryRepository.getOnDeviceHistory(context)
                                    onDeviceDropdownForceClosed = true
                                },
                            )
                        }
                    }
                }

                if (searchQuery.isBlank() && onDeviceSearchHistory.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(onDeviceSearchHistory.take(6), key = { it }) { q ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    searchQuery = q
                                    SearchHistoryRepository.addOnDeviceQuery(context, q)
                                    onDeviceSearchHistory = SearchHistoryRepository.getOnDeviceHistory(context)
                                    onDeviceDropdownForceClosed = true
                                },
                                label = { Text(q) },
                            )
                        }
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (filteredTracks.isEmpty() && tracks.isNotEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Ничего не найдено",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(filteredTracks, key = { it.id }) { track ->
                    TrackItem(
                        track = track,
                        isPlaying = playbackState.currentTrack?.id == track.id,
                        currentPosition = if (playbackState.currentTrack?.id == track.id) playbackState.positionMs else null,
                        duration = if (playbackState.currentTrack?.id == track.id) playbackState.durationMs else null,
                        onClick = { viewModel.play(track) },
                    )
                }
                }
            }
        }
        } else {
            if (catalogUrl.isBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "Укажите адрес каталога",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Нажмите на иконку настроек выше и введите URL сайта каталога\n(например http://192.168.1.5:3000)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            } else {
                if (catalogBooks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        OutlinedTextField(
                            value = catalogSearchQuery,
                            onValueChange = {
                                catalogSearchQuery = it
                                catalogDropdownForceClosed = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st ->
                                    catalogSearchFocused = st.isFocused
                                    if (st.isFocused) {
                                        catalogDropdownForceClosed = false
                                    } else {
                                        val q = catalogSearchQuery.trim()
                                        if (q.isNotBlank()) {
                                            SearchHistoryRepository.addCatalogQuery(context, q)
                                            catalogSearchHistory =
                                                SearchHistoryRepository.getCatalogHistory(context)
                                        }
                                        catalogDropdownForceClosed = true
                                    }
                                },
                            placeholder = { Text("Поиск по названию или автору") },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            },
                            trailingIcon = {
                                if (catalogSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = {
                                        catalogSearchQuery = ""
                                        catalogDropdownForceClosed = false
                                    }) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "Очистить",
                                            tint = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                                unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                        )

                        DropdownMenu(
                            expanded = catalogSearchFocused &&
                                catalogSearchQuery.isNotBlank() &&
                                catalogSuggestions.isNotEmpty() &&
                                !catalogDropdownForceClosed,
                            onDismissRequest = { catalogDropdownForceClosed = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            catalogSuggestions.forEach { suggestion ->
                                DropdownMenuItem(
                                    text = { Text(suggestion) },
                                    onClick = {
                                        catalogSearchQuery = suggestion
                                        SearchHistoryRepository.addCatalogQuery(context, suggestion)
                                        catalogSearchHistory =
                                            SearchHistoryRepository.getCatalogHistory(context)
                                        catalogDropdownForceClosed = true
                                    },
                                )
                            }
                        }
                    }

                    if (catalogSearchQuery.isBlank() && catalogSearchHistory.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(catalogSearchHistory.take(6), key = { it }) { q ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        catalogSearchQuery = q
                                        SearchHistoryRepository.addCatalogQuery(context, q)
                                        catalogSearchHistory =
                                            SearchHistoryRepository.getCatalogHistory(context)
                                        catalogDropdownForceClosed = true
                                    },
                                    label = { Text(q) },
                                )
                            }
                        }
                    }
                }
                if (!catalogLoading && catalogError == null &&
                    (catalogBooks.isNotEmpty() || catalogCycles.isNotEmpty())
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = catalogView == CatalogView.All,
                            onClick = { catalogView = CatalogView.All },
                            label = { Text("Все книги") },
                        )
                        FilterChip(
                            selected = catalogView == CatalogView.Cycles,
                            onClick = { catalogView = CatalogView.Cycles },
                            label = { Text("Циклы") },
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        catalogLoading -> item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text("Загрузка…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        catalogError != null -> item {
                            Box(
                                Modifier.fillMaxWidth().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        catalogError!!,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        "Измените адрес в настройках (иконка выше).",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                        catalogView == CatalogView.Cycles -> when {
                            filteredCatalogCycles.isEmpty() -> item {
                                Box(
                                    Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (catalogCycles.isEmpty()) {
                                            "Нет циклов. В веб-каталоге: «Изменить книгу» → поля «Цикл» и «Порядок в цикле»."
                                        } else {
                                            "Ничего не найдено"
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            else -> {
                                for (cycle in filteredCatalogCycles) {
                                    item(key = "cycle_hdr_${cycle.name}") {
                                        Text(
                                            text = cycle.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                                        )
                                    }
                                    items(cycle.books, key = { it.id }) { book ->
                                        CatalogBookItem(
                                            book = book,
                                            onClick = {
                                                context.startActivity(
                                                    Intent(context, BookDetailActivity::class.java)
                                                        .putExtra(BookDetailActivity.EXTRA_BOOK_ID, book.id),
                                                )
                                            },
                                            onNarratorClick = { name ->
                                                catalogSearchQuery = name.trim()
                                                selectedTab = Tab.Catalog
                                                catalogView = CatalogView.All
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        filteredCatalogBooks.isEmpty() -> item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (catalogBooks.isEmpty()) "Нет книг в каталоге" else "Ничего не найдено",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> items(filteredCatalogBooks, key = { it.id }) { book ->
                            CatalogBookItem(
                                book = book,
                                onClick = {
                                    context.startActivity(
                                        Intent(context, BookDetailActivity::class.java)
                                            .putExtra(BookDetailActivity.EXTRA_BOOK_ID, book.id)
                                    )
                                },
                                onNarratorClick = { name ->
                                    catalogSearchQuery = name.trim()
                                    selectedTab = Tab.Catalog
                                    catalogView = CatalogView.All
                                },
                            )
                        }
                    }
            }
        }
        }
        }
                PullRefreshIndicator(
                    refreshing = isRefreshing,
                    state = pullRefreshState,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
        AnimatedVisibility(
            visible = playbackState.currentTrack != null,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
        ) {
            playbackState.let { state ->
                PlayerBar(
                    state = state,
                    onPlayPause = { viewModel.togglePlayPause() },
                    onSeek = { viewModel.seekTo(it) },
                    onRewind = { viewModel.rewind() },
                    onForward = { viewModel.forward() },
                    onSpeedClick = { viewModel.setSpeed(it) },
                    onPlayChapter = { viewModel.playPlaylistAt(it) },
                    onSleepTimerSelect = { viewModel.setSleepTimer(it) },
                    onSleepTimerExtend = { viewModel.extendSleepTimer(15) },
                    onClose = { viewModel.stopPlayback() },
                )
            }
        }
    }
        }
    }
}

@Composable
private fun TrackItem(
    track: AudiobookTrack,
    isPlaying: Boolean,
    currentPosition: Long?,
    duration: Long?,
    onClick: () -> Unit,
) {
    val progress = if (currentPosition != null && duration != null && duration > 0)
        (currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClick = onClick,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (track.artist != null) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(
                            text = formatDuration(track.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp),





                    )
                }
            }
            if (isPlaying && duration != null && duration > 0 && progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentEntryItem(
    entry: RecentEntry,
    onClick: () -> Unit,
    onRemoveFromRecent: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box(modifier = Modifier.width(160.dp)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    },
                ),
            shape = CardShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!entry.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = entry.coverUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            Icons.Default.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                entry.subtitle?.let { sub ->
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("Удалить из списка") },
                onClick = {
                    onRemoveFromRecent()
                    menuExpanded = false
                },
                leadingIcon = {
                    Icon(Icons.Default.Delete, contentDescription = null)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDialog(
    currentUrl: String,
    themeMode: String,
    wifiOnlyDownloads: Boolean,
    offlineOnlyPlayback: Boolean,
    autoResumeLastBook: Boolean,
    autoAdvanceChapters: Boolean,
    onClearListeningHistory: () -> Unit,
    onDismiss: () -> Unit,
    onSaveUrl: (String) -> Boolean,
    onThemeModeChange: (String) -> Unit,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    onOfflineOnlyPlaybackChange: (Boolean) -> Unit,
    onAutoResumeLastBookChange: (Boolean) -> Unit,
    onAutoAdvanceChaptersChange: (Boolean) -> Unit,
) {
    var url by remember(currentUrl) { mutableStateOf(currentUrl) }
    var urlFieldError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = "Тема",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    listOf(
                        "system" to "Системная",
                        "light" to "Светлая",
                        "dark" to "Тёмная",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = themeMode == value,
                            onClick = { onThemeModeChange(value) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Адрес каталога",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlFieldError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("http://192.168.1.5:3000") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    isError = urlFieldError != null,
                    supportingText = {
                        if (urlFieldError != null) {
                            Text(urlFieldError!!)
                        }
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Загрузки и офлайн",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Скачивать только по Wi‑Fi", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "На мобильной сети загрузка будет заблокирована",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = wifiOnlyDownloads,
                        onCheckedChange = onWifiOnlyDownloadsChange,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Офлайн‑режим", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Использовать только скачанные главы (без стриминга)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = offlineOnlyPlayback,
                        onCheckedChange = onOfflineOnlyPlaybackChange,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Автодействия",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "При запуске продолжать последнюю книгу",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Если есть сохранённая позиция слушания",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoResumeLastBook,
                        onCheckedChange = onAutoResumeLastBookChange,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "После завершения главы автоматически переходить к следующей",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(
                        checked = autoAdvanceChapters,
                        onCheckedChange = onAutoAdvanceChaptersChange,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "История прослушивания",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        onClearListeningHistory()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Очистить слушанное")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!onSaveUrl(url)) {
                        urlFieldError = "Укажите адрес с http:// или https:// и именем хоста (например http://192.168.1.5:3000)."
                    }
                },
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@Composable
private fun AboutDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val appIcon = remember {
        BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)?.asImageBitmap()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("О приложении") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    appIcon?.let { icon ->
                        Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Аудиокниги",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Версия: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "Каталог по умолчанию:\n${BuildConfig.DEFAULT_CATALOG_URL}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}

@Composable
private fun CatalogBookItem(
    book: CatalogBook,
    onClick: () -> Unit,
    onNarratorClick: (String) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                if (!book.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                book.narrator?.trim()?.takeIf { it.isNotEmpty() }?.let { narrator ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Чтец: ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = narrator,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNarratorClick(narrator) },
                        )
                    }
                }
                if (!book.cycleName.isNullOrBlank()) {
                    Text(
                        text = buildString {
                            append(book.cycleName)
                            book.cycleOrder?.let { append(" · № ").append(it) }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                book.durationSeconds?.let { sec ->
                    Text(
                        text = formatDuration(sec * 1000),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun DurationBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

