package io.resttestgen.core.testing;

import io.resttestgen.core.Environment;

public abstract class Strategy {

    public abstract void start();

    /**
     * To be checked before each request, or group of requests.
     */
    protected static boolean isTimeOver() {
        return Environment.getInstance().getTimeBudget().isOver();
    }
}
