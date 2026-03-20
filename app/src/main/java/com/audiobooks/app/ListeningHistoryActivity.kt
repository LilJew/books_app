package com.audiobooks.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobooks.app.history.ListeningDayStat
import com.audiobooks.app.history.ListeningHistoryRepository
import com.audiobooks.app.ui.theme.AudiobooksTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class ListeningHistoryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AudiobooksTheme(darkTheme = isSystemInDarkTheme()) {
                ListeningHistoryScreen(
                    onBack = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListeningHistoryScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }

    var allDays by remember { mutableStateOf<List<ListeningDayStat>>(emptyList()) }

    var goalMinutes by rememberSaveable {
        mutableStateOf(ListeningHistoryRepository.getGoalMinutes(context))
    }

    LaunchedEffect(Unit) {
        // Load the whole range we need for streak computation.
        allDays = ListeningHistoryRepository.getLastDays(context, 90)
    }

    LaunchedEffect(goalMinutes) {
        ListeningHistoryRepository.setGoalMinutes(context, goalMinutes)
    }

    val goalMs = goalMinutes * 60_000L
    val daysMap = remember(allDays) { allDays.associate { it.date.toEpochDay() to it.millis } }

    val streakDays = remember(daysMap, goalMs, today) {
        var streak = 0
        val maxLookback = 90
        for (i in 0 until maxLookback) {
            val date = today.minusDays(i.toLong())
            val ms = daysMap[date.toEpochDay()] ?: 0L
            if (ms >= goalMs) streak++ else break
        }
        streak
    }

    val achievedToday = (daysMap[today.toEpochDay()] ?: 0L) >= goalMs

    val chartDays = 14
    val chartSeries = remember(daysMap, today) {
        val start = today.minusDays((chartDays - 1).toLong())
        (0 until chartDays).map { idx ->
            val date = start.plusDays(idx.toLong())
            val ms = daysMap[date.toEpochDay()] ?: 0L
            date to ms
        }
    }

    val maxChartValue = max(
        (chartSeries.maxOfOrNull { it.second } ?: 0L),
        goalMs,
    ).coerceAtLeast(1L)

    val last30Start = today.minusDays(29)
    val last30Days = remember(allDays, last30Start) {
        allDays
            .filter { it.date >= last30Start }
            .sortedByDescending { it.date }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("История прослушивания") },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            if (allDays.isEmpty()) {
                Text(
                    modifier = Modifier.align(Alignment.Center),
                    text = "Пока нет данных.\nПослушайте немного аудиокниг 🙂",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Goal selector
                            Text(
                                text = "Цель на день: ${goalMinutes} мин",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val options = listOf(15, 30, 45, 60, 90)
                                options.forEach { m ->
                                    FilterChip(
                                        selected = goalMinutes == m,
                                        onClick = { goalMinutes = m },
                                        label = { Text("${m} мин") },
                                    )
                                }
                            }

                            // Streak
                            Text(
                                text = "Серия: $streakDays дн.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (achievedToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            // Chart
                            DailyHistoryChart(
                                series = chartSeries,
                                maxValue = maxChartValue,
                                goalMs = goalMs,
                            )
                        }
                    }

                    items(last30Days) { item ->
                        ListeningDayCard(
                            stat = item,
                            goalMs = goalMs,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningDayCard(
    stat: ListeningDayStat,
    goalMs: Long,
) {
    val formatter = remember { DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()) }
    val label = stat.date.format(formatter)
    val reached = stat.millis >= goalMs
    val progress = if (goalMs > 0) (stat.millis.toFloat() / goalMs.toFloat()).coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (reached) "${formatDurationShort(stat.millis)} (цель)" else formatDurationShort(stat.millis),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .align(Alignment.CenterStart)
                        .background(MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(6.dp)
                        .align(Alignment.CenterStart)
                        .background(
                            if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ),
                )
            }
        }
    }
}

@Composable
private fun DailyHistoryChart(
    series: List<Pair<LocalDate, Long>>,
    maxValue: Long,
    goalMs: Long,
) {
    val density = LocalDensity.current
    val barCount = series.size.coerceAtLeast(1)
    val goalRatio = if (maxValue > 0) goalMs.toFloat() / maxValue.toFloat() else 0f

    val reachedColor = MaterialTheme.colorScheme.primary
    val notReachedColor = MaterialTheme.colorScheme.primaryContainer
    val goalLineColor = reachedColor.copy(alpha = 0.6f)

    val formatter = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    val leftLabel = series.firstOrNull()?.first?.format(formatter).orEmpty()
    val rightLabel = series.lastOrNull()?.first?.format(formatter).orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            val w = size.width
            val h = size.height

            val gapPx = with(density) { 6.dp.toPx() }
            val barW = (w - gapPx * (barCount - 1)) / barCount
            val strokePx = with(density) { 2.dp.toPx() }
            val goalY = h - h * goalRatio

            // Goal line
            drawLine(
                color = goalLineColor,
                start = Offset(0f, goalY),
                end = Offset(w, goalY),
                strokeWidth = strokePx,
            )

            series.forEachIndexed { idx, pair ->
                val ms = pair.second
                val ratio = if (maxValue > 0) ms.toFloat() / maxValue.toFloat() else 0f
                val barH = h * ratio
                val left = idx * (barW + gapPx)
                val top = h - barH

                val reached = ms >= goalMs && ms > 0L
                val color = if (reached) {
                    reachedColor
                } else {
                    notReachedColor
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(barW, barH),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = leftLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = "Цель", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = rightLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun formatDurationShort(ms: Long): String {
    val totalMinutes = (ms / 60_000).toInt()
    val minutes = totalMinutes % 60
    val hours = totalMinutes / 60
    return if (hours > 0) {
        "%d ч %02d м".format(hours, minutes)
    } else {
        "%d м".format(minutes)
    }
}

