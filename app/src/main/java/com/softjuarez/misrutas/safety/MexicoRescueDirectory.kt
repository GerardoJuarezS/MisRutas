package com.softjuarez.misrutas.safety

import com.softjuarez.misrutas.data.GeoMath

data class RescueContact(
    val organization: String,
    val role: String,
    val phoneDisplay: String,
    val phoneDial: String,
    val supportsSms: Boolean = false
)

data class MountainRescueZone(
    val id: String,
    val mountainName: String,
    val stateLabel: String,
    val altitudeLabel: String,
    val latitude: Double,
    val longitude: Double,
    val contacts: List<RescueContact>
)

/**
 * Directorio offline de cuerpos oficiales de rescate en las montañas más exigentes y concurridas
 * de México. Todos los números son para marcación directa en caso de emergencia (junto al 911).
 */
object MexicoRescueDirectory {

    val nationalContacts: List<RescueContact> = listOf(
        RescueContact(
            organization = "911 · Emergencias México",
            role = "Activación oficial 24/7 de Protección Civil, Cruz Roja y rescate",
            phoneDisplay = "911",
            phoneDial = "911"
        ),
        RescueContact(
            organization = "Socorro Alpino de México (BRSAM)",
            role = "Brigada especializada en rescate de alta montaña (solo emergencias)",
            phoneDisplay = "55 3071 1105",
            phoneDial = "5530711105",
            supportsSms = true
        )
    )

