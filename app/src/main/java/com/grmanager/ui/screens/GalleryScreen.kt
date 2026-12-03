package com.grmanager.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grmanager.session.CameraSessionController
import com.grmanager.session.SessionState
import com.grmanager.transport.CameraPhoto
import com.grmanager.transport.DownloadFormat
import com.grmanager.transport.GalleryFilter
import com.grmanager.transport.GrStorageTarget
import com.grmanager.ui.theme.GrAmber
import com.grmanager.ui.theme.GrSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DayGroup(
    val dayLabel: String,
    val photos: List<CameraPhoto>
)

object DayGrouper {
    private val DAY_FORMAT = SimpleDateFormat("dd MMM yyyy", Locale.ITALIAN)

    fun groupByDay(photos: List<CameraPhoto>): List<DayGroup> {
        if (photos.isEmpty()) return emptyList()
        val map = linkedMapOf<String, MutableList<CameraPhoto>>()
        for (p in photos) {
            val label = if (p.captureDateMillis > 0L) {
                synchronized(DAY_FORMAT) { DAY_FORMAT.format(Date(p.captureDateMillis)) }
            } else {
                "Data sconosciuta"
            }
            map.getOrPut(label) { mutableListOf() }.add(p)
        }
        return map.map { (day, list) -> DayGroup(day, list) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    controller: CameraSessionController,
    onOpenViewer: (List<CameraPhoto>, Int) -> Unit,
    onOpenRemoteShoot: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by controller.uiState.collectAsState()
    val settings by controller.settingsFlow.collectAsState(initial = com.grmanager.storage.UserSettings())
    val info = when (val s = state.sessionState) {
        is SessionState.Connected -> s.info
        is SessionState.Transferring -> s.info
        else -> null
    }
    val reservedCount = remember(state.photos) { state.photos.count { it.isReservedForTransfer } }

    val filteredPhotos = remember(state.photos, state.selectedFilter) {
        when (state.selectedFilter) {
            GalleryFilter.ALL -> state.photos
            GalleryFilter.ONLY_JPEG -> state.photos.filter { it.hasJpeg }
            GalleryFilter.ONLY_RAW -> state.photos.filter { it.hasRaw }
            GalleryFilter.NOT_DOWNLOADED -> state.photos.filter { !it.isAlreadyDownloaded }
            GalleryFilter.RESERVED -> state.photos.filter { it.isReservedForTransfer }
        }
    }
    val dayGroups = remember(filteredPhotos) { DayGrouper.groupByDay(filteredPhotos) }
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 5 else 3

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(info?.model ?: "Ricoh GR", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = buildString {
                                append("Batteria ${info?.batteryPercent ?: 100}%")
                                settings.activeGpxName?.let { append(" • GPX: $it") }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (state.isWifiTransport) {
                        TextButton(onClick = { controller.setTetherEnabled(!state.tetherEnabled) }) {
                            Text(
                                text = if (state.tetherEnabled) "Tether ON (${state.tetherImportedCount})" else "Tether",
                                color = if (state.tetherEnabled) GrAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onOpenRemoteShoot) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = "Scatto Remoto")
                        }
                    }
                    if (reservedCount > 0) {
                        TextButton(onClick = { controller.downloadReserved() }) {
                            Text("Scarica prenotate ($reservedCount)")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Impostazioni")
                    }
                    IconButton(onClick = { controller.disconnect() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Disconnetti")
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = GrSurface, tonalElevation = 4.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DownloadFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = state.selectedFormat == fmt,
                                onClick = { controller.setFormat(fmt) },
                                label = { Text(fmt.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = state.autoPowerOff,
                                onCheckedChange = { controller.setAutoPowerOff(it) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Spegni camera a fine coda", fontSize = 12.sp)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.lastDownloadedUris.isNotEmpty()) {
                                OutlinedButton(onClick = { controller.openLastInLightroom() }) {
                                    Text("Lightroom")
                                }
                            }
                            Button(
                                onClick = { controller.downloadSelected() },
                                enabled = state.selectedIds.isNotEmpty() &&
                                    state.sessionState !is SessionState.Transferring
                            ) {
                                Text("SCARICA (${state.selectedIds.size})")
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.sessionState is SessionState.Transferring) {
                val tr = state.sessionState as SessionState.Transferring
                LinearProgressIndicator(
                    progress = { (tr.current.toFloat() / tr.total.coerceAtLeast(1).toFloat()) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Trasferimento ${tr.current}/${tr.total} • ${tr.speedLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            state.statusBanner?.let { msg ->
                Text(
                    text = msg,
                    color = GrAmber,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // Segmented SD / Memoria Interna
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                GrStorageTarget.entries.forEachIndexed { idx, target ->
                    SegmentedButton(
                        selected = state.selectedStorage == target,
                        onClick = { controller.switchStorage(target) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = idx,
                            count = GrStorageTarget.entries.size
                        )
                    ) {
                        Text(target.label)
                    }
                }
            }

            // Filter chips con conteggio
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GalleryFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        GalleryFilter.ALL -> state.photos.size
                        GalleryFilter.ONLY_JPEG -> state.photos.count { it.hasJpeg }
                        GalleryFilter.ONLY_RAW -> state.photos.count { it.hasRaw }
                        GalleryFilter.NOT_DOWNLOADED -> state.photos.count { !it.isAlreadyDownloaded }
                        GalleryFilter.RESERVED -> reservedCount
                    }
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { controller.setFilter(filter) },
                        label = { Text("${filter.label} ($count)") }
                    )
                }
            }

            if (state.isLoadingPhotos) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                dayGroups.forEach { group ->
                    val groupIds = group.photos.map { it.id }
                    val allChecked = groupIds.isNotEmpty() && groupIds.all { it in state.selectedIds }
                    item(span = { GridItemSpan(columns) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GrSurface)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${group.dayLabel} (${group.photos.size})",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Seleziona giornata", fontSize = 12.sp)
                                Checkbox(
                                    checked = allChecked,
                                    onCheckedChange = { controller.toggleDaySelection(groupIds) }
                                )
                            }
                        }
                    }

                    items(group.photos, key = { it.id }) { photo ->
                        PhotoGridItem(
                            photo = photo,
                            selected = photo.id in state.selectedIds,
                            controller = controller,
                            onClick = {
                                val idx = filteredPhotos.indexOfFirst { it.id == photo.id }.coerceAtLeast(0)
                                onOpenViewer(filteredPhotos, idx)
                            },
                            onToggleSelect = { controller.togglePhotoSelection(photo.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoGridItem(
    photo: CameraPhoto,
    selected: Boolean,
    controller: CameraSessionController,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    var thumbBytes by remember(photo.id) { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(photo.id) {
        thumbBytes = controller.loadThumbnail(photo)
    }

    val bitmap = remember(thumbBytes) {
        thumbBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(Color(0xFF1F2226))
            .then(
                if (selected) Modifier.border(2.dp, GrAmber) else Modifier
            )
            .clickable(onClick = onClick)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = photo.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (photo.hasRaw) {
            Text(
                text = if (photo.hasJpeg) "J+R" else "DNG",
                fontSize = 10.sp,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(Color(0xAA000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = "Seleziona",
            tint = if (selected) GrAmber else if (photo.isAlreadyDownloaded) Color(0xFF10B981) else Color(0x88FFFFFF),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clickable(onClick = onToggleSelect)
                .padding(4.dp)
                .size(20.dp)
        )
    }
}
