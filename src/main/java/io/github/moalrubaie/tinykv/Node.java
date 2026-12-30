package io.github.moalrubaie.tinykv;

import java.util.HashMap;
import java.util.Map;

/** One machine with one copy of every key. It knows nothing about the other copies. */
public final class Node {

    private final int id;
    private final Map<String, Versioned> data = new HashMap<>();
    private boolean up = true;

    public Node(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    /** Messages can arrive in any order, so an older write must never replace a newer one. */
    public Versioned put(String key, Versioned incoming) {
        return data.merge(key, incoming, Versioned::newer);
    }

    public Versioned get(String key) {
        return data.getOrDefault(key, Versioned.MISSING);
    }

    public boolean isUp() {
        return up;
    }

    /** Messages that arrive while it is down are lost. What it had before is still there afterwards. */
    public void setUp(boolean up) {
        this.up = up;
    }
}
