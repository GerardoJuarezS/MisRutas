package com.softjuarez.misrutas.ui.offline

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.offline.LocalOfflineMap
import com.softjuarez.misrutas.offline.MexicoStateRegion
import com.softjuarez.misrutas.offline.MexicoStateRegions
import com.softjuarez.misrutas.offline.OfflineCatalogPackage
import com.softjuarez.misrutas.offline.OfflineDownloadProgress
import com.softjuarez.misrutas.offline.OfflineMapManager

private enum class OfflineSheetTab(val label: String) {
    BY_STATE("Por Estado"),
    DOWNLOADED("Guardados"),
    FULL_MEXICO("Todo México")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(
    localMaps: List<LocalOfflineMap>,
    activeOfflineMap: LocalOfflineMap?,
    defaultLayer: MapLayerType,
    catalogPackages: List<OfflineCatalogPackage>,
    downloadProgress: OfflineDownloadProgress?,
    onDismiss: () -> Unit,
    onActivateOfflineMap: (LocalOfflineMap?) -> Unit,
    onDeleteOfflineMap: (LocalOfflineMap) -> Unit,
    onDownloadStateMap: (state: MexicoStateRegion, layer: MapLayerType, highDetail: Boolean) -> Unit,
    onDownloadCatalogPackage: (OfflineCatalogPackage) -> Unit,
    onCancelDownload: () -> Unit,
    onImportOfflineUri: (Uri) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isBusy = downloadProgress != null

    var selectedTab by remember { mutableStateOf(OfflineSheetTab.BY_STATE) }
    var stateQuery by remember { mutableStateOf("") }
    var selectedLayer by remember { mutableStateOf(defaultLayer) }
    var highDetail by remember { mutableStateOf(true) }

    val filteredStates = remember(stateQuery) {
        val q = stateQuery.trim()
        if (q.isEmpty()) {
            MexicoStateRegions.allStates
        } else {
            MexicoStateRegions.allStates.filter {
                it.name.contains(q, ignoreCase = true) || it.region.contains(q, ignoreCase = true)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportOfflineUri(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Encabezado
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Mapas Offline (Modo Avión)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Descarga por Estado de México o todo el país",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                }
            }

            // Pestañas principales del gestor offline
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                OfflineSheetTab.entries.forEachIndexed { idx, tab ->
                    val label = if (tab == OfflineSheetTab.DOWNLOADED) {
                        "${tab.label} (${localMaps.size})"
                    } else {
                        tab.label
                    }
                    SegmentedButton(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        shape = SegmentedButtonDefaults.itemShape(idx, OfflineSheetTab.entries.size)
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Barra de progreso activa (descarga por estado, país o importación)
            if (downloadProgress != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = downloadProgress.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (downloadProgress.totalBytes > 0L) {
                                Text(
                                    text = "${(downloadProgress.fraction * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (downloadProgress.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { downloadProgress.fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = downloadProgress.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TextButton(onClick = onCancelDownload) {
                                Text("Cancelar")
                            }
                        }
                    }
                }
            }

            when (selectedTab) {
                OfflineSheetTab.BY_STATE -> {
                    // Selector de estilo de mapa para el paquete del estado
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Estilo de mapa a guardar",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MapLayerType.entries.forEach { layer ->
                                FilterChip(
                                    selected = selectedLayer == layer,
                                    onClick = { if (!isBusy) selectedLayer = layer },
                                    leadingIcon = if (layer == MapLayerType.SATELLITE) {
                                        { Icon(Icons.Rounded.SatelliteAlt, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else {
                                        null
                                    },
                                    label = { Text(layer.title) }
                                )
                            }
                        }
                    }

                    // Selector de nivel de detalle (Ligero vs Senderismo + detalle)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !highDetail,
                            onClick = { if (!isBusy) highDetail = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) {
                            Text("Ligero (~4–8 MB)")
                        }
                        SegmentedButton(
                            selected = highDetail,
                            onClick = { if (!isBusy) highDetail = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) {
                            Text("Senderismo + detalle")
                        }
                    }

                    // Buscador de los 32 estados de México
                    OutlinedTextField(
                        value = stateQuery,
                        onValueChange = { stateQuery = it },
                        placeholder = { Text("Buscar estado (ej. Morelos, Nuevo León, Oaxaca)…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = if (stateQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { stateQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Limpiar")
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Lista de los 32 estados
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        filteredStates.forEach { state ->
                            val estimate = remember(state.id, highDetail) {
                                MexicoStateRegions.estimateDownload(state, highDetail)
                            }
                            val existingForState = localMaps.firstOrNull {
                                it.fileName.startsWith("${state.id}_${selectedLayer.id}_")
                            }
                            StateOfflineCard(
                                state = state,
                                minZoom = estimate.minZoom,
                                maxZoom = estimate.maxZoom,
                                estimatedSize = OfflineMapManager.formatBytes(estimate.estimatedBytes),
                                existingLocal = existingForState,
                                isActive = existingForState != null && activeOfflineMap?.fileName == existingForState.fileName,
                                enabled = !isBusy,
                                onDownload = { onDownloadStateMap(state, selectedLayer, highDetail) },
                                onActivate = { existingForState?.let { onActivateOfflineMap(it) } }
                            )
                        }
                    }
                }

                OfflineSheetTab.DOWNLOADED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mapas guardados en tu teléfono",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (activeOfflineMap != null) {
                            TextButton(onClick = { onActivateOfflineMap(null) }) {
                                Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Volver a Online")
                            }
                        }
                    }

                    if (localMaps.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Aún no tienes mapas offline guardados. Elige un estado en la pestaña \"Por Estado\" o importa un archivo .map / .zip / .mbtiles abajo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        localMaps.forEach { map ->
                            val isActive = activeOfflineMap?.fileName == map.fileName
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isActive) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Map,
                                        contentDescription = null,
                                        tint = if (isActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = map.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${map.format.label} (${map.format.badge}) · ${OfflineMapManager.formatBytes(map.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { onActivateOfflineMap(if (isActive) null else map) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(if (isActive) "Activo" else "Usar")
                                    }
                                    IconButton(
                                        onClick = { onDeleteOfflineMap(map) },
                                        enabled = !isBusy
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Eliminar mapa offline",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Importar archivo local (.map, .zip, .mbtiles)", fontWeight = FontWeight.SemiBold)
                    }
                }

                OfflineSheetTab.FULL_MEXICO -> {
                    catalogPackages.forEach { pkg ->
                        val alreadyInstalled = localMaps.any { it.fileName == pkg.targetFileName }
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Terrain,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pkg.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${pkg.approxSizeLabel} · ${pkg.subtitle}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onDownloadCatalogPackage(pkg) },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (alreadyInstalled) "Actualizar México completo" else "Descargar México completo")
                                }
                            }
                        }
                    }

                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "OpenAndroMaps México (con curvas de nivel)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Descarga Mexico.zip desde OpenAndroMaps e impórtalo en la pestaña \"Guardados\"; la app descomprime el .map automáticamente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(OfflineMapManager.OPEN_ANDRO_MAPS_MEXICO_URL)
                                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                        context.startActivity(intent)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Abrir OpenAndroMaps México")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StateOfflineCard(
    state: MexicoStateRegion,
    minZoom: Int,
    maxZoom: Int,
    estimatedSize: String,
    existingLocal: LocalOfflineMap?,
    isActive: Boolean,
    enabled: Boolean,
    onDownload: () -> Unit,
    onActivate: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (existingLocal != null) Icons.Rounded.CheckCircle else Icons.Rounded.Place,
                contentDescription = null,
                tint = if (existingLocal != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                }
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = state.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (existingLocal != null) {
                    "Guardado (${OfflineMapManager.formatBytes(existingLocal.sizeBytes)}) · ${state.region}"
                } else {
                    "${state.region} · Zoom $minZoom–$maxZoom · ~$estimatedSize"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (existingLocal != null && !isActive) {
                FilledTonalButton(
                    onClick = onActivate,
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Usar")
                }
            } else if (isActive) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "Activo",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onDownload,
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Bajar")
                }
            }
        }
    }
}
