package io.github.thedude1996.growcalc.calculation

import io.github.thedude1996.growcalc.model.FeedProgram
import io.github.thedude1996.growcalc.model.FeedWeek
import io.github.thedude1996.growcalc.model.FertilizerLibrary
import io.github.thedude1996.growcalc.model.NutrientComponent
import io.github.thedude1996.growcalc.model.NutrientDataProvider
import io.github.thedude1996.growcalc.model.NutrientProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NutrientCalculatorTest {

    private val grow = NutrientComponent("Grow", 1.0, "g", NutrientProfile(n = 24.0, mg = 1.2))
    private val calcium = NutrientComponent(NutrientCalculator.CALCIUM, 0.3, "g", NutrientProfile(ca = 9.0))
    private val noWater = WaterInput(ca = 0.0, mg = 0.0, ec = 0.0)

    private val feedWeek = FeedWeek("Woche 1", 1.2, listOf(grow, calcium))
    private val flushWeek = FeedWeek("Flush", 0.2, emptyList())
    private val ghfLike = FeedProgram("GHF", listOf(feedWeek, flushWeek))
    private val withoutCalcium = FeedProgram("Other", listOf(FeedWeek("Woche 1", 1.2, listOf(grow))))

    @Test
    fun ratioMode_correctsMagnesiumAndCalcium() {
        val result = NutrientCalculator.calculate(ghfLike, feedWeek, noWater, 10.0, CaMgMode.RATIO_3_0)

        // Grow 1 g/L × 1.2 % = 12 mg/L Mg → corrected to 20 mg/L with Bittersalz
        assertEquals(12.0, result.waterAnalysis.fertMg, 1e-9)
        assertEquals(8.0, result.waterAnalysis.epsomMg, 1e-9)
        assertEquals(20.0, result.analysis.mg.total, 1e-9)

        // 20 mg/L Mg × 3 = 60 mg/L Ca → 60 / 90 mg per gram
        assertEquals(60.0, result.analysis.ca.total, 1e-9)
        assertEquals(60.0 / 90.0, result.waterAnalysis.finalCaDosage, 1e-9)
        assertEquals(3.0, result.analysis.finalRatio, 1e-9)

        val epsom = result.components.single { it.name == "Bittersalz" }
        assertEquals(8.0 / 98.0 * 10.0, epsom.amountTotal, 1e-9)
        assertEquals(ComponentKind.ADDITIVE, epsom.kind)
    }

    @Test
    fun ratioMode_waterCalciumReducesDosage() {
        val water = WaterInput(ca = 40.0, mg = 10.0, ec = 0.4)
        val result = NutrientCalculator.calculate(ghfLike, feedWeek, water, 1.0, CaMgMode.RATIO_3_0)

        // Mg: 10 water + 12 fertilizer = 22 → no Bittersalz, target Ca = 66
        assertTrue(result.components.none { it.name == "Bittersalz" })
        assertEquals(26.0, result.waterAnalysis.extraCaNeeded, 1e-9)
        assertEquals(3.0, result.analysis.finalRatio, 1e-9)
        assertEquals(1.6, result.totalEc, 1e-9)
    }

    @Test
    fun manufacturerMode_usesTableDosage() {
        val result = NutrientCalculator.calculate(ghfLike, feedWeek, noWater, 1.0, CaMgMode.MANUFACTURER)

        assertTrue(result.components.none { it.name == "Bittersalz" })
        assertEquals(0.3, result.components.single { it.name == NutrientCalculator.CALCIUM }.amountTotal, 1e-9)
        assertEquals(27.0, result.analysis.ca.total, 1e-9)
    }

    @Test
    fun flushWeek_withNonZeroEc_addsNothing() {
        val result = NutrientCalculator.calculate(ghfLike, flushWeek, noWater, 10.0, CaMgMode.RATIO_3_0)

        assertTrue(result.isFlush)
        assertTrue(result.components.isEmpty())
    }

    @Test
    fun programWithoutCalcium_fallsBackToManufacturerMode() {
        assertFalse(NutrientCalculator.supportsRatioMode(withoutCalcium))

        val week = withoutCalcium.weeks[0]
        val result = NutrientCalculator.calculate(withoutCalcium, week, noWater, 10.0, CaMgMode.RATIO_3_0)

        assertEquals(CaMgMode.MANUFACTURER, result.mode)
        assertTrue(result.components.none { it.name == "Bittersalz" })
    }

    @Test
    fun liquidProduct_usesDensity() {
        val liquid = NutrientComponent("CaMg", 1.0, "ml", NutrientProfile(mg = 1.0), density = 1.2)
        val program = FeedProgram("Liquid", listOf(FeedWeek("W1", 1.0, listOf(liquid))))
        val result = NutrientCalculator.calculate(program, program.weeks[0], noWater, 1.0, CaMgMode.MANUFACTURER)

        // 1 ml × 1.2 g/ml × 1 % = 12 mg/L
        assertEquals(12.0, result.analysis.mg.total, 1e-9)
    }

    @Test
    fun allGhfPrograms_reachTargetRatioWithSoftWater() {
        val ghf = NutrientDataProvider.manufacturers.single { it.name == "Green House Feeding" }
        ghf.lines.flatMap { it.programs }.forEach { program ->
            assertTrue(program.name, NutrientCalculator.supportsRatioMode(program))
            program.weeks.filter { it.components.isNotEmpty() }.forEach { week ->
                val result = NutrientCalculator.calculate(program, week, noWater, 10.0, CaMgMode.RATIO_3_0)
                assertEquals("${program.name} / ${week.label}", 3.0, result.analysis.finalRatio, 1e-6)
            }
        }
    }

    @Test
    fun otherManufacturers_doNotSupportRatioMode() {
        NutrientDataProvider.manufacturers
            .filter { it.name != "Green House Feeding" }
            .flatMap { m -> m.lines.flatMap { it.programs } }
            .forEach { assertFalse(it.name, NutrientCalculator.supportsRatioMode(it)) }
        assertNull(CaMgMode.MANUFACTURER.ratio)
    }

    private val ghfCoco = NutrientDataProvider.manufacturers.single { it.name == "Green House Feeding" }
        .lines.single { it.name == "Hybrids" }.programs.single { it.name == "Hybrids (Coco/Hydro)" }

    @Test
    fun ghfCharts_useCalciumNitrateInsteadOfGhfCalcium() {
        ghfCoco.weeks.flatMap { it.components }.forEach { assertTrue(it.name, it.name != "Calcium") }

        // Week 1 coco: the chart's 0.2 g/L GHF Calcium (9 % Ca = 18 mg/L) is replaced by the same Ca from Cal GG
        val week1 = ghfCoco.weeks[0]
        val calGg = week1.components.single { it.name == NutrientCalculator.CALCIUM }
        val result = NutrientCalculator.calculate(ghfCoco, week1, noWater, 1.0, CaMgMode.MANUFACTURER)
        assertEquals(18.0, result.analysis.ca.total, 1e-6)
        assertEquals(18.0 / 189.4, calGg.dosage, 1e-3)
        // Calcium nitrate brings 15.5 % N along: Grow 0.25 g × 21 % = 52.5 mg/L + Cal GG
        assertEquals(52.5 + calGg.dosage * 155.0, result.analysis.n.total, 1e-6)
    }

    @Test
    fun ghfRatioMode_dosesCalciumNitrate() {
        val week = ghfCoco.weeks[5]
        val result = NutrientCalculator.calculate(ghfCoco, week, noWater, 10.0, CaMgMode.RATIO_3_0)

        val calGg = result.components.single { it.name == NutrientCalculator.CALCIUM }
        assertEquals(result.waterAnalysis.extraCaNeeded / 189.4 * 10.0, calGg.amountTotal, 1e-3)
        assertEquals(3.0, result.analysis.finalRatio, 1e-6)
    }

    @Test
    fun monoTrace_addedToGhfFeedingWeeksOnly() {
        val feed = NutrientCalculator.calculate(ghfCoco, ghfCoco.weeks[0], noWater, 10.0, CaMgMode.RATIO_3_0, monoTraceMlPerL = 0.5)
        val trace = feed.components.single { it.name == NutrientCalculator.MONO_TRACE }
        assertEquals(5.0, trace.amountTotal, 1e-9)
        assertEquals("ml", trace.unit)

        val flush = NutrientCalculator.calculate(ghfCoco, ghfCoco.weeks.last(), noWater, 10.0, CaMgMode.RATIO_3_0, monoTraceMlPerL = 0.5)
        assertTrue(flush.components.isEmpty())

        val none = NutrientCalculator.calculate(ghfCoco, ghfCoco.weeks[0], noWater, 10.0, CaMgMode.RATIO_3_0)
        assertTrue(none.components.none { it.name == NutrientCalculator.MONO_TRACE })

        val athena = NutrientDataProvider.manufacturers.single { it.name == "Athena" }.lines[0].programs[0]
        val other = NutrientCalculator.calculate(athena, athena.weeks[0], noWater, 10.0, CaMgMode.MANUFACTURER, monoTraceMlPerL = 0.5)
        assertTrue(other.components.none { it.name == NutrientCalculator.MONO_TRACE })
    }

    @Test
    fun ghfTraceElements_summedFromLabels() {
        // Coco bloom week 3: Hybrids 1.0 g/L + Booster PK+ 0.2 g/L (+ Cal GG without trace elements)
        val week = ghfCoco.weeks[5]
        val result = NutrientCalculator.calculate(ghfCoco, week, noWater, 10.0, CaMgMode.MANUFACTURER)
        val trace = result.analysis.trace

        assertEquals(NutrientProfile.TRACE_ELEMENTS, trace.keys.toList())
        assertEquals(1.0 * 10 * 0.12 + 0.2 * 10 * 0.12, trace.getValue(Element.FE), 1e-9)
        assertEquals(1.0 * 10 * 0.05 + 0.2 * 10 * 0.05, trace.getValue(Element.MN), 1e-9)
        assertEquals(1.0 * 10 * 0.005 + 0.2 * 10 * 0.005, trace.getValue(Element.MO), 1e-9)
        assertEquals(1.0 * 10 * 0.002 + 0.2 * 10 * 0.002, trace.getValue(Element.CU), 1e-9)
        // Neither label states sulfur, so it is estimated from the charge gap
        val expectedS = 1.0 * 10 * FertilizerLibrary.ghfHybrids.estimatedSulfurPercent +
            0.2 * 10 * FertilizerLibrary.ghfBoosterPk.estimatedSulfurPercent
        assertEquals(expectedS, result.analysis.s, 1e-9)
        assertTrue(result.analysis.sEstimated)
        assertTrue(result.analysis.traceUnknown.isEmpty())
        assertTrue(result.analysis.hasTraceData)
    }

    @Test
    fun ghfGrowWeek_includesSulfurAndMonoTrace() {
        // Coco week 1: Grow 0.25 g/L (9.6 % S, 0.1 % Fe) + 0.5 ml/L Mono Trace (1.009 g/ml, 0.056 % Fe)
        val result = NutrientCalculator.calculate(ghfCoco, ghfCoco.weeks[0], noWater, 10.0, CaMgMode.MANUFACTURER, monoTraceMlPerL = 0.5)
        assertEquals(0.25 * 10 * 9.6, result.analysis.s, 1e-9)
        assertFalse(result.analysis.sEstimated) // Grow declares 9.6 % S
        assertEquals(0.25 * 10 * 0.1 + 0.5 * 1.009 * 10 * 0.056, result.analysis.trace.getValue(Element.FE), 1e-9)
        assertEquals(0.25 * 10 * 0.01 + 0.5 * 1.009 * 10 * 0.03, result.analysis.trace.getValue(Element.ZN), 1e-9)
        assertEquals(0.25 * 10 * 0.01 + 0.5 * 1.009 * 10 * 0.007, result.analysis.trace.getValue(Element.MO), 1e-9)
    }

    @Test
    fun epsomSalt_addsSulfur_andUnknownLabelsAreReported() {
        val result = NutrientCalculator.calculate(ghfLike, feedWeek, noWater, 10.0, CaMgMode.RATIO_3_0)
        // 8 mg/L Mg from Bittersalz = 8 / 98 g/L × 130 mg S per gram
        assertEquals(8.0 / 98.0 * 130.0, result.analysis.s, 1e-6)
        assertEquals(listOf("Grow", NutrientCalculator.CALCIUM), result.analysis.traceUnknown)
    }

    @Test
    fun ghfProgramWithoutLabel_listsProduct() {
        val shortFlowering = NutrientDataProvider.manufacturers.single { it.name == "Green House Feeding" }
            .lines.flatMap { it.programs }.single { it.name == "Short Flowering (Coco/Hydro)" }
        val result = NutrientCalculator.calculate(shortFlowering, shortFlowering.weeks[3], noWater, 10.0, CaMgMode.MANUFACTURER)
        assertEquals(listOf("Short Flowering"), result.analysis.traceUnknown)
    }
}
