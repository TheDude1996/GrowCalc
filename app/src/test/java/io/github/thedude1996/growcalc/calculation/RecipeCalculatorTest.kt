package io.github.thedude1996.growcalc.calculation

import io.github.thedude1996.growcalc.model.FertilizerLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test cases from the concept file (section 6). */
class RecipeCalculatorTest {

    // Concept library values (Calcinit type, 18.8 % Ca)
    private val calciumNitrate = Fertilizer("cn", "Calciumnitrat", mapOf(Element.N_NO3 to 14.4, Element.N_NH4 to 1.1, Element.CA to 18.8))
    private val caEdta = Fertilizer("edta", "Ca-EDTA", mapOf(Element.CA to 9.0), chelatedCalcium = true)
    private val epsom = Fertilizer("epsom", "Bittersalz", mapOf(Element.MG to 9.86, Element.S to 13.0))
    private val noWater = WaterProfile()

    private fun target(vararg values: Pair<TargetKey, TargetValue>) = RecipeTarget(values = mapOf(*values))
    private fun exact(v: Double) = TargetValue(v, TargetMode.EXACT)
    private fun RecipeResult.dose(name: String) = components.single { it.fertilizer.name == name }.gPerL
    private fun RecipeResult.row(key: TargetKey) = rows.single { it.key == key }

