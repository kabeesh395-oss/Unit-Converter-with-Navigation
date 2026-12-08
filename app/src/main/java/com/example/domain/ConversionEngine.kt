package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Pure, stateless unit conversion engine kept completely outside UI composables.
 *
 * - Length converts through base unit meter (m): 1 km = 1000 m, 1 mile = 1609.344 m, 1 cm = 0.01 m.
 * - Weight converts through base unit kilogram (kg): 1 kg = 1000 g, 1 lb = 0.45359237 kg.
 * - Temperature converts via exact thermodynamic formulas: F = C * 9/5 + 32, K = C + 273.15.
 * - Rounding is applied strictly at display time via [formatConvertedValue].
 */
object ConversionEngine {

    /** Linear length units relative to 1 meter (m). */
    val lengthUnits: List<UnitDefinition> = listOf(
        UnitDefinition(code = "m", name = "Meter", symbol = "m", factorToBase = 1.0),
        UnitDefinition(code = "km", name = "Kilometer", symbol = "km", factorToBase = 1000.0),
        UnitDefinition(code = "cm", name = "Centimeter", symbol = "cm", factorToBase = 0.01),
        UnitDefinition(code = "mm", name = "Millimeter", symbol = "mm", factorToBase = 0.001),
        UnitDefinition(code = "mile", name = "Mile", symbol = "mi", factorToBase = 1609.344),
        UnitDefinition(code = "yd", name = "Yard", symbol = "yd", factorToBase = 0.9144),
        UnitDefinition(code = "ft", name = "Foot", symbol = "ft", factorToBase = 0.3048),
        UnitDefinition(code = "in", name = "Inch", symbol = "in", factorToBase = 0.0254)
    )

    /** Linear weight units relative to 1 kilogram (kg). */
    val weightUnits: List<UnitDefinition> = listOf(
        UnitDefinition(code = "kg", name = "Kilogram", symbol = "kg", factorToBase = 1.0),
        UnitDefinition(code = "g", name = "Gram", symbol = "g", factorToBase = 0.001),
        UnitDefinition(code = "mg", name = "Milligram", symbol = "mg", factorToBase = 0.000001),
        UnitDefinition(code = "lb", name = "Pound", symbol = "lb", factorToBase = 0.45359237),
        UnitDefinition(code = "oz", name = "Ounce", symbol = "oz", factorToBase = 0.028349523125),
        UnitDefinition(code = "t", name = "Metric Ton", symbol = "t", factorToBase = 1000.0)
    )

    /** Formula-based temperature units. */
    val temperatureUnits: List<UnitDefinition> = listOf(
        UnitDefinition(code = "C", name = "Celsius", symbol = "°C", factorToBase = null),
        UnitDefinition(code = "F", name = "Fahrenheit", symbol = "°F", factorToBase = null),
        UnitDefinition(code = "K", name = "Kelvin", symbol = "K", factorToBase = null)
    )

    val lengthFactorMap: Map<String, Double> =
        lengthUnits.associate { it.code to requireNotNull(it.factorToBase) }

    val weightFactorMap: Map<String, Double> =
        weightUnits.associate { it.code to requireNotNull(it.factorToBase) }

    fun unitsFor(category: ConversionCategory): List<UnitDefinition> = when (category) {
        ConversionCategory.LENGTH -> lengthUnits
        ConversionCategory.WEIGHT -> weightUnits
        ConversionCategory.TEMPERATURE -> temperatureUnits
    }

    fun unitByCode(category: ConversionCategory, code: String): UnitDefinition =
        unitsFor(category).firstOrNull { it.code == code } ?: unitsFor(category).first()

    /**
     * Converts a linear measurement by converting [from] -> base unit -> [to].
     */
    fun convertLinear(
        value: Double,
        from: String,
        to: String,
        factors: Map<String, Double>
    ): Double {
        val fromFactor = factors[from]
            ?: throw IllegalArgumentException("Unsupported source unit: $from")
        val toFactor = factors[to]
            ?: throw IllegalArgumentException("Unsupported target unit: $to")
        if (from == to) return value
        val baseValue = value * fromFactor
        return baseValue / toFactor
    }

    fun celsiusToFahrenheit(c: Double): Double = c * 9.0 / 5.0 + 32.0

