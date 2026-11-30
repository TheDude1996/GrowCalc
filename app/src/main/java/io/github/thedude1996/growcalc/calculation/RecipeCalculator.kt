package io.github.thedude1996.growcalc.calculation

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Custom recipe calculator: finds fertilizer doses (g/l) that hit nutrient targets in mg/l as closely as possible.
 *
 * Minimizes the weighted relative deviation
 *   f(x) = Σ w·(r/s)²  (+ one-sided penalties for "at most"/"at least", + EC penalty) + λ·Σx²
 * with projected coordinate descent. f is convex, so this converges to the optimum within the dose bounds.
 */
object RecipeCalculator {

    private const val REGULARIZATION = 1e-6
    private const val ONE_SIDED_FACTOR = 100.0
    private const val EC_PENALTY = 1000.0
    private const val MAX_SWEEPS = 2000
    private const val TOLERANCE = 1e-7
    private const val ION_BALANCE_TOLERANCE = 0.10
    private const val WATER_GAP_MIN_MMOL = 0.3

    /** Deviation limits for the green/yellow/red rating in %. */
    const val GOOD_DEVIATION = 5.0
    const val WARN_DEVIATION = 15.0

    /** Optimizes the free doses and evaluates the recipe. */
    fun optimize(input: RecipeInput): RecipeResult {
        val doses = solve(input)
        return evaluate(input, doses, optimized = true)
    }

    /** Evaluates the recipe for given doses (g/l per component, same order as [RecipeInput.components]). */
    fun evaluate(input: RecipeInput, dosesGl: List<Double>, optimized: Boolean = false): RecipeResult {
        require(dosesGl.size == input.components.size)
        val actual = forward(input.water, input.components.map { it.fertilizer }, dosesGl)

        val rows = TargetKey.entries.map { key ->
            val target = input.target.values[key]
            val water = key.elements.sumOf { input.water.mgL(it) }
            val total = key.elements.sumOf { actual[it] ?: 0.0 }
            buildRow(key, target, water, total)
        }

        val acid = acid(input.water, input.components.map { it.fertilizer }, dosesGl)
        // Free H⁺ from acid beyond the bicarbonate balances the phosphate it brings; it is not counted in the EC estimate
        val cations = chargeSum(actual, +1) + acid.excessMmol
        val anions = chargeSum(actual, -1)
        val ecRaw = chargeSum(actual, +1) / 10.0
        val ec = ecRaw * input.ecCalibration

        val dosed = input.components.mapIndexed { i, c ->
            DosedComponent(c.fertilizer, dosesGl[i], c.fixedGl != null, input.tankLiters)
        }
        val active = dosed.filter { it.gPerL > 0 }
        val ecFromComponents = if (active.isNotEmpty() && active.all { it.fertilizer.ecPerGl != null }) {
            input.water.ec + active.sumOf { it.gPerL * it.fertilizer.ecPerGl!! }
        } else null

        val ratios = ratios(actual)
        val acidWarning = if (acid.protonsMmol > 0 && input.water.mgL(Element.HCO3) > 0) {
            RecipeWarning.AcidNeutralization(
                acid.neutralizedMmol * Element.HCO3.mgPerMmolCharge!!, input.water.mgL(Element.HCO3), acid.excessMmol
            )
        } else null
        val warnings = warnings(input, dosed, rows, actual, cations, anions, ec, ratios, optimized) + listOfNotNull(acidWarning)

        return RecipeResult(dosed, rows, actual, cations, anions, ecRaw, ec, ecFromComponents, ratios, warnings)
    }

    /**
     * mg/l per element: water + Σ dose · analysis · 10. Acid protons neutralize the water's bicarbonate
     * (H⁺ + HCO3⁻ → CO2 + H2O), so HCO3 is reduced by the acid, down to 0.
     */
    fun forward(water: WaterProfile, fertilizers: List<Fertilizer>, dosesGl: List<Double>): Map<Element, Double> {
        val raw = Element.entries.associateWith { e ->
            water.mgL(e) + fertilizers.indices.sumOf { k -> dosesGl[k] * fertilizers[k].mgPerGram(e) }
        }
        val neutralized = acid(water, fertilizers, dosesGl).neutralizedMmol
        if (neutralized <= 0) return raw
        return raw + (Element.HCO3 to raw.getValue(Element.HCO3) - neutralized * Element.HCO3.mgPerMmolCharge!!)
    }

