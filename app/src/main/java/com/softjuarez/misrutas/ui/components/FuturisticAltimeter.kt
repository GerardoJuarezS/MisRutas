package com.softjuarez.misrutas.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

fun altitudeZoneLabel(altitudeMeters: Double): String = when {
    altitudeMeters >= 4000.0 -> "ZONA ALPINA"
    altitudeMeters >= 3000.0 -> "ALTA MONTAÑA"
    altitudeMeters >= 2000.0 -> "BOSQUE ALTO"
    altitudeMeters >= 1000.0 -> "SIERRA"
    else -> "VALLE"
}

/**
 * Altímetro futurista flotante en tiempo real para el mapa.
 * Combina arco radial luminoso, cinta vertical deslizante de elevación,
 * tendencia de ascenso/descenso y zona de montaña en México.
 */
@Composable
fun FuturisticAltimeterHud(
    altitudeMeters: Double?,
    minAltitudeMeters: Double?,
    maxAltitudeMeters: Double?,
    elevationGainMeters: Double,
    verticalDeltaMeters: Double,
    slopePercent: Double,
    modifier: Modifier = Modifier
) {
    val currentAlt = altitudeMeters ?: 0.0
    val animatedAlt by animateFloatAsState(
        targetValue = currentAlt.toFloat(),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "alt_value"
    )

    val minRef = minAltitudeMeters ?: (currentAlt - 100.0).coerceAtLeast(0.0)
    val maxRef = maxAltitudeMeters ?: (currentAlt + 150.0)
    val altSpan = (maxRef - minRef).coerceAtLeast(60.0)
    val gaugeFractionTarget = ((currentAlt - minRef) / altSpan).toFloat().coerceIn(0.06f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = gaugeFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "alt_gauge"
    )

    val pulseTransition = rememberInfiniteTransition(label = "hud_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hud_pulse_alpha"
    )

    var expanded by remember { mutableStateOf(false) }

    val isClimbing = verticalDeltaMeters > 0.35
    val isDescending = verticalDeltaMeters < -0.35
    val neonCyan = Color(0xFF4BF5D0)
    val neonEmerald = Color(0xFF5EF2A0)
    val neonAmber = Color(0xFFFF9F5A)
    val trendColor = when {
        isClimbing -> neonEmerald
        isDescending -> neonAmber
        else -> neonCyan
    }
    val trendLabel = when {
        isClimbing -> "▲ SUBIENDO"
        isDescending -> "▼ BAJANDO"
        else -> "● ESTABLE"
    }

    val formattedAlt = remember(animatedAlt.roundToInt()) {
        if (altitudeMeters == null) "—"
        else NumberFormat.getIntegerInstance(Locale.US).format(animatedAlt.roundToInt())
    }

    val hudBg = Brush.verticalGradient(
        listOf(
            Color(0xE80A1715),
            Color(0xF00E211E),
            Color(0xE8081412)
        )
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(hudBg)
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(
                        trendColor.copy(alpha = 0.85f),
                        Color(0x444BF5D0),
                        trendColor.copy(alpha = 0.55f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Encabezado HUD con punto de pulso
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(trendColor.copy(alpha = pulseAlpha))
                )
                Text(
                    text = "ALTÍMETRO",
                    color = neonCyan.copy(alpha = 0.9f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Dial radial + cinta vertical deslizante de elevación
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Dial radial futurista con lectura central
                Box(
                    modifier = Modifier.size(88.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeW = 6.dp.toPx()
                        val pad = strokeW / 2f + 4.dp.toPx()
                        val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                        val topLeft = Offset(pad, pad)
                        val startAngle = 140f
                        val totalSweep = 260f

                        // Marcas radiales sutiles
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val tickOuter = size.width / 2f - 1.dp.toPx()
                        val tickInner = tickOuter - 4.dp.toPx()
                        for (i in 0..12) {
                            val deg = startAngle + totalSweep * (i / 12f)
                            val rad = deg * PI / 180.0
                            drawLine(
                                color = Color.White.copy(alpha = if (i % 3 == 0) 0.45f else 0.18f),
                                start = Offset(cx + cos(rad).toFloat() * tickInner, cy + sin(rad).toFloat() * tickInner),
                                end = Offset(cx + cos(rad).toFloat() * tickOuter, cy + sin(rad).toFloat() * tickOuter),
                                strokeWidth = if (i % 3 == 0) 1.5.dp.toPx() else 1.dp.toPx()
                            )
                        }

                        // Pista base
                        drawArc(
                            color = Color.White.copy(alpha = 0.14f),
                            startAngle = startAngle,
                            sweepAngle = totalSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )

                        // Halo exterior luminoso
                        val activeSweep = totalSweep * animatedFraction
                        drawArc(
                            color = trendColor.copy(alpha = 0.25f),
                            startAngle = startAngle,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW * 2.1f, cap = StrokeCap.Round)
                        )

                        // Arco activo con degradado neón
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(neonCyan, trendColor, Color.White, neonCyan)
                            ),
                            startAngle = startAngle,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )

                        // Punto brillante en la punta del arco
                        val tipAngleRad = (startAngle + activeSweep) * PI / 180.0
                        val r = arcSize.width / 2f
                        val tipX = cx + cos(tipAngleRad).toFloat() * r
                        val tipY = cy + sin(tipAngleRad).toFloat() * r
                        drawCircle(color = trendColor.copy(alpha = 0.55f), radius = 7.dp.toPx(), center = Offset(tipX, tipY))
                        drawCircle(color = Color.White, radius = 3.2.dp.toPx(), center = Offset(tipX, tipY))
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formattedAlt,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "msnm",
                            color = neonCyan.copy(alpha = 0.85f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                    }
                }

                // Cinta vertical deslizante (tipo cabina de avión / montañismo)
                Canvas(
                    modifier = Modifier
                        .width(24.dp)
                        .height(78.dp)
                ) {
                    val centerY = size.height / 2f
                    val pxPerMeter = 1.45f
                    val baseTen = floor(animatedAlt / 10.0).toInt() * 10

                    // Línea vertical guía
                    drawLine(
                        color = Color.White.copy(alpha = 0.22f),
                        start = Offset(4f, 4f),
                        end = Offset(4f, size.height - 4f),
                        strokeWidth = 1.5f
                    )

                    for (m in (baseTen - 40)..(baseTen + 50) step 10) {
                        val dy = (animatedAlt - m) * pxPerMeter
                        val y = centerY + dy
                        if (y < 4f || y > size.height - 4f) continue
                        val isMajor = m % 50 == 0
                        val alpha = (1f - (kotlin.math.abs(y - centerY) / (size.height / 2f))).coerceIn(0.15f, 1f)
                        drawLine(
                            color = (if (isMajor) trendColor else Color.White).copy(alpha = alpha),
                            start = Offset(4f, y),
                            end = Offset(if (isMajor) size.width - 2f else size.width * 0.62f, y),
                            strokeWidth = if (isMajor) 2.5f else 1.4f,
                            cap = StrokeCap.Round
                        )
                    }

                    // Puntero fijo central
                    drawCircle(
                        color = trendColor,
                        radius = 3.5f,
                        center = Offset(4f, centerY)
                    )
                }
            }

            // Etiqueta de tendencia + pendiente
            Surface(
                shape = RoundedCornerShape(50),
                color = trendColor.copy(alpha = 0.16f)
            ) {
                val slopeText = if (kotlin.math.abs(slopePercent) >= 1.0) {
                    val sign = if (slopePercent > 0) "+" else ""
                    " · $sign${slopePercent.roundToInt()}%"
                } else {
                    ""
                }
                Text(
                    text = "$trendLabel$slopeText",
                    color = trendColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Zona de altura de México
            if (altitudeMeters != null) {
                Text(
                    text = altitudeZoneLabel(altitudeMeters),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp
                )
            }

            // Detalle expandible al tocar el altímetro
            AnimatedVisibility(visible = expanded) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Spacer(
                        modifier = Modifier
                            .width(96.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.15f))
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MiniHudValue("MÍN", minAltitudeMeters?.let { "${it.roundToInt()}m" } ?: "—")
                        MiniHudValue("MÁX", maxAltitudeMeters?.let { "${it.roundToInt()}m" } ?: "—")
                    }
                    MiniHudValue("DESNIVEL +", "+${elevationGainMeters.roundToInt()} m", trendColor)
                }
            }
        }
    }
}

@Composable
private fun MiniHudValue(label: String, value: String, valueColor: Color = Color.White) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
