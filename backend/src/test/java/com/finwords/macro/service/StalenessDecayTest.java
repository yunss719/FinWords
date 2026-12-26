package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.finwords.macro.service.StalenessDecay.Cadence;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class StalenessDecayTest {

    @Test
    void halvesEveryReleaseCycle() {
        assertThat(StalenessDecay.weight(Cadence.WEEKLY, 0)).isEqualTo(1.0);
        assertThat(StalenessDecay.weight(Cadence.WEEKLY, 7)).isCloseTo(0.5, within(1e-9));
        assertThat(StalenessDecay.weight(Cadence.MONTHLY, 60)).isCloseTo(0.25, within(1e-9));
        assertThat(StalenessDecay.weight(Cadence.DAILY, 100)).isEqualTo(1.0);
        assertThat(StalenessDecay.weight(Cadence.MONTHLY, null)).isEqualTo(1.0);
    }

    @Test
    void countsFromReleaseNotFromReferencePeriod() {
        LocalDate today = LocalDate.of(2026, 12, 23);
        assertThat(StalenessDecay.daysSinceRelease("2026-12-12", StalenessDecay.ICSA_RELEASE_LAG_DAYS, today))
                .isEqualTo(6);
        assertThat(StalenessDecay.daysSinceRelease("2026-10-01", StalenessDecay.EPUTRADE_RELEASE_LAG_DAYS, today))
                .isEqualTo(23);
        assertThat(StalenessDecay.daysSinceRelease("2026-12-22", 5, today)).isZero();
    }
}
