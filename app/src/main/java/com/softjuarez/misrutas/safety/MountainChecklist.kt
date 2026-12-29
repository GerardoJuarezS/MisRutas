package com.softjuarez.misrutas.safety

import com.softjuarez.misrutas.data.TrailRoute
import java.util.Locale

data class GearChecklistItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val isHighAltitude: Boolean = false
)

/**
 * Genera una lista inteligente de equipo de mochila según la altitud y exigencia del sendero,
 * junto con la guía de signos de alarma de Mal Agudo de Montaña (MAM) arriba de 3,000 msnm.
 */
object MountainChecklist {

    fun itemsForRoute(route: TrailRoute, plan: MountainTimePlan): List<GearChecklistItem> {
        val maxAlt = route.maxAltitudeMeters ?: 0.0
        val waterLabel = String.format(Locale.US, "%.1f L", plan.recommendedWaterLiters)

        return buildList {
            add(
                GearChecklistItem(
                    id = "water",
                    title = "Agua y electrolitos ($waterLabel recomendados)",
                    subtitle = "Calculado por distancia, desnivel y altitud"
                )
            )
            add(
                GearChecklistItem(
                    id = "food",
                    title = "Snacks energéticos y comida de marcha",
                    subtitle = "Frutos secos, barras, fruta o sándwich"
                )
            )
            add(
                GearChecklistItem(
                    id = "offline_map",
                    title = "Mapa offline descargado + batería / power bank",
                    subtitle = "Activa modo avión en zonas sin señal"
                )
            )
            add(
                GearChecklistItem(
                    id = "first_aid",
                    title = "Botiquín básico, silbato y contacto SOS",
                    subtitle = "Vendas, analgésicos, curitas y manta ligera"
                )
            )
            add(
                GearChecklistItem(
                    id = "sun_gear",
                    title = "Gorra, bloqueador UV y lentes de sol",
                    subtitle = "La radiación solar aumenta fuerte con la altitud"
                )
            )

            if (maxAlt >= 2200.0 || plan.estimatedMinutes >= 150) {
                add(
                    GearChecklistItem(
                        id = "windbreaker",
                        title = "Chamarra cortavientos / impermeable",
                        subtitle = "Cambios bruscos de clima y lluvia de tarde"
                    )
                )
                add(
                    GearChecklistItem(
                        id = "headlamp",
                        title = "Linterna frontal con pilas extra",
                        subtitle = "Indispensable si el descenso se alarga"
                    )
                )
            }

            if (maxAlt >= 3200.0) {
                add(
                    GearChecklistItem(
                        id = "three_layers",
                        title = "Sistema de 3 capas térmicas, gorro y guantes",
                        subtitle = "Sensación térmica bajo cero arriba de 3,200 m",
                        isHighAltitude = true
                    )
                )
                add(
                    GearChecklistItem(
                        id = "thermal_blanket",
                        title = "Manta térmica de emergencia (aluminio)",
                        subtitle = "Previene hipotermia ante paradas imprevistas",
                        isHighAltitude = true
                    )
                )
                add(
                    GearChecklistItem(
                        id = "conanp",
                        title = "Registro CONANP / acceso a Parque Nacional",
                        subtitle = "Verifica horarios de acceso y cuotas locales",
                        isHighAltitude = true
                    )
                )
            }

            if (maxAlt >= 4500.0) {
                add(
                    GearChecklistItem(
                        id = "technical_gear",
                        title = "Equipo técnico: crampones, piolet, casco y arnés",
                        subtitle = "Obligatorio para hielo, glaciar y aristas expuestas",
                        isHighAltitude = true
                    )
                )
                add(
                    GearChecklistItem(
                        id = "acclimatization",
                        title = "Aclimatación previa verificada (+4,000 m)",
                        subtitle = "Sube despacio y monitorea síntomas de altura",
                        isHighAltitude = true
                    )
                )
            }
        }
    }

    val altitudeSicknessWarnings: List<String> = listOf(
        "Dolor de cabeza pulsante que no cede con hidratación ni descanso.",
        "Náuseas, vómito, pérdida total de apetito o mareo intenso.",
        "Cansancio desproporcionado, confusión o pérdida de equilibrio (ataxia).",
        "Regla de oro alpina: si los síntomas empeoran, detén el ascenso y desciende de inmediato."
    )
}
