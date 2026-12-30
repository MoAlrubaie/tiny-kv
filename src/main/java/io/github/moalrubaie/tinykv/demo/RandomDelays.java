package io.github.moalrubaie.tinykv.demo;

import io.github.moalrubaie.tinykv.Network;
import java.util.Random;

/**
 * Most messages take about a millisecond, a few are much slower, and some never arrive.
 *
 * <p>What happens to a message depends only on the seed and on which message it is, not on how many
 * came before it. So every setting of W and R meets exactly the same luck, and differences in the
 * table come from the setting alone.
 */
record RandomDelays(long seed) implements Network.Delays {

    static final double LOSS_RATE = 0.005;
    static final double SLOW_RATE = 0.05;
    private static final double AT_LEAST = 500;
    private static final double USUAL = 500;
    private static final double SLOW = 30_000;

    @Override
    public long of(long request, int node, Network.Message message) {
        var random = new Random(mix(mix(mix(mix(seed) + request) + node) + message.ordinal()));
        if (random.nextDouble() < LOSS_RATE) {
            return Network.LOST;
        }
        double slow = random.nextDouble() < SLOW_RATE ? exponential(random, SLOW) : 0;
        return Math.round(AT_LEAST + exponential(random, USUAL) + slow);
    }

    /** StrictMath, so that every machine gets the same last digit. */
    static double exponential(Random random, double mean) {
        return -StrictMath.log(1 - random.nextDouble()) * mean;
    }

    /** SplitMix64's last step. Neighboring numbers go in, unrelated ones come out. */
    private static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
