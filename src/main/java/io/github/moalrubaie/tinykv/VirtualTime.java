package io.github.moalrubaie.tinykv;

import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * A clock that jumps from one event to the next instead of waiting. Everything runs on one thread
 * in one fixed order, so a run takes no real time and comes out the same every time. The unit is
 * the microsecond.
 */
public final class VirtualTime {

    private record Event(long at, long order, Runnable action) {}

    private final PriorityQueue<Event> events =
            new PriorityQueue<>(Comparator.comparingLong(Event::at).thenComparingLong(Event::order));
    private long now;
    private long scheduled;

    public long now() {
        return now;
    }

    public void at(long time, Runnable action) {
        if (time < now) {
            throw new IllegalArgumentException("cannot schedule in the past");
        }
        events.add(new Event(time, scheduled++, action));
    }

    /** Runs until nothing is left to happen. */
    public void run() {
        for (Event next = events.poll(); next != null; next = events.poll()) {
            now = next.at();
            next.action().run();
        }
    }
}
