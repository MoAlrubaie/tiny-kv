package io.github.moalrubaie.tinykv.demo;

import io.github.moalrubaie.tinykv.Coordinator;
import io.github.moalrubaie.tinykv.demo.Demo.Run;
import java.util.Locale;

/** Formats a {@link Demo.Result} as the plain-text tables {@code make demo} prints. */
final class Report {

    private static final String SETTINGS = "  %-7s %-9s %8s %8s %8s   %8s %8s   %8s %8s";
    private static final String LIMITS = "  %-30s %8s %8s %8s %8s   %8s %8s";

    private final StringBuilder out = new StringBuilder();

    private Report() {}

    static String render(Demo.Result result, Demo.Options options) {
        var report = new Report();
        report.intro(result, options);
        report.settings(result, options.n());
        report.limits(result);
        report.verdict(result, options.n());
        return report.out.toString();
    }

    private void intro(Demo.Result result, Demo.Options options) {
        var workload = result.workload();
        var history = result.plain().history();
        line("tiny-kv  N=%d  seed=%d", options.n(), options.seed());
        line(
                "\n%,d writes and %,d reads of %d keys, sent through %d coordinators to %d copies",
                history.writes(), history.reads(), Workload.KEYS, Workload.COORDINATORS, options.n());
        line(
                "  Most messages take about 1 ms. %.0f%% are much slower and %.1f%% get lost.",
                RandomDelays.SLOW_RATE * 100, RandomDelays.LOSS_RATE * 100);
        line(
                "  One node is down from second %.0f to second %.0f of %.0f, and nobody tells it what it missed.",
                workload.downFrom() / 1e6, workload.downUntil() / 1e6, workload.length() / 1e6);
        line("  A request fails if too few copies answer within %d ms.", Coordinator.TIMEOUT / 1_000);
    }

    private void settings(Demo.Result result, int n) {
        line("\n1. The same requests and the same luck, with every W and R");
        line(SETTINGS, "", "", "stale", "failed", "failed", "write ms", "", "read ms", "");
        line(SETTINGS, "W + R", "over " + n + "?", "reads", "writes", "reads", "typical", "p99", "typical", "p99");
        for (Run run : result.settings()) {
            var q = run.quorum();
            var h = run.history();
            line(
                    SETTINGS,
                    q.w() + " + " + q.r(),
                    q.overlaps() ? "yes" : "no",
                    number(h.staleReads()),
                    number(h.failedWrites()),
                    number(h.failedReads()),
                    millis(h, true, 0.5),
                    millis(h, true, 0.99),
                    millis(h, false, 0.5),
                    millis(h, false, 0.99));
        }
    }

    private void limits(Demo.Result result) {
        String name =
                result.plain().quorum().w() + " + " + result.plain().quorum().r();
        line("\n2. What the rule does not promise");
        line(LIMITS, "", "stale", "went", "saw a", "write", "failed", "read ms");
        line(LIMITS, "W + R", "reads", "back", "failure", "dropped", "reads", "p99");
        limit(name, result.plain());
        limit(name + ", read repair", result.repaired());
        limit("%s, one clock %d ms behind".formatted(name, -Demo.CLOCK_OFFSET / 1_000), result.slowClock());
    }

    private void limit(String name, Run run) {
        var h = run.history();
        line(
                LIMITS,
                name,
                number(h.staleReads()),
                number(h.readsThatWentBack()),
                number(h.readsOfFailedWrites()),
                number(h.droppedWrites()),
                number(h.failedReads()),
                millis(h, false, 0.99));
    }

    private void verdict(Demo.Result result, int n) {
        line("\nResult");
        line("  W + R > %d    %,d stale reads", n, Demo.staleReads(result, true));
        line("  otherwise    %,d stale reads", Demo.staleReads(result, false));
    }

    private static String number(long n) {
        return n == 0 ? "-" : String.format(Locale.ROOT, "%,d", n);
    }

    private static String millis(History history, boolean write, double percentile) {
        return String.format(Locale.ROOT, "%.1f", history.millis(write, percentile));
    }

    private void line(String format, Object... args) {
        out.append(String.format(Locale.ROOT, format, args).stripTrailing()).append('\n');
    }
}
