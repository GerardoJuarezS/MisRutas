package com.softjuarez.misrutas.ui.components

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dibuja el altímetro futurista HUD directamente sobre los cuadros del video MP4
 * con cinta de elevación deslizante, arco radial luminoso y flecha dinámica de ascenso/descenso.
 */
object FuturisticAltimeterCanvas {

    fun drawAltimeterPod(
        canvas: Canvas,
        rightEdgeX: Float,
        topY: Float,
        currentAltitudeMeters: Double,
        minAltitudeMeters: Double,
        maxAltitudeMeters: Double,
        climbRateDelta: Double, // >0 subiendo, <0 bajando
        pulsePhase: Float
    ) {
        val podW = 192f
        val podH = 224f
        val left = rightEdgeX - podW
        val rect = RectF(left, topY, rightEdgeX, topY + podH)

        val isClimbing = climbRateDelta > 0.35
        val isDescending = climbRateDelta < -0.35

        val neonCyan = Color.rgb(75, 245, 208)
        val neonEmerald = Color.rgb(94, 242, 160)
        val neonAmber = Color.rgb(255, 159, 90)
        val accent = when {
            isClimbing -> neonEmerald
            isDescending -> neonAmber
            else -> neonCyan
        }

        // 1. Panel de cristal oscuro futurista
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.argb(228, 9, 22, 20),
                    Color.argb(235, 14, 34, 30),
                    Color.argb(228, 8, 19, 17)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, 30f, 30f, bgPaint)

