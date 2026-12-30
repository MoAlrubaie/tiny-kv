package io.github.moalrubaie.tinykv.demo;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.moalrubaie.tinykv.Version;
import io.github.moalrubaie.tinykv.Versioned;
import io.github.moalrubaie.tinykv.demo.History.Operation;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The demo is only as good as its judge, so the judge gets histories with a known answer. */
class HistoryTest {

    private static Operation write(long start, long end, boolean ok) {
        return new Operation(true, "key", start, end, ok, new Version(start, 0));
    }

    private static Operation read(long start, long end, long writtenAt) {
        return new Operation(false, "key", start, end, true, new Version(writtenAt, 0));
    }

    @Test
    void aReadIsStaleOnlyIfTheNewerWriteHadFinished() {
        var history = new History(List.of(
                write(10, 20, true),
                write(30, 40, true),
                read(35, 45, 10), // the second write was still going on
                read(40, 50, 30),
                read(50, 60, 10)));

        assertThat(history.staleReads()).isEqualTo(1);
        assertThat(history.readsThatWentBack()).isEqualTo(1);
    }

    @Test
    void missingAFinishedWriteIsStaleToo() {
        var nothing = new Operation(false, "key", 30, 40, true, Versioned.MISSING.version());

        assertThat(new History(List.of(nothing)).staleReads()).isZero();
        assertThat(new History(List.of(write(10, 20, true), nothing)).staleReads())
                .isEqualTo(1);
    }

    @Test
    void aFailedWriteMakesNoReadStaleButCanBeSeen() {
        var history = new History(
                List.of(write(10, 20, true), write(30, 130, false), read(140, 150, 30), read(160, 170, 10)));

        assertThat(history.staleReads()).isZero();
        assertThat(history.readsOfFailedWrites()).isEqualTo(1);
        assertThat(history.readsThatWentBack()).isEqualTo(1);
    }

    @Test
    void aWriteIsDroppedOnlyByOneAtTheSameMoment() {
        assertThat(new History(List.of(write(10, 20, true), write(20, 30, true))).droppedWrites())
                .isZero();
        assertThat(new History(List.of(write(10, 20, true), write(15, 30, true))).droppedWrites())
                .isEqualTo(1);
        assertThat(new History(List.of(write(10, 20, true), write(15, 30, false))).droppedWrites())
                .isZero();
    }
}
