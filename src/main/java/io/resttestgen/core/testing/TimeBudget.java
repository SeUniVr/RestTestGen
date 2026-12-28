package io.resttestgen.core.testing;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Maximum duration of the test. Strategies and fuzzers check it before each request, and stop by themselves: in this way
 * the current request is completed, and the final reports are written.
 */
public class TimeBudget {

    private static final Logger logger = LogManager.getLogger(TimeBudget.class);

    private final long seconds;
    private long start;
    private boolean isLogged = false;

    /**
     * @param seconds the maximum duration in seconds, 0 for no limit.
     */
    public TimeBudget(long seconds) {
        this.seconds = seconds;
        restart();
    }

    public void restart() {
        start = System.nanoTime(); // Unlike the current time, it never goes back
        isLogged = false;
    }

    public boolean isLimited() {
        return seconds > 0;
    }

    public long getSeconds() {
        return seconds;
    }

    public double getElapsedSeconds() {
        return (System.nanoTime() - start) / 1e9;
    }

    public boolean isOver() {
        boolean isOver = isLimited() && getElapsedSeconds() >= seconds;
        if (isOver && !isLogged) {
            logger.warn("The time budget of {} seconds is over. Completing the test.", seconds);
            isLogged = true;
        }
        return isOver;
    }
}
