package io.github.thedude1996.growcalc.settings

import android.content.Context
import androidx.core.content.edit
import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.Fertilizer
import io.github.thedude1996.growcalc.calculation.RecipeTarget
import io.github.thedude1996.growcalc.calculation.TargetKey
import io.github.thedude1996.growcalc.calculation.TargetMode
import io.github.thedude1996.growcalc.calculation.TargetValue
import io.github.thedude1996.growcalc.calculation.WaterProfile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The editable input of the custom recipe screen. */
data class RecipeDraft(
    val target: RecipeTarget = RecipeTarget(),
    val water: WaterProfile = WaterProfile(),
    /** Selected fertilizer id → fixed dose in g/l (null = optimized). */
    val selection: Map<String, Double?> = emptyMap(),
    val tankLiters: Double = 100.0,
    /** Fertilizer id → concentration of its stock solution in g/l (solids only). */
    val stockGl: Map<String, Double> = emptyMap()
)

data class SavedDose(val fertilizerId: String, val gPerL: Double, val fixed: Boolean)

/** A calculated and saved recipe; [measuredEc]/[measuredPh] are entered after mixing and calibrate the EC forecast. */
data class SavedRecipe(
    val name: String,
    val dateMillis: Long,
    val draft: RecipeDraft,
    val doses: List<SavedDose>,
    val ecRaw: Double,
    val ecForecast: Double,
    val measuredEc: Double? = null,
    val measuredPh: Double? = null
)

interface RecipeStore {
    /** User-created fertilizers and edited copies of built-in ones (same id). */
    fun loadFertilizers(): List<Fertilizer>
    fun saveFertilizers(fertilizers: List<Fertilizer>)
    fun loadDraft(): RecipeDraft?
    fun saveDraft(draft: RecipeDraft)
    fun loadTargets(): List<RecipeTarget>
    fun saveTargets(targets: List<RecipeTarget>)
    fun loadRecipes(): List<SavedRecipe>
    fun saveRecipes(recipes: List<SavedRecipe>)
}

class SharedPrefsRecipeStore(context: Context) : RecipeStore {