    /** Acid protons in mmol/l, split into the part that neutralizes bicarbonate and the free excess. */
    data class AcidBalance(val protonsMmol: Double, val neutralizedMmol: Double) {
        val excessMmol: Double get() = protonsMmol - neutralizedMmol
    }

    fun acid(water: WaterProfile, fertilizers: List<Fertilizer>, dosesGl: List<Double>): AcidBalance {
        val protons = fertilizers.indices.sumOf { k -> dosesGl[k] * PhosphoricAcid.protonsMmolPerGram(fertilizers[k]) }
        val bicarbonate = water.mgL(Element.HCO3) / Element.HCO3.mgPerMmolCharge!!
        return AcidBalance(protons, min(protons, bicarbonate))
    }

    /** Median of measured/estimated EC ratios of the last [count] measurements, 1.0 without data. */
    fun calibrationFactor(measuredToRaw: List<Pair<Double, Double>>, count: Int = 5): Double {
        val ratios = measuredToRaw.takeLast(count).filter { it.second > 0 && it.first > 0 }.map { it.first / it.second }.sorted()
        if (ratios.isEmpty()) return 1.0
        val mid = ratios.size / 2
        return if (ratios.size % 2 == 1) ratios[mid] else (ratios[mid - 1] + ratios[mid]) / 2.0
    }

    /** Keys with a target that no selected fertilizer (and not the water) can supply. */
    fun unsuppliedKeys(input: RecipeInput): List<TargetKey> = TargetKey.entries.filter { key ->
        val t = input.target.valueFor(key) ?: return@filter false
        val needed = t.mode == TargetMode.EXACT || t.mode == TargetMode.AT_LEAST
        needed && t.valueMgL > 0 && input.components.none { c -> key.elements.any { c.fertilizer.percent(it) > 0 } }
    }

    // --- Optimization ----------------------------------------------------------------------------

    private class Row(val coeff: DoubleArray, val base: Double, val target: Double, val scale: Double, val mode: TargetMode, val weight: Double)

