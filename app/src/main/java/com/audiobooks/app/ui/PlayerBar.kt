package com.audiobooks.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobooks.app.player.PlaybackState

private val PlayerBarShape = RoundedCornerShape(24.dp)

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBar(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onSpeedClick: (Float) -> Unit,
    onPlayChapter: (Int) -> Unit = {},
    onSleepTimerSelect: (Int?) -> Unit = {},
    onSleepTimerExtend: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val duration = state.durationMs.coerceAtLeast(1L)
    val position = state.positionMs.coerceIn(0, duration)
    val playScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.95f,
        animationSpec = tween(150),
        label = "playScale",
    )
    var isCollapsed by remember { mutableStateOf(false) }
    val chapters = state.playlistTracks
    val chapterIndex = state.playlistIndex
    val hasChapters = chapters != null && chapters.size > 1
    var sleepTimerMenuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = PlayerBarShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.currentTrack?.title ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { isCollapsed = !isCollapsed },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = if (isCollapsed) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isCollapsed) "Развернуть" else "Свернуть",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Закрыть и остановить",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!isCollapsed) {
                if (hasChapters && chapters != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        itemsIndexed(
                            chapters,
                            key = { index, _ -> index },
                        ) { index, _ ->
                            val selected = index == chapterIndex
                            FilterChip(
                                selected = selected,
                                onClick = { if (!selected) onPlayChapter(index) },
                                label = {
                                    Text(
                                        text = "Глава ${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatDuration(position),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(40.dp),
                    )
                    Slider(
                        value = position.toFloat(),
                        onValueChange = { onSeek(it.toLong()) },
                        valueRange = 0f..duration.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                    Text(
                        text = formatDuration(duration),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(40.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            } else {
                Spacer(modifier = Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onRewind) {
                    Icon(
                        Icons.Default.Replay10,
                        contentDescription = "Назад 15 с",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(60.dp)
                        .scale(playScale)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Пауза" else "Воспроизвести",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onForward) {
                    Icon(
                        Icons.Default.Forward10,
                        contentDescription = "Вперёд 15 с",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box {
                    IconButton(
                        onClick = { sleepTimerMenuExpanded = true },
                    ) {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = "Таймер сна",
                            tint = if (state.sleepTimerMinutes != null)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = sleepTimerMenuExpanded,
                        onDismissRequest = { sleepTimerMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Выкл") },
                            onClick = {
                                onSleepTimerSelect(null)
                                sleepTimerMenuExpanded = false
                            },
                        )
                        if (state.sleepTimerMinutes != null && state.sleepTimerMinutes > 0) {
                            DropdownMenuItem(
                                text = { Text("+15 мин") },
                                onClick = {
                                    onSleepTimerExtend()
                                    sleepTimerMenuExpanded = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("5 мин") },
                            onClick = {
                                onSleepTimerSelect(5)
                                sleepTimerMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("15 мин") },
                            onClick = {
                                onSleepTimerSelect(15)
                                sleepTimerMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("30 мин") },
                            onClick = {
                                onSleepTimerSelect(30)
                                sleepTimerMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("1 ч") },
                            onClick = {
                                onSleepTimerSelect(60)
                                sleepTimerMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("До конца главы") },
                            onClick = {
                                onSleepTimerSelect(0)
                                sleepTimerMenuExpanded = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                SpeedButton(currentSpeed = state.playbackSpeed, onClick = onSpeedClick)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedButton(currentSpeed: Float, onClick: (Float) -> Unit) {
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    val nextSpeed = speeds[(speeds.indexOf(currentSpeed).coerceIn(0, speeds.size - 1) + 1) % speeds.size]
    Card(
        onClick = { onClick(nextSpeed) },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = "${currentSpeed}x",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
