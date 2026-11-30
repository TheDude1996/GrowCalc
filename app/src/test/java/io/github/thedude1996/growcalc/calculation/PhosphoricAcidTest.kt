package io.github.thedude1996.growcalc.calculation

import io.github.thedude1996.growcalc.model.FertilizerLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhosphoricAcidTest {

    private val acid30 = PhosphoricAcid.fertilizer("a", "Phosphorsäure 30 %", 30.0)

    /** g/l for a dose in ml/l. */
    private fun gPerL(f: Fertilizer, mlPerL: Double) = mlPerL * f.effectiveDensity

    private fun evaluate(water: WaterProfile, mlPerL: Double): RecipeResult = RecipeCalculator.evaluate(
        RecipeInput(RecipeTarget(), water, listOf(RecipeComponent(acid30)), 10.0), listOf(gPerL(acid30, mlPerL))
    )

    @Test
    fun densityFromTable() {
        assertEquals(1.18, PhosphoricAcid.density(30.0), 0.005)
        assertEquals(1.69, PhosphoricAcid.density(85.0), 0.01)
        assertEquals((1.579 + 1.633) / 2, PhosphoricAcid.density(77.5), 1e-9) // interpolated
        assertEquals(PhosphoricAcid.density(85.0), PhosphoricAcid.density(95.0), 1e-9) // clamped to the table
    }

    @Test
    fun compositionFromConcentration() {
        assertEquals(9.48, PhosphoricAcid.phosphorusPercent(30.0), 0.01)
        assertEquals(26.87, PhosphoricAcid.phosphorusPercent(85.0), 0.01)
        assertEquals(1.181, acid30.effectiveDensity, 1e-9)
        assertTrue(acid30.liquid)
        assertEquals(TankGroup.B, acid30.group)
        // Not via the label heuristics: no sulfur, no plausibility check
        assertEquals(0.0, acid30.percent(Element.S), 1e-12)
        assertNull(acid30.labelChargeGapPercent)
    }

    @Test
    fun referenceDose_1mlPer10l() {
        // 30 % H3PO4, 1 ml per 10 l → 0.36 mmol/l → about 11 mg/l P or 26 mg/l P2O5
        val actual = RecipeCalculator.forward(WaterProfile(), listOf(acid30), listOf(gPerL(acid30, 0.1)))
        val p = actual.getValue(Element.P)
        assertEquals(0.36, p / 30.974, 0.005)
        assertEquals(11.2, p, 0.1)
        assertEquals(25.6, Oxide.P2O5.fromElement(p), 0.2)
        assertEquals(0.0, actual.getValue(Element.S), 1e-12)
    }

    @Test
    fun acidNeutralizesBicarbonate_balanceStaysClosed() {
        // Water with 1 mmol/l Ca²⁺ and 1 mmol/l HCO3⁻
        val water = WaterProfile(values = mapOf(Element.CA to 20.039, Element.HCO3 to 61.017))
        val result = evaluate(water, 0.1)
        val protons = gPerL(acid30, 0.1) * PhosphoricAcid.protonsMmolPerGram(acid30)

        assertEquals(61.017 - protons * 61.017, result.actual.getValue(Element.HCO3), 1e-6)
        assertEquals(result.cationsMmol, result.anionsMmol, 1e-9)
        val w = result.warnings.filterIsInstance<RecipeWarning.AcidNeutralization>().single()
        assertEquals(protons * 61.017, w.neutralizedMgL, 1e-6)
        assertEquals(0.0, w.excessMmol, 1e-12)
        assertTrue(result.warnings.none { it is RecipeWarning.IonBalance })
    }

    @Test
    fun acidBeyondBicarbonate_isReportedAsExcess() {
        // Only 0.164 mmol/l HCO3, the acid brings 0.36 mmol/l protons
        val water = WaterProfile(values = mapOf(Element.CA to 3.28, Element.HCO3 to 10.0))
        val result = evaluate(water, 0.1)

        assertEquals(0.0, result.actual.getValue(Element.HCO3), 1e-9)
        val w = result.warnings.filterIsInstance<RecipeWarning.AcidNeutralization>().single()
        assertEquals(0.36 - 10.0 / 61.017, w.excessMmol, 0.005)
        // Free H⁺ is counted as cation, so the balance still closes
        assertEquals(result.cationsMmol, result.anionsMmol, 0.01)
    }

    @Test
    fun withoutBicarbonateInWater_noNeutralizationNotice() {
        val result = evaluate(WaterProfile(), 0.1)
        assertTrue(result.warnings.none { it is RecipeWarning.AcidNeutralization })
    }

    @Test
    fun libraryEntry() {
        val lib = FertilizerLibrary.phosphoricAcid
        assertEquals(PhosphoricAcid.DEFAULT_CONCENTRATION, lib.acidConcentration!!, 1e-12)
        assertTrue(FertilizerLibrary.builtIn.contains(lib))
    }
}