    private fun solve(input: RecipeInput): List<Double> {
        val comps = input.components
        val n = comps.size
        val x = DoubleArray(n) { k -> comps[k].fixedGl ?: comps[k].fertilizer.minGl }
        val free = comps.indices.filter { comps[it].fixedGl == null }
        if (free.isEmpty()) return x.toList()

        val unsupplied = unsuppliedKeys(input).toSet()
        val fixedDoses = DoubleArray(n) { k -> comps[k].fixedGl ?: 0.0 }

        val rows = TargetKey.entries.mapNotNull { key ->
            val t = input.target.valueFor(key) ?: return@mapNotNull null
            if (key in unsupplied) return@mapNotNull null
            val coeff = DoubleArray(n) { k ->
                if (comps[k].fixedGl != null) 0.0 else key.elements.sumOf { comps[k].fertilizer.mgPerGram(it) }
            }
            val base = key.elements.sumOf { e ->
                input.water.mgL(e) + (0 until n).sumOf { k -> fixedDoses[k] * comps[k].fertilizer.mgPerGram(e) }
            }
            Row(coeff, base, t.valueMgL, max(t.valueMgL, 1.0), t.mode, t.weight)
        }

        // EC as linear function of the free doses: ec = ecBase + Σ ecCoeff·x
        val ecMax = input.target.ecMax
        val ecCoeff = DoubleArray(n) { k ->
            if (comps[k].fixedGl != null) 0.0 else cationCoefficient(comps[k].fertilizer) / 10.0 * input.ecCalibration
        }
        val ecBase = run {
            val fixedActual = forward(input.water, comps.map { it.fertilizer }, fixedDoses.toList())
            chargeSum(fixedActual, +1) / 10.0 * input.ecCalibration
        }

        fun objective(xs: DoubleArray): Double {
            var f = 0.0
            for (r in rows) {
                var v = r.base
                for (k in free) v += r.coeff[k] * xs[k]
                f += rowPenalty(r, v - r.target)
            }
            if (ecMax != null) {
                var ec = ecBase
                for (k in free) ec += ecCoeff[k] * xs[k]
                val over = ec - ecMax
                if (over > 0) f += EC_PENALTY * over * over
            }
            for (k in free) f += REGULARIZATION * xs[k] * xs[k]
            return f
        }

        // Gradient and curvature of f in coordinate k at the current point
        fun derivatives(xs: DoubleArray, k: Int): Pair<Double, Double> {
            var g = 2 * REGULARIZATION * xs[k]
            var h = 2 * REGULARIZATION
            for (r in rows) {
                val a = r.coeff[k]
                if (a == 0.0) continue
                var v = r.base
                for (j in free) v += r.coeff[j] * xs[j]
                val res = v - r.target
                val factor = activeFactor(r, res)
                if (factor == 0.0) continue
                val w = factor * r.weight / (r.scale * r.scale)
                g += 2 * w * res * a
                h += 2 * w * a * a
            }
            if (ecMax != null && ecCoeff[k] != 0.0) {
                var ec = ecBase
                for (j in free) ec += ecCoeff[j] * xs[j]
                val over = ec - ecMax
                if (over > 0) {
                    g += 2 * EC_PENALTY * over * ecCoeff[k]
                    h += 2 * EC_PENALTY * ecCoeff[k] * ecCoeff[k]
                }
            }
            return g to h
        }

        repeat(MAX_SWEEPS) {
            var maxChange = 0.0
            for (k in free) {
                val lo = comps[k].fertilizer.minGl
                val hi = comps[k].fertilizer.maxGl ?: Double.MAX_VALUE
                val before = x[k]
                // Newton steps on the piecewise quadratic 1-D function, safeguarded by halving
                repeat(5) {
                    val (g, h) = derivatives(x, k)
                    if (h <= 0.0) return@repeat
                    val old = x[k]
                    val fOld = objective(x)
                    var candidate = (old - g / h).coerceIn(lo, hi)
                    x[k] = candidate
                    var tries = 0
                    while (objective(x) > fOld + 1e-15 && tries < 40) {
                        candidate = (old + candidate) / 2
                        x[k] = candidate
                        tries++
                    }
                    if (abs(x[k] - old) < 1e-12) return@repeat
                }
                maxChange = max(maxChange, abs(x[k] - before))
            }
            if (maxChange < TOLERANCE) return x.toList()
        }
        return x.toList()
    }

    private fun activeFactor(r: Row, residual: Double): Double = when (r.mode) {
        TargetMode.EXACT -> 1.0
        TargetMode.AT_MOST -> if (residual > 0) ONE_SIDED_FACTOR else 0.0
        TargetMode.AT_LEAST -> if (residual < 0) ONE_SIDED_FACTOR else 0.0
        TargetMode.IGNORE -> 0.0
    }

    private fun rowPenalty(r: Row, residual: Double): Double {
        val factor = activeFactor(r, residual)
        if (factor == 0.0) return 0.0
        val rel = residual / r.scale
        return factor * r.weight * rel * rel
    }

    // --- Evaluation ------------------------------------------------------------------------------

    private fun cationCoefficient(f: Fertilizer): Double =
        Element.entries.filter { it.charge > 0 }.sumOf { f.mgPerGram(it) / it.mgPerMmolCharge!! }
    private fun chargeSum(actual: Map<Element, Double>, sign: Int): Double =
        Element.entries.filter { it.charge == sign }.sumOf { (actual[it] ?: 0.0) / it.mgPerMmolCharge!! }

