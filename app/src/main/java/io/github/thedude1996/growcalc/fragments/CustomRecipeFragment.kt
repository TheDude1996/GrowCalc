package io.github.thedude1996.growcalc.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.thedude1996.growcalc.R
import io.github.thedude1996.growcalc.calculation.DosedComponent
import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.Fertilizer
import io.github.thedude1996.growcalc.calculation.Oxide
import io.github.thedude1996.growcalc.calculation.PhosphoricAcid
import io.github.thedude1996.growcalc.calculation.Rating
import io.github.thedude1996.growcalc.calculation.RecipeResult
import io.github.thedude1996.growcalc.calculation.RecipeWarning
import io.github.thedude1996.growcalc.calculation.TankGroup
import io.github.thedude1996.growcalc.calculation.TargetKey
import io.github.thedude1996.growcalc.calculation.TargetMode
import io.github.thedude1996.growcalc.model.WaterLibrary
import io.github.thedude1996.growcalc.settings.SavedRecipe
import io.github.thedude1996.growcalc.settings.SharedPrefsRecipeStore
import io.github.thedude1996.growcalc.ui.StatusTone
import io.github.thedude1996.growcalc.ui.showStatus
import io.github.thedude1996.growcalc.viewmodel.RecipeUiState
import io.github.thedude1996.growcalc.viewmodel.RecipeViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Custom recipes: enter target values in mg/l, pick fertilizers, get the amounts. */
class CustomRecipeFragment : Fragment() {

    private val viewModel: RecipeViewModel by viewModels {
        viewModelFactory {
            initializer { RecipeViewModel(SharedPrefsRecipeStore(requireContext().applicationContext)) }
        }
    }

    private lateinit var targetRows: LinearLayout
    private lateinit var dropdownSavedTarget: MaterialAutoCompleteTextView
    private lateinit var editEcMax: TextInputEditText
    private lateinit var waterRows: LinearLayout
    private lateinit var fertilizerRows: LinearLayout
    private lateinit var cardResult: MaterialCardView
    private lateinit var textEc: TextView
    private lateinit var textEcNote: TextView
    private lateinit var recipeRows: LinearLayout
    private lateinit var targetResultRows: LinearLayout
    private lateinit var textRatios: TextView
    private lateinit var layoutWarnings: View
    private lateinit var warningRows: LinearLayout
    private lateinit var textMixing: TextView
    private lateinit var cardSaved: MaterialCardView
    private lateinit var textCalibration: TextView
    private lateinit var savedRecipeRows: LinearLayout

    private val targetValueFields = mutableMapOf<TargetKey, TextInputEditText>()
    private val targetModeFields = mutableMapOf<TargetKey, MaterialAutoCompleteTextView>()
    private val waterFields = mutableMapOf<Element, TextInputEditText>()
    private lateinit var editTank: TextInputEditText
    private lateinit var editWaterEc: TextInputEditText
    private lateinit var dropdownWaterProfile: MaterialAutoCompleteTextView

    /** Suppresses the text listeners while the fields are filled from the state. */
    private var filling = false
    private var renderedRevision = -1
    private var renderedFertilizers: Pair<List<Fertilizer>, Set<String>>? = null

    private val modes = listOf(TargetMode.EXACT, TargetMode.AT_MOST, TargetMode.AT_LEAST)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_custom_recipe, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        targetRows = view.findViewById(R.id.targetRows)
        dropdownSavedTarget = view.findViewById(R.id.dropdownSavedTarget)
        editEcMax = view.findViewById(R.id.editEcMax)
        waterRows = view.findViewById(R.id.waterRows)
        dropdownWaterProfile = view.findViewById(R.id.dropdownWaterProfile)
        fertilizerRows = view.findViewById(R.id.fertilizerRows)
        cardResult = view.findViewById(R.id.cardRecipeResult)
        textEc = view.findViewById(R.id.textRecipeEc)
        textEcNote = view.findViewById(R.id.textRecipeEcNote)
        recipeRows = view.findViewById(R.id.recipeRows)
        targetResultRows = view.findViewById(R.id.targetResultRows)
        textRatios = view.findViewById(R.id.textRecipeRatios)
        layoutWarnings = view.findViewById(R.id.layoutRecipeWarnings)
        warningRows = view.findViewById(R.id.warningRows)
        textMixing = view.findViewById(R.id.textRecipeMixing)
        cardSaved = view.findViewById(R.id.cardSavedRecipes)
        textCalibration = view.findViewById(R.id.textCalibration)
        savedRecipeRows = view.findViewById(R.id.savedRecipeRows)

        buildTargetRows()
        buildWaterRows()

        editEcMax.doAfterTextChanged { if (!filling) viewModel.setEcMax(it.parse()) }
        view.findViewById<Button>(R.id.btnSaveTarget).setOnClickListener { showSaveTargetDialog() }
        view.findViewById<Button>(R.id.btnAddFertilizer).setOnClickListener { showFertilizerDialog(null) }
        view.findViewById<Button>(R.id.btnCalculateRecipe).setOnClickListener {
            view.clearFocus()
            viewModel.calculate()
        }
        view.findViewById<Button>(R.id.btnSaveRecipe).setOnClickListener { showSaveRecipeDialog() }