    private val prefs = context.applicationContext.getSharedPreferences(AppSettings.PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadFertilizers(): List<Fertilizer> = readArray(KEY_FERTILIZERS) { RecipeJson.fertilizer(it) }
    override fun saveFertilizers(fertilizers: List<Fertilizer>) = writeArray(KEY_FERTILIZERS, fertilizers.map(RecipeJson::toJson))

    override fun loadDraft(): RecipeDraft? = prefs.getString(KEY_DRAFT, null)?.let {
        try { RecipeJson.draft(JSONObject(it)) } catch (_: JSONException) { null }
    }

    override fun saveDraft(draft: RecipeDraft) {
        prefs.edit { putString(KEY_DRAFT, RecipeJson.toJson(draft).toString()) }
    }

    override fun loadTargets(): List<RecipeTarget> = readArray(KEY_TARGETS) { RecipeJson.target(it) }
    override fun saveTargets(targets: List<RecipeTarget>) = writeArray(KEY_TARGETS, targets.map(RecipeJson::toJson))

    override fun loadRecipes(): List<SavedRecipe> = readArray(KEY_RECIPES) { RecipeJson.recipe(it) }
    override fun saveRecipes(recipes: List<SavedRecipe>) = writeArray(KEY_RECIPES, recipes.map(RecipeJson::toJson))

    private fun <T> readArray(key: String, parse: (JSONObject) -> T): List<T> {
        val text = prefs.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(text)
            (0 until array.length()).map { parse(array.getJSONObject(it)) }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun writeArray(key: String, items: List<JSONObject>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        prefs.edit { putString(key, array.toString()) }
    }

    companion object {
        private const val KEY_FERTILIZERS = "recipe_fertilizers"
        private const val KEY_DRAFT = "recipe_draft"
        private const val KEY_TARGETS = "recipe_targets"
        private const val KEY_RECIPES = "recipe_saved"
    }
}

/** JSON mapping of the recipe data, kept separate so it can be unit tested without Android. */
object RecipeJson {

    fun toJson(f: Fertilizer): JSONObject = JSONObject()
        .put("id", f.id)
        .put("name", f.name)
        .put("analysis", elementMap(f.analysis))
        .put("liquid", f.liquid)
        .putOpt("density", f.densityGml)
        .put("group", f.group.name)
        .putOpt("stock", f.stockGl)
        .put("min", f.minGl)
        .putOpt("max", f.maxGl)
        .putOpt("solubility", f.solubilityGl)
        .putOpt("ecPerGl", f.ecPerGl)
        .put("chelatedCa", f.chelatedCalcium)
        .put("incomplete", f.incomplete)
        .put("estimateS", f.estimateSulfate)
        .putOpt("acidConc", f.acidConcentration)
        .put("builtIn", f.builtIn)
        .put("note", f.note)

    fun fertilizer(o: JSONObject): Fertilizer {
        val analysis = elements(o.getJSONObject("analysis"))
        return Fertilizer(
            id = o.getString("id"),
            name = o.getString("name"),
            analysis = analysis,
            liquid = o.optBoolean("liquid"),
            densityGml = o.optDoubleOrNull("density"),
            group = enumOr(o.optString("group"), Fertilizer.suggestGroup(analysis)),
            stockGl = o.optDoubleOrNull("stock"),
            minGl = o.optDouble("min", 0.0),
            maxGl = o.optDoubleOrNull("max"),
            solubilityGl = o.optDoubleOrNull("solubility"),
            ecPerGl = o.optDoubleOrNull("ecPerGl"),
            chelatedCalcium = o.optBoolean("chelatedCa"),
            incomplete = o.optBoolean("incomplete"),
            estimateSulfate = o.optBoolean("estimateS", true),
            acidConcentration = o.optDoubleOrNull("acidConc"),
            builtIn = o.optBoolean("builtIn"),
            note = o.optString("note")
        )
    }

    fun toJson(t: RecipeTarget): JSONObject {
        val values = JSONObject()
        t.values.forEach { (key, v) ->
            values.put(key.name, JSONObject().put("value", v.valueMgL).put("mode", v.mode.name).put("weight", v.weight))
        }
        return JSONObject().put("name", t.name).put("values", values).putOpt("ecMax", t.ecMax).put("nh4Max", t.nh4ShareMax)
    }

    fun target(o: JSONObject): RecipeTarget {
        val values = o.optJSONObject("values") ?: JSONObject()
        val map = values.keys().asSequence().mapNotNull { name ->
            val key = TargetKey.entries.find { it.name == name } ?: return@mapNotNull null
            val v = values.getJSONObject(name)
            key to TargetValue(v.getDouble("value"), enumOr(v.optString("mode"), TargetMode.EXACT), v.optDouble("weight", key.defaultWeight))
        }.toMap()
        return RecipeTarget(o.optString("name"), map, o.optDoubleOrNull("ecMax"), o.optDouble("nh4Max", 0.15))
    }

    fun toJson(w: WaterProfile): JSONObject = JSONObject().put("name", w.name).put("values", elementMap(w.values)).put("ec", w.ec)

    fun water(o: JSONObject): WaterProfile =
        WaterProfile(o.optString("name"), elements(o.optJSONObject("values") ?: JSONObject()), o.optDouble("ec", 0.0))

    fun toJson(d: RecipeDraft): JSONObject {
        val selection = JSONArray()
        d.selection.forEach { (id, fixed) -> selection.put(JSONObject().put("id", id).putOpt("fixed", fixed)) }
        return JSONObject()
            .put("target", toJson(d.target))
            .put("water", toJson(d.water))
            .put("selection", selection)
            .put("tank", d.tankLiters)
            .put("stock", JSONObject().apply { d.stockGl.forEach { (id, g) -> put(id, g) } })
    }

    fun draft(o: JSONObject): RecipeDraft {
        val selection = o.optJSONArray("selection") ?: JSONArray()
        val map = (0 until selection.length()).associate { i ->
            val s = selection.getJSONObject(i)
            s.getString("id") to s.optDoubleOrNull("fixed")
        }
        return RecipeDraft(
            target = o.optJSONObject("target")?.let(::target) ?: RecipeTarget(),
            water = o.optJSONObject("water")?.let(::water) ?: WaterProfile(),
            selection = map,
            tankLiters = o.optDouble("tank", 100.0),
            stockGl = o.optJSONObject("stock")?.let { s -> s.keys().asSequence().associateWith { s.getDouble(it) } }.orEmpty()
        )
    }

    fun toJson(r: SavedRecipe): JSONObject {
        val doses = JSONArray()
        r.doses.forEach { doses.put(JSONObject().put("id", it.fertilizerId).put("g", it.gPerL).put("fixed", it.fixed)) }
        return JSONObject()
            .put("name", r.name)
            .put("date", r.dateMillis)
            .put("draft", toJson(r.draft))
            .put("doses", doses)
            .put("ecRaw", r.ecRaw)
            .put("ec", r.ecForecast)
            .putOpt("measuredEc", r.measuredEc)
            .putOpt("measuredPh", r.measuredPh)
    }

    fun recipe(o: JSONObject): SavedRecipe {
        val doses = o.optJSONArray("doses") ?: JSONArray()
        return SavedRecipe(
            name = o.getString("name"),
            dateMillis = o.optLong("date"),
            draft = draft(o.getJSONObject("draft")),
            doses = (0 until doses.length()).map { i ->
                val d = doses.getJSONObject(i)
                SavedDose(d.getString("id"), d.getDouble("g"), d.optBoolean("fixed"))
            },
            ecRaw = o.optDouble("ecRaw", 0.0),
            ecForecast = o.optDouble("ec", 0.0),
            measuredEc = o.optDoubleOrNull("measuredEc"),
            measuredPh = o.optDoubleOrNull("measuredPh")
        )
    }

    private fun elementMap(map: Map<Element, Double>): JSONObject {
        val o = JSONObject()
        map.forEach { (e, v) -> o.put(e.name, v) }
        return o
    }

    private fun elements(o: JSONObject): Map<Element, Double> = o.keys().asSequence().mapNotNull { name ->
        Element.entries.find { it.name == name }?.let { it to o.getDouble(name) }
    }.toMap()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().find { it.name == name } ?: fallback

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeIf { !it.isNaN() } else null

}
