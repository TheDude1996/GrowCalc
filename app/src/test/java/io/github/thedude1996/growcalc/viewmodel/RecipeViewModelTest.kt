package io.github.thedude1996.growcalc.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.Fertilizer
import io.github.thedude1996.growcalc.calculation.RecipeTarget
import io.github.thedude1996.growcalc.calculation.TargetKey
import io.github.thedude1996.growcalc.calculation.TargetMode
import io.github.thedude1996.growcalc.calculation.RecipeWarning
import io.github.thedude1996.growcalc.model.WaterLibrary
import io.github.thedude1996.growcalc.model.FertilizerLibrary
import io.github.thedude1996.growcalc.settings.RecipeDraft
import io.github.thedude1996.growcalc.settings.RecipeStore
import io.github.thedude1996.growcalc.settings.SavedRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RecipeViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private class FakeStore : RecipeStore {
        var fertilizers = emptyList<Fertilizer>()
        var draft: RecipeDraft? = null
        var targets = emptyList<RecipeTarget>()
        var recipes = emptyList<SavedRecipe>()
        override fun loadFertilizers() = fertilizers
        override fun saveFertilizers(fertilizers: List<Fertilizer>) { this.fertilizers = fertilizers }
        override fun loadDraft() = draft
        override fun saveDraft(draft: RecipeDraft) { this.draft = draft }
        override fun loadTargets() = targets
        override fun saveTargets(targets: List<RecipeTarget>) { this.targets = targets }
        override fun loadRecipes() = recipes
        override fun saveRecipes(recipes: List<SavedRecipe>) { this.recipes = recipes }
    }

    private val store = FakeStore()
    private var now = 1_000L
    private val vm = RecipeViewModel(store) { now++ }
    private val state get() = vm.state.value!!

    @Test
    fun calculatesSelectedFertilizers() {
        vm.setSelected(FertilizerLibrary.HAIFA_CAL_GG, true)
        vm.setTargetValue(TargetKey.CA, 100.0)
        vm.calculate()

        val dose = state.result!!.components.single().gPerL
        assertEquals(100.0 / 189.4, dose, 0.002)
        assertEquals(100.0, store.draft!!.tankLiters, 1e-9)
    }

    @Test
    fun modeAndWaterChangesReEvaluateWithoutReOptimizing() {
        vm.setSelected(FertilizerLibrary.EPSOM_SALT, true)
        vm.setTargetValue(TargetKey.MG, 50.0)
        vm.calculate()
        val dose = state.result!!.components.single().gPerL

        vm.setWaterValue(Element.MG, 10.0)
        assertEquals(dose, state.result!!.components.single().gPerL, 1e-12)
        assertEquals(60.0, state.result!!.actual.getValue(Element.MG), 0.1)

        vm.setTargetMode(TargetKey.MG, TargetMode.AT_MOST)
        assertEquals(TargetMode.AT_MOST, state.draft.target.values.getValue(TargetKey.MG).mode)
    }

    @Test
    fun changingTheSelectionClearsTheResult() {
        vm.setSelected(FertilizerLibrary.EPSOM_SALT, true)
        vm.setTargetValue(TargetKey.MG, 50.0)
        vm.calculate()
        vm.setSelected(FertilizerLibrary.HAIFA_MKP, true)
        assertNull(state.result)
    }

    @Test
    fun manualDoseUpdatesActualValues() {
        vm.setSelected(FertilizerLibrary.EPSOM_SALT, true)
        vm.setTargetValue(TargetKey.MG, 50.0)
        vm.calculate()
        vm.setDose(FertilizerLibrary.EPSOM_SALT, 1.0)

        assertEquals(98.6, state.result!!.actual.getValue(Element.MG), 1e-9)
    }

    @Test
    fun fixedDoseIsKept() {
        vm.setSelected(FertilizerLibrary.HAIFA_CAL_GG, true)
        vm.setSelected(FertilizerLibrary.CA_EDTA, true)
        vm.setFixed(FertilizerLibrary.HAIFA_CAL_GG, 0.5)
        vm.setTargetValue(TargetKey.CA, 150.0)
        vm.calculate()

        val components = state.result!!.components
        assertEquals(0.5, components.single { it.fertilizer.id == FertilizerLibrary.HAIFA_CAL_GG }.gPerL, 1e-9)
        assertEquals((150.0 - 94.7) / 90.0, components.single { it.fertilizer.id == FertilizerLibrary.CA_EDTA }.gPerL, 0.002)
    }

    @Test
    fun measuredEcCalibratesTheForecast() {
        vm.setSelected(FertilizerLibrary.HAIFA_CAL_GG, true)
        vm.setTargetValue(TargetKey.CA, 100.0)
        vm.calculate()
        val raw = state.result!!.ecRaw
        vm.saveRecipe("Test")
        vm.setMeasurement(0, raw * 1.2, 5.8)

        assertEquals(1, state.calibrationCount)
        assertEquals(1.2, state.ecCalibration, 1e-9)
        assertEquals(raw * 1.2, state.result!!.ec, 1e-9)
        assertEquals(5.8, store.recipes.single().measuredPh!!, 1e-9)
    }

    @Test
    fun savedRecipeCanBeLoadedAgain() {
        vm.setSelected(FertilizerLibrary.EPSOM_SALT, true)
        vm.setTargetValue(TargetKey.MG, 50.0)
        vm.calculate()
        vm.saveRecipe("Mg")
        vm.setSelected(FertilizerLibrary.EPSOM_SALT, false)
        assertNull(state.result)

        vm.loadRecipe(0)
        assertNotNull(state.result)
        assertEquals(0.507, state.result!!.components.single().gPerL, 0.001)
    }

    @Test
    fun customFertilizerIsListedAndEditedBuiltInCanBeReset() {
        val own = Fertilizer(vm.newFertilizerId(), "Eigen", mapOf(Element.K to 10.0))
        vm.saveFertilizer(own)
        assertTrue(state.fertilizers.any { it.name == "Eigen" })

        val edited = FertilizerLibrary.cannaMonoTrace.copy(analysis = mapOf(Element.FE to 1.0), densityGml = 1.1)
        vm.saveFertilizer(edited)
        assertEquals(1.0, state.fertilizers.single { it.id == FertilizerLibrary.CANNA_MONO_TRACE }.percent(Element.FE), 1e-9)
        assertEquals(FertilizerLibrary.builtIn.size + 1, state.fertilizers.size)

        vm.deleteFertilizer(FertilizerLibrary.CANNA_MONO_TRACE)
        assertEquals(0.056, state.fertilizers.single { it.id == FertilizerLibrary.CANNA_MONO_TRACE }.percent(Element.FE), 1e-9)
    }

    @Test
    fun savedTargetCanBeLoaded() {
        vm.setTargetValue(TargetKey.K, 200.0)
        vm.saveTarget("Blüte")
        vm.setTargetValue(TargetKey.K, null)
        vm.loadTarget(0)

        assertEquals(200.0, state.draft.target.values.getValue(TargetKey.K).valueMgL, 1e-9)
        assertEquals("Blüte", state.draft.target.name)
    }

    @Test
    fun stockSolution_perSaltInDraft_showsAmountOfStock() {
        vm.setSelected(FertilizerLibrary.HAIFA_CAL_GG, true)
        vm.setTargetValue(TargetKey.CA, 100.0)
        vm.setTankLiters(100.0)
        vm.calculate()
        assertNull(state.result!!.components.single().stockMlPerTank)

        // 200 g/l stock: the dose follows the stock without re-optimizing
        vm.setStock(FertilizerLibrary.HAIFA_CAL_GG, 200.0)
        val d = state.result!!.components.single()
        assertEquals(200.0, store.draft!!.stockGl.getValue(FertilizerLibrary.HAIFA_CAL_GG), 1e-9)
        assertEquals(d.gPerTank / 200.0 * 1000.0, d.stockMlPerTank!!, 1e-9)
        assertEquals(d.gPerL / 200.0 * 1000.0, d.stockMlPerL!!, 1e-9)
        assertEquals(100.0 / 189.4 * 100.0 / 200.0 * 1000.0, d.stockMlPerTank!!, 1.0) // ≈ 264 ml

        // Above the solubility of Cal GG (1200 g/l) the calculator warns
        vm.setStock(FertilizerLibrary.HAIFA_CAL_GG, 1500.0)
        assertTrue(state.result!!.warnings.any { it is RecipeWarning.SolubilityExceeded })

        vm.setStock(FertilizerLibrary.HAIFA_CAL_GG, null)
        assertTrue(store.draft!!.stockGl.isEmpty())
        assertNull(state.result!!.components.single().stockMlPerTank)
    }

    @Test
    fun stockSolution_ignoredForLiquids() {
        vm.setSelected(FertilizerLibrary.CANNA_MONO_TRACE, true)
        vm.setFixed(FertilizerLibrary.CANNA_MONO_TRACE, 1.0)
        vm.setStock(FertilizerLibrary.CANNA_MONO_TRACE, 100.0)
        vm.calculate()
        assertNull(state.result!!.components.single().stockMlPerTank)
    }

    @Test
    fun waterProfile_applied() {
        vm.applyWaterProfile(WaterLibrary.freiburg1)
        assertEquals(WaterLibrary.freiburg1, store.draft!!.water)
        assertEquals(31.3, state.draft.water.mgL(Element.CA), 1e-9)
    }
}