        renderedRevision = -1
        renderedFertilizers = null
        viewModel.state.observe(viewLifecycleOwner, ::render)
    }

    // --- Static rows -----------------------------------------------------------------------------

    private fun buildTargetRows() {
        val inflater = layoutInflater
        val modeLabels = modes.map { getString(it.labelRes()) }
        TargetKey.entries.forEach { key ->
            val row = inflater.inflate(R.layout.item_target_input, targetRows, false)
            row.findViewById<TextView>(R.id.targetLabel).text = keyLabel(key)
            val value = row.findViewById<TextInputEditText>(R.id.editTargetValue)
            val mode = row.findViewById<MaterialAutoCompleteTextView>(R.id.dropdownTargetMode)
            mode.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, modeLabels))
            mode.setText(modeLabels[0], false)
            var chosenMode = TargetMode.EXACT
            value.doAfterTextChanged {
                if (filling) return@doAfterTextChanged
                viewModel.setTargetValue(key, it.parse())
                // A mode picked before the value was typed applies once the value exists
                viewModel.setTargetMode(key, chosenMode)
            }
            mode.setOnItemClickListener { _, _, position, _ ->
                chosenMode = modes[position]
                viewModel.setTargetMode(key, chosenMode)
            }
            targetValueFields[key] = value
            targetModeFields[key] = mode
            targetRows.addView(row)
        }
    }

    private fun buildWaterRows() {
        val fields = mutableListOf<Pair<String, TextInputEditText>>()
        editTank = numberField(getString(R.string.recipe_tank_liters)).also { fields += "" to it }
        editWaterEc = numberField(getString(R.string.recipe_water_ec)).also { fields += "" to it }
        val waterElements = listOf(Element.CA, Element.MG, Element.K, Element.NA, Element.S, Element.N_NO3, Element.CL, Element.HCO3)
        waterElements.forEach { e ->
            val edit = numberField(getString(R.string.recipe_water_element_format, elementLabel(e)))
            edit.doAfterTextChanged { if (!filling) viewModel.setWaterValue(e, it.parse()) }
            waterFields[e] = edit
            fields += "" to edit
        }
        editTank.doAfterTextChanged { if (!filling) viewModel.setTankLiters(it.parse()) }
        editWaterEc.doAfterTextChanged { if (!filling) viewModel.setWaterEc(it.parse()) }
        addGrid(waterRows, fields.map { it.second.parentLayout() })

        val profiles = WaterLibrary.profiles
        dropdownWaterProfile.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, profiles.map { it.name }))
        dropdownWaterProfile.setOnItemClickListener { _, _, position, _ -> viewModel.applyWaterProfile(profiles[position]) }
    }

    /** Inflates a numeric field; the returned EditText sits inside its TextInputLayout. */
    private fun numberField(hint: String): TextInputEditText {
        val layout = layoutInflater.inflate(R.layout.item_number_field, null, false) as TextInputLayout
        layout.hint = hint
        return layout.findViewById(R.id.editNumber)
    }

    private fun TextInputEditText.parentLayout(): View {
        var v: View = this
        while (v !is TextInputLayout) v = v.parent as View
        return v
    }

    /** Lays out the views in rows of [columns]. */
    private fun addGrid(container: LinearLayout, views: List<View>, columns: Int = 2) {
        val margin = resources.getDimensionPixelSize(R.dimen.recipe_grid_gap)
        views.chunked(columns).forEach { pair ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
            }
            pair.forEachIndexed { i, v ->
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i == 0) lp.marginEnd = margin / 2 else lp.marginStart = margin / 2
                row.addView(v, lp)
            }
            if (pair.size < columns) row.addView(View(requireContext()), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = margin / 2 })
            container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = margin
            })
        }
    }

    // --- Rendering -------------------------------------------------------------------------------

    private fun render(state: RecipeUiState) {
        if (state.inputRevision != renderedRevision) {
            renderedRevision = state.inputRevision
            fillInputs(state)
        }
        val signature = state.fertilizers to state.draft.selection.keys
        if (signature != renderedFertilizers) {
            renderedFertilizers = signature
            renderFertilizers(state)
        }
        // Shows the applied water profile until a value is changed by hand
        val profileName = WaterLibrary.profiles.find { it == state.draft.water }?.name.orEmpty()
        if (dropdownWaterProfile.text.toString() != profileName) dropdownWaterProfile.setText(profileName, false)
        renderSavedTargets(state)
        renderResult(state)
        renderSavedRecipes(state)
    }

    private fun fillInputs(state: RecipeUiState) {
        filling = true
        val target = state.draft.target
        TargetKey.entries.forEach { key ->
            val v = target.values[key]
            targetValueFields[key]?.setText(v?.valueMgL?.let(::plain).orEmpty())
            val mode = v?.mode?.takeIf { it in modes } ?: TargetMode.EXACT
            targetModeFields[key]?.setText(getString(mode.labelRes()), false)
        }
        editEcMax.setText(target.ecMax?.let(::plain).orEmpty())
        editTank.setText(plain(state.draft.tankLiters))
        editWaterEc.setText(state.draft.water.ec.takeIf { it > 0 }?.let(::plain).orEmpty())
        waterFields.forEach { (e, field) -> field.setText(state.draft.water.values[e]?.let { plainShort(it) }.orEmpty()) }
        filling = false
    }

    private fun renderSavedTargets(state: RecipeUiState) {
        val names = state.savedTargets.map { it.name }
        dropdownSavedTarget.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, names))
        dropdownSavedTarget.setText(state.draft.target.name, false)
        dropdownSavedTarget.setOnItemClickListener { _, _, position, _ -> viewModel.loadTarget(position) }
    }

    private fun renderFertilizers(state: RecipeUiState) {
        fertilizerRows.removeAllViews()
        state.fertilizers.forEach { f ->
            val row = layoutInflater.inflate(R.layout.item_fertilizer, fertilizerRows, false)
            val check = row.findViewById<MaterialCheckBox>(R.id.checkFertilizer)
            val fixedLayout = row.findViewById<TextInputLayout>(R.id.layoutFixedDose)
            val fixedEdit = row.findViewById<TextInputEditText>(R.id.editFixedDose)
            val selected = f.id in state.draft.selection

            check.text = f.name
            check.isChecked = selected
            row.findViewById<TextView>(R.id.textFertilizerAnalysis).text = analysisSummary(f)
            fixedLayout.isVisible = selected
            fixedLayout.hint = getString(if (f.liquid) R.string.recipe_fixed_ml else R.string.recipe_fixed_g)
            state.draft.selection[f.id]?.let { gPerL -> fixedEdit.setText(plain(if (f.liquid) gPerL / f.effectiveDensity else gPerL)) }

            // Salts can be dosed from a stock solution; liquids are dosed in ml anyway
            val stockLayout = row.findViewById<TextInputLayout>(R.id.layoutStock)
            val stockEdit = row.findViewById<TextInputEditText>(R.id.editStock)
            stockLayout.isVisible = selected && !f.liquid
            (state.draft.stockGl[f.id] ?: f.stockGl)?.let { stockEdit.setText(plain(it)) }
            showStockCheck(stockLayout, f, state.draft.stockGl[f.id] ?: f.stockGl)

            check.setOnCheckedChangeListener { _, checked -> viewModel.setSelected(f.id, checked) }
            fixedEdit.doAfterTextChanged { text ->
                val v = text.parse()
                viewModel.setFixed(f.id, v?.let { if (f.liquid) it * f.effectiveDensity else it })
            }
            stockEdit.doAfterTextChanged { text ->
                val v = text.parse()
                showStockCheck(stockLayout, f, v)
                viewModel.setStock(f.id, v)
            }
            row.findViewById<ImageButton>(R.id.btnEditFertilizer).setOnClickListener { showFertilizerDialog(f) }
            fertilizerRows.addView(row)
        }
    }

    /** Warns right at the field when the stock concentration exceeds the salt's solubility. */
    private fun showStockCheck(layout: TextInputLayout, f: Fertilizer, stockGl: Double?) {
        val solubility = f.solubilityGl
        layout.error = if (stockGl != null && solubility != null && stockGl > solubility) {
            getString(R.string.recipe_stock_too_high, solubility)
        } else null
        layout.helperText = if (layout.error == null && solubility != null) getString(R.string.recipe_stock_max, solubility) else null
    }

    private fun renderResult(state: RecipeUiState) {
        val result = state.result
        cardResult.isVisible = result != null
        if (result == null) return

        textEc.text = getString(R.string.recipe_ec_value, result.ec)
        textEcNote.text = buildList {
            add(getString(R.string.recipe_ec_raw, result.ecRaw))
            if (state.calibrationCount > 0) add(resources.getQuantityString(R.plurals.recipe_ec_calibrated, state.calibrationCount, state.calibrationCount, state.ecCalibration))
            state.draft.target.ecMax?.let { add(getString(R.string.recipe_ec_limit, it)) }
            result.ecFromComponents?.let { add(getString(R.string.recipe_ec_components, it)) }
        }.joinToString("\n")

        renderDoses(result)
        renderTargetRows(result)
        textRatios.text = ratiosText(result)
        renderWarnings(result)
        textMixing.text = mixingText(result)
    }

    private fun renderDoses(result: RecipeResult) {
        recipeRows.removeAllViews()
        val groups = listOf(TankGroup.A, TankGroup.B, TankGroup.ANY)
        groups.forEach { group ->
            val inGroup = result.components.filter { it.fertilizer.group == group }
            if (inGroup.isEmpty()) return@forEach
            recipeRows.addView(groupHeader(getString(group.labelRes())))
            inGroup.forEach { recipeRows.addView(doseRow(it)) }
        }
    }

    private fun groupHeader(text: String): TextView = TextView(requireContext()).apply {
        this.text = text
        setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
        setTextColor(textRatios.currentTextColor)
        setPadding(0, resources.getDimensionPixelSize(R.dimen.recipe_grid_gap), 0, 0)
    }

    private fun doseRow(d: DosedComponent): View {
        val row = layoutInflater.inflate(R.layout.item_recipe_dose, recipeRows, false)
        val f = d.fertilizer
        row.findViewById<TextView>(R.id.doseName).text =
            if (d.fixed) getString(R.string.recipe_fixed_suffix, f.name) else f.name
        val perTank = if (f.liquid) getString(R.string.recipe_ml_per_tank, d.mlPerTank ?: 0.0)
        else getString(R.string.recipe_g_per_tank, d.gPerTank)
        // With a stock solution its amount is what gets measured out, so it gets its own line
        row.findViewById<TextView>(R.id.doseTank).text = listOfNotNull(
            perTank,
            d.stockMlPerTank?.let { getString(R.string.recipe_stock_ml, it, d.stockMlPerL ?: 0.0, f.stockGl ?: 0.0) }
        ).joinToString("\n")

        val layout = row.findViewById<TextInputLayout>(R.id.layoutDose)
        val edit = row.findViewById<TextInputEditText>(R.id.editDose)
        layout.suffixText = getString(if (f.liquid) R.string.unit_ml_per_l else R.string.unit_g_per_l)
        edit.setText(format(if (f.liquid) d.mlPerL ?: 0.0 else d.gPerL, 2))

        fun apply() {
            val v = edit.text.parse() ?: return
            val gPerL = if (f.liquid) v * f.effectiveDensity else v
            if (abs(gPerL - d.gPerL) > 1e-6) viewModel.setDose(f.id, gPerL)
        }
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { edit.clearFocus(); apply() }
            false
        }
        edit.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) apply() }
        return row
    }

    private fun renderTargetRows(result: RecipeResult) {
        targetResultRows.removeAllViews()
        val header = layoutInflater.inflate(R.layout.item_target_result, targetResultRows, false)
        header.findViewById<TextView>(R.id.resultLabel).text = ""
        header.findViewById<TextView>(R.id.resultTarget).text = getString(R.string.recipe_col_target)
        header.findViewById<TextView>(R.id.resultWater).text = getString(R.string.recipe_col_water)
        header.findViewById<TextView>(R.id.resultFertilizer).text = getString(R.string.recipe_col_fertilizer)
        header.findViewById<TextView>(R.id.resultActual).text = getString(R.string.recipe_col_actual)
        header.findViewById<TextView>(R.id.resultDeviation).apply {
            text = getString(R.string.recipe_col_deviation)
            background = null
        }
        targetResultRows.addView(header)

        result.rows.filter { it.target != null || it.actual > 0.0005 }.forEach { r ->
            val row = layoutInflater.inflate(R.layout.item_target_result, targetResultRows, false)
            row.findViewById<TextView>(R.id.resultLabel).text = keyLabel(r.key)
            val digits = if (r.key.trace) 3 else 1
            row.findViewById<TextView>(R.id.resultTarget).text = r.target?.let { t ->
                when (t.mode) {
                    TargetMode.AT_MOST -> "≤ " + format(t.valueMgL, digits)
                    TargetMode.AT_LEAST -> "≥ " + format(t.valueMgL, digits)
                    else -> format(t.valueMgL, digits)
                }
            } ?: "–"
            row.findViewById<TextView>(R.id.resultWater).text = format(r.water, digits)
            row.findViewById<TextView>(R.id.resultFertilizer).text = format(r.fromFertilizer, digits)
            row.findViewById<TextView>(R.id.resultActual).text = format(r.actual, digits)
            val pill = row.findViewById<TextView>(R.id.resultDeviation)
            if (r.deviationPercent == null || r.rating == Rating.NONE) {
                pill.text = ""
                pill.background = null
            } else {
                // Avoid "-0 %" for tiny deviations
                val shown = if (abs(r.deviationPercent) < 0.5) 0.0 else r.deviationPercent
                pill.showStatus(getString(R.string.recipe_deviation_format, shown), r.rating.tone())
            }
            targetResultRows.addView(row)
        }
    }

    private fun ratiosText(result: RecipeResult): String {
        val r = result.ratios
        return buildList {
            add(getString(R.string.recipe_ratio_n, r.nTotal, r.nh4Share * 100))
            r.nToK?.let { add(getString(R.string.recipe_ratio_n_k, it)) }
            r.caToMg?.let { add(getString(R.string.recipe_ratio_ca_mg, it)) }
            r.kCaMgMass?.let { add(getString(R.string.recipe_ratio_k_ca_mg_mass, it.first, it.second)) }
            r.kCaMgMolar?.let { add(getString(R.string.recipe_ratio_k_ca_mg_molar, it.first, it.second)) }
            add(getString(R.string.recipe_ion_balance, result.cationsMmol, result.anionsMmol))
        }.joinToString("\n")
    }

    private fun renderWarnings(result: RecipeResult) {
        warningRows.removeAllViews()
        layoutWarnings.isVisible = result.warnings.isNotEmpty()
        result.warnings.forEach { w ->
            val (text, tone) = warningText(w)
            val view = TextView(requireContext(), null, 0, R.style.Grow_StatusPill)
            view.showStatus(text, tone)
            warningRows.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = resources.getDimensionPixelSize(R.dimen.recipe_grid_gap)
            })
        }
    }

    private fun warningText(w: RecipeWarning): Pair<String, StatusTone> = when (w) {
        is RecipeWarning.NoSupplier -> getString(R.string.warn_no_supplier, keyLabel(w.key)) to StatusTone.BAD
        is RecipeWarning.Nh4ShareTooHigh -> getString(R.string.warn_nh4_share, w.share * 100, w.max * 100) to StatusTone.WARN
        is RecipeWarning.AtMaxDose -> getString(R.string.warn_at_max, w.name) to StatusTone.WARN
        is RecipeWarning.IonBalance -> getString(R.string.warn_ion_balance, w.cations, w.anions) to StatusTone.INFO
        is RecipeWarning.WaterAnionsMissing -> getString(R.string.warn_water_anions, w.hco3MgL) to StatusTone.INFO
        is RecipeWarning.SulfateEstimated -> getString(R.string.warn_sulfate_estimated, w.name, w.sulfurPercent) to StatusTone.INFO
        is RecipeWarning.LabelChargeMismatch -> getString(R.string.warn_label_charge, w.name, w.gapPercent) to StatusTone.WARN
        is RecipeWarning.AcidNeutralization -> if (w.excessMmol > ACID_EXCESS_NOTICE_MMOL) {
            getString(R.string.warn_acid_excess, w.waterHco3MgL, w.excessMmol) to StatusTone.WARN
        } else {
            getString(R.string.warn_acid_neutralization, w.neutralizedMgL, w.waterHco3MgL, w.neutralizedMgL / w.waterHco3MgL * 100) to StatusTone.INFO
        }
        is RecipeWarning.IncompleteAnalysis -> getString(R.string.warn_incomplete, w.name) to StatusTone.INFO
        is RecipeWarning.PrecipitationRisk ->
            getString(R.string.warn_precipitation, w.calciumName, w.otherName, getString(w.group.labelRes())) to StatusTone.BAD
        is RecipeWarning.SolubilityExceeded -> getString(R.string.warn_solubility, w.name, w.stockGl, w.solubilityGl) to StatusTone.BAD
        is RecipeWarning.Coupled ->
            getString(R.string.warn_coupled, keyLabel(w.first), keyLabel(w.second), w.fertilizer, w.ratio) to StatusTone.INFO
        is RecipeWarning.LimitedBy -> getString(R.string.warn_limited_by, keyLabel(w.limited), keyLabel(w.by)) to StatusTone.WARN
        is RecipeWarning.EcAboveMax -> getString(R.string.warn_ec_above_max, w.ec, w.max) to StatusTone.WARN
    }

    private fun mixingText(result: RecipeResult): String {
        val steps = mutableListOf(getString(R.string.mix_step_fill))
        val (acids, salts) = result.components.filter { it.gPerL > 0 }.partition { it.fertilizer.acidConcentration != null }
        listOf(TankGroup.A, TankGroup.B, TankGroup.ANY).forEach { group ->
            val names = salts.filter { it.fertilizer.group == group }.map { d ->
                d.stockMlPerTank?.let { getString(R.string.mix_stock_item, d.fertilizer.name, it) } ?: d.fertilizer.name
            }
            if (names.isNotEmpty()) steps += getString(R.string.mix_step_group, getString(group.labelRes()), names.joinToString(", "))
        }
        if (acids.isEmpty()) {
            steps += getString(R.string.mix_step_finish)
        } else {
            // Acid goes in last and in small steps, guided by the pH meter
            steps += getString(R.string.mix_step_fill_up)
            acids.forEach { steps += getString(R.string.mix_step_acid, it.fertilizer.name, it.mlPerTank ?: 0.0) }
        }
        return steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
    }

    private fun renderSavedRecipes(state: RecipeUiState) {
        cardSaved.isVisible = state.recipes.isNotEmpty()
        textCalibration.text = if (state.calibrationCount > 0) {
            resources.getQuantityString(R.plurals.recipe_calibration_info, state.calibrationCount, state.calibrationCount, state.ecCalibration)
        } else getString(R.string.recipe_calibration_none)
        savedRecipeRows.removeAllViews()
        val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)
        state.recipes.forEachIndexed { index, r ->
            val row = layoutInflater.inflate(R.layout.item_saved_recipe, savedRecipeRows, false)
            row.findViewById<TextView>(R.id.savedRecipeName).text = r.name
            row.findViewById<TextView>(R.id.savedRecipeDetails).text = listOfNotNull(
                dateFormat.format(Date(r.dateMillis)),
                getString(R.string.recipe_saved_ec, r.ecForecast),
                r.measuredEc?.let { getString(R.string.recipe_saved_measured_ec, it) },
                r.measuredPh?.let { getString(R.string.recipe_saved_measured_ph, it) }
            ).joinToString(" · ")
            row.setOnClickListener { showRecipeActions(index, r) }
            savedRecipeRows.addView(row)
        }
    }

    // --- Dialogs ---------------------------------------------------------------------------------

    private fun showNameDialog(title: Int, initial: String, onSave: (String) -> Unit, neutral: Pair<Int, () -> Unit>? = null) {
        val view = layoutInflater.inflate(R.layout.dialog_preset_name, null)
        val edit = view.findViewById<TextInputEditText>(R.id.editPresetName)
        edit.setText(initial)
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.recipe_save_button) { _, _ ->
                val name = edit.text?.toString()?.trim().orEmpty()
                if (name.isNotEmpty()) onSave(name)
            }
            .setNegativeButton(android.R.string.cancel, null)
        neutral?.let { (label, action) -> builder.setNeutralButton(label) { _, _ -> action() } }
        builder.show()
    }

    private fun showSaveTargetDialog() {
        val state = viewModel.state.value ?: return
        val current = state.draft.target.name
        val index = state.savedTargets.indexOfFirst { it.name == current }
        showNameDialog(
            R.string.recipe_save_target_title, current, viewModel::saveTarget,
            neutral = if (index >= 0) R.string.recipe_delete to { viewModel.deleteTarget(index) } else null
        )
    }

    private fun showSaveRecipeDialog() {
        val name = viewModel.state.value?.draft?.target?.name.orEmpty()
        showNameDialog(R.string.recipe_save_title, name, viewModel::saveRecipe)
    }

    private fun showRecipeActions(index: Int, recipe: SavedRecipe) {
        val actions = arrayOf(getString(R.string.recipe_load), getString(R.string.recipe_enter_measurement), getString(R.string.recipe_delete))
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(recipe.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> viewModel.loadRecipe(index)
                    1 -> showMeasurementDialog(index, recipe)
                    2 -> viewModel.deleteRecipe(index)
                }
            }
            .show()
    }

    private fun showMeasurementDialog(index: Int, recipe: SavedRecipe) {
        val view = layoutInflater.inflate(R.layout.dialog_recipe_measurement, null)
        val ec = view.findViewById<TextInputEditText>(R.id.editMeasuredEc)
        val ph = view.findViewById<TextInputEditText>(R.id.editMeasuredPh)
        recipe.measuredEc?.let { ec.setText(plain(it)) }
        recipe.measuredPh?.let { ph.setText(plain(it)) }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.recipe_enter_measurement)
            .setMessage(getString(R.string.recipe_measurement_message, recipe.ecForecast))
            .setView(view)
            .setPositiveButton(R.string.recipe_save_button) { _, _ -> viewModel.setMeasurement(index, ec.text.parse(), ph.text.parse()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showFertilizerDialog(existing: Fertilizer?) {
        val view = layoutInflater.inflate(R.layout.dialog_fertilizer, null)
        val name = view.findViewById<TextInputEditText>(R.id.editFertilizerName)
        val liquid = view.findViewById<MaterialSwitch>(R.id.switchLiquid)
        val oxide = view.findViewById<MaterialSwitch>(R.id.switchOxide)
        val chelated = view.findViewById<MaterialSwitch>(R.id.switchChelated)
        val incomplete = view.findViewById<MaterialSwitch>(R.id.switchIncomplete)
        val estimateSulfate = view.findViewById<MaterialSwitch>(R.id.switchEstimateSulfate)
        val groupDropdown = view.findViewById<MaterialAutoCompleteTextView>(R.id.dropdownGroup)
        val propertyRows = view.findViewById<LinearLayout>(R.id.fertilizerPropertyRows)
        val analysisRows = view.findViewById<LinearLayout>(R.id.analysisRows)

        val density = numberField(getString(R.string.recipe_fertilizer_density))
        val maxDose = numberField(getString(R.string.recipe_fertilizer_max))
        val solubility = numberField(getString(R.string.recipe_fertilizer_solubility))
        // Long hints ("Stammlösung (g/L)") need the full width
        // Phosphoric acid: only the concentration is entered, P and density follow from it
        val isAcid = existing?.acidConcentration != null
        val acidConcentration = numberField(getString(R.string.recipe_acid_concentration))
        val acidLayout = acidConcentration.parentLayout() as TextInputLayout
        fun showAcidInfo() {
            val c = acidConcentration.text.parse()?.takeIf { it > 0 && it <= PhosphoricAcid.MAX_CONCENTRATION }
            acidLayout.error = if (c == null) getString(R.string.recipe_acid_range, PhosphoricAcid.MAX_CONCENTRATION) else null
            acidLayout.helperText = c?.let {
                getString(R.string.recipe_acid_info, PhosphoricAcid.phosphorusPercent(it), PhosphoricAcid.density(it))
            }
        }
        val properties = listOfNotNull(acidConcentration.takeIf { isAcid }, density, maxDose, solubility)
        addGrid(propertyRows, properties.map { it.parentLayout() }, columns = 1)
        density.parentLayout().isVisible = existing?.liquid == true && !isAcid
        if (isAcid) {
            acidConcentration.setText(plain(existing!!.acidConcentration!!))
            showAcidInfo()
            acidConcentration.doAfterTextChanged { showAcidInfo() }
            listOf(R.id.labelAnalysis, R.id.switchOxide, R.id.analysisRows, R.id.switchChelated, R.id.switchIncomplete,
                R.id.switchEstimateSulfate, R.id.switchLiquid).forEach { view.findViewById<View>(it).isVisible = false }
        }

        // Group: automatic suggestion, A, B or either tank
        val groupOptions = listOf<TankGroup?>(null, TankGroup.A, TankGroup.B, TankGroup.ANY)
        val groupLabels = groupOptions.map { if (it == null) getString(R.string.recipe_group_auto) else getString(it.labelRes()) }
        groupDropdown.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, groupLabels))
        var group: TankGroup? = existing?.group
        groupDropdown.setText(groupLabels[groupOptions.indexOf(group)], false)
        groupDropdown.setOnItemClickListener { _, _, position, _ -> group = groupOptions[position] }

        val analysisFields = Element.fertilizerElements.associateWith { e -> numberField(elementLabel(e)) }
        addGrid(analysisRows, analysisFields.values.map { it.parentLayout() })

        // Each field is entered as oxide or element on its own: EU labels mix both (e.g. GHF Grow: P2O5, K2O, MgO
        // as oxides but S as element). The switch above sets all fields at once.
        val asOxide = mutableSetOf<Element>()
        fun setOxide(e: Element, oxideForm: Boolean) {
            val ox = Oxide.forElement(e) ?: return
            if ((e in asOxide) == oxideForm) return
            val field = analysisFields.getValue(e)
            field.text.parse()?.let { v -> field.setText(plain(if (oxideForm) ox.fromElement(v) else ox.toElement(v))) }
            if (oxideForm) asOxide += e else asOxide -= e
            (field.parentLayout() as TextInputLayout).hint =
                getString(R.string.recipe_percent_format, if (oxideForm) ox.label() else elementLabel(e))
        }
        analysisFields.forEach { (e, field) ->
            val layout = field.parentLayout() as TextInputLayout
            layout.hint = getString(R.string.recipe_percent_format, elementLabel(e))
            if (Oxide.forElement(e) == null) return@forEach
            layout.endIconMode = TextInputLayout.END_ICON_CUSTOM
            layout.setEndIconDrawable(R.drawable.ic_swap)
            layout.endIconContentDescription = getString(R.string.recipe_toggle_oxide)
            layout.setEndIconOnClickListener { setOxide(e, e !in asOxide) }
        }

        existing?.let { f ->
            name.setText(f.name)
            liquid.isChecked = f.liquid
            f.densityGml?.let { density.setText(plain(it)) }
            f.maxGl?.let { maxDose.setText(plain(it)) }
            f.solubilityGl?.let { solubility.setText(plain(it)) }
            chelated.isChecked = f.chelatedCalcium
            incomplete.isChecked = f.incomplete
            estimateSulfate.isChecked = f.estimateSulfate
            f.analysis.forEach { (e, v) -> analysisFields[e]?.setText(plain(v)) }
        }
        liquid.setOnCheckedChangeListener { _, checked -> density.parentLayout().isVisible = checked && !isAcid }
        // Converts the values that are already typed in
        oxide.setOnCheckedChangeListener { _, checked -> analysisFields.keys.forEach { setOxide(it, checked) } }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (existing == null) R.string.recipe_add_fertilizer else R.string.recipe_edit_fertilizer)
            .setView(view)
            .setPositiveButton(R.string.recipe_save_button, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        // Delete (own fertilizer) or reset (edited built-in one) sits in the content: three dialog buttons don't fit
        if (existing != null) {
            view.findViewById<Button>(R.id.btnRemoveFertilizer).apply {
                isVisible = true
                setText(if (existing.builtIn) R.string.recipe_reset else R.string.recipe_delete)
                setOnClickListener {
                    viewModel.deleteFertilizer(existing.id)
                    dialog.dismiss()
                }
            }
        }
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val fertilizerName = name.text?.toString()?.trim().orEmpty()
            if (fertilizerName.isEmpty()) {
                view.findViewById<TextInputLayout>(R.id.layoutFertilizerName).error = getString(R.string.recipe_name_required)
                return@setOnClickListener
            }
            if (isAcid) {
                val c = acidConcentration.text.parse()?.takeIf { it > 0 && it <= PhosphoricAcid.MAX_CONCENTRATION }
                    ?: return@setOnClickListener
                val acid = PhosphoricAcid.fertilizer(existing!!.id, fertilizerName, c, existing.builtIn).copy(
                    group = group ?: TankGroup.B,
                    stockGl = existing.stockGl,
                    maxGl = maxDose.text.parse()?.takeIf { it > 0 },
                    solubilityGl = solubility.text.parse()?.takeIf { it > 0 },
                    note = existing.note
                )
                viewModel.saveFertilizer(acid)
                dialog.dismiss()
                return@setOnClickListener
            }
            val analysis = analysisFields.mapNotNull { (e, field) ->
                val v = field.text.parse()?.takeIf { it > 0 } ?: return@mapNotNull null
                val ox = Oxide.forElement(e)
                e to if (e in asOxide && ox != null) ox.toElement(v) else v
            }.toMap()
            val fertilizer = Fertilizer(
                id = existing?.id ?: viewModel.newFertilizerId(),
                name = fertilizerName,
                analysis = analysis,
                liquid = liquid.isChecked,
                densityGml = if (liquid.isChecked) density.text.parse()?.takeIf { it > 0 } else null,
                group = group ?: Fertilizer.suggestGroup(analysis),
                // The stock concentration is set per recipe in the fertilizer list
                stockGl = existing?.stockGl,
                maxGl = maxDose.text.parse()?.takeIf { it > 0 },
                solubilityGl = solubility.text.parse()?.takeIf { it > 0 },
                chelatedCalcium = chelated.isChecked,
                incomplete = incomplete.isChecked,
                estimateSulfate = estimateSulfate.isChecked,
                builtIn = existing?.builtIn == true,
                note = existing?.note.orEmpty()
            )
            viewModel.saveFertilizer(fertilizer)
            dialog.dismiss()
        }
    }

    // --- Labels & formatting ---------------------------------------------------------------------

    private fun analysisSummary(f: Fertilizer): String {
        val parts = Element.fertilizerElements.filter { f.percent(it) > 0 }.map { e ->
            val estimated = e == Element.S && f.estimatedSulfurPercent > 0
            "${elementLabel(e)} ${if (estimated) "≈ " else ""}${format(f.percent(e), if (e.trace) 3 else 2)} %" +
                if (estimated) " (${getString(R.string.recipe_estimated)})" else ""
        }
        val acid = f.acidConcentration?.let { getString(R.string.recipe_acid_summary, it, f.effectiveDensity) }
        val text = listOfNotNull(acid, if (parts.isEmpty()) getString(R.string.recipe_no_analysis) else parts.joinToString(" · "))
            .joinToString(" · ")
        val extra = listOfNotNull(
            getString(f.group.labelRes()),
            if (f.liquid) getString(R.string.recipe_liquid) else null,
            if (f.incomplete) getString(R.string.recipe_incomplete) else null,
            f.labelChargeGapPercent?.takeIf { abs(it) > Fertilizer.LABEL_MISMATCH_PERCENT }
                ?.let { getString(R.string.recipe_label_mismatch, it) }
        )
        return (listOf(text) + extra).joinToString(" · ")
    }

    private fun keyLabel(key: TargetKey): String =
        if (key == TargetKey.N_TOTAL) getString(R.string.recipe_n_total) else elementLabel(key.elements.single())

    private fun elementLabel(e: Element): String = e.symbol

    private fun Oxide.label(): String = when (this) {
        Oxide.P2O5 -> "P₂O₅"
        Oxide.K2O -> "K₂O"
        Oxide.CAO -> "CaO"
        Oxide.MGO -> "MgO"
        Oxide.SO3 -> "SO₃"
    }

    private fun TargetMode.labelRes(): Int = when (this) {
        TargetMode.EXACT -> R.string.target_mode_exact
        TargetMode.AT_MOST -> R.string.target_mode_at_most
        TargetMode.AT_LEAST -> R.string.target_mode_at_least
        TargetMode.IGNORE -> R.string.target_mode_ignore
    }

    private fun TankGroup.labelRes(): Int = when (this) {
        TankGroup.A -> R.string.tank_group_a
        TankGroup.B -> R.string.tank_group_b
        TankGroup.ANY -> R.string.tank_group_any
    }

    private fun Rating.tone(): StatusTone = when (this) {
        Rating.GOOD -> StatusTone.GOOD
        Rating.WARN -> StatusTone.WARN
        Rating.BAD -> StatusTone.BAD
        Rating.NONE -> StatusTone.INFO
    }

    private fun format(value: Double, digits: Int): String = String.format(Locale.getDefault(), "%.${digits}f", value)

    /** Number without trailing zeros for input fields. */
    /** Number with at most two decimals for fields filled from an analysis. */
    private fun plainShort(value: Double): String =
        java.math.BigDecimal(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun plain(value: Double): String =
        java.math.BigDecimal(value).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun CharSequence?.parse(): Double? = this?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull()

    private companion object {
        /** Free acid above this (mmol/l) gets a warning instead of the neutralization info. */
        const val ACID_EXCESS_NOTICE_MMOL = 0.05
    }
}