    @Test
    fun case1_onlyCalciumNitrate() {
        val input = RecipeInput(target(TargetKey.CA to exact(100.0)), noWater, listOf(RecipeComponent(calciumNitrate)), 100.0)
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.532, result.dose("Calciumnitrat"), 0.001)
        assertEquals(76.6, result.actual.getValue(Element.N_NO3), 0.1)
        assertEquals(5.9, result.actual.getValue(Element.N_NH4), 0.1)
        assertEquals(5.40, result.cationsMmol, 0.01)
        assertEquals(0.54, result.ecRaw, 0.01)
        assertEquals(Rating.GOOD, result.row(TargetKey.CA).rating)
        assertEquals(53.2, result.components.single().gPerTank, 0.1)
    }

    @Test
    fun case2_epsomSalt() {
        val input = RecipeInput(target(TargetKey.MG to exact(50.0)), noWater, listOf(RecipeComponent(epsom)), 10.0)
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.507, result.dose("Bittersalz"), 0.001)
        assertEquals(65.9, result.actual.getValue(Element.S), 0.1)
    }

    @Test
    fun case3_couplingMgAndS() {
        val input = RecipeInput(
            target(TargetKey.MG to exact(50.0), TargetKey.S to exact(30.0)),
            noWater, listOf(RecipeComponent(epsom)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.278, result.dose("Bittersalz"), 0.001)
        assertEquals(27.4, result.actual.getValue(Element.MG), 0.1)
        assertEquals(36.1, result.actual.getValue(Element.S), 0.15)
        val coupling = result.warnings.filterIsInstance<RecipeWarning.Coupled>().single()
        assertEquals(TargetKey.S, coupling.first)
        assertEquals(TargetKey.MG, coupling.second)
        assertEquals(1.32, coupling.ratio, 0.01)
    }

    @Test
    fun case4_fixedCalciumNitrate() {
        val input = RecipeInput(
            target(TargetKey.CA to exact(150.0)), noWater,
            listOf(RecipeComponent(calciumNitrate, fixedGl = 0.5), RecipeComponent(caEdta)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.5, result.dose("Calciumnitrat"), 1e-9)
        assertEquals(0.622, result.dose("Ca-EDTA"), 0.001)
        assertEquals(150.0, result.actual.getValue(Element.CA), 0.2)
    }

    @Test
    fun case5_atMostNitrogenLimitsCalcium() {
        val input = RecipeInput(
            target(TargetKey.N_TOTAL to TargetValue(100.0, TargetMode.AT_MOST), TargetKey.CA to exact(150.0)),
            noWater, listOf(RecipeComponent(calciumNitrate)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.645, result.dose("Calciumnitrat"), 0.002)
        assertEquals(121.0, result.actual.getValue(Element.CA), 0.6)
        assertEquals(Rating.BAD, result.row(TargetKey.CA).rating)
        assertEquals(-19.0, result.row(TargetKey.CA).deviationPercent!!, 0.5)
        assertTrue(result.warnings.contains(RecipeWarning.LimitedBy(TargetKey.CA, TargetKey.N_TOTAL)))
    }

    @Test
    fun case6_noSupplier() {
        val input = RecipeInput(
            target(TargetKey.P to exact(40.0), TargetKey.CA to exact(100.0)),
            noWater, listOf(RecipeComponent(calciumNitrate)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertTrue(result.warnings.contains(RecipeWarning.NoSupplier(TargetKey.P)))
        // P is removed from the optimization, Ca is still met
        assertEquals(100.0, result.actual.getValue(Element.CA), 0.2)
    }

    @Test
    fun waterIsSubtractedFromTarget() {
        val water = WaterProfile(values = mapOf(Element.CA to 40.0, Element.MG to 10.0))
        val input = RecipeInput(target(TargetKey.CA to exact(100.0)), water, listOf(RecipeComponent(calciumNitrate)), 10.0)
        val result = RecipeCalculator.optimize(input)

        assertEquals(60.0 / 188.0, result.dose("Calciumnitrat"), 0.001)
        assertEquals(40.0, result.row(TargetKey.CA).water, 1e-9)
    }

    @Test
    fun atMostEcLimitReducesDoses() {
        val input = RecipeInput(
            RecipeTarget(values = mapOf(TargetKey.CA to exact(200.0)), ecMax = 0.8),
            noWater, listOf(RecipeComponent(calciumNitrate)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertTrue(result.ec <= 0.81)
        assertEquals(Rating.BAD, result.row(TargetKey.CA).rating)
    }

    @Test
    fun maxDoseIsRespectedAndReported() {
        val limited = calciumNitrate.copy(maxGl = 0.3)
        val input = RecipeInput(target(TargetKey.CA to exact(100.0)), noWater, listOf(RecipeComponent(limited)), 10.0)
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.3, result.dose("Calciumnitrat"), 1e-9)
        assertTrue(result.warnings.contains(RecipeWarning.AtMaxDose("Calciumnitrat")))
    }

    @Test
    fun nh4ShareWarning() {
        val input = RecipeInput(
            target(TargetKey.N_TOTAL to exact(150.0)), noWater,
            listOf(RecipeComponent(FertilizerLibrary.hakaphosGruen)), 10.0
        )
        val result = RecipeCalculator.optimize(input)

        assertEquals(0.65, result.ratios.nh4Share, 1e-6)
        assertTrue(result.warnings.any { it is RecipeWarning.Nh4ShareTooHigh })
    }

    @Test
    fun stockSolutionAmountsAndPrecipitationWarning() {
        val cn = calciumNitrate.copy(stockGl = 500.0, group = TankGroup.A)
        val mixedUp = epsom.copy(stockGl = 200.0, group = TankGroup.A)
        val input = RecipeInput(target(), noWater, listOf(RecipeComponent(cn, 0.5), RecipeComponent(mixedUp, 0.2)), 100.0)
        val result = RecipeCalculator.evaluate(input, listOf(0.5, 0.2))

        // 0.5 g/l × 100 l = 50 g → 100 ml of a 500 g/l stock (1 ml per liter)
        assertEquals(100.0, result.components[0].stockMlPerTank!!, 1e-9)
        assertTrue(result.warnings.contains(RecipeWarning.PrecipitationRisk("Calciumnitrat", "Bittersalz", TankGroup.A)))
    }

    @Test
    fun chelatedCalciumMayShareStockWithSulfate() {
        val edta = caEdta.copy(stockGl = 100.0, group = TankGroup.B)
        val ep = epsom.copy(stockGl = 200.0, group = TankGroup.B)
        val input = RecipeInput(target(), noWater, listOf(RecipeComponent(edta, 0.2), RecipeComponent(ep, 0.2)), 10.0)
        val result = RecipeCalculator.evaluate(input, listOf(0.2, 0.2))

        assertTrue(result.warnings.none { it is RecipeWarning.PrecipitationRisk })
    }

    @Test
    fun solubilityWarning() {
        val ks = FertilizerLibrary.potassiumSulfate.copy(stockGl = 150.0)
        val input = RecipeInput(target(), noWater, listOf(RecipeComponent(ks, 0.2)), 10.0)
        val result = RecipeCalculator.evaluate(input, listOf(0.2))

        assertTrue(result.warnings.contains(RecipeWarning.SolubilityExceeded(ks.name, 150.0, 110.0)))
    }

    @Test
    fun ionBalanceWarningForIncompleteAnalysis() {
        // Without the sulfate estimate a label without anions leaves the balance open
        val cationsOnly = Fertilizer("x", "Nur Kationen", mapOf(Element.K to 40.0), estimateSulfate = false)
        val input = RecipeInput(target(), noWater, listOf(RecipeComponent(cationsOnly, 0.5)), 10.0)
        val result = RecipeCalculator.evaluate(input, listOf(0.5))
        assertTrue(result.warnings.any { it is RecipeWarning.IonBalance })

        // With the estimate the gap is counted as sulfate and reported as such
        val estimated = RecipeCalculator.evaluate(
            input.copy(components = listOf(RecipeComponent(cationsOnly.copy(estimateSulfate = true), 0.5))), listOf(0.5)
        )
        assertTrue(estimated.warnings.none { it is RecipeWarning.IonBalance })
        assertTrue(estimated.warnings.any { it is RecipeWarning.SulfateEstimated })
    }

    @Test
    fun liquidDoseInMl() {
        val liquid = Fertilizer("l", "Flüssig", mapOf(Element.MG to 5.0), liquid = true, densityGml = 1.25)
        val input = RecipeInput(target(), noWater, listOf(RecipeComponent(liquid, 1.25)), 10.0)
        val result = RecipeCalculator.evaluate(input, listOf(1.25))

        assertEquals(1.0, result.components.single().mlPerL!!, 1e-9)
        assertEquals(10.0, result.components.single().mlPerTank!!, 1e-9)
        assertEquals(62.5, result.actual.getValue(Element.MG), 1e-9)
    }

    @Test
    fun calibrationUsesMedianOfLastFive() {
        val measurements = listOf(9.0 to 1.0, 1.1 to 1.0, 1.2 to 1.0, 1.0 to 1.0, 1.3 to 1.0, 1.05 to 1.0)
        assertEquals(1.1, RecipeCalculator.calibrationFactor(measurements), 1e-9)
        assertEquals(1.0, RecipeCalculator.calibrationFactor(emptyList()), 1e-9)
    }

    @Test
    fun ratiosAndComponentEc() {
        val withEc = calciumNitrate.copy(ecPerGl = 1.2)
        val input = RecipeInput(target(), WaterProfile(ec = 0.3), listOf(RecipeComponent(withEc, 0.5)), 10.0)
        val result = RecipeCalculator.evaluate(input, listOf(0.5))

        assertEquals(0.9, result.ecFromComponents!!, 1e-9)
        assertNull(result.ratios.caToMg)
        assertEquals(77.5, result.ratios.nTotal, 1e-9)
    }

    @Test
    fun libraryConvertsOxides() {
        val cal = FertilizerLibrary.haifaCalGg
        assertEquals(18.94, cal.percent(Element.CA), 0.01)
        assertEquals(TankGroup.A, cal.group)
        assertEquals(19.92, FertilizerLibrary.hakaphosRot.percent(Element.K), 0.01)
        assertEquals(5.24, FertilizerLibrary.hakaphosRot.percent(Element.P), 0.01)
        assertNotNull(FertilizerLibrary.builtIn.find { it.id == FertilizerLibrary.CANNA_MONO_TRACE })
    }

    @Test
    fun libraryMatchesGhfAndMonoTraceLabels() {
        val grow = FertilizerLibrary.ghfGrow
        assertEquals(21.0, grow.percent(Element.N_NO3) + grow.percent(Element.N_NH4), 1e-9)
        assertEquals(1.21, grow.percent(Element.MG), 0.01) // 2 % MgO
        assertEquals(9.6, grow.percent(Element.S), 1e-9)
        assertEquals(TankGroup.B, grow.group)

        // Labels state the Mg content as element too: Hybrids (3.6), Booster PK+ (5)
        assertEquals(3.6, FertilizerLibrary.ghfHybrids.percent(Element.MG), 0.05)
        assertEquals(5.0, FertilizerLibrary.ghfBoosterPk.percent(Element.MG), 0.1)
        assertEquals(13.09, FertilizerLibrary.ghfBoosterPk.percent(Element.P), 0.01)

        val trace = FertilizerLibrary.cannaMonoTrace
        assertEquals(0.056, trace.percent(Element.FE), 1e-9) // 0.042 % DTPA + 0.014 % EDDHA
        assertEquals(1.009, trace.effectiveDensity, 1e-9)
        FertilizerLibrary.builtIn.forEach { assertTrue(it.name, !it.incomplete) }
    }

    @Test
    fun monoTraceDoseGivesTraceElementsPerLitre() {
        // 1 ml/l × 1.009 g/ml × 0.056 % Fe = 0.565 mg/l Fe
        val result = RecipeCalculator.evaluate(
            RecipeInput(
                RecipeTarget("t", emptyMap()), WaterProfile("w", emptyMap()),
                listOf(RecipeComponent(FertilizerLibrary.cannaMonoTrace)), 10.0
            ),
            listOf(1.009)
        )
        assertEquals(0.565, result.actual.getValue(Element.FE), 0.001)
        assertEquals(1.0, result.components.single().mlPerL!!, 1e-9)
    }

    @Test
    fun realisticBloomRecipeHitsMainTargets() {
        val input = RecipeInput(
            target(
                TargetKey.N_TOTAL to exact(160.0), TargetKey.P to exact(50.0), TargetKey.K to exact(250.0),
                TargetKey.CA to exact(140.0), TargetKey.MG to exact(50.0)
            ),
            WaterProfile(values = mapOf(Element.CA to 20.0, Element.MG to 5.0)),
            listOf(
                RecipeComponent(FertilizerLibrary.haifaCalGg),
                RecipeComponent(FertilizerLibrary.haifaMkp),
                RecipeComponent(FertilizerLibrary.potassiumSulfate),
                RecipeComponent(FertilizerLibrary.epsomSalt),
                RecipeComponent(FertilizerLibrary.hakaphosRot)
            ),
            20.0
        )
        val result = RecipeCalculator.optimize(input)

        listOf(TargetKey.P, TargetKey.K, TargetKey.CA, TargetKey.MG).forEach {
            assertEquals(it.name, Rating.GOOD, result.row(it).rating)
        }
        assertTrue(result.components.all { it.gPerL >= 0 })
    }

    @Test
    fun undeclaredAnions_estimatedAsSulfate() {
        // Hakaphos Rot: NH4 + K + Mg = 10.65 mmol/g, NO3 + H2PO4 = 3.83 mmol/g → 6.82 mmol/g sulfate = 10.93 % S
        val rot = FertilizerLibrary.hakaphosRot
        assertEquals(10.93, rot.estimatedSulfurPercent, 0.01)
        assertEquals(rot.estimatedSulfurPercent, rot.percent(Element.S), 1e-12)
        assertEquals(rot.declaredCharge(+1), rot.declaredCharge(-1) + rot.mgPerGram(Element.S) / Element.S.mgPerMmolCharge!!, 1e-9)

        // Booster PK+ 0-30-27 (8.2 MgO): plausible for MKP + K/Mg sulfates
        assertEquals(8.9, FertilizerLibrary.ghfBoosterPk.estimatedSulfurPercent, 0.1)
        assertTrue(FertilizerLibrary.ghfHybrids.estimatedSulfurPercent > 0)

        // Complete labels, declared sulfur, chelated calcium and trace-only products stay unchanged
        listOf(
            FertilizerLibrary.haifaCalGg, FertilizerLibrary.haifaMkp, FertilizerLibrary.potassiumSulfate,
            FertilizerLibrary.epsomSalt, FertilizerLibrary.ghfGrow, FertilizerLibrary.caEdta, FertilizerLibrary.cannaMonoTrace
        ).forEach { assertEquals(it.name, 0.0, it.estimatedSulfurPercent, 1e-12) }

        assertEquals(0.0, rot.copy(estimateSulfate = false).percent(Element.S), 1e-12)
    }

    @Test
    fun bloomRecipe_ionBalanceClosesWithEstimatedSulfateAndBicarbonate() {
        val components = listOf(
            FertilizerLibrary.haifaCalGg, FertilizerLibrary.haifaMkp, FertilizerLibrary.hakaphosRot,
            FertilizerLibrary.epsomSalt, FertilizerLibrary.potassiumSulfate
        ).map { RecipeComponent(it) }
        val target = target(
            TargetKey.N_TOTAL to exact(160.0), TargetKey.P to exact(50.0), TargetKey.K to exact(250.0),
            TargetKey.CA to exact(140.0), TargetKey.MG to exact(50.0)
        )

        // Water with Ca/Mg only: the fertilizers balance, the water's missing bicarbonate is reported
        val withoutHco3 = RecipeCalculator.optimize(
            RecipeInput(target, WaterProfile(values = mapOf(Element.CA to 20.0, Element.MG to 5.0)), components, 100.0)
        )
        assertTrue(withoutHco3.warnings.none { it is RecipeWarning.IonBalance })
        val water = withoutHco3.warnings.filterIsInstance<RecipeWarning.WaterAnionsMissing>().single()
        assertEquals((20.0 / 20.039 + 5.0 / 12.153) * 61.017, water.hco3MgL, 0.1)
        assertEquals(FertilizerLibrary.hakaphosRot.name,
            withoutHco3.warnings.filterIsInstance<RecipeWarning.SulfateEstimated>().single().name)
        TargetKey.entries.filter { target.valueFor(it) != null }.forEach {
            assertEquals(it.name, Rating.GOOD, withoutHco3.row(it).rating)
        }

        // With the bicarbonate entered, cations and anions match within 1 %
        val withHco3 = RecipeCalculator.optimize(
            RecipeInput(
                target,
                WaterProfile(values = mapOf(Element.CA to 20.0, Element.MG to 5.0, Element.HCO3 to water.hco3MgL)),
                components, 100.0
            )
        )
        assertEquals(0.0, (withHco3.cationsMmol - withHco3.anionsMmol) / withHco3.cationsMmol, 0.01)
        assertTrue(withHco3.warnings.none { it is RecipeWarning.WaterAnionsMissing })
    }
}
