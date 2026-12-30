package io.github.moalrubaie.tinykv.demo;

import io.github.moalrubaie.tinykv.Quorum;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code make demo}: the same requests through every W and R, and what each setting costs.
 *
 * <pre>
 * --n n           copies of each key (default 3)
 * --requests n    reads and writes to send (default 100000)
 * --seed n        change it to get a different, but repeatable, run (default 7)
 * </pre>
 */
public final class Demo {

    static final long CLOCK_OFFSET = -20_000; // microseconds, so 20 ms behind

    record Options(int n, int requests, long seed) {
        static final Options DEFAULTS = new Options(3, 100_000, 7);

        Options {
            if (n < 2 || requests < 1_000) {
                throw new IllegalArgumentException("--n must be at least 2, and --requests at least 1000");
            }
        }
    }

    /** One setting and what the clients saw with it. */
    record Run(Quorum quorum, History history) {}

    /**
     * @param settings every W and R
     * @param plain a majority for both, once more with read repair, and once more with one slow clock
     */
    record Result(Workload workload, List<Run> settings, Run plain, Run repaired, Run slowClock) {}

    private Demo() {}

    public static void main(String[] args) {
        Options options;
        try {
            options = parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
            return;
        }
        var result = run(options);
        System.out.print(Report.render(result, options));
        var broken = broken(result);
        if (!broken.isEmpty()) {
            broken.forEach(claim -> System.out.println("FAILED: " + claim));
            System.exit(1);
        }
    }

    static Result run(Options options) {
        int n = options.n();
        var workload = new Workload(options.seed(), options.requests());
        var settings = new ArrayList<Run>();
        for (int w = 1; w <= n; w++) {
            for (int r = 1; r <= n; r++) {
                settings.add(run(workload, new Quorum(n, w, r, false), 0));
            }
        }
        int most = n / 2 + 1;
        var majority = new Quorum(n, most, most, false);
        return new Result(
                workload,
                settings,
                run(workload, majority, 0),
                run(workload, new Quorum(n, most, most, true), 0),
                run(workload, majority, CLOCK_OFFSET));
    }

    private static Run run(Workload workload, Quorum quorum, long clockOffset) {
        return new Run(quorum, workload.run(quorum, clockOffset));
    }

    /** The claims this run contradicts. Empty if all is well. */
    static List<String> broken(Result result) {
        var broken = new ArrayList<String>();
        for (Run run : result.settings()) {
            Quorum q = run.quorum();
            long stale = run.history().staleReads();
            if (q.overlaps() && stale > 0) {
                broken.add("W=%d R=%d has %d stale reads, but should have none".formatted(q.w(), q.r(), stale));
            }
        }
        if (staleReads(result, false) == 0) {
            broken.add("no setting had a stale read, so this run shows nothing");
        }
        var repaired = result.repaired().history();
        if (repaired.staleReads() + repaired.readsThatWentBack() > 0) {
            broken.add("with read repair, a read was stale or went back");
        }
        return broken;
    }

    /** All stale reads in the settings that overlap, or in those that don't. */
    static long staleReads(Result result, boolean overlapping) {
        return result.settings().stream()
                .filter(run -> run.quorum().overlaps() == overlapping)
                .mapToLong(run -> run.history().staleReads())
                .sum();
    }

    static Options parse(String[] args) {
        int n = Options.DEFAULTS.n(), requests = Options.DEFAULTS.requests();
        long seed = Options.DEFAULTS.seed();
        for (int i = 0; i < args.length; i += 2) {
            if (i + 1 == args.length) {
                throw new IllegalArgumentException(args[i] + " needs a value");
            }
            String value = args[i + 1];
            switch (args[i]) {
                case "--n" -> n = Integer.parseInt(value);
                case "--requests" -> requests = Integer.parseInt(value);
                case "--seed" -> seed = Long.parseLong(value);
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        return new Options(n, requests, seed);
    }
}
