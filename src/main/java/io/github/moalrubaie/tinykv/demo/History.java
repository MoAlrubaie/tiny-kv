package io.github.moalrubaie.tinykv.demo;

import io.github.moalrubaie.tinykv.Version;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * What the clients saw, judged from outside. It uses the real start and end of each request and
 * not the store's own idea of which write is newer, so it also notices when that idea is wrong.
 */
final class History {

    /** @param version of the value written or returned */
    record Operation(boolean write, String key, long start, long end, boolean ok, Version version) {}

    /** For one key: after each moment, the newest value that a finished request had written or returned. */
    private static final class Newest {
        private final TreeMap<Long, Long> ageAt = new TreeMap<>();

        void add(long end, long age) {
            ageAt.put(end, Math.max(age, before(end)));
        }

        long before(long start) {
            var entry = ageAt.floorEntry(start);
            return entry == null ? NEVER_WRITTEN : entry.getValue();
        }
    }

    private static final long NEVER_WRITTEN = -1;

    private final List<Operation> operations;
    private final Map<Version, Operation> writes = new HashMap<>();
    private final Map<String, Newest> written = new HashMap<>();
    private final Map<String, Newest> returned = new HashMap<>();

    /** @param operations in the order in which they ended */
    History(List<Operation> operations) {
        this.operations = List.copyOf(operations);
        operations.stream().filter(Operation::write).forEach(w -> writes.put(w.version(), w));
        for (Operation op : operations) {
            if (op.ok()) {
                (op.write() ? written : returned)
                        .computeIfAbsent(op.key(), key -> new Newest())
                        .add(op.end(), age(op));
            }
        }
    }

    /** When the write that this operation made or returned began. The later, the newer the value. */
    private long age(Operation op) {
        var write = writes.get(op.version());
        return write == null ? NEVER_WRITTEN : write.start();
    }

    /** Reads that missed a write that had finished before they began, and returned an earlier one. */
    long staleReads() {
        return readsOlderThan(written);
    }

    /** Reads that returned an earlier write than another read that had finished before they began. */
    long readsThatWentBack() {
        return readsOlderThan(returned);
    }

    private long readsOlderThan(Map<String, Newest> finished) {
        return count(op -> !op.write()
                && op.ok()
                && finished.containsKey(op.key())
                && finished.get(op.key()).before(op.start()) > age(op));
    }

    /** Reads that returned a write whose client was told, or is about to be told, that it failed. */
    long readsOfFailedWrites() {
        return count(op -> !op.write()
                && writes.containsKey(op.version())
                && !writes.get(op.version()).ok());
    }

    /** Confirmed writes that lost against another confirmed write at the same moment. */
    long droppedWrites() {
        var confirmed =
                operations.stream().filter(op -> op.write() && op.ok()).collect(Collectors.groupingBy(Operation::key));
        return count(loser -> loser.write()
                && loser.ok()
                && confirmed.get(loser.key()).stream()
                        .anyMatch(winner -> winner.version().compareTo(loser.version()) > 0
                                && winner.start() < loser.end()
                                && loser.start() < winner.end()));
    }

    long reads() {
        return count(op -> !op.write());
    }

    long writes() {
        return count(Operation::write);
    }

    long failedReads() {
        return count(op -> !op.write() && !op.ok());
    }

    long failedWrites() {
        return count(op -> op.write() && !op.ok());
    }

    /** Milliseconds until the client had its answer. A failed request counts with the time it waited. */
    double millis(boolean write, double percentile) {
        long[] sorted = operations.stream()
                .filter(op -> op.write() == write)
                .mapToLong(op -> op.end() - op.start())
                .sorted()
                .toArray();
        return sorted[(int) Math.ceil(percentile * sorted.length) - 1] / 1_000.0;
    }

    private long count(Predicate<Operation> matches) {
        return operations.stream().filter(matches).count();
    }
}
