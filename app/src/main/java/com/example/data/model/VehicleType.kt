package com.example.data.model

enum class VehicleType(
    val code: String,
    val displayName: String,
    val subtitle: String,
    val colorHex: Long
) {
    MOTO("MOTO", "Moto", "Motocicletas lineales", 0xFF0D9488),
    MOTOTAXI("MOTOTAXI", "Mototaxi", "Trimotos de pasajeros", 0xFFDC2626),
    AUTO("AUTO", "Auto", "Sedanes, hatchbacks y SUV particulares", 0xFF7C3AED),
    TAXI("TAXI", "Taxi", "Autos con casquete o franja de servicio urbano", 0xFFB45309),
    CAMIONETA("CAMIONETA", "Camioneta", "Pickups, furgonetas ligeras y minivans rurales", 0xFF0369A1),
    COMBI("COMBI", "Combi", "Combis y cústers de transporte urbano", 0xFF2563EB),
    MICROBUS("MICROBUS", "Microbús", "Buses urbanos e interprovinciales", 0xFF0E7490),
    CAMION("CAMION", "Camión", "Camiones de carga mediana y pesada", 0xFF475569);

    companion object {
        fun fromCode(code: String): VehicleType = when (val normalized = code.trim().uppercase()) {
            "CUSTER" -> COMBI
            "BUS" -> MICROBUS
            else -> valueOf(normalized)
        }
    }
}
