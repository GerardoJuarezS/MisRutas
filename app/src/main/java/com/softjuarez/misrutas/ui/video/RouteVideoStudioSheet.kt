package com.softjuarez.misrutas.ui.video

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.data.KilometerMilestone
import com.softjuarez.misrutas.data.MapLayerType
import com.softjuarez.misrutas.data.MilestoneMedia
import com.softjuarez.misrutas.data.RouteAvatar
import com.softjuarez.misrutas.data.TrailRoute
import com.softjuarez.misrutas.video.RouteVideoGenerator
import com.softjuarez.misrutas.video.VideoAspect
import com.softjuarez.misrutas.video.VideoRenderProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class VideoStudioState(
    val route: TrailRoute,
    val aspect: VideoAspect = VideoAspect.VERTICAL_9_16,
    val mapLayer: MapLayerType = MapLayerType.SATELLITE,
    val avatar: RouteAvatar = RouteAvatar.HIKER,
    val isGenerating: Boolean = false,
    val progress: VideoRenderProgress? = null,
    val generatedVideoFile: File? = null,
    val savedToGallery: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteVideoStudioSheet(
    state: VideoStudioState,
    onDismiss: () -> Unit,
    onSelectAspect: (VideoAspect) -> Unit,
    onSelectMapLayer: (MapLayerType) -> Unit,
    onSelectAvatar: (RouteAvatar) -> Unit,
    onAttachMedia: (kmNumber: Int, uri: Uri) -> Unit,
    onUpdateCaption: (kmNumber: Int, caption: String) -> Unit,
    onRemoveMedia: (kmNumber: Int) -> Unit,
    onStartGenerate: (primaryArgb: Int, tertiaryArgb: Int) -> Unit,
    onCancelGenerate: () -> Unit,
    onClearGeneratedVideo: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShareVideo: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
    val tertiaryArgb = MaterialTheme.colorScheme.tertiary.toArgb()

    val milestones = remember(state.route.points) {
        GeoMath.computeKilometerMilestones(state.route.points)
    }
    val mediaByKm = remember(state.route.milestoneMedia) {
        state.route.milestoneMedia.associateBy { it.kmNumber }
    }

    var pendingKmForPicker by remember { mutableStateOf<Int?>(null) }

    val visualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val km = pendingKmForPicker
        pendingKmForPicker = null
        if (uri != null && km != null) {
            onAttachMedia(km, uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!state.isGenerating) onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Encabezado del estudio de video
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
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Crear video de la ruta",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${state.route.name} · ${GeoMath.formatDistance(state.route.distanceMeters)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !state.isGenerating
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                }
            }

            // Vista previa si ya se generó el MP4
            if (state.generatedVideoFile != null && state.generatedVideoFile.exists()) {
                GeneratedVideoPreviewSection(
                    videoFile = state.generatedVideoFile,
                    aspect = state.aspect,
                    savedToGallery = state.savedToGallery,
                    onSaveToGallery = onSaveToGallery,
                    onShareVideo = onShareVideo,
                    onEditAgain = onClearGeneratedVideo
                )
            } else {
                // Personaje del recorrido (Monito vs Bicicleta)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Personaje del rastreo dinámico",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        RouteAvatar.entries.forEachIndexed { idx, avatar ->
                            SegmentedButton(
                                selected = state.avatar == avatar,
                                onClick = { if (!state.isGenerating) onSelectAvatar(avatar) },
                                shape = SegmentedButtonDefaults.itemShape(idx, RouteAvatar.entries.size),
                                icon = {
                                    Icon(
                                        imageVector = when (avatar) {
                                            RouteAvatar.HIKER -> Icons.Rounded.Hiking
                                            RouteAvatar.CYCLIST -> Icons.AutoMirrored.Rounded.DirectionsBike
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            ) {
                                Text(avatar.label)
                            }
                        }
                    }
                }

                // Vista de mapa para el video (Satelital, Topográfico, OSM, Senderos)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Mapa de fondo del video",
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
                                selected = state.mapLayer == layer,
                                onClick = { if (!state.isGenerating) onSelectMapLayer(layer) },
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

                // Formato del video
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Formato de video",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        VideoAspect.entries.forEachIndexed { idx, asp ->
                            SegmentedButton(
                                selected = state.aspect == asp,
                                onClick = { if (!state.isGenerating) onSelectAspect(asp) },
                                shape = SegmentedButtonDefaults.itemShape(idx, VideoAspect.entries.size)
                            ) {
                                Text(asp.label)
                            }
                        }
                    }
                    Text(
                        text = state.aspect.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Progreso de generación si está activo
                if (state.isGenerating) {
                    val progressFraction = state.progress?.fraction ?: 0f
                    val percent = (progressFraction * 100).toInt().coerceIn(0, 100)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.progress?.statusText ?: "Preparando video…",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$percent%",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                            TextButton(
                                onClick = onCancelGenerate,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Cancelar")
                            }
                        }
                    }
                } else {
                    // Botón principal para crear el video
                    Button(
                        onClick = { onStartGenerate(primaryArgb, tertiaryArgb) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        val attachedCount = mediaByKm.size
                        val label = if (attachedCount > 0) {
                            "Generar video MP4 ($attachedCount fotos/videos)"
                        } else {
                            "Generar video animado MP4"
                        }
                        Text(label, fontWeight = FontWeight.SemiBold)
                    }
                }

                HorizontalDivider()

                // Línea de tiempo de marcadores cada 1 km
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Marcadores cada 1 km (${milestones.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "${mediaByKm.size}/${milestones.size} con media",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = "Agrega una foto o video en cada kilómetro para mostrarlo justo cuando el recorrido pase por ese punto.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    milestones.forEach { milestone ->
                        MilestoneMediaCard(
                            milestone = milestone,
                            attachedMedia = mediaByKm[milestone.kmNumber],
                            enabled = !state.isGenerating,
                            onPickMedia = {
                                pendingKmForPicker = milestone.kmNumber
                                visualMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            onCaptionChange = { caption ->
                                onUpdateCaption(milestone.kmNumber, caption)
                            },
                            onRemove = { onRemoveMedia(milestone.kmNumber) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MilestoneMediaCard(
    milestone: KilometerMilestone,
    attachedMedia: MilestoneMedia?,
    enabled: Boolean,
    onPickMedia: () -> Unit,
    onCaptionChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    var thumbnail by remember(attachedMedia?.mediaPath) { mutableStateOf<Bitmap?>(null) }
    var editingCaption by remember(attachedMedia?.mediaPath) { mutableStateOf(false) }
    var draftCaption by remember(attachedMedia?.mediaPath, attachedMedia?.caption) {
        mutableStateOf(attachedMedia?.caption.orEmpty())
    }

    LaunchedEffect(attachedMedia?.mediaPath, attachedMedia?.isVideo) {
        if (attachedMedia != null) {
            thumbnail = withContext(Dispatchers.IO) {
                RouteVideoGenerator.loadThumbnailBitmap(
                    path = attachedMedia.mediaPath,
                    isVideo = attachedMedia.isVideo,
                    maxSizePx = 280
                )
            }
        } else {
            thumbnail = null
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (attachedMedia != null) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Insignia circular del kilómetro
                Surface(
                    shape = CircleShape,
                    color = if (attachedMedia != null) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (milestone.kmNumber > 0) "${milestone.kmNumber}k" else "Fin",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (attachedMedia != null) {
                                MaterialTheme.colorScheme.onTertiary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = milestone.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val coords = String.format(Locale.US, "%.4f, %.4f", milestone.latitude, milestone.longitude)
                    val meta = buildString {
                        milestone.altitudeMeters?.let { append("${it.toInt()} msnm · ") }
                        append(coords)
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (attachedMedia == null) {
                    FilledTonalButton(
                        onClick = onPickMedia,
                        enabled = enabled,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Foto / Video")
                    }
                }
            }

            if (attachedMedia != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(enabled = enabled, onClick = onPickMedia),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = thumbnail
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Vista previa ${milestone.label}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = if (attachedMedia.isVideo) Icons.Rounded.Videocam else Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (attachedMedia.isVideo) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.6f),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Video",
                                    tint = Color.White,
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (attachedMedia.isVideo) "Clip de video adjunto" else "Foto adjunta",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = attachedMedia.caption.ifBlank { "Sin texto · Toca editar para agregar un comentario" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row {
                        IconButton(
                            onClick = { editingCaption = !editingCaption },
                            enabled = enabled
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar texto")
                        }
                        IconButton(
                            onClick = onRemove,
                            enabled = enabled
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Quitar archivo",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                if (editingCaption) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draftCaption,
                            onValueChange = { draftCaption = it },
                            label = { Text("Texto en el video (${milestone.label})") },
                            placeholder = { Text("Ej. Mirador increíble hacia el volcán") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                onCaptionChange(draftCaption)
                                editingCaption = false
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("OK")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratedVideoPreviewSection(
    videoFile: File,
    aspect: VideoAspect,
    savedToGallery: Boolean,
    onSaveToGallery: () -> Unit,
    onShareVideo: () -> Unit,
    onEditAgain: () -> Unit
) {
    val context = LocalContext.current
    var isPaused by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(videoFile.absolutePath) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(if (aspect == VideoAspect.VERTICAL_9_16) 0.66f else 0.92f)
                .aspectRatio(aspect.width.toFloat() / aspect.height.toFloat())
                .heightIn(max = 420.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black)
                .clickable {
                    val vv = videoViewRef ?: return@clickable
                    if (vv.isPlaying) {
                        vv.pause()
                        isPaused = true
                    } else {
                        vv.start()
                        isPaused = false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        videoViewRef = this
                        setVideoPath(videoFile.absolutePath)
                        setOnPreparedListener { mp: MediaPlayer ->
                            mp.isLooping = true
                            start()
                            isPaused = false
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isPaused) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        val sizeMb = String.format(Locale.US, "%.1f MB", videoFile.length() / (1024.0 * 1024.0))
        Text(
            text = "Video MP4 generado ($sizeMb) · Toca el video para pausar o reproducir",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSaveToGallery,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (savedToGallery) Icons.Rounded.DownloadDone else Icons.Rounded.SaveAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (savedToGallery) "Guardado" else "Guardar galería")
            }
            FilledTonalButton(
                onClick = onShareVideo,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Compartir")
            }
        }

        OutlinedButton(
            onClick = onEditAgain,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Editar fotos / videos de cada 1 km")
        }
    }
}
