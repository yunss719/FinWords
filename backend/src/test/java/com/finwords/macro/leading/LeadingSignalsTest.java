package com.finwords.macro.leading;

import static com.finwords.macro.leading.LeadingFixtures.endsAt;
import static com.finwords.macro.leading.LeadingFixtures.flatMarket;
import static com.finwords.macro.leading.LeadingFixtures.points;
import static com.finwords.macro.leading.LeadingFixtures.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.finwords.macro.leading.LeadingSignals.Assessment;
import com.finwords.macro.leading.LeadingSignals.State;
import com.finwords.macro.model.IndicatorPoint;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LeadingSignalsTest {

    private static final int DAYS = 260;
    private static final int LAST = DAYS - 1;

    private final Map<String, PriceSeries> prices = flatMarket(DAYS);

    private Assessment assessLast() {
        return new LeadingSignals(prices).assess(LAST);
    }

    @Test
    void cyclicalSignalComparesAverageQuarterlyChanges() {
        prices.put("XLI", endsAt(DAYS, 110));
        prices.put("XLY", endsAt(DAYS, 114));
        prices.put("XLP", endsAt(DAYS, 104));
        prices.put("XLU", endsAt(DAYS, 96));
        // (1 + 12%) / (1 + 0%) - 1
        assertThat(assessLast().cyclical().value()).isCloseTo(12.0, within(1e-9));
        assertThat(assessLast().cyclical().state()).isEqualTo(State.IMPROVING);

        prices.put("XLI", endsAt(DAYS, 102));
        prices.put("XLY", endsAt(DAYS, 101));
        assertThat(assessLast().cyclical().value()).isCloseTo(1.5, within(1e-9));
        assertThat(assessLast().cyclical().state()).isEqualTo(State.STEADY);

        prices.put("XLP", endsAt(DAYS, 110));
        prices.put("XLU", endsAt(DAYS, 110));
        assertThat(assessLast().cyclical().state()).isEqualTo(State.WORSENING);
    }

    @Test
    void breadthAveragesSectorSharesInsteadOfCompanies() {
        for (String symbol : List.of("NVDA", "TSM", "005930.KS", "000660.KS")) {
            prices.put(symbol, endsAt(DAYS, 120));
        }
        // 기업 수로는 4/14 = 28.6%지만 분야로는 1/5 = 20%
        assertThat(assessLast().breadth().value()).isCloseTo(20.0, within(1e-9));

        prices.put("JPM", endsAt(DAYS, 120));
        assertThat(assessLast().breadth().value()).isCloseTo((100 + 50) / 5.0, within(1e-9));
        assertThat(assessLast().breadth().state()).isEqualTo(State.WORSENING);

        for (String symbol : List.of("BAC", "CAT", "FDX", "UNP")) {
            prices.put(symbol, endsAt(DAYS, 120));
        }
        assertThat(assessLast().breadth().value()).isCloseTo(60.0, within(1e-9));
        assertThat(assessLast().breadth().state()).isEqualTo(State.IMPROVING);
    }

    @Test
    void financialSignalWeighsBothSectorsEquallyAgainstTheMarket() {
        prices.put("JPM", endsAt(DAYS, 110));
        prices.put("BAC", endsAt(DAYS, 110));
        prices.put("SPY", endsAt(DAYS, 110));
        // 금융 +10%, 산업·운송 0% -> 평균 +5% 대 시장 +10%
        assertThat(assessLast().financials().value()).isCloseTo((1.05 / 1.10 - 1) * 100, within(1e-9));
        assertThat(assessLast().financials().state()).isEqualTo(State.WORSENING);
    }

    @Test
    void verdictNeedsTwoSignalsOnTheSameSide() {
        // 평평한 시장: 상대강도 둘은 0(유지), 확산도만 악화
        assertThat(assessLast().score()).isEqualTo(-1);
        assertThat(assessLast().verdict()).isEqualTo(State.STEADY);

        prices.put("XLP", endsAt(DAYS, 110));
        prices.put("XLU", endsAt(DAYS, 110));
        assertThat(assessLast().score()).isEqualTo(-2);
        assertThat(assessLast().verdict()).isEqualTo(State.WORSENING);
    }

    @Test
    void missingCompaniesAreExcludedAndCounted() {
        prices.remove("NVDA");
        prices.put("000660.KS", series(DAYS - 20, i -> 100)); // 오래전에 끊긴 자료
        assertThat(assessLast().breadth().valid()).isEqualTo(12);
        assertThat(assessLast().breadth().total()).isEqualTo(14);
        assertThat(assessLast().breadth().state()).isNotEqualTo(State.WITHHELD);
    }

    @Test
    void withholdsTheVerdictWhenTooLittleIsCollected() {
        for (String symbol : List.of("NVDA", "TSM", "WMT", "XOM", "FCX")) {
            prices.remove(symbol);
        }
        assertThat(assessLast().breadth().valid()).isEqualTo(9);
        assertThat(assessLast().breadth().value()).isNull();
        assertThat(assessLast().verdict()).isEqualTo(State.WITHHELD);

        Map<String, PriceSeries> withoutEtf = flatMarket(DAYS);
        withoutEtf.remove("XLU");
        assertThat(new LeadingSignals(withoutEtf).assess(LAST).cyclical().state()).isEqualTo(State.WITHHELD);

        Map<String, PriceSeries> withoutBanks = flatMarket(DAYS);
        withoutBanks.remove("JPM");
        withoutBanks.remove("BAC");
        assertThat(new LeadingSignals(withoutBanks).assess(LAST).financials().state()).isEqualTo(State.WITHHELD);
    }

    @Test
    void withholdsUntilTheLongAverageExists() {
        LeadingSignals signals = new LeadingSignals(prices);
        assertThat(signals.assess(LeadingSignals.LONG_AVERAGE - 2).verdict()).isEqualTo(State.WITHHELD);
        assertThat(signals.assess(LeadingSignals.LONG_AVERAGE - 1).verdict()).isNotEqualTo(State.WITHHELD);
    }

    /** 뒤의 값을 터무니없이 바꾸거나 지워도 그날까지의 판정은 같아야 합니다. */
    @Test
    void futureValuesNeverChangePastAssessments() {
        Map<String, List<IndicatorPoint>> history = new HashMap<>();
        // 대표 기업과 경기민감 업종은 함께 출렁이고, 방어 업종은 반대로, 시장은 작게 움직입니다.
        for (String symbol : LeadingUniverse.yahooSymbols()) {
            double swing = LeadingUniverse.DEFENSIVES.contains(symbol) ? -10
                    : symbol.equals(LeadingUniverse.MARKET) ? 5 : 20;
            int shift = Math.floorMod(symbol.hashCode(), 10);
            history.put(symbol, points(500, i -> 100 + swing * Math.sin((i + shift) / 40.0) + i * 0.01));
        }
        LeadingSignals full = signals(history, 500, 1);
        List<State> seen = new ArrayList<>();
        for (int day = 199; day < 500; day += 25) {
            Assessment expected = full.assess(day);
            seen.add(expected.verdict());
            assertThat(signals(history, day + 1, 1).assess(day)).isEqualTo(expected);
            int today = day;
            Map<String, List<IndicatorPoint>> altered = new HashMap<>();
            history.forEach((symbol, points) -> {
                List<IndicatorPoint> copy = new ArrayList<>(points);
                for (int i = today + 1; i < copy.size(); i++) {
                    copy.set(i, new IndicatorPoint(copy.get(i).date(), 1 + symbol.hashCode() % 7 + i));
                }
                altered.put(symbol, copy);
            });
            assertThat(signals(altered, 500, 1).assess(day)).isEqualTo(expected);
        }
        assertThat(seen).contains(State.IMPROVING, State.WORSENING); // 시험 자료가 실제로 판정을 바꾸는지 확인
    }

    /** 나중에 배당·분할이 생기면 과거 조정 종가 전체에 같은 비율이 곱해집니다. */
    @Test
    void laterDividendAdjustmentsDoNotChangePastAssessments() {
        Map<String, List<IndicatorPoint>> history = new HashMap<>();
        for (String symbol : LeadingUniverse.yahooSymbols()) {
            history.put(symbol, points(300, i -> 100 + 10 * Math.sin((i + symbol.length() * 11) / 30.0)));
        }
        Assessment before = signals(history, 300, 1).assess(299);
        Assessment after = signals(history, 300, 0.5).assess(299);
        assertThat(after.verdict()).isEqualTo(before.verdict());
        assertThat(after.cyclical().value()).isCloseTo(before.cyclical().value(), within(1e-9));
        assertThat(after.breadth()).isEqualTo(before.breadth());
    }

    private static LeadingSignals signals(Map<String, List<IndicatorPoint>> history, int days, double factor) {
        Map<String, PriceSeries> prices = new HashMap<>();
        history.forEach((symbol, points) -> prices.put(symbol, PriceSeries.of(points.subList(0, days).stream()
                .map(p -> new IndicatorPoint(p.date(), p.value() * factor))
                .toList())));
        return new LeadingSignals(prices);
    }
}
