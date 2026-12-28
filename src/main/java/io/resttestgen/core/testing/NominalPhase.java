package io.resttestgen.core.testing;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Decides when to stop nominal testing, to leave some of the time budget to error testing. The time of error tests is
 * estimated from their number, known in advance, and from the average time of those already executed or, before them, of
 * nominal tests. If error tests end early, nominal testing can be resumed: the remaining time is divided again.
 */
public class NominalPhase {

    private static final Logger logger = LogManager.getLogger(NominalPhase.class);

    private final TimeBudget timeBudget;
    private final double maxErrorFraction;

    // Tests and seconds of the current nominal phase, and of all the error phases
    private double start = 0;
    private int nominalTests = 0;
    private int expectedErrorTests = 0;
    private int errorTests = 0;
    private double errorSeconds = 0;
    private boolean isLogged = false;

    /**
     * @param maxErrorPercentage the maximum percentage of the time budget reserved to error tests.
     */
    public NominalPhase(TimeBudget timeBudget, int maxErrorPercentage) {
        this.timeBudget = timeBudget;
        this.maxErrorFraction = Math.min(Math.max(maxErrorPercentage, 0), 100) / 100.0;
    }

    /**
     * To be called after each nominal test.
     * @param errorTests the number of error tests that will be generated from it.
     */
    public void addNominalTest(int errorTests) {
        nominalTests++;
        expectedErrorTests += errorTests;
    }

    /**
     * To be called after error tests, before resuming nominal testing.
     * @param errorTests the number of executed error tests.
     * @param seconds their duration.
     */
    public void resume(int errorTests, double seconds) {
        resume(errorTests, seconds, timeBudget.getElapsedSeconds());
    }

    void resume(int errorTests, double seconds, double elapsedSeconds) {
        this.errorTests += errorTests;
        this.errorSeconds += seconds;
        start = elapsedSeconds;
        nominalTests = 0;
        expectedErrorTests = 0;
        isLogged = false;
    }

    /**
     * Without a time budget, nominal testing never ends in advance. Otherwise, each phase has a test at least.
     */
    public boolean isOver() {
        return timeBudget.isOver() || isOver(timeBudget.getElapsedSeconds());
    }

    boolean isOver(double elapsedSeconds) {

        if (!timeBudget.isLimited() || nominalTests == 0) {
            return false;
        }
        double secondsPerErrorTest = errorTests > 0 ? errorSeconds / errorTests : (elapsedSeconds - start) / nominalTests;
        double reservedSeconds = Math.min(expectedErrorTests * secondsPerErrorTest,
                (timeBudget.getSeconds() - start) * maxErrorFraction);
        boolean isOver = elapsedSeconds + reservedSeconds >= timeBudget.getSeconds();
        if (isOver && !isLogged) {
            logger.info("Nominal testing stopped after {} seconds, to leave time to error testing.", Math.round(elapsedSeconds));
            isLogged = true;
        }
        return isOver;
    }
}