    val mountainZones: List<MountainRescueZone> = listOf(
        MountainRescueZone(
            id = "orizaba",
            mountainName = "Pico de Orizaba (Citlaltépetl)",
            stateLabel = "Puebla / Veracruz",
            altitudeLabel = "5,636 m",
            latitude = 19.0303,
            longitude = -97.2698,
            contacts = listOf(
                RescueContact("Socorro Alpino de México (BRSAM)", "Rescate en alta montaña y glaciar", "55 3071 1105", "5530711105", supportsSms = true),
                RescueContact("Cruz Roja Puebla – Alta Montaña", "Rescate en zonas volcánicas y verticales", "222 234 0000", "2222340000"),
                RescueContact("Protección Civil Estatal Puebla", "Coordinación operativa Tlachichuca / Atzitzintla", "222 246 2750", "2222462750"),
                RescueContact("911 · Emergencias México", "Despacho inmediato Puebla / Veracruz", "911", "911")
            )
        ),
        MountainRescueZone(
            id = "iztaccihuatl",
            mountainName = "Iztaccíhuatl (Parque Izta-Popo)",
            stateLabel = "Estado de México / Puebla",
            altitudeLabel = "5,220 m",
            latitude = 19.1790,
            longitude = -98.6416,
            contacts = listOf(
                RescueContact("Socorro Alpino de México (BRSAM)", "Rescate alpino especializado", "55 3071 1105", "5530711105", supportsSms = true),
                RescueContact("Protección Civil Amecameca", "Primera respuesta zona La Joya / Paso de Cortés", "597 978 2823", "5979782823"),
                RescueContact("SUEM – Urgencias Edo. de México", "Paramédicos de alta montaña", "722 272 0122", "7222720122"),
                RescueContact("CONANP Parque Izta-Popo", "Guardaparques y control de acceso", "597 978 3829", "5979783829")
            )
        ),
        MountainRescueZone(
            id = "nevado_toluca",
            mountainName = "Nevado de Toluca (Xinantécatl)",
            stateLabel = "Estado de México",
            altitudeLabel = "4,680 m",
            latitude = 19.1083,
            longitude = -99.7611,
            contacts = listOf(
                RescueContact("SUEM – Rescate Alta Montaña", "Base operativa Parque de los Venados / Cráter", "722 272 0122", "7222720122"),
                RescueContact("Socorro Alpino de México (BRSAM)", "Apoyo de rescate en alta montaña", "55 3071 1105", "5530711105", supportsSms = true),
                RescueContact("CEPANAF / CONANP Nevado", "Control y reporte en Área Natural Protegida", "722 214 3786", "7222143786"),
                RescueContact("911 · Emergencias México", "Despacho Protección Civil y Policía de Montaña", "911", "911")
            )
        ),
        MountainRescueZone(
            id = "malinche",
            mountainName = "La Malinche (Matlalcuéyetl)",
            stateLabel = "Tlaxcala / Puebla",
            altitudeLabel = "4,461 m",
            latitude = 19.2314,
            longitude = -98.0319,
            contacts = listOf(
                RescueContact("Protección Civil Estatal Tlaxcala", "Búsqueda y rescate en montaña", "246 462 1725", "2464621725"),
                RescueContact("Policía de Montaña (SSC Tlaxcala)", "Agrupamiento especializado en La Malinche", "246 465 2050", "2464652050"),
                RescueContact("Cruz Roja Tlaxcala", "Atención prehospitalaria y traslado", "246 462 0920", "2464620920"),
                RescueContact("Centro Vacacional Malintzi (24 h)", "Vigilancia en la base de ascenso", "246 461 0700", "2464610700")
            )
        ),
        MountainRescueZone(
            id = "ajusco",
            mountainName = "Ajusco – Pico del Águila",
            stateLabel = "Ciudad de México",
            altitudeLabel = "3,930 m",
            latitude = 19.2072,
            longitude = -99.2581,
            contacts = listOf(
                RescueContact("Protección Civil CDMX (SGIRPC)", "Coordinación de rescate en zona sur / Tlalpan", "55 5683 2222", "5556832222"),
                RescueContact("ERUM – Rescate y Urgencias CDMX", "Brigadas de rescate en barrancas y cerros", "55 5242 5000", "5552425000"),
                RescueContact("Socorro Alpino de México (BRSAM)", "Apoyo de rescate en montaña", "55 3071 1105", "5530711105", supportsSms = true),
                RescueContact("911 · Emergencias México", "Despacho directo CDMX", "911", "911")
            )
        ),
        MountainRescueZone(
            id = "monterrey",
            mountainName = "Cumbres de Monterrey / Chipinque",
            stateLabel = "Nuevo León",
            altitudeLabel = "2,260 m",
            latitude = 25.6194,
            longitude = -100.3602,
            contacts = listOf(
                RescueContact("Protección Civil Nuevo León", "Rescate en Sierra Madre, Chipinque y Cerro de la Silla", "81 8342 8555", "8183428555"),
                RescueContact("Protección Civil Monterrey / San Pedro", "Brigadas de rescate en montaña metropolitana", "81 5102 8917", "8151028917"),
                RescueContact("Caseta Parque Ecológico Chipinque", "Vigilancia y reporte dentro de la reserva", "81 8303 0000", "8183030000"),
                RescueContact("911 · Emergencias México", "Activación inmediata Nuevo León", "911", "911")
            )
        )
    )

    /**
     * Encuentra la zona de rescate de alta montaña más cercana a unas coordenadas (dentro de maxKm).
     */
    fun findNearestZone(latitude: Double, longitude: Double, maxKm: Double = 65.0): MountainRescueZone? {
        return mountainZones
            .map { zone -> zone to GeoMath.distanceMeters(latitude, longitude, zone.latitude, zone.longitude) }
            .filter { (_, distM) -> distM <= maxKm * 1000.0 }
            .minByOrNull { (_, distM) -> distM }
            ?.first
    }

    /**
     * Ordena todas las zonas poniendo primero la montaña más cercana a tu ubicación actual.
     */
    fun zonesSortedByProximity(latitude: Double, longitude: Double): List<MountainRescueZone> {
        return mountainZones.sortedBy { zone ->
            GeoMath.distanceMeters(latitude, longitude, zone.latitude, zone.longitude)
        }
    }
}
