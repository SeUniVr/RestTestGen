package io.resttestgen.core.testing;

import io.resttestgen.boot.Configuration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TestTimeBudget {

    @Test
    public void testDuration() throws InterruptedException {
        TimeBudget unlimited = new TimeBudget(0);
        TimeBudget budget = new TimeBudget(1);
        assertFalse(budget.isOver());
        Thread.sleep(1050);
        assertTrue(budget.isOver());
        assertTrue(budget.isOver());
        assertFalse(unlimited.isOver());

        budget.restart();
        assertFalse(budget.isOver());
    }

    @Test
    public void testConfiguration() {
        Configuration configuration = Configuration.defaultConfiguration();
        assertEquals(0, configuration.getTimeBudget());
        configuration.setTimeBudget("3600");
        assertEquals(3600, configuration.getTimeBudget());

        // Numbers in JSON configurations are read as decimals
        configuration.setTimeBudget("100.0");
        assertEquals(100, configuration.getTimeBudget());

        // Values that are not valid are ignored
        for (String value : new String[]{null, "", "-1", "1.5", "1h", "99999999999"}) {
            configuration.setTimeBudget(value);
            assertEquals(100, configuration.getTimeBudget(), value);
        }
    }
}
