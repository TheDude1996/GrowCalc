package io.github.thedude1996.growcalc.calculation

import kotlin.math.max

/**
 * Nutrient elements of the custom recipe calculator. Analyses are always stored as element (not oxide) mass %.
 *
 * @param mgPerMmolCharge mg per mmol of charge (for EC and ion balance), null for trace elements
 * @param charge +1 cation, -1 anion, 0 not part of the EC calculation
 */
enum class Element(val mgPerMmolCharge: Double?, val charge: Int, val trace: Boolean = false, val waterOnly: Boolean = false) {
    N_NO3(14.007, -1),
    N_NH4(14.007, +1),
    P(30.974, -1),
    K(39.098, +1),
    CA(20.039, +1),
    MG(12.153, +1),
    S(16.030, -1),
    FE(null, 0, trace = true),
    MN(null, 0, trace = true),
    ZN(null, 0, trace = true),
    CU(null, 0, trace = true),
    B(null, 0, trace = true),
    MO(null, 0, trace = true),
    NA(22.990, +1, waterOnly = true),
    CL(35.453, -1, waterOnly = true),
    HCO3(61.017, -1, waterOnly = true);

    /** Chemical symbol shown in the UI. */
    val symbol: String
        get() = when (this) {
            N_NO3 -> "NO₃-N"
            N_NH4 -> "NH₄-N"
            P -> "P"
            K -> "K"
            CA -> "Ca"
            MG -> "Mg"
            S -> "S"
            FE -> "Fe"
            MN -> "Mn"
            ZN -> "Zn"
            CU -> "Cu"
            B -> "B"
            MO -> "Mo"
            NA -> "Na"
            CL -> "Cl"
            HCO3 -> "HCO₃"
        }

    companion object {
        /** Elements a fertilizer analysis can contain. */
        val fertilizerElements = entries.filter { !it.waterOnly }
    }
}

/** What a recipe target refers to: a single element or the derived total nitrogen (NO3 + NH4). */
enum class TargetKey(val elements: List<Element>) {
    N_TOTAL(listOf(Element.N_NO3, Element.N_NH4)),
    N_NO3(listOf(Element.N_NO3)),
    N_NH4(listOf(Element.N_NH4)),
    P(listOf(Element.P)),
    K(listOf(Element.K)),
    CA(listOf(Element.CA)),
    MG(listOf(Element.MG)),
    S(listOf(Element.S)),
    FE(listOf(Element.FE)),
    MN(listOf(Element.MN)),
    ZN(listOf(Element.ZN)),
    CU(listOf(Element.CU)),
    B(listOf(Element.B)),
    MO(listOf(Element.MO));

    val trace: Boolean get() = elements.all { it.trace }

    /** Default weight: main nutrients 1, trace elements 0.3. */
    val defaultWeight: Double get() = if (trace) 0.3 else 1.0
}

/** Oxide forms printed on fertilizer labels and their factor to the element. */
enum class Oxide(val element: Element, val factor: Double) {
    P2O5(Element.P, 0.4364),
    K2O(Element.K, 0.8301),
    CAO(Element.CA, 0.7147),
    MGO(Element.MG, 0.6030),
    SO3(Element.S, 0.4005);

    fun toElement(oxidePercent: Double): Double = oxidePercent * factor
    fun fromElement(elementPercent: Double): Double = elementPercent / factor

    companion object {
        fun forElement(element: Element): Oxide? = entries.find { it.element == element }
    }
}

/** Which stock tank a component goes into. Calcium (A) and sulfate/phosphate (B) must not share a concentrate. */
enum class TankGroup { A, B, ANY }

