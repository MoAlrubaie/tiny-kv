package io.github.moalrubaie.tinykv;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/** What W + R > N leaves open, one small story each, with N = 3 and W = R = 2. */
class LimitsTest {

    private static final Quorum PLAIN = new Quorum(3, 2, 2, false);
    private static final Quorum READ_REPAIR = new Quorum(3, 2, 2, true);

    /** "old" is everywhere. "new" reached only node 0, so its client was told that it failed. */
    private static Script afterHalfAWrite(Quorum quorum, Coordinator[] coordinator) {
        var script = new Script(quorum);
        coordinator[0] = script.coordinator(0, 0);
        assertThat(script.write(coordinator[0], "old").ok()).isTrue();
        assertThat(script.reachOnly(node -> node == 0)
                        .write(coordinator[0], "new")
                        .ok())
                .isFalse();
        return script;
    }

    @Test
    void aFailedWriteCanShowUpAndThenBeGoneAgain() {
        var coordinator = new Coordinator[1];
        var script = afterHalfAWrite(PLAIN, coordinator);

        var first = script.reachOnly(node -> node != 2).read(coordinator[0]);
        var second = script.reachOnly(node -> node != 0).read(coordinator[0]);

        assertThat(first.value().value()).isEqualTo("new");
        assertThat(second.value().value()).isEqualTo("old");
    }

    @Test
    void readRepairFinishesTheWriteBeforeItAnswers() {
        var coordinator = new Coordinator[1];
        var script = afterHalfAWrite(READ_REPAIR, coordinator);

        var first = script.reachOnly(node -> node != 2).read(coordinator[0]);
        var second = script.reachOnly(node -> node != 0).read(coordinator[0]);

        assertThat(first.value().value()).isEqualTo("new");
        assertThat(second.value().value()).isEqualTo("new");
        assertThat(script.nodes.get(1).get(Script.KEY).value()).isEqualTo("new");
    }

    @Test
    void readRepairThatCannotFinishFailsTheRead() {
        var coordinator = new Coordinator[1];
        var script = afterHalfAWrite(READ_REPAIR, coordinator);

        var read = script.messages((request, node, message) ->
                        message == Network.Message.REPAIR && node != 0 ? Network.LOST : 1_000)
                .read(coordinator[0]);

        assertThat(read.ok()).isFalse();
    }

    @Test
    void ofTwoWritesAtTheSameMomentOneIsDropped() {
        var script = new Script(PLAIN);
        var results = new ArrayList<Coordinator.Result>();
        script.coordinator(1, 0).write(Script.KEY, "from 1", results::add);
        script.coordinator(2, 0).write(Script.KEY, "from 2", results::add);
        script.time.run();

        assertThat(results).hasSize(2).allMatch(Coordinator.Result::ok); // both clients heard "saved"
        // The same time on both clocks, so the higher id decides, and it does so on every copy.
        assertThat(script.nodes).allMatch(node -> node.get(Script.KEY).value().equals("from 2"));
    }

    @Test
    void aClockThatRunsBehindLosesAFinishedWrite() {
        var script = new Script(PLAIN);
        script.write(script.coordinator(1, 0), "first");

        var later = script.write(script.coordinator(2, -1_000_000), "second");

        assertThat(later.ok()).isTrue();
        assertThat(script.read(script.coordinator(1, 0)).value().value()).isEqualTo("first");
    }
}
