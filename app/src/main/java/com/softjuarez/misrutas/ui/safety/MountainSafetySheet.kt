package com.softjuarez.misrutas.ui.safety

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.softjuarez.misrutas.data.AppPreferences
import com.softjuarez.misrutas.data.GeoMath
import com.softjuarez.misrutas.safety.MexicoRescueDirectory
import com.softjuarez.misrutas.safety.MountainMath
import com.softjuarez.misrutas.safety.MountainRescueZone
import com.softjuarez.misrutas.safety.PressureSample
import com.softjuarez.misrutas.safety.RescueContact
import com.softjuarez.misrutas.safety.SolarInfo
import com.softjuarez.misrutas.safety.SosActions
import com.softjuarez.misrutas.safety.StormAlertLevel
import com.softjuarez.misrutas.ui.theme.DifficultyEasy
import com.softjuarez.misrutas.ui.theme.DifficultyHard
import com.softjuarez.misrutas.ui.theme.DifficultyModerate
import com.softjuarez.misrutas.viewmodel.MountainSafetyUiState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MountainSafetySheet(
    safetyState: MountainSafetyUiState,
    preferences: AppPreferences,
    activeRouteName: String?,
    onDismiss: () -> Unit,
    onToggleSosTorch: () -> Unit,
    onToggleWhistle: () -> Unit,
    onToggleBacktrack: () -> Unit,
    onSaveEmergencyContact: (name: String, phone: String) -> Unit,
    onSetOffTrackEnabled: (Boolean) -> Unit,
    onSetOffTrackThreshold: (Int) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val batteryPct = remember { SosActions.getBatteryPercent(context) }

    val utmFormatted = remember(safetyState.referenceLat, safetyState.referenceLon) {
        MountainMath.latLonToUtm(safetyState.referenceLat, safetyState.referenceLon).format()
    }
    val decimalCoords = remember(safetyState.referenceLat, safetyState.referenceLon) {
        String.format(Locale.US, "%.6f, %.6f", safetyState.referenceLat, safetyState.referenceLon)
    }
    val sosMessage = remember(
        safetyState.referenceLat,
        safetyState.referenceLon,
        safetyState.referenceAltitudeMeters,
        batteryPct,
        activeRouteName
    ) {
        SosActions.buildSosMessage(
            latitude = safetyState.referenceLat,
            longitude = safetyState.referenceLon,
            altitudeMeters = safetyState.referenceAltitudeMeters,
            batteryPercent = batteryPct,
            routeName = activeRouteName
        )
    }

    var showContactEditor by remember { mutableStateOf(false) }
    var draftName by remember(preferences.emergencyContactName) { mutableStateOf(preferences.emergencyContactName) }
    var draftPhone by remember(preferences.emergencyContactPhone) { mutableStateOf(preferences.emergencyContactPhone) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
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
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HealthAndSafety,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Modo Montaña y Seguridad",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "SOS offline · Backtrack · Luz solar · Barómetro",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                }
            }

            // 1. TARJETA SOS DE EMERGENCIA OFFLINE
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.GpsFixed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Ubicación SOS (Rescate México)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (batteryPct != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.BatteryStd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "$batteryPct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "GPS: $decimalCoords",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "UTM: $utmFormatted",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            val altStr = GeoMath.formatAltitude(safetyState.referenceAltitudeMeters)
                            Text(
                                text = "Altitud: $altStr · ${if (safetyState.hasExactGpsFix) "Señal GPS lista" else "Usando ubicación de referencia"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Acciones SOS de un toque
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                SosActions.openSosSms(
                                    context,
                                    preferences.emergencyContactPhone,
                                    sosMessage
                                ).onFailure {
                                    onMessage("No se encontró app de SMS instalada")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("SMS SOS")
                        }
                        FilledTonalButton(
                            onClick = {
                                SosActions.shareSosMessage(context, sosMessage)
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                SosActions.copySosToClipboard(context, sosMessage)
                                onMessage("Coordenadas GPS y UTM copiadas al portapapeles")
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar")
                        }
                        Button(
                            onClick = { SosActions.dial911(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onErrorContainer,
                                contentColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Llamar 911", fontWeight = FontWeight.Bold)
                        }
                    }

                    // Señales físicas de rescate (Linterna Morse SOS + Silbato Alpino)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onToggleSosTorch,
                            shape = RoundedCornerShape(14.dp),
                            colors = if (safetyState.isSosTorchOn) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (safetyState.isSosTorchOn) "Apagar SOS" else "Linterna SOS")
                        }
                        FilledTonalButton(
                            onClick = onToggleWhistle,
                            shape = RoundedCornerShape(14.dp),
                            colors = if (safetyState.isWhistleOn) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (safetyState.isWhistleOn) "Detener" else "Silbato SOS")
                        }
                    }

                    // Contacto de emergencia configurable
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val contactLabel = if (preferences.emergencyContactPhone.isNotBlank()) {
                            "Contacto SOS: ${preferences.emergencyContactName.ifBlank { "Familiar" }} (${preferences.emergencyContactPhone})"
                        } else {
                            "Sin contacto de emergencia configurado"
                        }
                        Text(
                            text = contactLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showContactEditor = !showContactEditor }) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showContactEditor) "Cerrar" else "Editar")
                        }
                    }

                    AnimatedVisibility(visible = showContactEditor) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftName,
                                onValueChange = { draftName = it },
                                label = { Text("Nombre del contacto") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draftPhone,
                                onValueChange = { draftPhone = it },
                                label = { Text("Teléfono (10 dígitos)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onSaveEmergencyContact(draftName, draftPhone)
                                    showContactEditor = false
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Guardar contacto")
                            }
                        }
                    }
                }
            }

            // 2. DIRECTORIO DE RESCATISTAS POR MONTAÑA DE MÉXICO (MARCACIÓN DIRECTA OFFLINE)
            MountainRescuersDirectoryCard(
                referenceLat = safetyState.referenceLat,
                referenceLon = safetyState.referenceLon,
                sosMessage = sosMessage,
                onCallNumber = { phone ->
                    SosActions.dialPhone(context, phone).onFailure {
                        onMessage("No se pudo abrir el marcador telefónico")
                    }
                },
                onSmsNumber = { phone ->
                    SosActions.openSosSms(context, phone, sosMessage).onFailure {
                        onMessage("No se encontró app de SMS")
                    }
                }
            )

            // 3. TARJETA BRÚJULA Y BACKTRACK (VOLVER AL INICIO)
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Explore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Brújula y Backtrack (Regresar)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val targetBearing = when {
                        safetyState.isOffTrack && safetyState.offTrackBearingDegrees != null ->
                            safetyState.offTrackBearingDegrees
                        safetyState.isBacktrackActive && safetyState.backtrackBearingDegrees != null ->
                            safetyState.backtrackBearingDegrees
                        else -> null
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiveCompassDial(
                            headingDegrees = safetyState.sensorState.headingDegrees,
                            targetBearingDegrees = targetBearing,
                            modifier = Modifier.size(116.dp)
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val deg = safetyState.sensorState.headingDegrees.roundToInt()
                            val dir = MountainMath.cardinalDirectionEs(safetyState.sensorState.headingDegrees.toDouble())
                            Text(
                                text = "$deg° $dir",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            when {
                                safetyState.isOffTrack && safetyState.offTrackDistanceMeters != null -> {
                                    val bDir = safetyState.offTrackBearingDegrees?.let {
                                        MountainMath.cardinalDirectionEs(it)
                                    }.orEmpty()
                                    Text(
                                        text = "⚠️ Fuera de ruta (${GeoMath.formatDistance(safetyState.offTrackDistanceMeters)}). Sigue la flecha hacia el $bDir para volver al sendero.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                safetyState.isBacktrackActive && safetyState.backtrackDistanceMeters != null -> {
                                    val bDir = safetyState.backtrackBearingDegrees?.let {
                                        MountainMath.cardinalDirectionEs(it)
                                    }.orEmpty()
                                    Text(
                                        text = "Inicio a ${GeoMath.formatDistance(safetyState.backtrackDistanceMeters)} rumbo $bDir. Alinea la flecha naranja hacia arriba.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "Activa Backtrack para trazar una línea directa y brújula de retorno hacia tu punto de inicio.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = onToggleBacktrack,
                        shape = RoundedCornerShape(16.dp),
                        colors = if (safetyState.isBacktrackActive) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.UTurnLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (safetyState.isBacktrackActive) {
                                "Desactivar Backtrack"
                            } else {
                                "Activar Backtrack al inicio"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // 3. TARJETA LUZ SOLAR Y HORA DE RETORNO (100% OFFLINE)
            SolarDaylightCard(solarInfo = safetyState.solarInfo)

            // 4. TARJETA BARÓMETRO DE TORMENTAS
            StormBarometerCard(
                hasBarometer = safetyState.sensorState.hasBarometer,
                pressureHpa = safetyState.sensorState.pressureHpa,
                trendHpaPerHour = safetyState.sensorState.pressureTrendHpaPerHour,
                stormLevel = safetyState.sensorState.stormLevel,
                history = safetyState.sensorState.pressureHistory
            )

            // 5. CONFIGURACIÓN DE ALERTA FUERA DE RUTA (OFF-TRACK)
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Column {
                                Text(
                                    text = "Alerta Fuera de Ruta",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Vibra y avisa si te desvías al seguir una ruta guía",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.offTrackAlertEnabled,
                            onCheckedChange = onSetOffTrackEnabled
                        )
                    }

                    val thresholds = listOf(40, 60, 100)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        thresholds.forEachIndexed { idx, meters ->
                            SegmentedButton(
                                selected = preferences.offTrackThresholdMeters == meters ||
                                    (idx == 0 && preferences.offTrackThresholdMeters !in thresholds),
                                onClick = { onSetOffTrackThreshold(meters) },
                                enabled = preferences.offTrackAlertEnabled,
                                shape = SegmentedButtonDefaults.itemShape(idx, thresholds.size)
                            ) {
                                Text("$meters m")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MountainRescuersDirectoryCard(
    referenceLat: Double,
    referenceLon: Double,
    sosMessage: String,
    onCallNumber: (String) -> Unit,
    onSmsNumber: (String) -> Unit
) {
    val sortedZones = remember(referenceLat, referenceLon) {
        MexicoRescueDirectory.zonesSortedByProximity(referenceLat, referenceLon)
    }
    val nearestZone = remember(referenceLat, referenceLon) {
        MexicoRescueDirectory.findNearestZone(referenceLat, referenceLon)
    }
    var selectedZoneId by remember(sortedZones.firstOrNull()?.id) {
        mutableStateOf(nearestZone?.id ?: sortedZones.first().id)
    }
    val selectedZone: MountainRescueZone = sortedZones.firstOrNull { it.id == selectedZoneId } ?: sortedZones.first()

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Column {
                    Text(
                        text = "Rescatistas por Montaña (México)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Números reales de rescate alpino y Protección Civil",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Chips de las montañas más peligrosas/exigentes de México
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sortedZones.forEach { zone ->
                    val isNear = nearestZone?.id == zone.id
                    FilterChip(
                        selected = selectedZone.id == zone.id,
                        onClick = { selectedZoneId = zone.id },
                        label = {
                            val shortName = zone.mountainName.substringBefore(" (").substringBefore(" –")
                            Text(if (isNear) "★ $shortName" else shortName)
                        }
                    )
                }
            }

            // Encabezado de la montaña seleccionada
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedZone.mountainName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "${selectedZone.stateLabel} · ${selectedZone.altitudeLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                    }
                    if (nearestZone?.id == selectedZone.id) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.error
                        ) {
                            Text(
                                text = "Cercana",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Lista de rescatistas con marcación directa y SMS SOS
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                selectedZone.contacts.forEach { contact ->
                    RescueContactRow(
                        contact = contact,
                        onCall = { onCallNumber(contact.phoneDial) },
                        onSms = { onSmsNumber(contact.phoneDial) }
                    )
                }
            }

            Text(
                text = "Consejo: en cualquier incidente grave marca primero al 911 y comparte tus coordenadas UTM de arriba.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RescueContactRow(
    contact: RescueContact,
    onCall: () -> Unit,
    onSms: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = contact.organization,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = contact.role,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = contact.phoneDisplay,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (contact.supportsSms) {
                IconButton(onClick = onSms) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Enviar SMS SOS",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            FilledTonalButton(
                onClick = onCall,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Llamar", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LiveCompassDial(
    headingDegrees: Float,
    targetBearingDegrees: Double?,
    modifier: Modifier = Modifier
) {
    val ringColor = MaterialTheme.colorScheme.outlineVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val northColor = MaterialTheme.colorScheme.error
    val targetColor = DifficultyModerate

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f - 4.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = ringColor.copy(alpha = 0.22f),
                radius = r,
                center = center
            )
            drawCircle(
                color = ringColor,
                radius = r,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // Rota el dial de la brújula según el rumbo actual
            rotate(degrees = -headingDegrees, pivot = center) {
                for (deg in 0 until 360 step 30) {
                    val rad = (deg - 90) * PI / 180.0
                    val isCardinal = deg % 90 == 0
                    val inner = r - if (isCardinal) 12.dp.toPx() else 6.dp.toPx()
                    drawLine(
                        color = if (deg == 0) northColor else primaryColor.copy(alpha = if (isCardinal) 0.9f else 0.4f),
                        start = Offset(center.x + cos(rad).toFloat() * inner, center.y + sin(rad).toFloat() * inner),
                        end = Offset(center.x + cos(rad).toFloat() * r, center.y + sin(rad).toFloat() * r),
                        strokeWidth = if (isCardinal) 3.dp.toPx() else 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Aguja Norte (triángulo rojo hacia arriba en el dial)
                val northPath = Path().apply {
                    moveTo(center.x, center.y - r + 14.dp.toPx())
                    lineTo(center.x - 6.dp.toPx(), center.y)
                    lineTo(center.x + 6.dp.toPx(), center.y)
                    close()
                }
                drawPath(northPath, color = northColor.copy(alpha = 0.85f))
            }

            // Flecha objetivo (Backtrack o regreso al sendero)
            if (targetBearingDegrees != null) {
                val relDeg = (targetBearingDegrees.toFloat() - headingDegrees + 360f) % 360f
                rotate(degrees = relDeg, pivot = center) {
                    val arrowPath = Path().apply {
                        moveTo(center.x, center.y - r + 4.dp.toPx())
                        lineTo(center.x - 10.dp.toPx(), center.y + 8.dp.toPx())
                        lineTo(center.x, center.y + 2.dp.toPx())
                        lineTo(center.x + 10.dp.toPx(), center.y + 8.dp.toPx())
                        close()
                    }
                    drawPath(arrowPath, color = targetColor)
                }
            }

            drawCircle(color = primaryColor, radius = 4.dp.toPx(), center = center)
        }
    }
}

@Composable
private fun SolarDaylightCard(solarInfo: SolarInfo) {
    val isLowLight = solarInfo.isDaylight && solarInfo.minutesUntilSunset in 1..90
    val accentColor = when {
        solarInfo.isNight -> DifficultyHard
        solarInfo.isTwilight || isLowLight -> DifficultyModerate
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.WbTwilight, contentDescription = null, tint = accentColor)
                Text(
                    text = "Luz Solar y Hora de Retorno (Offline)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Arco visual del recorrido solar
            val trackColor = MaterialTheme.colorScheme.outlineVariant
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                val arcW = size.width - 32.dp.toPx()
                val arcH = size.height * 1.65f
                val left = 16.dp.toPx()
                val top = 12.dp.toPx()

                // Línea de horizonte
                val horizonY = top + arcH / 2f
                drawLine(
                    color = trackColor,
                    start = Offset(8.dp.toPx(), horizonY),
                    end = Offset(size.width - 8.dp.toPx(), horizonY),
                    strokeWidth = 1.5.dp.toPx()
                )

                // Arco solar
                drawArc(
                    color = trackColor.copy(alpha = 0.6f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(left, top),
                    size = Size(arcW, arcH),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )

                if (solarInfo.isDaylight) {
                    val sweep = 180f * solarInfo.daylightProgress
                    drawArc(
                        color = accentColor,
                        startAngle = 180f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(left, top),
                        size = Size(arcW, arcH),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val angleRad = (180.0 + sweep) * PI / 180.0
                    val sunX = left + arcW / 2f + cos(angleRad).toFloat() * (arcW / 2f)
                    val sunY = horizonY + sin(angleRad).toFloat() * (arcH / 2f)
                    drawCircle(color = accentColor.copy(alpha = 0.3f), radius = 12.dp.toPx(), center = Offset(sunX, sunY))
                    drawCircle(color = accentColor, radius = 6.dp.toPx(), center = Offset(sunX, sunY))
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accentColor.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = solarInfo.remainingLightSummary(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SolarTimeChip("Amanecer", solarInfo.formatMinutes(solarInfo.sunriseMinutesOfDay))
                SolarTimeChip("Atardecer", solarInfo.formatMinutes(solarInfo.sunsetMinutesOfDay))
                SolarTimeChip("Última luz", solarInfo.formatMinutes(solarInfo.civilTwilightEndMinutesOfDay))
            }
        }
    }
}

@Composable
private fun SolarTimeChip(label: String, time: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = time,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun StormBarometerCard(
    hasBarometer: Boolean,
    pressureHpa: Float?,
    trendHpaPerHour: Float,
    stormLevel: StormAlertLevel,
    history: List<PressureSample>
) {
    val badgeColor = when (stormLevel) {
        StormAlertLevel.STORM_WARNING -> DifficultyHard
        StormAlertLevel.CAUTION -> DifficultyModerate
        StormAlertLevel.IMPROVING, StormAlertLevel.STABLE -> DifficultyEasy
        StormAlertLevel.CALIBRATING -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (stormLevel == StormAlertLevel.STORM_WARNING) {
                            Icons.Rounded.Thunderstorm
                        } else {
                            Icons.Rounded.Speed
                        },
                        contentDescription = null,
                        tint = badgeColor
                    )
                    Text(
                        text = "Barómetro de Tormentas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = stormLevel.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!hasBarometer) {
                Text(
                    text = "Este teléfono no cuenta con sensor barométrico integrado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = pressureHpa?.let { String.format(Locale.US, "%.1f hPa", it) } ?: "Midiendo…",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        val sign = if (trendHpaPerHour > 0.05f) "+" else ""
                        Text(
                            text = "Tendencia: $sign${String.format(Locale.US, "%.1f", trendHpaPerHour)} hPa/h",
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (history.size >= 2) {
                        PressureSparkline(
                            samples = history,
                            lineColor = badgeColor,
                            modifier = Modifier
                                .width(130.dp)
                                .height(46.dp)
                        )
                    }
                }

                Text(
                    text = stormLevel.advice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PressureSparkline(
    samples: List<PressureSample>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val minP = samples.minOf { it.pressureHpa }
        val maxP = samples.maxOf { it.pressureHpa }
        val span = (maxP - minP).coerceAtLeast(1.5f)
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

        val path = Path()
        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            val norm = (s.pressureHpa - minP) / span
            val y = size.height - norm * (size.height * 0.8f) - size.height * 0.1f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
