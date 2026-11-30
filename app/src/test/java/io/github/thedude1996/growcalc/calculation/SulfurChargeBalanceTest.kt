package io.github.thedude1996.growcalc.calculation

import io.github.thedude1996.growcalc.model.FertilizerLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Reference values of the check list "Schwefel-Berechnung über Ladungsbilanz": sulfur from the charge gap of a label
 * (cations − anions, sulfate counted with charge 2, phosphate with 1, urea and chelates not at all).
 */
class SulfurChargeBalanceTest {

    /** EU label: N forms as element, P2O5/K2O/MgO/SO3 as oxides. */
    private fun euLabel(no3: Double, nh4: Double, p2o5: Double, k2o: Double, mgo: Double = 0.0, so3: Double = 0.0) =
        Fertilizer(
            "eu", "EU label",
            listOfNotNull(
                Element.N_NO3 to no3, Element.N_NH4 to nh4,
                Element.P to Oxide.P2O5.toElement(p2o5), Element.K to Oxide.K2O.toElement(k2o),
                (Element.MG to Oxide.MGO.toElement(mgo)).takeIf { mgo > 0 },
                (Element.S to Oxide.SO3.toElement(so3)).takeIf { so3 > 0 }
            ).toMap()
        )

    /** mg/l of sulfur at 1 g/l. */
    private fun sulfurAt1gL(f: Fertilizer): Double = RecipeCalculator.forward(WaterProfile(), listOf(f), listOf(1.0)).getValue(Element.S)

    @Test
    fun hakaphosRot_sulfurCalculatedFromGap() {
        val rot = euLabel(no3 = 3.0, nh4 = 5.0, p2o5 = 12.0, k2o = 24.0, mgo = 4.0)
        assertEquals(10.9, rot.estimatedSulfurPercent, 0.05)
        assertEquals(109.0, sulfurAt1gL(rot), 1.0)
        // Library entry is the same label
        assertEquals(rot.estimatedSulfurPercent, FertilizerLibrary.hakaphosRot.estimatedSulfurPercent, 1e-9)
    }

    @Test
    fun hakaphosGruen_declaredSo3_andBalanceAgrees() {
        val gruen = FertilizerLibrary.hakaphosGruen
        // 27 % SO3 × 0.4005 = 10.8 % S, declared → no estimate on top
        assertEquals(10.81, gruen.percent(Element.S), 0.01)
        assertEquals(0.0, gruen.estimatedSulfurPercent, 1e-12)
        assertEquals(108.0, sulfurAt1gL(gruen), 1.0)
        // The label balances to about 0.4 % → plausible
        assertEquals(0.4, abs(gruen.labelChargeGapPercent!!), 0.1)
        // Without the declared sulfur the balance gives 10.7 %
        val withoutS = gruen.copy(analysis = gruen.analysis - Element.S)
        assertEquals(10.7, withoutS.estimatedSulfurPercent, 0.05)
    }

    @Test
    fun ghfHybrids_euLabel_sulfurCalculated() {
        // Label states Mg as element (3.6), the rest as oxides
        val hybrids = Fertilizer(
            "h", "Hybrids",
            mapOf(
                Element.N_NO3 to 10.0, Element.N_NH4 to 5.0,
                Element.P to Oxide.P2O5.toElement(7.0), Element.K to Oxide.K2O.toElement(22.0), Element.MG to 3.6
            )
        )
        assertEquals(4.9, hybrids.estimatedSulfurPercent, 0.05)
        assertEquals(49.0, sulfurAt1gL(hybrids), 1.0)
    }

    @Test
    fun ghfHybrids_usLabel_elementValuesNotConvertedAgain() {
        // US label: Mg and S already as elements
        val us = Fertilizer(
            "us", "Hybrids US",
            mapOf(
                Element.N_NO3 to 10.0, Element.N_NH4 to 5.0,
                Element.P to Oxide.P2O5.toElement(7.0), Element.K to Oxide.K2O.toElement(22.0),
                Element.MG to 3.0, Element.S to 4.0
            )
        )
        assertEquals(3.0, us.percent(Element.MG), 1e-12)
        assertEquals(4.0, us.percent(Element.S), 1e-12) // declared, not 4 × 0.4005 and no estimate on top
        assertEquals(40.0, sulfurAt1gL(us), 1e-9)
        assertTrue(abs(us.labelChargeGapPercent!!) < Fertilizer.LABEL_MISMATCH_PERCENT)
        // Balance without the declared S gives 4.1 %
        assertEquals(4.1, us.copy(analysis = us.analysis - Element.S).estimatedSulfurPercent, 0.05)
    }

