package com.softjuarez.misrutas.ui.routes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.RouteOrigin
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.ui.components.DifficultyBadge
import com.softjuarez.misrutas.ui.components.RouteMiniMapCanvas
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MyRoutesScreen(
    routes: List<TrailRoute>,
    onImportGpx: () -> Unit,
    onOpenRouteDetail: (TrailRoute) -> Unit,
    onViewRouteOnMap: (TrailRoute) -> Unit,
    onCreateRouteVideo: (TrailRoute) -> Unit,
    onShareRouteGpx: (TrailRoute) -> Unit,
    onStartGpsRecording: () -> Unit,
    onStartManualDraw: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedOrigin by remember { mutableStateOf<RouteOrigin?>(null) }

    val filtered = remember(routes, selectedOrigin) {
        if (selectedOrigin == null) routes else routes.filter { it.origin == selectedOrigin }
    }

    val totalDistance = remember(routes) { routes.sumOf { it.distanceMeters } }
    val totalElevation = remember(routes) { routes.sumOf { it.elevationGainMeters } }
    val statesCount = remember(routes) { routes.map { it.stateMexico }.distinct().size }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mis Rutas",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tu bitácora personal de senderos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onImportGpx,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importar GPX")
                }
            }
        }

        // Tarjeta de resumen de actividad en México
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryStat("${routes.size}", "Rutas")
                    SummaryStat(GeoMath.formatDistance(totalDistance), "Recorridos")
                    SummaryStat(GeoMath.formatElevationGain(totalElevation), "Desnivel +")
                    SummaryStat("$statesCount", "Estados")
                }
            }
        }

        // Filtros por origen
        if (routes.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedOrigin == null,
                        onClick = { selectedOrigin = null },
                        label = { Text("Todas (${routes.size})") }
                    )
                    RouteOrigin.entries.forEach { origin ->
                        val count = routes.count { it.origin == origin }
                        if (count > 0) {
                            FilterChip(
                                selected = selectedOrigin == origin,
                                onClick = { selectedOrigin = if (selectedOrigin == origin) null else origin },
                                label = { Text("${origin.label} ($count)") }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyRoutesCard(
                    hasAnyRoutes = routes.isNotEmpty(),
                    onStartGpsRecording = onStartGpsRecording,
                    onStartManualDraw = onStartManualDraw
                )
            }
        } else {
            items(filtered, key = { it.id }) { route ->
                SavedRouteCard(
                    route = route,
                    onClick = { onOpenRouteDetail(route) },
                    onViewMap = { onViewRouteOnMap(route) },
                    onCreateVideo = { onCreateRouteVideo(route) },
                    onShareGpx = { onShareRouteGpx(route) }
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SummaryStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun EmptyRoutesCard(
    hasAnyRoutes: Boolean,
    onStartGpsRecording: () -> Unit,
    onStartManualDraw: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hiking,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }
            Text(
                text = if (hasAnyRoutes) "Sin rutas en esta categoría" else "Aún no tienes rutas guardadas",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Graba tus caminatas con GPS sin usar datos móviles, traza un sendero en el mapa o importa un archivo .GPX.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartGpsRecording,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Grabar GPS")
                }
                OutlinedButton(
                    onClick = onStartManualDraw,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trazar")
                }
            }
        }
    }
}

@Composable
private fun SavedRouteCard(
    route: TrailRoute,
    onClick: () -> Unit,
    onViewMap: () -> Unit,
    onCreateVideo: () -> Unit,
    onShareGpx: () -> Unit
) {
    val dateLabel = remember(route.createdAtMillis) {
        SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("es-MX")).format(Date(route.createdAtMillis))
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RouteMiniMapCanvas(
                points = route.points,
                modifier = Modifier.size(84.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DifficultyBadge(difficulty = route.difficulty)
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = route.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.Place,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = route.stateMexico,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Route,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = GeoMath.formatDistance(route.distanceMeters),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = GeoMath.formatElevationGain(route.elevationGainMeters),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onCreateVideo) {
                    Icon(
                        Icons.Rounded.Movie,
                        contentDescription = "Crear video de la ruta",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                IconButton(onClick = onViewMap) {
                    Icon(
                        Icons.Rounded.Map,
                        contentDescription = "Ver en el mapa",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onShareGpx) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "Compartir GPX",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
