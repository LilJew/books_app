package com.audiobooks.app.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.audiobooks.app.ui.theme.AudiobooksTheme
import java.io.File

class TextReaderActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_BOOK_ID = "book_id"
        private const val EXTRA_BOOK_TITLE = "book_title"

        fun newIntent(context: Context, bookId: Long, bookTitle: String): Intent =
            Intent(context, TextReaderActivity::class.java).apply {
                putExtra(EXTRA_BOOK_ID, bookId)
                putExtra(EXTRA_BOOK_TITLE, bookTitle)
            }
    }

    private lateinit var viewModel: TextReaderViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1L)
        val bookTitle = intent.getStringExtra(EXTRA_BOOK_TITLE) ?: "Текст"
        if (bookId <= 0) {
            finish()
            return
        }

        viewModel = ViewModelProvider(this)[TextReaderViewModel::class.java]

        setContent {
            val themeMode = remember {
                getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getString("theme_mode", "system") ?: "system"
            }
            val darkTheme = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            AudiobooksTheme(darkTheme = darkTheme) {
                TextReaderScreen(
                    bookId = bookId,
                    title = bookTitle,
                    viewModel = viewModel,
                    onBack = { finish() },
                )
            }
        }
    }

    fun openExternalReader(file: File) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val ext = file.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        val mime = when (ext) {
            "fb2" -> "application/x-fictionbook+xml"
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, "Открыть в читалке")
        try {
            startActivity(chooser)
        } catch (_: Exception) {
            // fallback: открыть ссылку на скачивание
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextReaderScreen(
    bookId: Long,
    title: String,
    viewModel: TextReaderViewModel,
    onBack: () -> Unit,
) {
    val text by viewModel.text.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val showDownload by viewModel.showDownload.collectAsState()
    val externalFile by viewModel.externalOpenFile.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(bookId) {
        viewModel.load(bookId)
    }

    LaunchedEffect(externalFile) {
        val f = externalFile
        if (f != null && context is TextReaderActivity) {
            context.openExternalReader(f)
            viewModel.clearExternalOpenRequest()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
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
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when {
                loading && text.isNullOrBlank() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Загрузка…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                text.isNullOrBlank() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            error ?: "Текст недоступен",
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (showDownload) {
                            OutlinedButton(
                                onClick = {
                                    val url = viewModel.getDownloadUrl(bookId)
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Text("Скачать / открыть в приложении")
                            }
                        }
                    }
                }

                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                ) {
                    if (!error.isNullOrBlank()) {
                        Text(
                            text = error!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    SelectionContainer {
                        Text(
                            text = text!!,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

