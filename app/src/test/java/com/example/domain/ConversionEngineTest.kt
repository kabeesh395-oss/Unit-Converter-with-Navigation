package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionEngineTest {

    @Test
    fun `length conversions match standard base unit factors`() {
        assertEquals(1000.0, ConversionEngine.convert(1.0, ConversionCategory.LENGTH, "km", "m"), 1e-6)
        assertEquals(1609.344, ConversionEngine.convert(1.0, ConversionCategory.LENGTH, "mile", "m"), 1e-6)
        assertEquals(100.0, ConversionEngine.convert(1.0, ConversionCategory.LENGTH, "m", "cm"), 1e-6)
        assertEquals(1.609344, ConversionEngine.convert(1.0, ConversionCategory.LENGTH, "mile", "km"), 1e-6)
        assertEquals(12.0, ConversionEngine.convert(1.0, ConversionCategory.LENGTH, "ft", "in"), 1e-6)
        assertEquals(42.5, ConversionEngine.convert(42.5, ConversionCategory.LENGTH, "m", "m"), 1e-9)
    }

    @Test
    fun `weight conversions match standard base unit factors`() {
        assertEquals(1000.0, ConversionEngine.convert(1.0, ConversionCategory.WEIGHT, "kg", "g"), 1e-6)
        assertEquals(0.45359237, ConversionEngine.convert(1.0, ConversionCategory.WEIGHT, "lb", "kg"), 1e-8)
        assertEquals(16.0, ConversionEngine.convert(1.0, ConversionCategory.WEIGHT, "lb", "oz"), 1e-6)
        assertEquals(1000.0, ConversionEngine.convert(1.0, ConversionCategory.WEIGHT, "t", "kg"), 1e-6)
    }

    @Test
    fun `temperature conversions match exact thermodynamic formulas`() {
        assertEquals(212.0, ConversionEngine.celsiusToFahrenheit(100.0), 1e-6)
        assertEquals(32.0, ConversionEngine.celsiusToFahrenheit(0.0), 1e-6)
        assertEquals(-40.0, ConversionEngine.celsiusToFahrenheit(-40.0), 1e-6)
        assertEquals(100.0, ConversionEngine.fahrenheitToCelsius(212.0), 1e-6)
        assertEquals(273.15, ConversionEngine.convert(0.0, ConversionCategory.TEMPERATURE, "C", "K"), 1e-6)
        assertEquals(373.15, ConversionEngine.convert(212.0, ConversionCategory.TEMPERATURE, "F", "K"), 1e-6)
        assertEquals(-459.67, ConversionEngine.convert(0.0, ConversionCategory.TEMPERATURE, "K", "F"), 1e-2)
    }

    @Test
    fun `numeric input parser validates empty valid and invalid inputs`() {
        assertEquals(InputParseResult.Empty, ConversionEngine.parseNumericInput(""))
        assertEquals(InputParseResult.Empty, ConversionEngine.parseNumericInput("   "))

        val valid = ConversionEngine.parseNumericInput(" -12.75 ")
        assertTrue(valid is InputParseResult.Valid)
        assertEquals(-12.75, (valid as InputParseResult.Valid).value, 1e-9)

        assertTrue(ConversionEngine.parseNumericInput("abc") is InputParseResult.Invalid)
        assertTrue(ConversionEngine.parseNumericInput("12.3.4") is InputParseResult.Invalid)
        assertTrue(ConversionEngine.parseNumericInput("NaN") is InputParseResult.Invalid)
        assertTrue(ConversionEngine.parseNumericInput("Infinity") is InputParseResult.Invalid)
        assertTrue(ConversionEngine.parseNumericInput("-") is InputParseResult.Invalid)
    }

    @Test
    fun `display formatting rounds to four decimals and trims trailing zeros`() {
        assertEquals("1000", ConversionEngine.formatConvertedValue(1000.0))
        assertEquals("3.1416", ConversionEngine.formatConvertedValue(3.14159265))
        assertEquals("0.4536", ConversionEngine.formatConvertedValue(0.45359237))
        assertEquals("0", ConversionEngine.formatConvertedValue(-0.0))
        assertEquals("-40", ConversionEngine.formatConvertedValue(-40.0))
    }
}