    private fun buildRow(key: TargetKey, target: TargetValue?, water: Double, total: Double): TargetRow {
        if (target == null || target.mode == TargetMode.IGNORE) {
            return TargetRow(key, target, water, total - water, total, null, Rating.NONE)
        }
        val goal = target.valueMgL
        val deviation = if (goal > 0) (total - goal) / goal * 100.0 else if (total <= 0.01) 0.0 else 100.0
        val relevant = when (target.mode) {
            TargetMode.AT_MOST -> max(deviation, 0.0)
            TargetMode.AT_LEAST -> min(deviation, 0.0)
            else -> deviation
        }
        val rating = when {
            abs(relevant) <= GOOD_DEVIATION -> Rating.GOOD
            abs(relevant) <= WARN_DEVIATION -> Rating.WARN
            else -> Rating.BAD
        }
        return TargetRow(key, target, water, total - water, total, deviation, rating)
    }

    private fun ratios(actual: Map<Element, Double>): RecipeRatios {
        val no3 = actual[Element.N_NO3] ?: 0.0
        val nh4 = actual[Element.N_NH4] ?: 0.0
        val nTotal = no3 + nh4
        val k = actual[Element.K] ?: 0.0
        val ca = actual[Element.CA] ?: 0.0
        val mg = actual[Element.MG] ?: 0.0
        val mass = if (mg > 0) Triple(k / mg, ca / mg, 1.0) else null
        val mgMol = mg / Element.MG.mgPerMmolCharge!!
        val molar = if (mgMol > 0) {
            Triple(k / Element.K.mgPerMmolCharge!! / mgMol, ca / Element.CA.mgPerMmolCharge!! / mgMol, 1.0)
        } else null
        return RecipeRatios(
            nTotal = nTotal,
            nh4Share = if (nTotal > 0) nh4 / nTotal else 0.0,
            nToK = if (k > 0) nTotal / k else null,
            caToMg = if (mg > 0) ca / mg else null,
            kCaMgMass = mass,
            kCaMgMolar = molar
        )
    }

    private fun warnings(
        input: RecipeInput,
        dosed: List<DosedComponent>,
        rows: List<TargetRow>,
        actual: Map<Element, Double>,
        cations: Double,
        anions: Double,
        ec: Double,
        ratios: RecipeRatios,
        optimized: Boolean
    ): List<RecipeWarning> {
        val list = mutableListOf<RecipeWarning>()
        val unsupplied = unsuppliedKeys(input)
        unsupplied.forEach { list += RecipeWarning.NoSupplier(it) }

        if (ratios.nTotal > 0 && ratios.nh4Share > input.target.nh4ShareMax) {
            list += RecipeWarning.Nh4ShareTooHigh(ratios.nh4Share, input.target.nh4ShareMax)
        }

        dosed.filter { it.atMax }.forEach { list += RecipeWarning.AtMaxDose(it.fertilizer.name) }

        val ecMax = input.target.ecMax
        if (ecMax != null && ec > ecMax * 1.01) list += RecipeWarning.EcAboveMax(ec, ecMax)

        val bigger = max(cations, anions)
        if (bigger > 0.5 && abs(cations - anions) / bigger > ION_BALANCE_TOLERANCE) {
            list += RecipeWarning.IonBalance(cations, anions)
        }

        // Water analyses often list Ca/Mg but not bicarbonate, the main anion of tap water
        val waterCations = chargeSum(input.water.values, +1)
        val waterGap = waterCations - chargeSum(input.water.values, -1)
        if (waterGap > max(WATER_GAP_MIN_MMOL, waterCations * ION_BALANCE_TOLERANCE)) {
            list += RecipeWarning.WaterAnionsMissing(waterGap * Element.HCO3.mgPerMmolCharge!!)
        }

        dosed.filter { it.gPerL > 0 && it.fertilizer.estimatedSulfurPercent > 0 }.forEach {
            list += RecipeWarning.SulfateEstimated(it.fertilizer.name, it.fertilizer.estimatedSulfurPercent)
        }
        dosed.filter { it.gPerL > 0 }.forEach { d ->
            val gap = d.fertilizer.labelChargeGapPercent ?: return@forEach
            if (abs(gap) > Fertilizer.LABEL_MISMATCH_PERCENT) list += RecipeWarning.LabelChargeMismatch(d.fertilizer.name, gap)
        }
        dosed.filter { it.gPerL > 0 && it.fertilizer.incomplete }.forEach { list += RecipeWarning.IncompleteAnalysis(it.fertilizer.name) }

        // Calcium and sulfate/phosphate in the same concentrate precipitate (gypsum, calcium phosphate)
        val stocked = dosed.filter { it.gPerL > 0 && it.fertilizer.stockGl != null }
        for (group in listOf(TankGroup.A, TankGroup.B)) {
            val inGroup = stocked.filter { it.fertilizer.group == group }
            val calcium = inGroup.firstOrNull { it.fertilizer.containsCalcium() && !it.fertilizer.chelatedCalcium }
            val other = inGroup.firstOrNull { it !== calcium && it.fertilizer.containsSulfateOrPhosphate() }
            if (calcium != null && other != null) {
                list += RecipeWarning.PrecipitationRisk(calcium.fertilizer.name, other.fertilizer.name, group)
            }
        }

        input.components.forEach { c ->
            val stock = c.fertilizer.stockGl
            val solubility = c.fertilizer.solubilityGl
            if (stock != null && solubility != null && stock > solubility) {
                list += RecipeWarning.SolubilityExceeded(c.fertilizer.name, stock, solubility)
            }
        }

        if (optimized) {
            list += couplings(input, unsupplied.toSet())
            list += limitations(input, rows)
        }
        return list
    }

