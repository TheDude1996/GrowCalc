package io.github.thedude1996.growcalc.calculation

import io.github.thedude1996.growcalc.model.WaterLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WaterLibraryTest {

    private val water = WaterLibrary.freiburg1

    @Test
    fun freiburg1_ionsConvertedToElements() {
        // badenova analysis 02.09.2025, supply district 1
        assertEquals(31.3, water.mgL(Element.CA), 1e-9)
        assertEquals(3.6, water.mgL(Element.MG), 1e-9)
        assertEquals(3.10, water.mgL(Element.S), 0.01)       // sulfate 9.3 mg/l
        assertEquals(2.39, water.mgL(Element.N_NO3), 0.01)   // nitrate 10.6 mg/l
        assertEquals(103.7, water.mgL(Element.HCO3), 0.1)    // KS4.3 = 1.7 mmol/l
        assertEquals(0.24, water.ec, 1e-9)
    }

    @Test
    fun freiburg1_ionBalanceCloses() {
        val actual = RecipeCalculator.forward(water, emptyList(), emptyList())
        val cations = Element.entries.filter { it.charge > 0 }.sumOf { (actual[it] ?: 0.0) / it.mgPerMmolCharge!! }
        val anions = Element.entries.filter { it.charge < 0 }.sumOf { (actual[it] ?: 0.0) / it.mgPerMmolCharge!! }
        // Total hardness 0.93 mmol/l = Ca + Mg in mmol/l
        assertEquals(0.93, 31.3 / 40.078 + 3.6 / 24.305, 0.01)
        assertTrue("cations $cations, anions $anions", abs(cations - anions) / cations < 0.06)
    }

    @Test
    fun freiburg1_noWaterWarnings() {
        val result = RecipeCalculator.evaluate(RecipeInput(RecipeTarget(), water, emptyList(), 10.0), emptyList())
        assertTrue(result.warnings.none { it is RecipeWarning.WaterAnionsMissing })
    }
}
