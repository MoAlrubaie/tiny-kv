package io.github.moalrubaie.tinykv;

/** A value and the version it was written with. */
public record Versioned(Version version, String value) {

    /** What a copy answers for a key it has never seen. Older than every write. */
    public static final Versioned MISSING = new Versioned(new Version(Long.MIN_VALUE, 0), null);

    static Versioned newer(Versioned a, Versioned b) {
        return a.version.compareTo(b.version) >= 0 ? a : b;
    }
}