    /** Targets that are only supplied by one and the same free fertilizer cannot be set independently. */
    private fun couplings(input: RecipeInput, unsupplied: Set<TargetKey>): List<RecipeWarning> {
        val exactKeys = TargetKey.entries.filter { key ->
            key !in unsupplied && key != TargetKey.N_TOTAL && input.target.valueFor(key)?.mode == TargetMode.EXACT
        }
        val bySupplier = exactKeys.mapNotNull { key ->
            val suppliers = input.components.filter { c -> key.elements.any { c.fertilizer.percent(it) > 0 } }
            if (suppliers.size == 1 && suppliers[0].fixedGl == null) suppliers[0].fertilizer to key else null
        }.groupBy({ it.first }, { it.second })

        return bySupplier.filterValues { it.size >= 2 }.map { (fertilizer, keys) ->
            val a = keys[0].elements.sumOf { fertilizer.percent(it) }
            val b = keys[1].elements.sumOf { fertilizer.percent(it) }
            if (a >= b) RecipeWarning.Coupled(keys[0], keys[1], a / b, fertilizer.name)
            else RecipeWarning.Coupled(keys[1], keys[0], b / a, fertilizer.name)
        }
    }

    /** An exact target that misses while an "at most"/"at least" limit sharing a fertilizer is reached. */
    private fun limitations(input: RecipeInput, rows: List<TargetRow>): List<RecipeWarning> {
        val result = mutableListOf<RecipeWarning>()
        val limits = rows.filter { row ->
            val t = row.target ?: return@filter false
            when (t.mode) {
                TargetMode.AT_MOST -> row.actual >= t.valueMgL * 0.99
                TargetMode.AT_LEAST -> row.actual <= t.valueMgL * 1.01
                else -> false
            }
        }
        rows.filter { it.target?.mode == TargetMode.EXACT && abs(it.deviationPercent ?: 0.0) > GOOD_DEVIATION }.forEach { missed ->
            val limit = limits.firstOrNull { lim ->
                input.components.any { c ->
                    c.fixedGl == null &&
                        missed.key.elements.any { c.fertilizer.percent(it) > 0 } &&
                        lim.key.elements.any { c.fertilizer.percent(it) > 0 }
                }
            }
            if (limit != null) result += RecipeWarning.LimitedBy(missed.key, limit.key)
        }
        return result
    }
}
