package io.github.moalrubaie.tinykv;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * No luck involved: every group of W copies that can have a write, against every group of R copies
 * that can answer the read after it. A stale read is possible exactly when W + R is not more than N.
 */
class OverlapTest {

    static Stream<Quorum> everySettingUpToFiveCopies() {
        return IntStream.rangeClosed(1, 5)
                .boxed()
                .flatMap(n -> IntStream.rangeClosed(1, n)
                        .boxed()
                        .flatMap(w -> IntStream.rangeClosed(1, n).mapToObj(r -> new Quorum(n, w, r, false))));
    }

    @ParameterizedTest
    @MethodSource("everySettingUpToFiveCopies")
    void aFinishedWriteCanOnlyBeMissedWithoutOverlap(Quorum quorum) {
        long stale = 0;
        for (int written : groups(quorum.n(), quorum.w())) {
            for (int asked : groups(quorum.n(), quorum.r())) {
                var script = new Script(quorum);
                var coordinator = script.coordinator(0, 0);
                assertThat(script.write(coordinator, "old").ok()).isTrue();
                assertThat(script.reachOnly(node -> contains(written, node))
                                .write(coordinator, "new")
                                .ok())
                        .isTrue();

                var read = script.reachOnly(node -> contains(asked, node)).read(coordinator);

                boolean missed = read.value().value().equals("old");
                assertThat(missed).isEqualTo((written & asked) == 0);
                stale += missed ? 1 : 0;
            }
        }
        assertThat(stale > 0).isEqualTo(!quorum.overlaps());
    }

    /** Every choice of {@code size} nodes out of n, one bit for each node. */
    private static List<Integer> groups(int n, int size) {
        return IntStream.range(0, 1 << n)
                .filter(group -> Integer.bitCount(group) == size)
                .boxed()
                .toList();
    }

    private static boolean contains(int group, int node) {
        return (group >> node & 1) == 1;
    }
}
