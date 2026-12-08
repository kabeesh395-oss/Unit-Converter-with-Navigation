package com.example.domain

/**
 * Supported unit conversion categories driven purely by data.
 */
enum class ConversionCategory(
    val routeId: String,
    val title: String,
    val subtitle: String,
    val defaultFromUnit: String,
    val defaultToUnit: String,
    val sampleHint: String
) {
    LENGTH(
        routeId = "length",
        title = "Length",
        subtitle = "Meters, kilometers, miles, feet & more",
        defaultFromUnit = "km",
        defaultToUnit = "m",
        sampleHint = "1 km = 1000 m"
    ),
    WEIGHT(
        routeId = "weight",
        title = "Weight",
        subtitle = "Kilograms, grams, pounds, ounces & tons",
        defaultFromUnit = "kg",
        defaultToUnit = "lb",
        sampleHint = "1 lb = 0.4536 kg"
    ),
    TEMPERATURE(
        routeId = "temperature",
        title = "Temperature",
        subtitle = "Celsius, Fahrenheit & Kelvin scales",
        defaultFromUnit = "C",
        defaultToUnit = "F",
        sampleHint = "°F = (°C × 9/5) + 32"
    );

    companion object {
        fun fromRouteId(routeId: String?): ConversionCategory =
            entries.firstOrNull { it.routeId.equals(routeId, ignoreCase = true) } ?: LENGTH

        fun fromStorageName(name: String?): ConversionCategory =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LENGTH
    }
}

/**
 * Data descriptor for a single measurement unit.
 * Linear units carry [factorToBase]; formula-based units (Temperature) set [factorToBase] to null.
 */
data class UnitDefinition(
    val code: String,
    val name: String,
    val symbol: String,
    val factorToBase: Double? = null
)

/**
 * Pure result of validating and parsing user numeric input.
 */
sealed interface InputParseResult {
    data object Empty : InputParseResult
    data class Valid(val value: Double) : InputParseResult
    data class Invalid(val message: String) : InputParseResult
}