data class Fertilizer(
    val id: String,
    val name: String,
    /** Element → mass %. */
    val analysis: Map<Element, Double>,
    val liquid: Boolean = false,
    /** g/ml, only for liquids; dose is handled in g internally and shown in ml. */
    val densityGml: Double? = null,
    val group: TankGroup = suggestGroup(analysis),
    /** Concentration of the stock solution in g/l; if set, amounts are also given in ml stock solution. */
    val stockGl: Double? = null,
    val minGl: Double = 0.0,
    val maxGl: Double? = null,
    /** Solubility at 20 °C in g/l, used to check the stock solution. */
    val solubilityGl: Double? = null,
    /** Measured EC per 1 g/l in mS/cm (optional alternative to the ion based estimate). */
    val ecPerGl: Double? = null,
    /** Chelated calcium (Ca-EDTA) does not precipitate with sulfate/phosphate. */
    val chelatedCalcium: Boolean = false,
    /** The analysis is known to be incomplete (values missing on the label). */
    val incomplete: Boolean = false,
    val builtIn: Boolean = false,
    val note: String = "",
    /**
     * A fertilizer salt is electrically neutral. If the label declares no sulfur and the declared cations exceed the
     * declared anions, the gap is counted as sulfate (labels often leave it out, e.g. Hakaphos).
     */
    val estimateSulfate: Boolean = true,
    /** Phosphoric acid: H3PO4 concentration in % (w/w); null for all other fertilizers. See [PhosphoricAcid]. */
    val acidConcentration: Double? = null
) {
    /** Sulfur in % estimated from the charge gap of the label; 0 if the label declares S or nothing is missing. */
    val estimatedSulfurPercent: Double = estimateSulfur()

    /** Mass % including the estimated sulfur, used for all calculations. */
    fun percent(element: Element): Double =
        (analysis[element] ?: 0.0) + if (element == Element.S) estimatedSulfurPercent else 0.0

    /** Cations and anions declared on the label in mmol charge per gram. */
    fun declaredCharge(sign: Int): Double = analysis.entries
        .filter { it.key.charge == sign }
        .sumOf { it.value * 10.0 / it.key.mgPerMmolCharge!! }

    private fun estimateSulfur(): Double {
        // Chelated calcium is balanced by the chelate (EDTA), which is not part of the analysis
        if (!estimateSulfate || chelatedCalcium || acidConcentration != null || (analysis[Element.S] ?: 0.0) > 0) return 0.0
        val cations = declaredCharge(+1)
        val gap = cations - declaredCharge(-1)
        // Ignore rounding noise of complete labels
        if (gap <= max(0.05, cations * SULFATE_GAP_TOLERANCE)) return 0.0
        return gap * Element.S.mgPerMmolCharge!! / 10.0
    }

    /**
     * Plausibility of a label that declares sulfur: (cations − anions) / cations in %. A complete label of a neutral
     * salt mix is close to 0; more than [LABEL_MISMATCH_PERCENT] points to a typo, an unconverted oxide or ions the
     * analysis cannot express (urea, chloride, carbonate). Null if no sulfur is declared or nothing is charged.
     */
    val labelChargeGapPercent: Double?
        get() {
            if ((analysis[Element.S] ?: 0.0) <= 0 || chelatedCalcium) return null
            val cations = declaredCharge(+1)
            if (cations <= 0) return null
            return (cations - declaredCharge(-1)) / cations * 100.0
        }

    /** mg of the element per g of fertilizer (% × 10). */
    fun mgPerGram(element: Element): Double = percent(element) * 10.0

    /** Density used to convert between g and ml (1.0 if unknown). */
    val effectiveDensity: Double get() = densityGml ?: 1.0

    fun containsCalcium(): Boolean = percent(Element.CA) > 0
    fun containsSulfateOrPhosphate(): Boolean = percent(Element.S) > 0 || percent(Element.P) > 0

    companion object {
        /** Charge gaps up to 3 % of the cations count as rounding on the label. */
        const val SULFATE_GAP_TOLERANCE = 0.03

        /** A label with declared sulfur whose charges differ by more than this (in %) is flagged. */
        const val LABEL_MISMATCH_PERCENT = 5.0

        /** Calcium → A, sulfate or phosphate → B, rest → either tank. */
        fun suggestGroup(analysis: Map<Element, Double>): TankGroup = when {
            (analysis[Element.CA] ?: 0.0) > 0 -> TankGroup.A
            (analysis[Element.S] ?: 0.0) > 0 || (analysis[Element.P] ?: 0.0) > 0 -> TankGroup.B
            else -> TankGroup.ANY
        }
    }
}

enum class TargetMode { EXACT, AT_MOST, AT_LEAST, IGNORE }

data class TargetValue(
    val valueMgL: Double,
    val mode: TargetMode = TargetMode.EXACT,
    val weight: Double = 1.0
)

data class RecipeTarget(
    val name: String = "",
    val values: Map<TargetKey, TargetValue> = emptyMap(),
    /** Optional EC limit in mS/cm. */
    val ecMax: Double? = null,
    /** Warning threshold for the ammonium share of total nitrogen. */
    val nh4ShareMax: Double = 0.15
) {
    fun valueFor(key: TargetKey): TargetValue? = values[key]?.takeIf { it.mode != TargetMode.IGNORE }
}

data class WaterProfile(
    val name: String = "",
    /** Element → mg/l. */
    val values: Map<Element, Double> = emptyMap(),
    /** Measured EC of the water in mS/cm (only used for the per-component EC alternative). */
    val ec: Double = 0.0
) {
    fun mgL(element: Element): Double = values[element] ?: 0.0
}

/** A fertilizer selected for the recipe; [fixedGl] pins its dose. */
data class RecipeComponent(val fertilizer: Fertilizer, val fixedGl: Double? = null)

