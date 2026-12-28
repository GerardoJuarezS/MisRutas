package com.softjuarez.misrutas.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import com.softjuarez.misrutas.data.RouteAvatar
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dibuja un ícono vectorial nítido y expresivo de "Monito" (senderista) o "Bicicleta" (ciclista)
 * tanto para los marcadores del mapa interactivo como para el video de rastreo dinámico.
 */
object AvatarCanvasDrawer {

    fun drawAvatarBadge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        avatar: RouteAvatar,
        accentColor: Int,
        facingLeft: Boolean = false,
        animPhase: Float = 0f,
        drawPulseHalo: Boolean = true
    ) {
        if (drawPulseHalo) {
            val haloRadius = radius * (1.42f + 0.14f * sin(animPhase.toDouble()).toFloat())
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    85,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, haloRadius, haloPaint)
        }

        // Sombra suave
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + radius * 0.12f, radius, shadowPaint)

        // Fondo circular con color acento Material You
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)

        // Borde blanco nítido
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (radius * 0.13f).coerceAtLeast(3f)
        }
        canvas.drawCircle(cx, cy, radius - borderPaint.strokeWidth / 2f, borderPaint)

        // Dibuja el personaje dentro del círculo (con volteo horizontal si va hacia la izquierda)
        canvas.save()
        canvas.translate(cx, cy)
        val bounce = sin((animPhase * 2f).toDouble()).toFloat() * (radius * 0.04f)
        canvas.translate(0f, -kotlin.math.abs(bounce))
        if (facingLeft) {
            canvas.scale(-1f, 1f)
        }

        when (avatar) {
            RouteAvatar.HIKER -> drawHikerSilhouette(canvas, radius * 0.64f, animPhase)
            RouteAvatar.CYCLIST -> drawCyclistSilhouette(canvas, radius * 0.68f, animPhase)
        }
        canvas.restore()
    }

    private fun drawHikerSilhouette(canvas: Canvas, s: Float, animPhase: Float) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.18f).coerceAtLeast(2.6f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val polePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 255, 240, 200)
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.10f).coerceAtLeast(1.8f)
            strokeCap = Paint.Cap.ROUND
        }

        val stride = sin(animPhase.toDouble()).toFloat() * (s * 0.24f)

        // Cabeza
        canvas.drawCircle(s * 0.08f, -s * 0.54f, s * 0.19f, fillPaint)

        // Mochila en la espalda
        val packRect = RectF(-s * 0.42f, -s * 0.30f, -s * 0.10f, s * 0.14f)
        canvas.drawRoundRect(packRect, s * 0.10f, s * 0.10f, fillPaint)

        // Torso ligeramente inclinado hacia adelante
        val shoulderX = s * 0.02f
        val shoulderY = -s * 0.28f
        val hipX = -s * 0.08f
        val hipY = s * 0.18f
        canvas.drawLine(shoulderX, shoulderY, hipX, hipY, strokePaint)

        // Pierna delantera y trasera (con animación de caminata)
        canvas.drawLine(hipX, hipY, hipX + s * 0.26f + stride, s * 0.68f, strokePaint)
        canvas.drawLine(hipX, hipY, hipX - s * 0.24f - stride, s * 0.68f, strokePaint)

        // Brazo delantero sosteniendo bastón de senderismo
        val handX = shoulderX + s * 0.34f
        val handY = shoulderY + s * 0.24f
        canvas.drawLine(shoulderX, shoulderY, handX, handY, strokePaint)

        // Bastón de senderismo
        canvas.drawLine(handX + s * 0.02f, handY - s * 0.14f, handX + s * 0.14f, s * 0.70f, polePaint)
    }

    private fun drawCyclistSilhouette(canvas: Canvas, s: Float, animPhase: Float) {
        val wheelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.12f).coerceAtLeast(2.2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val frameStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.11f).coerceAtLeast(2.0f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val spokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.06f).coerceAtLeast(1.2f)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        val wheelR = s * 0.30f
        val rearX = -s * 0.46f
        val frontX = s * 0.46f
        val wheelY = s * 0.36f

        // Ruedas trasera y delantera
        canvas.drawCircle(rearX, wheelY, wheelR, wheelStroke)
        canvas.drawCircle(frontX, wheelY, wheelR, wheelStroke)

        // Rayos girando suavemente
        val a1 = animPhase * 2.2f
        val a2 = a1 + (Math.PI / 2.0).toFloat()
        for (wx in listOf(rearX, frontX)) {
            canvas.drawLine(
                wx - cos(a1) * wheelR * 0.85f,
                wheelY - sin(a1) * wheelR * 0.85f,
                wx + cos(a1) * wheelR * 0.85f,
                wheelY + sin(a1) * wheelR * 0.85f,
                spokePaint
            )
            canvas.drawLine(
                wx - cos(a2) * wheelR * 0.85f,
                wheelY - sin(a2) * wheelR * 0.85f,
                wx + cos(a2) * wheelR * 0.85f,
                wheelY + sin(a2) * wheelR * 0.85f,
                spokePaint
            )
        }

        // Cuadro de la bicicleta
        val bbX = -s * 0.04f
        val bbY = s * 0.34f
        val seatX = -s * 0.20f
        val seatY = -s * 0.04f
        val headTubeX = s * 0.28f
        val headTubeY = -s * 0.04f

        canvas.drawLine(rearX, wheelY, bbX, bbY, frameStroke)
        canvas.drawLine(rearX, wheelY, seatX, seatY, frameStroke)
        canvas.drawLine(bbX, bbY, seatX, seatY, frameStroke)
        canvas.drawLine(seatX, seatY, headTubeX, headTubeY, frameStroke)
        canvas.drawLine(bbX, bbY, headTubeX, headTubeY, frameStroke)
        canvas.drawLine(frontX, wheelY, headTubeX, headTubeY - s * 0.12f, frameStroke)
        // Manubrio
        canvas.drawLine(headTubeX - s * 0.06f, headTubeY - s * 0.14f, headTubeX + s * 0.14f, headTubeY - s * 0.14f, frameStroke)

        // Ciclista encima
        canvas.drawCircle(s * 0.16f, -s * 0.56f, s * 0.16f, fillPaint) // Cabeza / casco
        canvas.drawLine(seatX + s * 0.02f, seatY - s * 0.06f, s * 0.08f, -s * 0.34f, wheelStroke) // Torso
        canvas.drawLine(s * 0.08f, -s * 0.34f, headTubeX + s * 0.06f, headTubeY - s * 0.14f, frameStroke) // Brazos
        canvas.drawLine(seatX + s * 0.02f, seatY - s * 0.04f, bbX + s * 0.06f, bbY - s * 0.02f, frameStroke) // Pierna
    }

    fun createMapMarkerDrawable(
        context: Context,
        avatar: RouteAvatar,
        accentColor: Int,
        facingLeft: Boolean = false
    ): BitmapDrawable {
        val density = context.resources.displayMetrics.density
        val radiusPx = 19f * density
        val sizePx = (radiusPx * 3.1f).toInt().coerceAtLeast(96)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawAvatarBadge(
            canvas = canvas,
            cx = sizePx / 2f,
            cy = sizePx / 2f,
            radius = radiusPx,
            avatar = avatar,
            accentColor = accentColor,
            facingLeft = facingLeft,
            animPhase = 0.6f,
            drawPulseHalo = true
        )
        return BitmapDrawable(context.resources, bmp)
    }
}
