package io.github.thedude1996.growcalc.model

import io.github.thedude1996.growcalc.calculation.Element
import io.github.thedude1996.growcalc.calculation.Fertilizer
import io.github.thedude1996.growcalc.calculation.Oxide
import io.github.thedude1996.growcalc.calculation.PhosphoricAcid
import io.github.thedude1996.growcalc.calculation.TankGroup

/**
 * Built-in fertilizers for custom recipes. Label values given as oxides are converted to elements.
 * Sources: product pages on duengerexperte.de (2026-11-30), the product labels of GHF Grow, Hybrids, Booster PK+
 * and CANNA Mono Trace, and the user's concept file; solubilities at 20 °C from the concept file.
 */
object FertilizerLibrary {

    const val HAIFA_CAL_GG = "haifa_cal_gg"
    const val HAIFA_MKP = "haifa_mkp"
    const val HAKAPHOS_GRUEN = "hakaphos_gruen"
    const val HAKAPHOS_ROT = "hakaphos_rot"
    const val EPSOM_SALT = "epsom_salt"
    const val POTASSIUM_SULFATE = "potassium_sulfate"
    const val CA_EDTA = "ca_edta"
    const val GHF_GROW = "ghf_grow"
    const val GHF_HYBRIDS = "ghf_hybrids"
    const val GHF_BOOSTER_PK = "ghf_booster_pk"
    const val CANNA_MONO_TRACE = "canna_mono_trace"
    const val PHOSPHORIC_ACID = "phosphoric_acid"

    /** Haifa Cal GG: 15.5 % N (14.4 % NO3-N, 1.1 % NH4-N), 26.5 % CaO. */
    val haifaCalGg = Fertilizer(
        id = HAIFA_CAL_GG,
        name = "Haifa Cal GG (Calciumnitrat)",
        analysis = mapOf(
            Element.N_NO3 to 14.4,
            Element.N_NH4 to 1.1,
            Element.CA to Oxide.CAO.toElement(26.5)
        ),
        group = TankGroup.A,
        solubilityGl = 1200.0,
        builtIn = true
    )

    /** Haifa MKP 0-52-34: 22.7 % P, 28.7 % K (manufacturer table). */
    val haifaMkp = Fertilizer(
        id = HAIFA_MKP,
        name = "Haifa MKP (Monokaliumphosphat)",
        analysis = mapOf(Element.P to 22.7, Element.K to 28.7),
        group = TankGroup.B,
        solubilityGl = 220.0,
        builtIn = true
    )

    /**
     * COMPO Expert Hakaphos Grün 20-5-10 (+2 MgO +27 SO3), trace elements as EDTA chelates. With the declared
     * sulfate the label balances to 0.4 % (reference value from the user's check list).
     */
    val hakaphosGruen = Fertilizer(
        id = HAKAPHOS_GRUEN,
        name = "Hakaphos Grün 20-5-10",
        analysis = mapOf(
            Element.N_NO3 to 7.0,
            Element.N_NH4 to 13.0,
            Element.P to Oxide.P2O5.toElement(5.0),
            Element.K to Oxide.K2O.toElement(10.0),
            Element.MG to Oxide.MGO.toElement(2.0),
            Element.S to Oxide.SO3.toElement(27.0),
            Element.B to 0.01,
            Element.CU to 0.02,
            Element.FE to 0.05,
            Element.MN to 0.05,
            Element.MO to 0.001,
            Element.ZN to 0.02
        ),
        group = TankGroup.B,
        builtIn = true
    )

    /** COMPO Expert Hakaphos Rot 8-12-24 (+4 MgO), trace elements as EDTA chelates. */
    val hakaphosRot = Fertilizer(
        id = HAKAPHOS_ROT,
        name = "Hakaphos Rot 8-12-24",
        analysis = mapOf(
            Element.N_NO3 to 3.0,
            Element.N_NH4 to 5.0,
            Element.P to Oxide.P2O5.toElement(12.0),
            Element.K to Oxide.K2O.toElement(24.0),
            Element.MG to Oxide.MGO.toElement(4.0),
            Element.B to 0.01,
            Element.CU to 0.02,
            Element.FE to 0.075,
            Element.MN to 0.05,
            Element.MO to 0.001,
            Element.ZN to 0.015
        ),
        group = TankGroup.B,
        builtIn = true
    )

    val epsomSalt = Fertilizer(
        id = EPSOM_SALT,
        name = "Bittersalz (MgSO₄·7H₂O)",
        analysis = mapOf(Element.MG to 9.86, Element.S to 13.0),
        group = TankGroup.B,
        solubilityGl = 700.0,
        builtIn = true
    )

