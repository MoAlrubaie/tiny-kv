package io.github.moalrubaie.tinykv;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NodeTest {

    @Test
    void anOlderWriteThatArrivesLateChangesNothing() {
        var node = new Node(0);
        var newer = new Versioned(new Version(2, 0), "newer");

        node.put("key", newer);
        node.put("key", new Versioned(new Version(1, 9), "older"));

        assertThat(node.get("key")).isEqualTo(newer);
    }

    @Test
    void aNodeThatWasDownKeepsWhatItHadAndMissesTheRest() {
        var script = new Script(new Quorum(3, 2, 2, false));
        var coordinator = script.coordinator(0, 0);
        script.write(coordinator, "before");

        script.nodes.get(2).setUp(false);
        assertThat(script.write(coordinator, "meanwhile").ok()).isTrue();
        script.nodes.get(2).setUp(true);

        assertThat(script.nodes.get(1).get(Script.KEY).value()).isEqualTo("meanwhile");
        assertThat(script.nodes.get(2).get(Script.KEY).value()).isEqualTo("before");
    }

    @Test
    void aKeyNobodyWroteIsMissing() {
        var script = new Script(new Quorum(3, 2, 2, true));

        var read = script.read(script.coordinator(0, 0));

        assertThat(read.ok()).isTrue();
        assertThat(read.value()).isEqualTo(Versioned.MISSING);
    }
}
