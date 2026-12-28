package com.softjuarez.misrutas.data

/**
 * Catálogo inicial de senderos representativos de México con coordenadas reales aproximadas
 * para que el usuario pueda explorar el mapa topográfico desde el primer uso.
 */
object MexicoTrailCatalog {

    val featuredTrails: List<TrailRoute> = listOf(
        buildTrail(
            id = "mx-tepozteco",
            name = "Cerro del Tepozteco",
            stateMexico = "Morelos",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Ascenso empedrado y boscoso desde Tepoztlán hasta la pirámide del Tepozteco con vistas al valle.",
            bestSeason = "Noviembre a Mayo",
            tips = "Sal temprano para evitar el sol fuerte y llevar al menos 1.5 L de agua. Hay escalones de piedra resbalosos en lluvia.",
            durationMinutes = 110,
            coords = listOf(
                Triple(18.9854, -99.0997, 1715.0),
                Triple(18.9873, -99.1003, 1765.0),
                Triple(18.9896, -99.1009, 1820.0),
                Triple(18.9921, -99.1014, 1890.0),
                Triple(18.9947, -99.1018, 1965.0),
                Triple(18.9972, -99.1021, 2045.0),
                Triple(18.9999, -99.1018, 2110.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-tep-1",
                    name = "Inicio del Sendero",
                    description = "Caseta de entrada al Parque Nacional El Tepozteco",
                    latitude = 18.9854,
                    longitude = -99.0997,
                    type = WaypointType.ESTACIONAMIENTO
                ),
                TrailWaypoint(
                    id = "wp-tep-2",
                    name = "Pirámide del Tepozteco",
                    description = "Mirador panorámico y zona arqueológica",
                    latitude = 18.9999,
                    longitude = -99.1018,
                    type = WaypointType.CUMBRE
                )
            )
        ),
        buildTrail(
            id = "mx-nevado-toluca",
            name = "Lagunas del Sol y la Luna (Xinantécatl)",
            stateMexico = "Estado de México",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Recorrido por el cráter del volcán Nevado de Toluca rodeando sus lagunas glaciares.",
            bestSeason = "Octubre a Abril",
            tips = "Supera los 4,200 msnm: camina a paso tranquilo para evitar mal de altura y lleva chamarra cortavientos.",
            durationMinutes = 150,
            coords = listOf(
                Triple(19.1243, -99.7669, 4120.0),
                Triple(19.1195, -99.7640, 4185.0),
                Triple(19.1154, -99.7615, 4245.0),
                Triple(19.1112, -99.7586, 4275.0),
                Triple(19.1079, -99.7574, 4220.0),
                Triple(19.1058, -99.7544, 4210.0),
                Triple(19.1093, -99.7518, 4225.0),
                Triple(19.1117, -99.7565, 4265.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-nev-1",
                    name = "Paso del Quetzal",
                    description = "Punto alto con vista al cráter",
                    latitude = 19.1112,
                    longitude = -99.7586,
                    type = WaypointType.MIRADOR
                ),
                TrailWaypoint(
                    id = "wp-nev-2",
                    name = "Laguna del Sol",
                    description = "Laguna principal del cráter",
                    latitude = 19.1058,
                    longitude = -99.7544,
                    type = WaypointType.AGUA
                )
            )
        ),
        buildTrail(
            id = "mx-chipinque",
            name = "Parque Ecológico Chipinque – Brecha del Chile",
            stateMexico = "Nuevo León",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Clásico sendero regio entre pinos y encinos en la Sierra Madre Oriental con vistas a Monterrey.",
            bestSeason = "Octubre a Abril",
            tips = "Respetar fauna local (osos negros). Mantener comida cerrada y caminar por senderos señalizados.",
            durationMinutes = 135,
            coords = listOf(
                Triple(25.6194, -100.3602, 1280.0),
                Triple(25.6172, -100.3629, 1345.0),
                Triple(25.6143, -100.3658, 1425.0),
                Triple(25.6115, -100.3676, 1510.0),
                Triple(25.6088, -100.3694, 1595.0),
                Triple(25.6061, -100.3712, 1685.0),
                Triple(25.6042, -100.3728, 1755.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-chi-1",
                    name = "Meseta de Chipinque",
                    description = "Inicio de veredas y estacionamiento",
                    latitude = 25.6194,
                    longitude = -100.3602,
                    type = WaypointType.ESTACIONAMIENTO
                ),
                TrailWaypoint(
                    id = "wp-chi-2",
                    name = "Mirador La M",
                    description = "Vista panorámica de la Sierra Madre y Monterrey",
                    latitude = 25.6042,
                    longitude = -100.3728,
                    type = WaypointType.MIRADOR
                )
            )
        ),
        buildTrail(
            id = "mx-izta-joya",
            name = "Iztaccíhuatl – La Joya al Primer Portillo",
            stateMexico = "Estado de México",
            difficulty = TrailDifficulty.DIFICIL,
            notes = "Ruta emblemática de alta montaña en el Parque Nacional Izta-Popo con vistas al Popocatépetl.",
            bestSeason = "Noviembre a Marzo",
            tips = "Requiere registro en CONANP (Paso de Cortés). Clima cambiante; llevar guantes, gorro y linterna frontal.",
            durationMinutes = 240,
            coords = listOf(
                Triple(19.1342, -98.6476, 3960.0),
                Triple(19.1404, -98.6458, 4050.0),
                Triple(19.1465, -98.6435, 4155.0),
                Triple(19.1518, -98.6416, 4240.0),
                Triple(19.1566, -98.6401, 4330.0),
                Triple(19.1604, -98.6389, 4395.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-izta-1",
                    name = "La Joya (Estacionamiento)",
                    description = "Base habitual para ascensos al Iztaccíhuatl",
                    latitude = 19.1342,
                    longitude = -98.6476,
                    type = WaypointType.CAMPAMENTO
                ),
                TrailWaypoint(
                    id = "wp-izta-2",
                    name = "Primer Portillo",
                    description = "Excelente punto de aclimatación con vista al Popo",
                    latitude = 19.1604,
                    longitude = -98.6389,
                    type = WaypointType.MIRADOR
                )
            )
        ),
        buildTrail(
            id = "mx-desierto-leones",
            name = "Desierto de los Leones – Cruz Blanca a San Miguel",
            stateMexico = "Ciudad de México",
            difficulty = TrailDifficulty.FACIL,
            notes = "Sendero húmedo de oyameles ideal para caminar cerca de la CDMX con aire fresco y puentes de madera.",
            bestSeason = "Todo el año",
            tips = "En época de lluvias puede haber lodo; usa calzado con buena tracción.",
            durationMinutes = 125,
            coords = listOf(
                Triple(19.3130, -99.3105, 2945.0),
                Triple(19.3082, -99.3128, 3010.0),
                Triple(19.3029, -99.3144, 3085.0),
                Triple(19.2974, -99.3168, 3165.0),
                Triple(19.2918, -99.3191, 3260.0),
                Triple(19.2869, -99.3210, 3360.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-dl-1",
                    name = "Ex Convento / Cruz Blanca",
                    description = "Acceso principal al bosque",
                    latitude = 19.3130,
                    longitude = -99.3105,
                    type = WaypointType.ESTACIONAMIENTO
                ),
                TrailWaypoint(
                    id = "wp-dl-2",
                    name = "Cerro San Miguel",
                    description = "Ermita y mirador boscoso",
                    latitude = 19.2869,
                    longitude = -99.3210,
                    type = WaypointType.CUMBRE
                )
            )
        ),
        buildTrail(
            id = "mx-pena-bernal",
            name = "Peña de Bernal – Sendero al Mirador",
            stateMexico = "Querétaro",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Ascenso al monolito más famoso de Querétaro con vistas de la Sierra Gorda y el semidesierto.",
            bestSeason = "Octubre a Mayo",
            tips = "Llevar gorra y protector solar; hay poca sombra durante el ascenso.",
            durationMinutes = 75,
            coords = listOf(
                Triple(20.7429, -99.9445, 2085.0),
                Triple(20.7448, -99.9462, 2145.0),
                Triple(20.7465, -99.9479, 2225.0),
                Triple(20.7478, -99.9491, 2310.0),
                Triple(20.7488, -99.9496, 2375.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-pb-1",
                    name = "Mirador La Capilla",
                    description = "Límite de senderismo peatonal sin equipo de escalada",
                    latitude = 20.7488,
                    longitude = -99.9496,
                    type = WaypointType.MIRADOR
                )
            )
        ),
        buildTrail(
            id = "mx-huentitan",
            name = "Barranca de Huentitán – Bajada al Puente de Arcediano",
            stateMexico = "Jalisco",
            difficulty = TrailDifficulty.DIFICIL,
            notes = "Descenso empedrado desde Guadalajara hasta el fondo de la barranca del río Santiago y regreso exigente.",
            bestSeason = "Noviembre a Mayo",
            tips = "Recuerda que lo más pesado es la subida de regreso: guarda agua y energía para el ascenso.",
            durationMinutes = 190,
            coords = listOf(
                Triple(20.7289, -103.3075, 1525.0),
                Triple(20.7332, -103.3052, 1410.0),
                Triple(20.7385, -103.3026, 1275.0),
                Triple(20.7438, -103.2994, 1140.0),
                Triple(20.7484, -103.2962, 1020.0),
                Triple(20.7521, -103.2943, 985.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-hue-1",
                    name = "Mirador Dr. Atl",
                    description = "Punto de partida tradicional en Huentitán",
                    latitude = 20.7289,
                    longitude = -103.3075,
                    type = WaypointType.ESTACIONAMIENTO
                ),
                TrailWaypoint(
                    id = "wp-hue-2",
                    name = "Puente de Arcediano",
                    description = "Fondo de la barranca junto al río",
                    latitude = 20.7521,
                    longitude = -103.2943,
                    type = WaypointType.MIRADOR
                )
            )
        ),
        buildTrail(
            id = "mx-pueblos-mancomunados",
            name = "Sierra Norte – Cuajimoloyas a Benito Juárez",
            stateMexico = "Oaxaca",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Travesía ecoturística entre bosques de niebla, pinos y miradores comunitarios de la Sierra Juárez.",
            bestSeason = "Noviembre a Mayo",
            tips = "Apoya a los guías locales comunitarios y lleva impermeable ligero por la neblina de montaña.",
            durationMinutes = 210,
            coords = listOf(
                Triple(17.1182, -96.4735, 3140.0),
                Triple(17.1246, -96.4792, 3195.0),
                Triple(17.1318, -96.4846, 3110.0),
                Triple(17.1392, -96.4894, 3040.0),
                Triple(17.1465, -96.4945, 2975.0),
                Triple(17.1524, -96.4981, 2920.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-oax-1",
                    name = "San Antonio Cuajimoloyas",
                    description = "Centro ecoturístico comunitario",
                    latitude = 17.1182,
                    longitude = -96.4735,
                    type = WaypointType.CAMPAMENTO
                ),
                TrailWaypoint(
                    id = "wp-oax-2",
                    name = "Mirador El Mirador (Benito Juárez)",
                    description = "Vista sobre los valles de la Sierra Norte",
                    latitude = 17.1524,
                    longitude = -96.4981,
                    type = WaypointType.MIRADOR
                )
            )
        ),
        buildTrail(
            id = "mx-basaseachi",
            name = "Cascada de Basaseachi – Mirador y Fondo",
            stateMexico = "Chihuahua",
            difficulty = TrailDifficulty.MODERADA,
            notes = "Sendero en la Sierra Tarahumara hacia los miradores y la base de una de las cascadas más altas de México.",
            bestSeason = "Julio a Octubre (mayor caudal)",
            tips = "En temporada de lluvias las rocas junto al río están mojadas; precaución al bajar al fondo.",
            durationMinutes = 140,
            coords = listOf(
                Triple(28.1684, -108.2102, 1965.0),
                Triple(28.1671, -108.2131, 1915.0),
                Triple(28.1656, -108.2162, 1840.0),
                Triple(28.1642, -108.2188, 1755.0),
                Triple(28.1628, -108.2205, 1690.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-bas-1",
                    name = "Mirador La Ventana",
                    description = "Vista frontal de la caída de 246 metros",
                    latitude = 28.1656,
                    longitude = -108.2162,
                    type = WaypointType.MIRADOR
                ),
                TrailWaypoint(
                    id = "wp-bas-2",
                    name = "Base de la Cascada",
                    description = "Poza y mirador inferior en la barranca",
                    latitude = 28.1628,
                    longitude = -108.2205,
                    type = WaypointType.AGUA
                )
            )
        ),
        buildTrail(
            id = "mx-sumidero",
            name = "Miradores del Cañón del Sumidero – Los Chiapa",
            stateMexico = "Chiapas",
            difficulty = TrailDifficulty.FACIL,
            notes = "Caminata panorámica sobre las paredes del Cañón del Sumidero observando el río Grijalva.",
            bestSeason = "Noviembre a Mayo",
            tips = "Lleva hidratación, repelente biodegradable y respeta los barandales en zonas de acantilado.",
            durationMinutes = 80,
            coords = listOf(
                Triple(16.8260, -93.0954, 1220.0),
                Triple(16.8289, -93.0962, 1245.0),
                Triple(16.8321, -93.0974, 1270.0),
                Triple(16.8358, -93.0985, 1295.0),
                Triple(16.8392, -93.0992, 1310.0)
            ),
            waypoints = listOf(
                TrailWaypoint(
                    id = "wp-sum-1",
                    name = "Mirador Los Chiapa",
                    description = "Vista espectacular del cañón a más de 1,000 m de altura",
                    latitude = 16.8392,
                    longitude = -93.0992,
                    type = WaypointType.MIRADOR
                )
            )
        )
    )

    private fun buildTrail(
        id: String,
        name: String,
        stateMexico: String,
        difficulty: TrailDifficulty,
        notes: String,
        bestSeason: String,
        tips: String,
        durationMinutes: Int,
        coords: List<Triple<Double, Double, Double>>,
        waypoints: List<TrailWaypoint>
    ): TrailRoute {
        val baseTime = 1_735_689_600_000L
        val points = coords.mapIndexed { idx, (lat, lon, alt) ->
            TrackPoint(
                latitude = lat,
                longitude = lon,
                altitudeMeters = alt,
                timestampMillis = baseTime + idx * 600_000L
            )
        }
        return TrailRoute(
            id = id,
            name = name,
            stateMexico = stateMexico,
            difficulty = difficulty,
            origin = RouteOrigin.MEXICO_CATALOG,
            notes = notes,
            points = points,
            waypoints = waypoints,
            durationMillis = durationMinutes * 60_000L,
            bestSeason = bestSeason,
            tips = tips
        )
    }
}
