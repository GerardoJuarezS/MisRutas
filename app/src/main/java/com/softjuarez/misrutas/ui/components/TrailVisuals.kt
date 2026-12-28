package com.softjuarez.misrutas.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.TrackPoint
import com.softjuarez.misrutas.data.TrailDifficulty
import com.softjuarez.misrutas.ui.theme.DifficultyEasy
import com.softjuarez.misrutas.ui.theme.DifficultyExpert
import com.softjuarez.misrutas.ui.theme.DifficultyHard
import com.softjuarez.misrutas.ui.theme.DifficultyModerate

fun difficultyColor(difficulty: TrailDifficulty): Color = when (difficulty) {
    TrailDifficulty.FACIL -> DifficultyEasy
    TrailDifficulty.MODERADA -> DifficultyModerate
    TrailDifficulty.DIFICIL -> DifficultyHard
    TrailDifficulty.EXPERTA -> DifficultyExpert
}

@Composable
fun DifficultyBadge(
    difficulty: TrailDifficulty,
    modifier: Modifier = Modifier
) {
    val accent = difficultyColor(difficulty)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = difficulty.label,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun StatMiniChip(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Silueta ligera de la forma del sendero dibujada en Canvas para las tarjetas de rutas.
 */
@Composable
fun RouteMiniMapCanvas(
    points: List<TrackPoint>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val startColor = DifficultyEasy
    val endColor = MaterialTheme.colorScheme.tertiary
    val bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            // Líneas topográficas sutiles de fondo
            val rows = 3
            for (i in 1..rows) {
                val y = size.height * i / (rows + 1)
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }

            if (points.size < 2) return@Canvas

            val minLat = points.minOf { it.latitude }
            val maxLat = points.maxOf { it.latitude }
            val minLon = points.minOf { it.longitude }
            val maxLon = points.maxOf { it.longitude }
            val latSpan = (maxLat - minLat).coerceAtLeast(0.0005)
            val lonSpan = (maxLon - minLon).coerceAtLeast(0.0005)

            val scale = minOf(size.width / lonSpan.toFloat(), size.height / latSpan.toFloat())
            val xOffset = (size.width - (lonSpan.toFloat() * scale)) / 2f
            val yOffset = (size.height - (latSpan.toFloat() * scale)) / 2f

            fun mapPoint(pt: TrackPoint): Offset {
                val x = xOffset + ((pt.longitude - minLon).toFloat() * scale)
                val y = yOffset + ((maxLat - pt.latitude).toFloat() * scale)
                return Offset(x, y)
            }

            val path = Path()
            points.forEachIndexed { idx, pt ->
                val offset = mapPoint(pt)
                if (idx == 0) path.moveTo(offset.x, offset.y) else path.lineTo(offset.x, offset.y)
            }

            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawCircle(color = startColor, radius = 6f, center = mapPoint(points.first()))
            drawCircle(color = endColor, radius = 6f, center = mapPoint(points.last()))
        }
    }
}

/**
 * Gráfica de perfil de elevación en Compose Canvas con relleno degradado Material You.
 */
@Composable
fun ElevationProfileChart(
    points: List<TrackPoint>,
    modifier: Modifier = Modifier
) {
    val altitudes = points.mapNotNull { it.altitudeMeters }
    if (altitudes.size < 2) return

    val minAlt = altitudes.min()
    val maxAlt = altitudes.max()
    val span = (maxAlt - minAlt).coerceAtLeast(10.0)
    val lineColor = MaterialTheme.colorScheme.primary
    val fillTop = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val fillBottom = MaterialTheme.colorScheme.primary.copy(alpha = 0.02f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Perfil de altitud (msnm)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${GeoMath.formatAltitude(minAlt)} – ${GeoMath.formatAltitude(maxAlt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
            ) {
                val h = size.height
                val w = size.width

                // Guías horizontales
                for (i in 0..2) {
                    val y = h * i / 2f
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }

                val linePath = Path()
                val fillPath = Path()
                val stepX = w / (altitudes.size - 1).coerceAtLeast(1)

                altitudes.forEachIndexed { idx, alt ->
                    val x = idx * stepX
                    val norm = ((alt - minAlt) / span).toFloat()
                    val y = h - (norm * (h * 0.86f)) - (h * 0.07f)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(fillTop, fillBottom))
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}
