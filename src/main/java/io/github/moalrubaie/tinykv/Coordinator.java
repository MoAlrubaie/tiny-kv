package io.github.moalrubaie.tinykv;

import static io.github.moalrubaie.tinykv.Network.Message.ANSWER;
import static io.github.moalrubaie.tinykv.Network.Message.ASK;
import static io.github.moalrubaie.tinykv.Network.Message.REPAIR;
import static io.github.moalrubaie.tinykv.Network.Message.REPAIRED;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Takes requests from clients and talks to the copies. There can be many coordinators, none is in
 * charge, and they do not know about each other.
 */
public final class Coordinator {

    /** How long a client waits before it gives up. */
    public static final long TIMEOUT = 100_000;

    /**
     * How a request ended. For a write, {@code value} is what was sent, also when it failed. For a
     * failed read it is {@link Versioned#MISSING}.
     */
    public record Result(boolean ok, Versioned value) {}

    private final int id;
    private final long clockOffset;
    private final Quorum quorum;
    private final List<Node> nodes;
    private final Network network;
    private final VirtualTime time;
    private long lastVersion = Long.MIN_VALUE;

    /** @param clockOffset how far this machine's clock is ahead of the real time (negative: behind) */
    public Coordinator(int id, long clockOffset, Quorum quorum, List<Node> nodes, Network network, VirtualTime time) {
        this.id = id;
        this.clockOffset = clockOffset;
        this.quorum = quorum;
        this.nodes = nodes;
        this.network = network;
        this.time = time;
    }

    /**
     * Sends the value to every copy and reports success once W have it. After the timeout it reports
     * a failure, which only means "fewer than W answered". Copies that got the value keep it.
     */
    public void write(String key, String value, Consumer<Result> done) {
        var write = new Versioned(nextVersion(), value);
        new Round(network.newRequest(), ASK, ANSWER, node -> node.put(key, write), quorum.w(), giveUpAt())
                .start(answers -> done.accept(new Result(true, write)), () -> done.accept(new Result(false, write)));
    }

    /** Asks every copy, waits for the first R answers, and returns the newest of them. */
    public void read(String key, Consumer<Result> done) {
        long request = network.newRequest();
        long giveUpAt = giveUpAt();
        Runnable failed = () -> done.accept(new Result(false, Versioned.MISSING));
        Consumer<List<Versioned>> answered = answers -> {
            Versioned newest = answers.stream().reduce(Versioned.MISSING, Versioned::newer);
            Runnable finish = () -> done.accept(new Result(true, newest));
            long have = answers.stream().filter(newest::equals).count();
            if (quorum.readRepair() && have < quorum.w()) {
                repair(request, key, newest, giveUpAt, finish, failed);
            } else {
                finish.run();
            }
        };
        new Round(request, ASK, ANSWER, node -> node.get(key), quorum.r(), giveUpAt).start(answered, failed);
    }

    /**
     * Perhaps only one copy has this value, and the next read would miss it. So the read finishes
     * the write first, on behalf of whoever started it.
     */
    private void repair(long request, String key, Versioned newest, long giveUpAt, Runnable finish, Runnable failed) {
        new Round(request, REPAIR, REPAIRED, node -> node.put(key, newest), quorum.w(), giveUpAt)
                .start(copies -> finish.run(), failed);
    }

    private long giveUpAt() {
        return time.now() + TIMEOUT;
    }

    /** The clock can stand still between two writes, or be set back. Versions still have to go up. */
    private Version nextVersion() {
        lastVersion = Math.max(lastVersion + 1, time.now() + clockOffset);
        return new Version(lastVersion, id);
    }

    /** One trip to all copies that ends once: with enough answers, or at the deadline. */
    private final class Round {
        private final long request;
        private final Network.Message there;
        private final Network.Message back;
        private final Function<Node, Versioned> work;
        private final int needed;
        private final long giveUpAt;
        private final List<Versioned> answers = new ArrayList<>();
        private boolean over;

        Round(
                long request,
                Network.Message there,
                Network.Message back,
                Function<Node, Versioned> work,
                int needed,
                long giveUpAt) {
            this.request = request;
            this.there = there;
            this.back = back;
            this.work = work;
            this.needed = needed;
            this.giveUpAt = giveUpAt;
        }

        void start(Consumer<List<Versioned>> enough, Runnable tooFew) {
            for (Node node : nodes) {
                network.call(request, node, there, back, () -> work.apply(node), answer -> {
                    answers.add(answer);
                    if (!over && answers.size() == needed) {
                        over = true;
                        enough.accept(answers);
                    }
                });
            }
            time.at(giveUpAt, () -> {
                if (!over) {
                    over = true;
                    tooFew.run();
                }
            });
        }
    }
}
