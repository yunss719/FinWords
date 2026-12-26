package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.service.SeriesMath.Direction;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SeriesMathTest {

    @Test
    void ratioPercentileFollowsTheRatioNotTheNumerator() {
        // 구리는 오르지만 금이 더 올라 비율은 최저인 경우
        List<IndicatorPoint> copper = daily(4.0, 4.1, 4.2, 4.3);
        List<IndicatorPoint> gold = daily(2000, 2200, 2500, 3000);
        List<IndicatorPoint> ratio = SeriesMath.ratio(copper, gold, 1000);

        assertThat(SeriesMath.percentile(copper, 4.3)).isEqualTo(100);
        assertThat(SeriesMath.percentile(ratio, ratio.get(3).value())).isEqualTo(25);
    }

    @Test
    void ratioUsesOnlySharedDates() {
        List<IndicatorPoint> a = List.of(point("2026-12-21", 10), point("2026-12-22", 20));
        List<IndicatorPoint> b = List.of(point("2026-12-21", 5));
        assertThat(SeriesMath.ratio(a, b, 1)).containsExactly(point("2026-12-21", 2));
    }

    @Test
    void ratioPairsSettlementAndLiveQuoteOfTheSameDate() {
        List<IndicatorPoint> a = List.of(point("2026-12-22", 10), point("2026-12-22", 30));
        List<IndicatorPoint> b = List.of(point("2026-12-22", 5), point("2026-12-22", 10));
        assertThat(SeriesMath.ratio(a, b, 1)).extracting(IndicatorPoint::value).containsExactly(2.0, 3.0);
    }

    @Test
    void yearOverYearMatchesByDateWhenAMonthIsMissing() {
        // 2025-10 발표가 빠졌을 때 2026-10은 건너뛰고 2026-11은 2025-11과 비교해야 합니다.
        List<IndicatorPoint> cpi = List.of(
                point("2025-09-01", 100), point("2025-11-01", 200),
                point("2026-09-01", 103), point("2026-10-01", 104), point("2026-11-01", 210));
        List<IndicatorPoint> yoy = SeriesMath.yearOverYear(cpi);
        assertThat(yoy).extracting(IndicatorPoint::date).containsExactly("2026-09-01", "2026-11-01");
        assertThat(yoy.get(1).value()).isCloseTo(5.0, within(1e-9));
    }

    @Test
    void averageMonthlyChange() {
        List<IndicatorPoint> payrolls = List.of(
                point("2026-08-01", 159068), point("2026-09-01", 159071),
                point("2026-10-01", 159215), point("2026-11-01", 159209));
        assertThat(SeriesMath.averageMonthlyChange(payrolls, 3)).containsExactly(point("2026-11-01", 47));
    }

    @Test
    void quantileInterpolates() {
        assertThat(SeriesMath.quantile(daily(4, 1, 3, 2), 0.75)).isCloseTo(3.25, within(1e-9));
    }

    @Test
    void changeSmallerThanTypicalIsFlat() {
        assertThat(SeriesMath.changeDirection(daily(1, 2, 1, 2, 2.2))).isEqualTo(Direction.FLAT);
        assertThat(SeriesMath.changeDirection(daily(1, 2, 1, 2, 3))).isEqualTo(Direction.UP);
        assertThat(SeriesMath.changeDirection(daily(1, 2, 1, 2, 1))).isEqualTo(Direction.DOWN);
        assertThat(SeriesMath.changeDirection(daily(2, 2, 2))).isEqualTo(Direction.FLAT);
    }

    private static IndicatorPoint point(String date, double value) {
        return new IndicatorPoint(date, value);
    }

    private static List<IndicatorPoint> daily(double... values) {
        List<IndicatorPoint> points = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            points.add(point(LocalDate.of(2026, 12, 1).plusDays(i).toString(), values[i]));
        }
        return points;
    }

    @Test
    void comparisonPeriodNamesTheRealBaseWhenObservationsAreMissing() {
        assertThat(period("1D", "2026-12-22", "2026-12-23")).isEqualTo("1D");
        assertThat(period("1D", "2026-12-18", "2026-12-21")).isEqualTo("1D");       // 주말
        assertThat(period("1D", "2026-12-24", "2026-12-28")).isEqualTo("1D");       // 성탄절 연휴
        assertThat(period("1D", "2026-12-22", "2026-12-24")).isEqualTo("12/22 대비"); // 수요일 누락
        assertThat(period("1D", "2026-12-17", "2026-12-22")).isEqualTo("12/17 대비");
        assertThat(period("월간", "2026-10-01", "2026-11-01")).isEqualTo("월간");
        assertThat(period("월간", "2026-09-01", "2026-11-01")).isEqualTo("9월 대비");
        assertThat(period("월간", "2025-12-01", "2026-01-01")).isEqualTo("월간");
        assertThat(period("주간", "2026-12-05", "2026-12-12")).isEqualTo("주간");
        assertThat(period("주간", "2026-11-28", "2026-12-12")).isEqualTo("주간, 11/28 대비");
    }

    private static String period(String cadence, String previous, String last) {
        return SeriesMath.comparisonPeriod(
                List.of(new IndicatorPoint(previous, 1), new IndicatorPoint(last, 2)), cadence);
    }
}
