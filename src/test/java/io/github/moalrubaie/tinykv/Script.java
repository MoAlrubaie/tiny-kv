package io.github.moalrubaie.tinykv;

import static io.github.moalrubaie.tinykv.Network.LOST;

import io.github.moalrubaie.tinykv.Coordinator.Result;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

/**
 * A store where the test decides which messages arrive. Requests are sent one after the other, and
 * each one is over before the next begins, unless a test starts several at once.
 */
final class Script {

    static final String KEY = "address";
    private static final long USUAL = 1_000;

    final VirtualTime time = new VirtualTime();
    final List<Node> nodes;
    private final Network network;
    private final Quorum quorum;
    private Network.Delays delays = (request, node, message) -> USUAL;

    Script(Quorum quorum) {
        this.quorum = quorum;
        this.nodes = IntStream.range(0, quorum.n()).mapToObj(Node::new).toList();
        this.network = new Network(time, (request, node, message) -> delays.of(request, node, message));
    }

    Coordinator coordinator(int id, long clockOffset) {
        return new Coordinator(id, clockOffset, quorum, nodes, network, time);
    }

    /** From now on, messages only reach these nodes. */
    Script reachOnly(IntPredicate reachable) {
        return messages((request, node, message) -> reachable.test(node) ? USUAL : LOST);
    }

    Script messages(Network.Delays delays) {
        this.delays = delays;
        return this;
    }

    Result write(Coordinator coordinator, String value) {
        var results = new ArrayList<Result>();
        coordinator.write(KEY, value, results::add);
        time.run();
        return only(results);
    }

    Result read(Coordinator coordinator) {
        var results = new ArrayList<Result>();
        coordinator.read(KEY, results::add);
        time.run();
        return only(results);
    }

    private static Result only(List<Result> results) {
        if (results.size() != 1) {
            throw new AssertionError("every request must end exactly once, got " + results);
        }
        return results.getFirst();
    }
}
