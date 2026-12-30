package io.github.moalrubaie.tinykv;

/**
 * How many copies there are, and how many answers a request waits for.
 *
 * @param n copies of each key
 * @param w copies that must have a write before the client hears "saved"
 * @param r copies that must answer before a read returns the newest of their answers
 * @param readRepair before a read returns a value, make sure that W copies have it
 */
public record Quorum(int n, int w, int r, boolean readRepair) {

    public Quorum {
        if (n < 1 || w < 1 || w > n || r < 1 || r > n) {
            throw new IllegalArgumentException(
                    "W and R must be between 1 and N, got N=%d W=%d R=%d".formatted(n, w, r));
        }
    }

    /** Any W copies and any R copies share at least one. */
    public boolean overlaps() {
        return w + r > n;
    }
}
