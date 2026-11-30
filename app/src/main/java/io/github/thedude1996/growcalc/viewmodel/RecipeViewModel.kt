package io.github.thedude1996.growcalc.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.Fertilizer
import io.github.thedude1996.growcalc.calculation.RecipeCalculator
import io.github.thedude1996.growcalc.calculation.RecipeComponent
import io.github.thedude1996.growcalc.calculation.RecipeInput
import io.github.thedude1996.growcalc.calculation.RecipeResult
import io.github.thedude1996.growcalc.calculation.RecipeTarget
import io.github.thedude1996.growcalc.calculation.TargetKey
import io.github.thedude1996.growcalc.calculation.TargetMode
import io.github.thedude1996.growcalc.calculation.TargetValue
import io.github.thedude1996.growcalc.calculation.WaterProfile
import io.github.thedude1996.growcalc.model.FertilizerLibrary
import io.github.thedude1996.growcalc.settings.RecipeDraft
import io.github.thedude1996.growcalc.settings.RecipeStore
import io.github.thedude1996.growcalc.settings.SavedDose
import io.github.thedude1996.growcalc.settings.SavedRecipe

data class RecipeUiState(
    /** Built-in fertilizers (possibly edited) followed by the user's own. */
    val fertilizers: List<Fertilizer>,
    val draft: RecipeDraft,
    val result: RecipeResult?,
    val savedTargets: List<RecipeTarget>,
    val recipes: List<SavedRecipe>,
    val ecCalibration: Double,
    val calibrationCount: Int,
    /** Bumped whenever the draft changes from anything but typing, so the screen rewrites its fields. */
    val inputRevision: Int
)

