package com.cio.createinteroperable.generation;

import com.cio.createinteroperable.generation.GeneratorBalance.Mode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GeneratorBalanceTest {
    /** PG 8648636 defaults: torqueForStress 15; CEE 8345582 defaults: rotorStressMultiplier 1. */
    private static final float PG_TORQUE = 15f, CEE_STRESS = 1f;

    @Test
    void shippedRatesAreTheOnesReadFromTheJars() {
        assertEquals(0.1645, GeneratorBalance.pgWattsPerSu(PG_TORQUE), 0.0001, "Power Grid: about 0.16 W per SU");
        assertEquals(1.0, GeneratorBalance.ceeWattsPerSu(CEE_STRESS), 1e-9, "Electro Energetics: 1 W per SU");
    }

    @Test
    void unbalancedChangesNothing() {
        assertEquals(PG_TORQUE, GeneratorBalance.pgTorqueForStress(Mode.UNBALANCED, PG_TORQUE, CEE_STRESS));
        assertEquals(CEE_STRESS, GeneratorBalance.ceeStressMultiplier(Mode.UNBALANCED, CEE_STRESS, PG_TORQUE));
    }

    @Test
    void matchCeeGivesPowerGridCeesRate() {
        float torque = GeneratorBalance.pgTorqueForStress(Mode.MATCH_CEE, PG_TORQUE, CEE_STRESS);
        assertEquals(91.19, torque, 0.01, "900 / pi^2");
        assertEquals(GeneratorBalance.ceeWattsPerSu(CEE_STRESS), GeneratorBalance.pgWattsPerSu(torque), 1e-5);
        // It follows CEE's own setting: at 2 SU per watt PG is lifted to 0.5 W per SU only.
        float half = GeneratorBalance.pgTorqueForStress(Mode.MATCH_CEE, PG_TORQUE, 2f);
        assertEquals(0.5, GeneratorBalance.pgWattsPerSu(half), 1e-5);
    }

    @Test
    void matchCpgGivesCeeThePowerGridRate() {
        float stress = GeneratorBalance.ceeStressMultiplier(Mode.MATCH_CPG, CEE_STRESS, PG_TORQUE);
        assertEquals(6.079, stress, 0.001, "1 / 0.1645");
        assertEquals(GeneratorBalance.pgWattsPerSu(PG_TORQUE), GeneratorBalance.ceeWattsPerSu(stress), 1e-5);
    }

    @Test
    void theOtherModeLeavesTheOtherSideAlone() {
        assertEquals(PG_TORQUE, GeneratorBalance.pgTorqueForStress(Mode.MATCH_CPG, PG_TORQUE, CEE_STRESS));
        assertEquals(CEE_STRESS, GeneratorBalance.ceeStressMultiplier(Mode.MATCH_CEE, CEE_STRESS, PG_TORQUE));
    }

    @Test
    void nonsenseConfigValuesAreIgnored() {
        assertEquals(PG_TORQUE, GeneratorBalance.pgTorqueForStress(Mode.MATCH_CEE, PG_TORQUE, 0f));
        assertEquals(CEE_STRESS, GeneratorBalance.ceeStressMultiplier(Mode.MATCH_CPG, CEE_STRESS, 0f));
    }
}
