package io.github.thedude1996.growcalc.calculation

/**
 * Phosphoric acid (H3PO4) as pH-down and phosphorus source. It is handled apart from the label heuristics: its
 * composition follows from the concentration alone, it contains no sulfur, and in the nutrient solution it releases
 * one proton per molecule (H3PO4 → H2PO4⁻ + H⁺) that neutralizes bicarbonate of the water.
 */
object PhosphoricAcid {

    /** g/mol H3PO4. */
    const val MOLAR_MASS = 97.994

    /** g/mol P. */
    private const val P_MOLAR_MASS = 30.974

    /** Highest concentration in the density table (commercial 85 %). */
    const val MAX_CONCENTRATION = 85.0

    /** Concentration of the built-in entry in % (w/w). */
    const val DEFAULT_CONCENTRATION = 30.0

    /** Density of aqueous H3PO4 at 20 °C by mass fraction in %, g/ml (CRC Handbook, rounded). */
    private val densityTable = listOf(
        0.0 to 0.998, 10.0 to 1.053, 20.0 to 1.113, 30.0 to 1.181, 40.0 to 1.254, 50.0 to 1.335,
        60.0 to 1.426, 70.0 to 1.526, 75.0 to 1.579, 80.0 to 1.633, 85.0 to 1.685
    )

    /** Density in g/ml for a concentration in % (w/w), linearly interpolated, clamped to 0–85 %. */
    fun density(concentrationPercent: Double): Double {
        val c = concentrationPercent.coerceIn(0.0, MAX_CONCENTRATION)
        val upper = densityTable.indexOfFirst { it.first >= c }
        if (upper <= 0) return densityTable.first().second
        val (c0, d0) = densityTable[upper - 1]
        val (c1, d1) = densityTable[upper]
        return d0 + (d1 - d0) * (c - c0) / (c1 - c0)
    }

    /** Phosphorus in % of the acid solution. */
    fun phosphorusPercent(concentrationPercent: Double): Double = concentrationPercent * P_MOLAR_MASS / MOLAR_MASS

    /** Library entry for a given concentration: P from the stoichiometry, density from the table. */
    fun fertilizer(id: String, name: String, concentrationPercent: Double, builtIn: Boolean = false): Fertilizer {
        val c = concentrationPercent.coerceIn(0.1, MAX_CONCENTRATION)
        return Fertilizer(
            id = id,
            name = name,
            analysis = mapOf(Element.P to phosphorusPercent(c)),
            liquid = true,
            densityGml = density(c),
            group = TankGroup.B,
            estimateSulfate = false,
            acidConcentration = c,
            builtIn = builtIn
        )
    }

    /** Protons released (first dissociation) in mmol per gram of the acid solution. */
    fun protonsMmolPerGram(f: Fertilizer): Double =
        if (f.acidConcentration == null) 0.0 else f.mgPerGram(Element.P) / P_MOLAR_MASS
}
