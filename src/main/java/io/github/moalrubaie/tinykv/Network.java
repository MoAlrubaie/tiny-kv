package io.github.moalrubaie.tinykv;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Carries messages between coordinators and nodes. Each one takes its own time, or gets lost. */
public final class Network {

    public static final long LOST = -1;

    /** The messages one request can exchange with one node. */
    public enum Message {
        ASK,
        ANSWER,
        REPAIR,
        REPAIRED
    }

    /** Decides what happens to a message: how many microseconds it takes, or {@link #LOST}. */
    @FunctionalInterface
    public interface Delays {
        long of(long request, int node, Message message);
    }

    private final VirtualTime time;
    private final Delays delays;
    private long requests;

    public Network(VirtualTime time, Delays delays) {
        this.time = time;
        this.delays = delays;
    }

    long newRequest() {
        return requests++;
    }

    /** Sends a message, lets the node do the work when it arrives, and brings back the answer. */
    void call(
            long request,
            Node node,
            Message there,
            Message back,
            Supplier<Versioned> work,
            Consumer<Versioned> answer) {
        deliver(delays.of(request, node.id(), there), () -> {
            if (node.isUp()) {
                Versioned result = work.get();
                deliver(delays.of(request, node.id(), back), () -> answer.accept(result));
            }
        });
    }

    private void deliver(long delay, Runnable arrival) {
        if (delay != LOST) {
            time.at(time.now() + delay, arrival);
        }
    }
}
