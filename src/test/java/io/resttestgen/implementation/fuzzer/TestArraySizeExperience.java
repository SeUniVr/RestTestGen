package io.resttestgen.implementation.fuzzer;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The size of arrays is chosen in proportion to the successful requests observed with each size class.
 */
public class TestArraySizeExperience {

    @Test
    public void testProportionalChoice() {
        int[][] observations = {{0, 1, 0}, {0, 0, 1}, {1, 0, 0}, {1, 1, 1}, {2, 3, 5}, {0, 4, 1}, {3, 0, 2}};
        for (int[] expected : observations) {
            Map<Integer, Integer> experience = Map.of(0, expected[0], 1, expected[1], 2, expected[2]);
            int[] actual = new int[3];
            IntStream.range(0, IntStream.of(expected).sum())
                    .forEach(choice -> actual[ExperienceFuzzer.getSizeClass(experience, choice)]++);
            assertArrayEquals(expected, actual);
        }
    }
}
