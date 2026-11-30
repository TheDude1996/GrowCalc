package io.github.thedude1996.growcalc.model

import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.WaterProfile

/** Waterworks analyses that can be applied as water profile of a custom recipe. */
object WaterLibrary {

    /** g/mol, to convert the ions of an analysis to the element values the calculator uses. */
    private const val SULFATE = 96.06
    private const val SULFUR = 32.06
    private const val NITRATE = 62.004
    private const val NITROGEN = 14.007

    /**
     * badenova, Trinkwasseranalyse Freiburg im Breisgau vom 02.09.2025, Versorgungsbereich 1.
     * Sulfate 9.3 mg/l and nitrate 10.6 mg/l are stored as S and NO3-N; bicarbonate from the acid
     * capacity KS4.3 = 1.7 mmol/l; EC 240 µS/cm at 25 °C.
     */
    val freiburg1 = WaterProfile(
        name = "Freiburg VB 1 (badenova 09/2025)",
        values = mapOf(
            Element.CA to 31.3,
            Element.MG to 3.6,
            Element.K to 1.6,
            Element.NA to 8.9,
            Element.CL to 11.7,
            Element.S to 9.3 * SULFUR / SULFATE,
            Element.N_NO3 to 10.6 * NITROGEN / NITRATE,
            Element.HCO3 to 1.7 * Element.HCO3.mgPerMmolCharge!!
        ),
        ec = 0.24
    )

    val profiles: List<WaterProfile> = listOf(freiburg1)
}