    val potassiumSulfate = Fertilizer(
        id = POTASSIUM_SULFATE,
        name = "Kaliumsulfat (K₂SO₄)",
        analysis = mapOf(Element.K to 44.9, Element.S to 18.4),
        group = TankGroup.B,
        solubilityGl = 110.0,
        builtIn = true
    )

    val caEdta = Fertilizer(
        id = CA_EDTA,
        name = "Ca-EDTA (9 % Ca)",
        analysis = mapOf(Element.CA to 9.0),
        group = TankGroup.A,
        chelatedCalcium = true,
        builtIn = true
    )

    /**
     * Green House Feeding Grow 21-5-10 (+2 MgO): 7.9 % NO3-N, 13.1 % NH4-N, 2 % MgO, 9.6 % S, EC 1.4 at 1 g/l.
     * The user's bag reads 6.0 % MgO, but all published analyses give 2 % and only 2 % balances the charges (≈ 1 %),
     * so 6.0 is taken as a misprint.
     */
    val ghfGrow = Fertilizer(
        id = GHF_GROW,
        name = "Green House Feeding Grow 21-5-10",
        analysis = mapOf(
            Element.N_NO3 to 7.9,
            Element.N_NH4 to 13.1,
            Element.P to Oxide.P2O5.toElement(5.0),
            Element.K to Oxide.K2O.toElement(10.0),
            Element.MG to Oxide.MGO.toElement(2.0),
            Element.S to 9.6,
            Element.B to 0.02,
            Element.CU to 0.04,
            Element.FE to 0.1,
            Element.MN to 0.05,
            Element.MO to 0.01,
            Element.ZN to 0.01
        ),
        group = TankGroup.B,
        ecPerGl = 1.4,
        builtIn = true
    )

    /** Green House Feeding Hybrids 15-7-22 (3.6 Mg) (label): 10 % NO3-N, 5 % NH4-N, 6 % MgO; no sulfur stated. */
    val ghfHybrids = Fertilizer(
        id = GHF_HYBRIDS,
        name = "Green House Feeding Hybrids 15-7-22",
        analysis = mapOf(
            Element.N_NO3 to 10.0,
            Element.N_NH4 to 5.0,
            Element.P to Oxide.P2O5.toElement(7.0),
            Element.K to Oxide.K2O.toElement(22.0),
            Element.MG to Oxide.MGO.toElement(6.0),
            Element.B to 0.03,
            Element.CU to 0.002,
            Element.FE to 0.12,
            Element.MN to 0.05,
            Element.MO to 0.005,
            Element.ZN to 0.01
        ),
        group = TankGroup.B,
        builtIn = true
    )

    /** Green House Feeding Booster PK+ 0-30-27 (5 Mg) (label): 8.2 % MgO, trace elements as EDTA chelates. */
    val ghfBoosterPk = Fertilizer(
        id = GHF_BOOSTER_PK,
        name = "Green House Feeding Booster PK+ 0-30-27",
        analysis = mapOf(
            Element.P to Oxide.P2O5.toElement(30.0),
            Element.K to Oxide.K2O.toElement(27.0),
            Element.MG to Oxide.MGO.toElement(8.2),
            Element.B to 0.03,
            Element.CU to 0.002,
            Element.FE to 0.12,
            Element.MN to 0.05,
            Element.MO to 0.005,
            Element.ZN to 0.01
        ),
        group = TankGroup.B,
        builtIn = true
    )

    /**
     * CANNA Mono Trace Mix (label): Fe 0.042 % as DTPA + 0.014 % as EDDHA chelate; 1 l weighs 1.009 kg.
     * Chelates are stable below pH 6.5.
     */
    val cannaMonoTrace = Fertilizer(
        id = CANNA_MONO_TRACE,
        name = "CANNA Mono Trace",
        analysis = mapOf(
            Element.B to 0.03,
            Element.CU to 0.003,
            Element.FE to 0.056,
            Element.MN to 0.05,
            Element.MO to 0.007,
            Element.ZN to 0.03
        ),
        liquid = true,
        densityGml = 1.009,
        group = TankGroup.ANY,
        builtIn = true
    )

    /** Phosphoric acid as pH-down; concentration editable, P and density follow from it (see [PhosphoricAcid]). */
    val phosphoricAcid = PhosphoricAcid.fertilizer(
        PHOSPHORIC_ACID, "Phosphorsäure (H₃PO₄)", PhosphoricAcid.DEFAULT_CONCENTRATION, builtIn = true
    )

    val builtIn: List<Fertilizer> = listOf(
        haifaCalGg, haifaMkp, hakaphosGruen, hakaphosRot, epsomSalt, potassiumSulfate, caEdta,
        ghfGrow, ghfHybrids, ghfBoosterPk, cannaMonoTrace, phosphoricAcid
    )
}
