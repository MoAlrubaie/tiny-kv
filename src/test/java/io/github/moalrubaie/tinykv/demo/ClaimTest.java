package io.github.moalrubaie.tinykv.demo;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.moalrubaie.tinykv.Quorum;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The main claim, on 100 different runs with delays, lost messages and a node that is down for a while. */
class ClaimTest {

    private static final int SEEDS = 100;
    private static final int REQUESTS = 3_000;

    private static Stream<Workload> workloads() {
        return LongStream.range(0, SEEDS)
                .mapToObj(seed -> new Workload(seed, REQUESTS))
                .parallel();
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 5})
    void noStaleReadsWhenWAndROverlap(int n) {
        workloads().forEach(workload -> {
            for (int w = 1; w <= n; w++) {
                for (int r = n - w + 1; r <= n; r++) {
                    var plain = workload.run(new Quorum(n, w, r, false), 0);
                    assertThat(plain.staleReads()).as("W=%d R=%d", w, r).isZero();

                    // With read repair, a read is also never older than one that had finished before it.
                    var repaired = workload.run(new Quorum(n, w, r, true), 0);
                    assertThat(repaired.staleReads())
                            .as("W=%d R=%d, repair", w, r)
                            .isZero();
                    assertThat(repaired.readsThatWentBack())
                            .as("W=%d R=%d, repair", w, r)
                            .isZero();
                }
            }
        });
    }

    @Test
    void staleReadsWheneverTheyDoNot() {
        for (var quorum :
                new Quorum[] {new Quorum(3, 1, 1, false), new Quorum(3, 1, 2, false), new Quorum(3, 2, 1, false)}) {
            assertThat(workloads()
                            .mapToLong(workload -> workload.run(quorum, 0).staleReads())
                            .sum())
                    .as(quorum.toString())
                    .isPositive();
        }
    }

    @Test
    void waitingForMoreCopiesIsNeverFasterAndNeverFailsLess() {
        workloads().forEach(workload -> {
            History before = null;
            for (int copies = 1; copies <= 3; copies++) {
                var history = workload.run(new Quorum(3, copies, copies, false), 0);
                if (before != null) {
                    assertThat(history.failedWrites()).isGreaterThanOrEqualTo(before.failedWrites());
                    assertThat(history.failedReads()).isGreaterThanOrEqualTo(before.failedReads());
                    for (double percentile : new double[] {0.5, 0.99}) {
                        assertThat(history.millis(true, percentile))
                                .isGreaterThanOrEqualTo(before.millis(true, percentile));
                        assertThat(history.millis(false, percentile))
                                .isGreaterThanOrEqualTo(before.millis(false, percentile));
                    }
                }
                before = history;
            }
        });
    }
}
