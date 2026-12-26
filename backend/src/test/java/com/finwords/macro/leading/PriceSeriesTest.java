package com.finwords.macro.leading;

import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceSeriesTest {

    /** 2026년 추석 연휴처럼 며칠 쉬었다가 다시 여는 한국 종목 */
    private final PriceSeries korea = PriceSeries.of(List.of(
            new IndicatorPoint("2026-09-22", 10),
            new IndicatorPoint("2026-09-23", 20),
            new IndicatorPoint("2026-10-05", 60)));

    @Test
    void carriesOnlyPastValuesAcrossHolidays() {
        assertThat(korea.asOf(LocalDate.parse("2026-09-23"))).isEqualTo(20.0);
        assertThat(korea.asOf(LocalDate.parse("2026-09-28"))).isEqualTo(20.0);
        assertThat(korea.observedOn(LocalDate.parse("2026-09-28"))).isEqualTo("2026-09-23");
        assertThat(korea.asOf(LocalDate.parse("2026-09-21"))).isNull();
    }

    @Test
    void valueOlderThanTheCarryLimitIsMissing() {
        assertThat(korea.asOf(LocalDate.parse("2026-09-30"))).isEqualTo(20.0); // 7일
        assertThat(korea.asOf(LocalDate.parse("2026-10-01"))).isNull(); // 8일
        assertThat(korea.average(LocalDate.parse("2026-10-01"), 2)).isNull();
        assertThat(korea.asOf(LocalDate.parse("2026-10-05"))).isEqualTo(60.0);
    }

    @Test
    void averagesOwnTradingDaysUpToTheDate() {
        assertThat(korea.average(LocalDate.parse("2026-09-24"), 2)).isEqualTo(15.0);
        assertThat(korea.average(LocalDate.parse("2026-10-05"), 3)).isEqualTo(30.0);
        assertThat(korea.average(LocalDate.parse("2026-10-05"), 4)).isNull();
        assertThat(korea.average(LocalDate.parse("2026-09-01"), 1)).isNull();
    }

    @Test
    void maxAfterExcludesTheStartAndIncludesTheEnd() {
        assertThat(korea.maxAfter(LocalDate.parse("2026-09-22"), LocalDate.parse("2026-10-04"))).hasValue(20);
        assertThat(korea.maxAfter(LocalDate.parse("2026-09-22"), LocalDate.parse("2026-10-05"))).hasValue(60);
        assertThat(korea.maxAfter(LocalDate.parse("2026-09-23"), LocalDate.parse("2026-10-04"))).isEmpty();
    }
}