data class RecipeInput(
    val target: RecipeTarget,
    val water: WaterProfile,
    val components: List<RecipeComponent>,
    val tankLiters: Double,
    /** Factor between measured and estimated EC (median of the last measurements), 1.0 by default. */
    val ecCalibration: Double = 1.0
)

data class DosedComponent(
    val fertilizer: Fertilizer,
    val gPerL: Double,
    val fixed: Boolean,
    val tankLiters: Double
) {
    val gPerTank: Double get() = gPerL * tankLiters

    /** ml per liter for liquids, null for solids. */
    val mlPerL: Double? get() = if (fertilizer.liquid) gPerL / fertilizer.effectiveDensity else null
    val mlPerTank: Double? get() = mlPerL?.let { it * tankLiters }

    /** ml of stock solution per tank, if a stock concentration is set. */
    val stockMlPerTank: Double? get() = fertilizer.stockGl?.takeIf { it > 0 }?.let { gPerTank / it * 1000.0 }

    /** ml of stock solution per liter of nutrient solution, if a stock concentration is set. */
    val stockMlPerL: Double? get() = fertilizer.stockGl?.takeIf { it > 0 }?.let { gPerL / it * 1000.0 }

    val atMax: Boolean get() = !fixed && fertilizer.maxGl != null && gPerL >= fertilizer.maxGl - 1e-6
}

enum class Rating { GOOD, WARN, BAD, NONE }

data class TargetRow(
    val key: TargetKey,
    val target: TargetValue?,
    val water: Double,
    val fromFertilizer: Double,
    val actual: Double,
    /** Deviation from the target in %, null without target. */
    val deviationPercent: Double?,
    val rating: Rating
)

data class RecipeRatios(
    val nTotal: Double,
    val nh4Share: Double,
    val nToK: Double?,
    val caToMg: Double?,
    /** K : Ca : Mg by mass, normalized to Mg = 1 (null if Mg is 0). */
    val kCaMgMass: Triple<Double, Double, Double>?,
    /** K : Ca : Mg in mmol(+), normalized to Mg = 1. */
    val kCaMgMolar: Triple<Double, Double, Double>?
)

sealed class RecipeWarning {
    data class NoSupplier(val key: TargetKey) : RecipeWarning()
    data class Nh4ShareTooHigh(val share: Double, val max: Double) : RecipeWarning()
    data class AtMaxDose(val name: String) : RecipeWarning()
    data class IonBalance(val cations: Double, val anions: Double) : RecipeWarning()
    /** The water profile has more cations than anions; the gap is most likely bicarbonate (HCO3, mg/l). */
    data class WaterAnionsMissing(val hco3MgL: Double) : RecipeWarning()
    /** Sulfur of a dosed fertilizer was estimated from its charge gap. */
    data class SulfateEstimated(val name: String, val sulfurPercent: Double) : RecipeWarning()
    /** The label of a dosed fertilizer declares sulfur, but its charges do not balance ([gapPercent] of the cations). */
    data class LabelChargeMismatch(val name: String, val gapPercent: Double) : RecipeWarning()
    /**
     * Phosphoric acid neutralizes [neutralizedMgL] of the water's [waterHco3MgL] bicarbonate; [excessMmol] H⁺ are left
     * over when the acid exceeds the bicarbonate (pH drops steeply).
     */
    data class AcidNeutralization(val neutralizedMgL: Double, val waterHco3MgL: Double, val excessMmol: Double) : RecipeWarning()
    data class IncompleteAnalysis(val name: String) : RecipeWarning()
    data class PrecipitationRisk(val calciumName: String, val otherName: String, val group: TankGroup) : RecipeWarning()
    data class SolubilityExceeded(val name: String, val stockGl: Double, val solubilityGl: Double) : RecipeWarning()
    /** [first] and [second] only come from the same fertilizer, in a fixed ratio first : second. */
    data class Coupled(val first: TargetKey, val second: TargetKey, val ratio: Double, val fertilizer: String) : RecipeWarning()
    /** [limited] misses its target because the limit on [by] is reached. */
    data class LimitedBy(val limited: TargetKey, val by: TargetKey) : RecipeWarning()
    data class EcAboveMax(val ec: Double, val max: Double) : RecipeWarning()
}

data class RecipeResult(
    val components: List<DosedComponent>,
    val rows: List<TargetRow>,
    /** Element → mg/l in the finished solution. */
    val actual: Map<Element, Double>,
    val cationsMmol: Double,
    val anionsMmol: Double,
    val ecRaw: Double,
    val ec: Double,
    /** EC from measured per-component values, if every dosed component has one. */
    val ecFromComponents: Double?,
    val ratios: RecipeRatios,
    val warnings: List<RecipeWarning>
)
