package io.github.moalrubaie.tinykv.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DemoTest {

    private static final Demo.Result RESULT = Demo.run(Demo.Options.DEFAULTS);

    @Test
    void theDefaultRunShowsEverythingItClaims() {
        assertThat(Demo.broken(RESULT)).isEmpty();
        assertThat(RESULT.settings())
                .hasSize(9)
                .allSatisfy(run -> assertThat(run.history().staleReads() == 0)
                        .as(run.quorum().toString())
                        .isEqualTo(run.quorum().overlaps()));

        var plain = RESULT.plain().history();
        assertThat(plain.staleReads()).isZero();
        assertThat(plain.readsThatWentBack()).isPositive();
        assertThat(plain.readsOfFailedWrites()).isPositive();
        assertThat(plain.droppedWrites()).isPositive();
        assertThat(RESULT.repaired().history().failedReads()).isGreaterThan(plain.failedReads());
        assertThat(RESULT.slowClock().history().staleReads()).isPositive();
    }

    @Test
    void theReadmeShowsExactlyWhatTheDemoPrints() throws IOException {
        String again = Report.render(Demo.run(Demo.Options.DEFAULTS), Demo.Options.DEFAULTS);

        assertThat(again).isEqualTo(Report.render(RESULT, Demo.Options.DEFAULTS));
        assertThat(Files.readString(Path.of("README.md"))).contains("```text\n" + again + "```");
    }

    @Test
    void optionsAreChecked() {
        assertThat(Demo.parse(new String[] {"--n", "5", "--seed", "3"})).isEqualTo(new Demo.Options(5, 100_000, 3));
        assertThatThrownBy(() -> Demo.parse(new String[] {"--n", "1"})).hasMessageContaining("at least 2");
        assertThatThrownBy(() -> Demo.parse(new String[] {"--w", "1"})).hasMessageContaining("unknown option");
        assertThatThrownBy(() -> Demo.parse(new String[] {"--seed"})).hasMessageContaining("needs a value");
    }
}