        // Borde neón delgado
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent))
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(rect, 30f, 30f, borderPaint)

        // Esquinas tipo visor HUD
        val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, Color.red(neonCyan), Color.green(neonCyan), Color.blue(neonCyan))
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        val bLen = 14f
        // Superior izquierda y derecha sutiles dentro del marco
        canvas.drawLine(rect.left + 14f, rect.top + 10f, rect.left + 14f + bLen, rect.top + 10f, bracketPaint)
        canvas.drawLine(rect.right - 14f - bLen, rect.top + 10f, rect.right - 14f, rect.top + 10f, bracketPaint)

        // 2. Título "ALTÍMETRO" + LED pulsante
        val pulseAlpha = (145 + (sin(pulsePhase.toDouble()).toFloat() * 0.5f + 0.5f) * 110).toInt().coerceIn(100, 255)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(pulseAlpha, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        canvas.drawCircle(rect.left + 32f, rect.top + 28f, 4.5f, dotPaint)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = neonCyan
            textSize = 15f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        canvas.drawText("ALTÍMETRO", rect.left + 44f, rect.top + 33f, headerPaint)

        // 3. Arco radial luminoso (izquierda del pod)
        val dialCx = rect.left + 72f
        val dialCy = rect.top + 106f
        val dialR = 48f
        val arcRect = RectF(dialCx - dialR, dialCy - dialR, dialCx + dialR, dialCy + dialR)
        val startAngle = 138f
        val totalSweep = 264f

        val span = (maxAltitudeMeters - minAltitudeMeters).coerceAtLeast(50.0)
        val fraction = ((currentAltitudeMeters - minAltitudeMeters) / span).toFloat().coerceIn(0.06f, 1f)

        // Ticks del dial
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        for (i in 0..10) {
            val deg = startAngle + totalSweep * (i / 10f)
            val rad = deg * PI / 180.0
            val major = i % 5 == 0
            tickPaint.color = Color.argb(if (major) 140 else 65, 255, 255, 255)
            tickPaint.strokeWidth = if (major) 2.5f else 1.5f
            val rIn = dialR + 4f
            val rOut = dialR + if (major) 10f else 7f
            canvas.drawLine(
                dialCx + cos(rad).toFloat() * rIn,
                dialCy + sin(rad).toFloat() * rIn,
                dialCx + cos(rad).toFloat() * rOut,
                dialCy + sin(rad).toFloat() * rOut,
                tickPaint
            )
        }

        // Pista base
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(arcRect, startAngle, totalSweep, false, trackPaint)

        // Halo neón
        val activeSweep = totalSweep * fraction
        val glowArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, Color.red(accent), Color.green(accent), Color.blue(accent))
            style = Paint.Style.STROKE
            strokeWidth = 18f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(arcRect, startAngle, activeSweep, false, glowArc)

        // Arco principal
        val activeArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(arcRect, startAngle, activeSweep, false, activeArc)

        // Punta luminosa del indicador
        val tipRad = (startAngle + activeSweep) * PI / 180.0
        val tipX = dialCx + cos(tipRad).toFloat() * dialR
        val tipY = dialCy + sin(tipRad).toFloat() * dialR
        val tipHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        canvas.drawCircle(tipX, tipY, 10f, tipHalo)
        canvas.drawCircle(tipX, tipY, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        // Valor numérico en el centro del dial
        val altStr = NumberFormat.getIntegerInstance(Locale.US).format(currentAltitudeMeters.roundToInt())
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(altStr, dialCx, dialCy + 6f, valPaint)

        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = neonCyan
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("msnm", dialCx, dialCy + 24f, unitPaint)

        // 4. Cinta vertical deslizante de elevación (derecha del pod)
        val tapeX = rect.right - 52f
        val tapeTop = rect.top + 52f
        val tapeBottom = rect.top + 156f
        val tapeCenterY = (tapeTop + tapeBottom) / 2f
        val pxPerMeter = 1.15f

        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(65, 255, 255, 255)
            strokeWidth = 2f
        }
        canvas.drawLine(tapeX, tapeTop, tapeX, tapeBottom, guidePaint)

        val tapeTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        val tapeLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val baseTen = floor(currentAltitudeMeters / 10.0).toInt() * 10
        for (m in (baseTen - 50)..(baseTen + 60) step 10) {
            val y = tapeCenterY + ((currentAltitudeMeters - m).toFloat() * pxPerMeter)
            if (y < tapeTop + 2f || y > tapeBottom - 2f) continue
            val isMajor = m % 50 == 0
            val fade = (1f - abs(y - tapeCenterY) / ((tapeBottom - tapeTop) / 2f)).coerceIn(0.18f, 1f)
            val a = (fade * 255).toInt()
            tapeTickPaint.color = if (isMajor) {
                Color.argb(a, Color.red(accent), Color.green(accent), Color.blue(accent))
            } else {
                Color.argb((a * 0.7f).toInt(), 255, 255, 255)
            }
            tapeTickPaint.strokeWidth = if (isMajor) 3f else 1.8f
            canvas.drawLine(tapeX, y, tapeX + if (isMajor) 16f else 9f, y, tapeTickPaint)
            if (isMajor) {
                tapeLabelPaint.color = Color.argb(a, 225, 245, 238)
                canvas.drawText("$m", tapeX + 19f, y + 4f, tapeLabelPaint)
            }
        }
        // Marcador fijo en el centro de la cinta
        canvas.drawCircle(tapeX, tapeCenterY, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })

        // 5. Cápsula de tendencia (▲ SUBIENDO / ▼ BAJANDO / ● ESTABLE) + Zona de montaña
        val trendText = when {
            isClimbing -> "▲ SUBIENDO"
            isDescending -> "▼ BAJANDO"
            else -> "● ESTABLE"
        }
        val pillRect = RectF(rect.left + 16f, rect.bottom - 56f, rect.right - 16f, rect.bottom - 28f)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        canvas.drawRoundRect(pillRect, 14f, 14f, pillBg)

        val trendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(trendText, rect.centerX(), pillRect.centerY() + 5f, trendPaint)

        val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 215, 235, 228)
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        canvas.drawText(altitudeZoneLabel(currentAltitudeMeters), rect.centerX(), rect.bottom - 10f, zonePaint)
    }
}