    @Test
    fun phosphoricAcid_noSulfur_andDoseMatchesReference() {
        // 30 % H3PO4 (97.99 g/mol, 1 P): 9.48 % P, density 1.18 g/ml
        val acid = Fertilizer(
            "h3po4", "Phosphorsäure 30 %", mapOf(Element.P to 30.0 * 30.974 / 97.994),
            liquid = true, densityGml = 1.18
        )
        assertEquals(0.0, acid.estimatedSulfurPercent, 1e-12) // anions only: negative gap → no sulfur
        assertNull(acid.labelChargeGapPercent)

        // 1 ml per 10 l = 0.1 ml/l = 0.118 g/l
        val actual = RecipeCalculator.forward(WaterProfile(), listOf(acid), listOf(0.1 * 1.18))
        val p = actual.getValue(Element.P)
        assertEquals(0.36, p / 30.974, 0.005) // mmol/l
        assertEquals(11.2, p, 0.1)
        assertEquals(25.6, Oxide.P2O5.fromElement(p), 0.2)
        assertEquals(0.0, actual.getValue(Element.S), 1e-12)
    }

    @Test
    fun commonMistakes() {
        // SO3 must be converted to S (not 27 %), SO4 is never shown
        assertEquals(27.0 * 0.4005, FertilizerLibrary.hakaphosGruen.percent(Element.S), 1e-9)
        // Gap is divided by the sulfate charge 2: 16.03 mg S per mmol charge, not 32.06
        assertEquals(32.06 / 2, Element.S.mgPerMmolCharge!!, 0.001)
        // Negative gap (more anions) never gives negative sulfur
        val nitrateOnly = Fertilizer("n", "Nitrat", mapOf(Element.N_NO3 to 10.0))
        assertEquals(0.0, nitrateOnly.percent(Element.S), 1e-12)
        // Rounding noise of a complete label is ignored (MKP: 0.2 % gap)
        assertEquals(0.0, FertilizerLibrary.haifaMkp.estimatedSulfurPercent, 1e-12)
    }

    @Test
    fun ghfGrow_officialAnalysisBalances() {
        // 21-5-10 + 2 MgO: cations 1.247, anions without S 0.634 mol per 100 g → 9.82 % S, declared 9.6 %
        val grow = FertilizerLibrary.ghfGrow
        assertEquals(1.247, grow.declaredCharge(+1) / 10, 0.001)
        assertEquals(9.82, grow.copy(analysis = grow.analysis - Element.S).estimatedSulfurPercent, 0.02)
        assertEquals(1.1, grow.labelChargeGapPercent!!, 0.2)

        val input = RecipeInput(RecipeTarget(), WaterProfile(), listOf(RecipeComponent(grow)), 10.0)
        assertTrue(RecipeCalculator.evaluate(input, listOf(1.0)).warnings.none { it is RecipeWarning.LabelChargeMismatch })
    }

    @Test
    fun labelThatDoesNotBalance_isFlagged() {
        // Misprinted GHF Grow bag: 6 % MgO instead of 2 % → about 15 % more cations than anions
        val misprint = FertilizerLibrary.ghfGrow.let {
            it.copy(analysis = it.analysis + (Element.MG to Oxide.MGO.toElement(6.0)))
        }
        val gap = misprint.labelChargeGapPercent!!
        assertEquals(14.7, gap, 0.3)

        val input = RecipeInput(RecipeTarget(), WaterProfile(), listOf(RecipeComponent(misprint)), 10.0)
        val warning = RecipeCalculator.evaluate(input, listOf(1.0)).warnings
            .filterIsInstance<RecipeWarning.LabelChargeMismatch>().single()
        assertEquals(gap, warning.gapPercent, 1e-9)
    }
}