class RecipeViewModel(
    private val store: RecipeStore,
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private var customFertilizers = store.loadFertilizers()
    private var draft = store.loadDraft() ?: RecipeDraft()
    private var targets = store.loadTargets()
    private var recipes = store.loadRecipes()
    private var result: RecipeResult? = null
    private var revision = 0

    private val _state = MutableLiveData(buildState())
    val state: LiveData<RecipeUiState> = _state

    val fertilizers: List<Fertilizer>
        get() = FertilizerLibrary.builtIn.map { b -> customFertilizers.find { it.id == b.id } ?: b } +
            customFertilizers.filter { c -> FertilizerLibrary.builtIn.none { it.id == c.id } }

    // --- Target ----------------------------------------------------------------------------------

    fun setTargetValue(key: TargetKey, valueMgL: Double?) = updateDraft(external = false) { d ->
        val values = d.target.values.toMutableMap()
        if (valueMgL == null) {
            values.remove(key)
        } else {
            val old = values[key]
            values[key] = TargetValue(valueMgL, old?.mode ?: TargetMode.EXACT, old?.weight ?: key.defaultWeight)
        }
        d.copy(target = d.target.copy(values = values))
    }

    fun setTargetMode(key: TargetKey, mode: TargetMode) = updateDraft(external = false) { d ->
        val old = d.target.values[key] ?: return@updateDraft d
        d.copy(target = d.target.copy(values = d.target.values + (key to old.copy(mode = mode))))
    }

    fun setEcMax(ecMax: Double?) = updateDraft(external = false) { it.copy(target = it.target.copy(ecMax = ecMax?.takeIf { v -> v > 0 })) }

    fun saveTarget(name: String) {
        val named = draft.target.copy(name = name)
        targets = targets.filter { it.name != name } + named
        store.saveTargets(targets)
        updateDraft(external = true) { it.copy(target = named) }
    }

    fun loadTarget(index: Int) {
        val target = targets.getOrNull(index) ?: return
        updateDraft(external = true) { it.copy(target = target) }
    }

    fun deleteTarget(index: Int) {
        if (index !in targets.indices) return
        targets = targets.filterIndexed { i, _ -> i != index }
        store.saveTargets(targets)
        publish()
    }

    // --- Water & tank ----------------------------------------------------------------------------

    fun setWaterValue(element: Element, mgL: Double?) = updateDraft(external = false) { d ->
        val values = if (mgL == null || mgL == 0.0) d.water.values - element else d.water.values + (element to mgL)
        d.copy(water = d.water.copy(values = values))
    }

    fun setWaterEc(ec: Double?) = updateDraft(external = false) { it.copy(water = it.water.copy(ec = ec ?: 0.0)) }

    /** Replaces the water values with a stored profile (e.g. a waterworks analysis). */
    fun applyWaterProfile(profile: WaterProfile) = updateDraft(external = true) { it.copy(water = profile) }

    fun setTankLiters(liters: Double?) {
        if (liters == null || liters <= 0) return
        updateDraft(external = false) { it.copy(tankLiters = liters) }
    }

    // --- Fertilizers -----------------------------------------------------------------------------

    fun setSelected(id: String, selected: Boolean) {
        result = null
        updateDraft(external = false) { d ->
            d.copy(selection = if (selected) d.selection + (id to d.selection[id]) else d.selection - id)
        }
    }

    /** Fixes the dose of a selected fertilizer in g/l (null = let the optimizer choose). */
    fun setFixed(id: String, gPerL: Double?) = updateDraft(external = false) { d ->
        if (id !in d.selection) d else d.copy(selection = d.selection + (id to gPerL?.takeIf { it >= 0 }))
    }

    /** Sets the stock solution concentration of a salt in g/l (null or 0 = dosed as powder). */
    fun setStock(id: String, gPerL: Double?) = updateDraft(external = false) { d ->
        d.copy(stockGl = if (gPerL == null || gPerL <= 0) d.stockGl - id else d.stockGl + (id to gPerL))
    }

    /** Adds or replaces a fertilizer; built-in ones are stored as an edited copy with the same id. */
    fun saveFertilizer(fertilizer: Fertilizer) {
        customFertilizers = customFertilizers.filter { it.id != fertilizer.id } + fertilizer
        store.saveFertilizers(customFertilizers)
        result = null
        revision++
        publish()
    }

    /** Deletes a user fertilizer or resets an edited built-in one. */
    fun deleteFertilizer(id: String) {
        customFertilizers = customFertilizers.filter { it.id != id }
        store.saveFertilizers(customFertilizers)
        if (FertilizerLibrary.builtIn.none { it.id == id }) {
            draft = draft.copy(selection = draft.selection - id)
            store.saveDraft(draft)
        }
        result = null
        revision++
        publish()
    }

    fun newFertilizerId(): String = "custom_${clock()}"

    // --- Calculation -----------------------------------------------------------------------------

    fun calculate() {
        val input = buildInput()
        result = if (input.components.isEmpty()) null else RecipeCalculator.optimize(input)
        publish()
    }

    /** Hand-adjusts one dose after the calculation; the actual values follow without re-optimizing. */
    fun setDose(fertilizerId: String, gPerL: Double) {
        val current = result ?: return
        val doses = current.components.map { if (it.fertilizer.id == fertilizerId) gPerL.coerceAtLeast(0.0) else it.gPerL }
        result = RecipeCalculator.evaluate(buildInput(), doses)
        publish()
    }

    // --- Saved recipes ---------------------------------------------------------------------------

    fun saveRecipe(name: String) {
        val r = result ?: return
        val saved = SavedRecipe(
            name = name,
            dateMillis = clock(),
            draft = draft,
            doses = r.components.map { SavedDose(it.fertilizer.id, it.gPerL, it.fixed) },
            ecRaw = r.ecRaw,
            ecForecast = r.ec
        )
        recipes = recipes + saved
        store.saveRecipes(recipes)
        publish()
    }

    fun loadRecipe(index: Int) {
        val recipe = recipes.getOrNull(index) ?: return
        val known = fertilizers.map { it.id }.toSet()
        draft = recipe.draft.copy(selection = recipe.draft.selection.filterKeys { it in known })
        store.saveDraft(draft)
        revision++
        val input = buildInput()
        val doses = input.components.map { c -> recipe.doses.find { it.fertilizerId == c.fertilizer.id }?.gPerL ?: 0.0 }
        result = if (input.components.isEmpty()) null else RecipeCalculator.evaluate(input, doses)
        publish()
    }

    /** Stores the EC/pH measured after mixing; measured EC values calibrate the forecast. */
    fun setMeasurement(index: Int, ec: Double?, ph: Double?) {
        if (index !in recipes.indices) return
        recipes = recipes.mapIndexed { i, r -> if (i == index) r.copy(measuredEc = ec, measuredPh = ph) else r }
        store.saveRecipes(recipes)
        result?.let { result = RecipeCalculator.evaluate(buildInput(), it.components.map { c -> c.gPerL }) }
        publish()
    }

    fun deleteRecipe(index: Int) {
        if (index !in recipes.indices) return
        recipes = recipes.filterIndexed { i, _ -> i != index }
        store.saveRecipes(recipes)
        publish()
    }

    // --- Internals -------------------------------------------------------------------------------

    private fun measurements(): List<Pair<Double, Double>> =
        recipes.sortedBy { it.dateMillis }.mapNotNull { r -> r.measuredEc?.let { it to r.ecRaw } }

    private fun buildInput(): RecipeInput {
        // The stock concentration belongs to the recipe; it overrides a value stored with the fertilizer
        val components = fertilizers.filter { it.id in draft.selection }.map { f ->
            val stock = if (f.liquid) null else draft.stockGl[f.id] ?: f.stockGl
            RecipeComponent(f.copy(stockGl = stock), draft.selection[f.id])
        }
        return RecipeInput(draft.target, draft.water, components, draft.tankLiters, RecipeCalculator.calibrationFactor(measurements()))
    }

    private fun updateDraft(external: Boolean, change: (RecipeDraft) -> RecipeDraft) {
        val updated = change(draft)
        if (updated == draft) return
        draft = updated
        store.saveDraft(draft)
        if (external) revision++
        // Target, water or tank changes keep the doses and only update the actual values
        result?.let { r ->
            val input = buildInput()
            result = if (input.components.map { it.fertilizer.id } == r.components.map { it.fertilizer.id }) {
                RecipeCalculator.evaluate(input, r.components.map { it.gPerL })
            } else null
        }
        publish()
    }

    private fun publish() {
        _state.value = buildState()
    }

    private fun buildState(): RecipeUiState {
        val m = measurements().takeLast(5)
        return RecipeUiState(
            fertilizers = fertilizers,
            draft = draft,
            result = result,
            savedTargets = targets,
            recipes = recipes,
            ecCalibration = RecipeCalculator.calibrationFactor(measurements()),
            calibrationCount = m.size,
            inputRevision = revision
        )
    }
}
