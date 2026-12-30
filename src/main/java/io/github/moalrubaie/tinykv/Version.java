package io.github.moalrubaie.tinykv;

/**
 * Puts all writes to a key in one order: by the clock of the coordinator that took the write, then
 * by the coordinator's id, so that two writes never tie. The highest version wins and the others
 * are dropped (last write wins).
 */
public record Version(long time, int coordinator) implements Comparable<Version> {

    @Override
    public int compareTo(Version other) {
        int byTime = Long.compare(time, other.time);
        return byTime != 0 ? byTime : Integer.compare(coordinator, other.coordinator);
    }
}
