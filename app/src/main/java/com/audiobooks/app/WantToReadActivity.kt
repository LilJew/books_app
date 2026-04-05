package com.audiobooks.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobooks.app.catalog.CatalogUrlValidator
import com.audiobooks.app.BuildConfig
import coil.compose.AsyncImage
import com.audiobooks.app.ui.theme.AudiobooksTheme
import com.audiobooks.app.wanttoread.WantToReadEntry
import com.audiobooks.app.wanttoread.WantToReadRepository

class WantToReadActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WantToReadRepository.init(this)
        setContent {
            AudiobooksTheme(darkTheme = isSystemInDarkTheme()) {
                WantToReadScreen(
                    onBack = { finish() },
                    onBookClick = { bookId ->
                        startActivity(Intent(this, BookDetailActivity::class.java).putExtra(BookDetailActivity.EXTRA_BOOK_ID, bookId))
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WantToReadScreen(
    onBack: () -> Unit,
    onBookClick: (Long) -> Unit,
) {
    var list by remember { mutableStateOf(WantToReadRepository.getList()) }
    val context = LocalContext.current
    val catalogBaseUrl = remember(context) {
        val raw = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("catalog_url", BuildConfig.DEFAULT_CATALOG_URL)
            ?: BuildConfig.DEFAULT_CATALOG_URL
        val t = raw.trim().removeSuffix("/")
        if (t.isEmpty()) return@remember ""
        if (!CatalogUrlValidator.isValidCatalogBaseUrl(raw.trim())) return@remember ""
        t
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Хочу прочесть") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { paddingValues ->
        if (list.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.outline,
                    )
                    Text(
                        text = "Список пуст",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Добавляйте книги из каталога,\nнажимая «Добавить в хочу прочесть» на странице книги",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(list, key = { it.bookId }) { entry ->
                    WantToReadCard(
                        entry = entry,
                        catalogBaseUrl = catalogBaseUrl,
                        onClick = { onBookClick(entry.bookId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun WantToReadCard(
    entry: WantToReadEntry,
    catalogBaseUrl: String,
    onClick: () -> Unit,
) {
    val coverUrl = entry.coverUrl?.takeIf { it.isNotBlank() }
        ?: catalogBaseUrl.takeIf { it.isNotBlank() }?.let { "$it/api/books/${entry.bookId}/cover" }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(16.dp))
            Text(
                text = entry.title.ifEmpty { "Книга #${entry.bookId}" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