    fun fahrenheitToCelsius(f: Double): Double = (f - 32.0) * 5.0 / 9.0

    fun celsiusToKelvin(c: Double): Double = c + 273.15

    fun kelvinToCelsius(k: Double): Double = k - 273.15

    /**
     * Converts between Celsius (C), Fahrenheit (F), and Kelvin (K) via Celsius as the canonical scale.
     */
    fun convertTemperature(value: Double, from: String, to: String): Double {
        if (from == to) return value
        val celsius = when (from) {
            "C" -> value
            "F" -> fahrenheitToCelsius(value)
            "K" -> kelvinToCelsius(value)
            else -> throw IllegalArgumentException("Unsupported source temperature unit: $from")
        }
        return when (to) {
            "C" -> celsius
            "F" -> celsiusToFahrenheit(celsius)
            "K" -> celsiusToKelvin(celsius)
            else -> throw IllegalArgumentException("Unsupported target temperature unit: $to")
        }
    }

    /**
     * Primary pure conversion entrypoint for any [ConversionCategory].
     * Never rounds the returned Double; round only at display time.
     */
    fun convert(
        value: Double,
        category: ConversionCategory,
        fromUnit: String,
        toUnit: String
    ): Double = when (category) {
        ConversionCategory.LENGTH -> convertLinear(value, fromUnit, toUnit, lengthFactorMap)
        ConversionCategory.WEIGHT -> convertLinear(value, fromUnit, toUnit, weightFactorMap)
        ConversionCategory.TEMPERATURE -> convertTemperature(value, fromUnit, toUnit)
    }

    /**
     * Parses raw text input from a TextField into a clean [InputParseResult].
     */
    fun parseNumericInput(raw: String): InputParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return InputParseResult.Empty
        if (trimmed == "-" || trimmed == "." || trimmed == "-." || trimmed == "+") {
            return InputParseResult.Invalid("Enter a valid number (for example: 12.5)")
        }
        val parsed = trimmed.toDoubleOrNull()
        if (parsed == null || parsed.isNaN() || parsed.isInfinite()) {
            return InputParseResult.Invalid("Invalid number. Use digits and at most one decimal point.")
        }
        return InputParseResult.Valid(parsed)
    }

    /**
     * Formats a converted Double for UI display by rounding to at most [decimals] places (default 4)
     * and trimming trailing zeroes without mutating the underlying numeric calculation.
     */
    fun formatConvertedValue(value: Double, decimals: Int = 4): String {
        if (value.isNaN() || value.isInfinite()) return "—"
        val normalized = if (value == 0.0) 0.0 else value
        val absVal = kotlin.math.abs(normalized)
        if (absVal != 0.0 && (absVal >= 1e12 || absVal < 1e-4)) {
            return String.format(Locale.US, "%.4e", normalized)
        }
        val rounded = BigDecimal.valueOf(normalized)
            .setScale(decimals, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val plain = rounded.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    /**
     * Returns a concise formula or equivalence caption for the active unit pair.
     */
    fun formulaDescription(
        category: ConversionCategory,
        fromUnit: String,
        toUnit: String
    ): String {
        val fromDef = unitByCode(category, fromUnit)
        val toDef = unitByCode(category, toUnit)
        if (fromUnit == toUnit) return "1 ${fromDef.symbol} = 1 ${toDef.symbol}"
        return when (category) {
            ConversionCategory.LENGTH, ConversionCategory.WEIGHT -> {
                val unitRate = convert(1.0, category, fromUnit, toUnit)
                "1 ${fromDef.symbol} = ${formatConvertedValue(unitRate, 4)} ${toDef.symbol}"
            }
            ConversionCategory.TEMPERATURE -> when ("$fromUnit->$toUnit") {
                "C->F" -> "°F = (°C × 9/5) + 32"
                "F->C" -> "°C = (°F − 32) × 5/9"
                "C->K" -> "K = °C + 273.15"
                "K->C" -> "°C = K − 273.15"
                "F->K" -> "K = (°F − 32) × 5/9 + 273.15"
                "K->F" -> "°F = (K − 273.15) × 9/5 + 32"
                else -> "${fromDef.symbol} → ${toDef.symbol}"
            }
        }
    }
}
