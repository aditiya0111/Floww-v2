package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CameraMotion
import com.example.data.FlowMediaStore
import com.example.data.SceneShot
import com.example.ui.components.FlowMediaThumbnail
import com.example.ui.components.MonoBadge
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScenebuilderTab(
    mediaStore: FlowMediaStore,
    shots: List<SceneShot>,
    onToggleTimeline: (SceneShot) -> Unit,
    onUpdateMotion: (SceneShot, CameraMotion) -> Unit,
    onUpdateTrim: (SceneShot, Long, Long) -> Unit,
    onMoveOrder: (SceneShot, Int, List<SceneShot>) -> Unit,
    onSeedTemplate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timelineShots = remember(shots) { shots.filter { it.onTimeline } }
    var isPlaying by remember { mutableStateOf(false) }
    var selectedClipIdx by remember { mutableIntStateOf(0) }
    var clipProgress by remember { mutableFloatStateOf(0f) }

    val safeIndex = if (timelineShots.isEmpty()) 0 else selectedClipIdx.coerceIn(0, timelineShots.lastIndex)
    val currentClip = timelineShots.getOrNull(safeIndex)
    val totalMs = remember(timelineShots) { timelineShots.sumOf { it.activeDurationMs } }

    LaunchedEffect(isPlaying, safeIndex, timelineShots.size) {
        if (!isPlaying || currentClip == null) return@LaunchedEffect
        val stepMs = 40L
        val duration = currentClip.activeDurationMs.coerceAtLeast(1000L)
        while (isPlaying && clipProgress < 1f) {
            delay(stepMs)
            clipProgress = (clipProgress + stepMs.toFloat() / duration.toFloat()).coerceAtMost(1f)
        }
        if (isPlaying) {
            if (safeIndex < timelineShots.lastIndex) {
                selectedClipIdx = safeIndex + 1
                clipProgress = 0f
            } else {
                isPlaying = false
                clipProgress = 1f
            }
        }
    }

    val motion = CameraMotion.fromWire(currentClip?.cameraMotion.orEmpty())
    val animatedProgress by animateFloatAsState(
        targetValue = clipProgress,
        animationSpec = tween(durationMillis = 80, easing = LinearEasing),
        label = "kenBurnsProgress",
    )

    val elapsedMs = remember(timelineShots, safeIndex, clipProgress) {
        val before = timelineShots.take(safeIndex).sumOf { it.activeDurationMs }
        val inside = ((currentClip?.activeDurationMs ?: 0L) * clipProgress).toLong()
        before + inside
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // --- Consolidated Playback Monitor ---
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Timeline, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                            Text("Monitor Scenebuilder", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        MonoBadge(
                            text = "${formatTimecode(elapsedMs)} / ${formatTimecode(totalMs)}",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.tertiary,
                        )
                    }

                    if (currentClip != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.background)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        ) {
                            val p = animatedProgress
                            val (scale, tx, ty) = when (motion) {
                                CameraMotion.SLOW_ZOOM_IN -> Triple(1.0f + 0.16f * p, 0f, 0f)
                                CameraMotion.SLOW_ZOOM_OUT -> Triple(1.16f - 0.16f * p, 0f, 0f)
                                CameraMotion.PAN_LEFT -> Triple(1.14f, 40f * (0.5f - p), 0f)
                                CameraMotion.PAN_RIGHT -> Triple(1.14f, -40f * (0.5f - p), 0f)
                                CameraMotion.ORBIT -> Triple(1.12f + 0.06f * p, -28f * (0.5f - p), 14f * (0.5f - p))
                                CameraMotion.STATIC -> Triple(1.0f, 0f, 0f)
                            }
                            FlowMediaThumbnail(
                                mediaStore = mediaStore,
                                localImagePath = currentClip.localImagePath,
                                sampleResKey = currentClip.thumbnailResKey,
                                contentDescription = currentClip.title,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = tx
                                        translationY = ty
                                    },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.6f to MaterialTheme.colorScheme.background.copy(alpha = 0f),
                                            1.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                                        )
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = currentClip.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                MonoBadge(text = motion.label)
                            }
                        }

                        LinearProgressIndicator(
                            progress = { if (totalMs > 0) elapsedMs.toFloat() / totalMs.toFloat() else 0f },
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp)),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    isPlaying = false
                                    selectedClipIdx = 0
                                    clipProgress = 0f
                                },
                                modifier = Modifier.testTag("timeline_restart_button"),
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = "Ulang dari awal", tint = MaterialTheme.colorScheme.onSurface)
                            }
                            Button(
                                onClick = {
                                    if (!isPlaying && clipProgress >= 1f && safeIndex == timelineShots.lastIndex) {
                                        selectedClipIdx = 0
                                        clipProgress = 0f
                                    }
                                    isPlaying = !isPlaying
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("timeline_play_button"),
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPlaying) "Jeda Sequence" else "Putar Sequence")
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Belum ada klip di timeline",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = onSeedTemplate, modifier = Modifier.height(48.dp)) {
                                    Text("Muat Template 3-Shot")
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Horizontal Timeline Strip ---
        item {
            Text(
                text = "Urutan Klip (${timelineShots.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(timelineShots, key = { _, s -> s.id }) { idx, clip ->
                    val active = idx == safeIndex
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            if (active) 2.dp else 1.dp,
                            if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .width(136.dp)
                            .clickable {
                                selectedClipIdx = idx
                                clipProgress = 0f
                                isPlaying = false
                            },
                    ) {
                        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FlowMediaThumbnail(
                                mediaStore = mediaStore,
                                localImagePath = clip.localImagePath,
                                sampleResKey = clip.thumbnailResKey,
                                contentDescription = clip.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Text(
                                text = "${idx + 1}. ${clip.title}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatTimecode(clip.activeDurationMs)} · ${CameraMotion.fromWire(clip.cameraMotion).label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // --- Trim & Camera Motion Editor for Selected Clip ---
        if (currentClip != null) {
            item {
                var trimRange by remember(currentClip.id, currentClip.trimStartMs, currentClip.trimEndMs) {
                    mutableStateOf(currentClip.trimStartMs.toFloat()..currentClip.trimEndMs.toFloat())
                }
                val maxMs = (currentClip.durationSec * 1000L).toFloat()

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Edit Klip Terpilih", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { onMoveOrder(currentClip, -1, shots) },
                                    enabled = safeIndex > 0,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geser kiri")
                                }
                                IconButton(
                                    onClick = { onMoveOrder(currentClip, 1, shots) },
                                    enabled = safeIndex < timelineShots.lastIndex,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Geser kanan")
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Trim Awal – Akhir", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "${formatTimecode(trimRange.start.toLong())} → ${formatTimecode(trimRange.endInclusive.toLong())}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            RangeSlider(
                                value = trimRange,
                                valueRange = 0f..maxMs,
                                onValueChange = { next ->
                                    if (next.endInclusive - next.start >= 500f) trimRange = next
                                },
                                onValueChangeFinished = {
                                    onUpdateTrim(currentClip, trimRange.start.toLong(), trimRange.endInclusive.toLong())
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.tertiary,
                                    activeTrackColor = MaterialTheme.colorScheme.tertiary,
                                ),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Gerakan Kamera", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                CameraMotion.entries.forEach { m ->
                                    FilterChip(
                                        selected = currentClip.cameraMotion == m.wire,
                                        onClick = { onUpdateMotion(currentClip, m) },
                                        label = { Text(m.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.tertiary,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- All Shots Visibility Toggle ---
        if (shots.isNotEmpty()) {
            item {
                Text(
                    text = "Kelola Klip di Timeline",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(shots, key = { _, s -> "toggle_${s.id}" }) { _, shot ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = shot.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { onToggleTimeline(shot) }) {
                            Icon(
                                imageVector = if (shot.onTimeline) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = if (shot.onTimeline) "Sembunyikan dari timeline" else "Masukkan ke timeline",
                                tint = if (shot.onTimeline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

private fun formatTimecode(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val tenths = ((ms % 1000L) / 100L).coerceIn(0L, 9L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}.$tenths"
}
