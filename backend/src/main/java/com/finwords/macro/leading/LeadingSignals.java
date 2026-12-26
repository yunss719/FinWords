package com.finwords.macro.leading;

import com.finwords.macro.leading.LeadingUniverse.Company;
import com.finwords.macro.leading.LeadingUniverse.Sector;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 기준일 하루의 선행 신호 판정. 현재 판정과 과거 검증이 모두 {@link #assess}를 씁니다.
 *
 * <p>아래 상수는 과거 성적을 보기 전에 흔히 쓰는 값으로 정했습니다. 검증 결과에 맞춰 조정하지 않습니다.
 *
 * <p>조정 종가는 이후의 배당·분할이 과거 값 전체에 같은 비율로 곱해집니다. 여기서는 같은 종목의 두 시점 비율만 쓰므로
 * 나중의 조정이 과거 판정을 바꾸지 않습니다.
 */
final class LeadingSignals {

    /** 1개월, 3개월을 거래일로 센 관행적인 길이 */
    static final int MONTH = 21;
    static final int QUARTER = 63;

    /** 장기 추세를 볼 때 가장 널리 쓰는 200일 이동평균 */
    static final int LONG_AVERAGE = 200;

    /** 3개월 상대강도가 이 폭(%) 안이면 방향이 없다고 봅니다. 작은 등락에 판정이 바뀌지 않게 둔 어림값입니다. */
    static final double RELATIVE_BAND_PCT = 2.0;

    /** 확산도는 절반(50%)을 중심으로 위아래 10%p를 중립으로 둡니다. */
    static final double BREADTH_STRONG_PCT = 60.0;
    static final double BREADTH_WEAK_PCT = 40.0;

    /** 세 신호를 +1/0/-1로 더해 ±2 이상일 때만 방향을 정합니다. 신호 하나만으로는 판정하지 않습니다. */
    static final int VERDICT_SCORE = 2;

    /** 대표 기업 14개 중 10개(약 70%)와 5개 분야 중 4개가 있어야 확산도를 계산합니다. */
    static final int MIN_BREADTH_COMPANIES = 10;
    static final int MIN_BREADTH_SECTORS = 4;

    /** 금융·산업운송 5개 중 4개가 있어야 하고, 두 분야 모두 하나 이상 필요합니다. */
    static final int MIN_CYCLICAL_COMPANIES = 4;

    enum State {
        IMPROVING(1), STEADY(0), WORSENING(-1), WITHHELD(0);

        private final int score;

        State(int score) {
            this.score = score;
        }
    }

    /** @param value 상대강도는 %, 확산도는 기업 비율(%). 자료가 모자라면 null입니다. */
    record Signal(Double value, State state, int valid, int total) {}

    record Assessment(LocalDate date, State verdict, int score, Signal cyclical, Signal breadth, Signal financials) {}

    private final Map<String, PriceSeries> prices;
    private final PriceSeries calendar;

    /** @param prices 종목별 조정 종가. {@link LeadingUniverse#MARKET}의 거래일이 달력이 됩니다. */
    LeadingSignals(Map<String, PriceSeries> prices) {
        this.prices = prices;
        this.calendar = series(LeadingUniverse.MARKET);
    }

    int days() {
        return calendar.size();
    }

    LocalDate date(int day) {
        return calendar.date(day);
    }

    PriceSeries series(String symbol) {
        return prices.getOrDefault(symbol, PriceSeries.EMPTY);
    }

    Assessment assess(int day) {
        Signal cyclical = cyclicalVersusDefensive(day);
        Signal breadth = breadth(day);
        Signal financials = financialsAndTransport(day);
        List<Signal> all = List.of(cyclical, breadth, financials);
        int score = all.stream().mapToInt(s -> s.state().score).sum();
        State verdict = all.stream().anyMatch(s -> s.state() == State.WITHHELD) ? State.WITHHELD
                : score >= VERDICT_SCORE ? State.IMPROVING
                : score <= -VERDICT_SCORE ? State.WORSENING
                : State.STEADY;
        return new Assessment(date(day), verdict, score, cyclical, breadth, financials);
    }

    /** 경기민감 업종이 방어 업종보다 3개월 동안 얼마나 더 올랐는지 */
    private Signal cyclicalVersusDefensive(int day) {
        List<Double> cyclicals = changes(LeadingUniverse.CYCLICALS, day);
        List<Double> defensives = changes(LeadingUniverse.DEFENSIVES, day);
        int total = LeadingUniverse.CYCLICALS.size() + LeadingUniverse.DEFENSIVES.size();
        int valid = cyclicals.size() + defensives.size();
        Double value = valid == total ? relative(mean(cyclicals), mean(defensives)) : null;
        return new Signal(value, state(value, RELATIVE_BAND_PCT, -RELATIVE_BAND_PCT), valid, total);
    }

    /** 200일 평균 위에 있는 기업의 비율. 종목 수가 많은 분야로 쏠리지 않게 분야별 비율을 먼저 구합니다. */
    private Signal breadth(int day) {
        List<Double> shares = LeadingUniverse.SECTORS.stream()
                .map(sector -> sharePct(sector, day))
                .filter(Objects::nonNull)
                .toList();
        int valid = (int) LeadingUniverse.companies().stream()
                .filter(c -> aboveAverage(c.symbol(), day) != null)
                .count();
        Double value = valid >= MIN_BREADTH_COMPANIES && shares.size() >= MIN_BREADTH_SECTORS ? mean(shares) : null;
        return new Signal(value, state(value, BREADTH_STRONG_PCT, BREADTH_WEAK_PCT),
                valid, LeadingUniverse.companies().size());
    }

    /** 금융과 산업·운송 대표 기업이 시장 전체보다 3개월 동안 얼마나 더 올랐는지. 두 분야의 비중은 같습니다. */
    private Signal financialsAndTransport(int day) {
        List<Double> financials = changes(LeadingUniverse.symbols(LeadingUniverse.FINANCIALS), day);
        List<Double> industrials = changes(LeadingUniverse.symbols(LeadingUniverse.INDUSTRIALS), day);
        Double market = changePct(LeadingUniverse.MARKET, day, QUARTER);
        int valid = financials.size() + industrials.size();
        Double value = market == null || valid < MIN_CYCLICAL_COMPANIES
                        || financials.isEmpty() || industrials.isEmpty()
                ? null
                : relative(mean(List.of(mean(financials), mean(industrials))), market);
        return new Signal(value, state(value, RELATIVE_BAND_PCT, -RELATIVE_BAND_PCT), valid,
                LeadingUniverse.symbols(LeadingUniverse.FINANCIALS, LeadingUniverse.INDUSTRIALS).size());
    }

    /** 거래일 {@code span}개 전 대비 변화율(%). 두 시점 중 하나라도 결측이면 null입니다. */
    Double changePct(String symbol, int day, int span) {
        if (day < span) {
            return null;
        }
        Double now = series(symbol).asOf(date(day));
        Double before = series(symbol).asOf(date(day - span));
        return now == null || before == null ? null : (now / before - 1) * 100;
    }

    Boolean aboveAverage(String symbol, int day) {
        Double now = series(symbol).asOf(date(day));
        Double average = series(symbol).average(date(day), LONG_AVERAGE);
        return now == null || average == null ? null : now > average;
    }

    /** 자료가 있는 기업 중 이동평균 위에 있는 비율(%). 하나도 없으면 null입니다. */
    Double sharePct(Sector sector, int day) {
        List<Boolean> above = sector.companies().stream()
                .map(Company::symbol)
                .map(symbol -> aboveAverage(symbol, day))
                .filter(Objects::nonNull)
                .toList();
        return above.isEmpty() ? null : above.stream().filter(b -> b).count() * 100.0 / above.size();
    }

    private List<Double> changes(List<String> symbols, int day) {
        return symbols.stream().map(s -> changePct(s, day, QUARTER)).filter(Objects::nonNull).toList();
    }

    private static double relative(double basketPct, double referencePct) {
        return ((1 + basketPct / 100) / (1 + referencePct / 100) - 1) * 100;
    }

    private static double mean(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
    }

    private static State state(Double value, double improving, double worsening) {
        if (value == null) {
            return State.WITHHELD;
        }
        return value >= improving ? State.IMPROVING : value <= worsening ? State.WORSENING : State.STEADY;
    }
}
