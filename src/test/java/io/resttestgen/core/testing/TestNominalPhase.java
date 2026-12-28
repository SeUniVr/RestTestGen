package io.resttestgen.core.testing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TestNominalPhase {

    @Test
    public void testManyErrorTests() {
        NominalPhase phase = new NominalPhase(new TimeBudget(100), 40);
        assertFalse(phase.isOver(50));

        // 1 second for each test: 1000 error tests would take more than the 40% of the budget
        for (int i = 0; i < 100; i++) {
            phase.addNominalTest(10);
        }
        assertFalse(phase.isOver(59));
        assertTrue(phase.isOver(60));
    }

    @Test
    public void testFewErrorTests() {
        NominalPhase phase = new NominalPhase(new TimeBudget(100), 40);
        for (int i = 0; i < 80; i++) {
            phase.addNominalTest(i < 1 ? 10 : 0);
        }

        // 10 error tests of 1.1 seconds
        assertFalse(phase.isOver(88));
        assertTrue(phase.isOver(89));
    }

    /**
     * The remaining time is divided again, with the measured duration of error tests.
     */
    @Test
    public void testResume() {
        NominalPhase phase = new NominalPhase(new TimeBudget(100), 40);
        for (int i = 0; i < 60; i++) {
            phase.addNominalTest(1);
        }
        assertTrue(phase.isOver(60));

        // 60 error tests of 0.1 seconds: 34 seconds are left, of which 13.6 at most for error tests
        phase.resume(60, 6, 66);
        assertFalse(phase.isOver(99));
        phase.addNominalTest(100);
        assertFalse(phase.isOver(89));
        assertTrue(phase.isOver(90));
        phase.addNominalTest(1000);
        assertFalse(phase.isOver(86));
        assertTrue(phase.isOver(87));
    }

    @Test
    public void testLimits() {
        NominalPhase unlimited = new NominalPhase(new TimeBudget(0), 40);
        unlimited.addNominalTest(10);
        assertFalse(unlimited.isOver());
        assertFalse(unlimited.isOver(100000));

        // Without error tests, or without time for them, all the budget is for nominal tests
        NominalPhase onlyNominal = new NominalPhase(new TimeBudget(100), 40);
        onlyNominal.addNominalTest(0);
        assertFalse(onlyNominal.isOver(99));
        assertTrue(onlyNominal.isOver(100));
        NominalPhase noErrorTime = new NominalPhase(new TimeBudget(100), 0);
        noErrorTime.addNominalTest(10);
        assertFalse(noErrorTime.isOver(99));
    }
}
