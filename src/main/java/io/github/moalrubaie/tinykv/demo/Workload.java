package io.github.moalrubaie.tinykv.demo;

import io.github.moalrubaie.tinykv.Coordinator;
import io.github.moalrubaie.tinykv.Network;
import io.github.moalrubaie.tinykv.Node;
import io.github.moalrubaie.tinykv.Quorum;
import io.github.moalrubaie.tinykv.VirtualTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * A fixed list of reads and writes with fixed start times. Each run gets a new, empty store and
 * sends it the same requests. The last node is down for a fifth of the time, and nobody tells it
 * afterwards what it missed.
 */
final class Workload {

    static final int KEYS = 10;
    static final int COORDINATORS = 3;
    static final double WRITE_RATE = 0.3;
    private static final double GAP = 1_000; // microseconds between two requests, on average

    private record Request(long start, boolean write, String key, int coordinator) {}

    private final long seed;
    private final List<Request> requests = new ArrayList<>();

    Workload(long seed, int size) {
        this.seed = seed;
        var random = new Random(seed);
        long start = 0;
        for (int i = 0; i < size; i++) {
            start += 1 + Math.round(RandomDelays.exponential(random, GAP)); // never two at once
            requests.add(new Request(
                    start,
                    random.nextDouble() < WRITE_RATE,
                    "key-" + random.nextInt(KEYS),
                    random.nextInt(COORDINATORS)));
        }
    }

    long length() {
        return requests.getLast().start();
    }

    long downFrom() {
        return length() * 2 / 5;
    }

    long downUntil() {
        return length() * 3 / 5;
    }

    /** @param lastClockOffset how far the clock of the last coordinator is off. All others are exact. */
    History run(Quorum quorum, long lastClockOffset) {
        var time = new VirtualTime();
        var network = new Network(time, new RandomDelays(seed));
        var nodes = IntStream.range(0, quorum.n()).mapToObj(Node::new).toList();
        var coordinators = IntStream.range(0, COORDINATORS)
                .mapToObj(id ->
                        new Coordinator(id, id == COORDINATORS - 1 ? lastClockOffset : 0, quorum, nodes, network, time))
                .toList();

        time.at(downFrom(), () -> nodes.getLast().setUp(false));
        time.at(downUntil(), () -> nodes.getLast().setUp(true));

        var operations = new ArrayList<History.Operation>();
        for (Request request : requests) {
            time.at(request.start(), () -> {
                var coordinator = coordinators.get(request.coordinator());
                Consumer<Coordinator.Result> record = result -> operations.add(new History.Operation(
                        request.write(),
                        request.key(),
                        request.start(),
                        time.now(),
                        result.ok(),
                        result.value().version()));
                if (request.write()) {
                    coordinator.write(request.key(), "written at " + request.start(), record);
                } else {
                    coordinator.read(request.key(), record);
                }
            });
        }
        time.run();
        return new History(operations);
    }
}
