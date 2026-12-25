package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.model.RegimeAssessment;
import com.finwords.macro.service.MacroRegimeService.Factor;
import com.finwords.macro.service.MacroRegimeService.Inputs;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 날짜가 붙은 값은 발표 시차를 반영해 그날 알 수 있었던 FRED·Yahoo·OECD 실제 자료입니다. */
class MacroRegimeServiceTest {

    private static final MacroThresholds.TradeBands BANDS = new MacroThresholds.TradeBands(682, 2195);

    private final MacroRegimeService service = new MacroRegimeService();

    // 순서: 실질금리, HY, NFCI, VIX, MOVE, PCE, CPI, DXY, 브렌트, OECD, 실업률 상승폭, 고용 3개월, 금리차, 무역
    private static final Map<Factor, Double> CALM_2026_02_10 = values(
            1.87, 2.84, -0.56, 17.79, 64.55, 2.87, 2.65, 96.80, 68.80, 100.47, 0.2, 61.3, 0.74, 3115.98);
    private static final Map<Factor, Double> MIXED_2026_01_15 = values(
            1.86, 2.76, -0.56, 15.84, 56.14, 2.72, 2.65, 99.32, 63.76, 100.43, 0.4, -38.7, 0.64, 3178.67);
    private static final Map<Factor, Double> OIL_SHOCK_2026_03_27 = values(
            2.08, 3.21, -0.46, 31.05, 111.95, 2.94, 2.43, 100.15, 112.57, 100.48, 0.3, -4.3, 0.46, 2244.1);
    private static final Map<Factor, Double> INFLATION_2026_06_15 = values(
            2.17, 2.71, -0.51, 16.20, 69.38, 3.08, 4.17, 99.63, 83.17, 100.33, 0.2, 141.7, 0.39, 1712.3);
    private static final Map<Factor, Double> SQUEEZE_2026_12_15 = values(
            2.78, 3.85, -0.43, 25.40, 92.60, 3.32, 3.73, 105.72, 83.17, 99.81, 0.0, 47.0, 0.14, 1273.75);
    private static final Map<Factor, Double> RECENT_2026_12_23 = values(
            2.86, 3.58, -0.44, 15.68, 85.05, 3.41, 3.73, 106.23, 88.25, 99.81, 0.0, 47.0, 0.17, 1273.75);

    @Test
    void calmExpansionIsGoldilocks() {
        RegimeAssessment r = assess(CALM_2026_02_10);
        assertThat(r.code()).isEqualTo("GOLDILOCKS");
        assertThat(r.tone()).isEqualTo("POSITIVE");
        assertThat(r.riskScore()).isBetween(10, 30);
        assertThat(r.summary()).contains("다만 무역 불확실성 3,116"); // 높은 관세 불확실성은 숨기지 않습니다.
    }

    @Test
    void highRatesAndInflationAreABurdenNotNeutral() {
        RegimeAssessment recent = assess(RECENT_2026_12_23);
        assertThat(recent.code()).isEqualTo("STAGFLATION_WATCH");
        assertThat(recent.title()).isEqualTo("고금리·물가 부담"); // 관세·유가는 기준 아래라 이름에 넣지 않습니다.
        assertThat(recent.tone()).isEqualTo("WARNING");
        assertThat(recent.summary()).contains("실질금리 2.86%", "근원 PCE 3.4%", "CPI 3.7%");
        assertThat(recent.riskScore()).isBetween(38, 48);
        assertThat(assess(INFLATION_2026_06_15).code()).isEqualTo("STAGFLATION_WATCH");
    }

    @Test
    void overlappingSqueezeSignalsAreRiskOff() {
        RegimeAssessment r = assess(SQUEEZE_2026_12_15);
        assertThat(r.code()).isEqualTo("RECESSION_RISK");
        assertThat(r.summary()).contains("하이일드 스프레드 3.85%", "VIX 25.4");
        assertThat(r.riskScore()).isGreaterThan(assess(RECENT_2026_12_23).riskScore());

        RegimeAssessment oil = assess(OIL_SHOCK_2026_03_27);
        assertThat(oil.code()).isEqualTo("RECESSION_RISK");
        assertThat(oil.summary()).contains("VIX 31.1", "채권 변동성 MOVE 112");
    }

    @Test
    void weakJobsAloneAreMixed() {
        RegimeAssessment r = assess(MIXED_2026_01_15);
        assertThat(r.code()).isEqualTo("REFLATION");
        assertThat(r.title()).isEqualTo("중립 · 혼조");
        // 한 가지 부담만 있을 때도 혼조입니다.
        Map<Factor, Double> noTariff = with(CALM_2026_02_10, Factor.TRADE, 1000.0);
        assertThat(assess(with(noTariff, Factor.REAL_YIELD, 2.5)).code()).isEqualTo("REFLATION");
        assertThat(assess(with(noTariff, Factor.VIX, 26.0)).code()).isEqualTo("REFLATION");
    }

    @Test
    void severeCreditOrVeryHighScoreIsRiskOffAlone() {
        assertThat(assess(with(CALM_2026_02_10, Factor.CREDIT, 4.5)).code()).isEqualTo("RECESSION_RISK");
        assertThat(assess(with(CALM_2026_02_10, Factor.FINANCIAL_CONDITIONS, 0.3)).code())
                .isEqualTo("RECESSION_RISK");
        // 경색 기준은 하나도 넘지 않지만 전반이 나쁜 경우
        RegimeAssessment broad = assess(new EnumMap<>(Map.of(
                Factor.REAL_YIELD, 3.0, Factor.CORE_PCE, 4.0, Factor.CPI, 4.5, Factor.VIX, 24.0,
                Factor.CREDIT, 3.7, Factor.FINANCIAL_CONDITIONS, -0.05, Factor.BOND_VOLATILITY, 99.0)));
        assertThat(broad.code()).isEqualTo("RECESSION_RISK");
        assertThat(broad.summary()).startsWith("여러 지표의 부담이 동시에 높습니다.");
    }

    @Test
    void scoreUsesTheFullRange() {
        assertThat(assess(values(0.5, 2.5, -0.8, 12, 60, 1.8, 1.8, 95, 60, 101, 0, 200, 1.5, 100)).riskScore())
                .isZero();
        assertThat(assess(values(3.5, 6.0, 0.5, 45, 160, 5, 6, 115, 130, 98, 1.0, -300, -1, 9999)).riskScore())
                .isEqualTo(100);
    }

    @Test
    void driversListTheBiggestContributorsWithActualValues() {
        List<String> drivers = assess(RECENT_2026_12_23).keyDrivers();
        assertThat(drivers).hasSize(5);
        assertThat(drivers.get(0)).startsWith("실질금리 2.86% (+");
        assertThat(drivers.get(1)).startsWith("근원 PCE 3.4% (+");
        assertThat(drivers.get(4)).isEqualTo("일부 지표 미수집으로 판정에서 제외 (CNN 공포·탐욕)");
        assertThat(assess(with(RECENT_2026_12_23, Factor.FEAR_GREED, 42.0)).keyDrivers())
                .hasSize(4).noneMatch(d -> d.contains("미수집"));
    }

    @Test
    void missingInputsAreExcludedInsteadOfCountingAsCalm() {
        // 가장 큰 스트레스 지표가 빠지면 점수가 0점으로 섞이지 않고 나머지 평균이 됩니다.
        assertThat(assess(new EnumMap<>(Map.of(Factor.VIX, 22.0))).riskScore()).isEqualTo(50);
        // 신용을 확인하지 못하면 안정이라고 말하지 않습니다.
        assertThat(assess(with(CALM_2026_02_10, Factor.CREDIT, null)).code()).isEqualTo("REFLATION");

        RegimeAssessment none = assess(new EnumMap<>(Factor.class));
        assertThat(none.code()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(none.riskScore()).isZero();
    }

    @Test
    void tooFewInputsWithholdTheRegime() {
        // 금리·물가·신용만으로는 핵심 축이 모두 있어도 수집률이 34%입니다.
        RegimeAssessment few = assess(new EnumMap<>(Map.of(
                Factor.REAL_YIELD, 1.5, Factor.CORE_PCE, 2.0, Factor.CREDIT, 3.0)));
        assertThat(few.code()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(few.title()).isEqualTo("판정 보류");
        assertThat(few.tone()).isEqualTo("NEUTRAL");
        assertThat(few.coveragePct()).isEqualTo(34);
        assertThat(assess(RECENT_2026_12_23).coveragePct()).isEqualTo(96); // CNN만 빠짐
    }

    @Test
    void missingTwoCoreAxesWithholdsTheRegimeEvenWithHighCoverage() {
        Map<Factor, Double> oneMissing = with(CALM_2026_02_10, Factor.CORE_PCE, null);
        assertThat(assess(oneMissing).code()).isNotEqualTo("INSUFFICIENT_DATA");
        RegimeAssessment two = assess(with(oneMissing, Factor.REAL_YIELD, null));
        assertThat(two.coveragePct()).isGreaterThanOrEqualTo(MacroRegimeService.MIN_COVERAGE_PCT);
        assertThat(two.code()).isEqualTo("INSUFFICIENT_DATA");
    }

    @Test
    void withheldRegimeStillShowsTheCreditWarning() {
        RegimeAssessment r = assess(new EnumMap<>(Map.of(Factor.CREDIT, 4.8)));
        assertThat(r.code()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(r.keyDrivers().get(0)).isEqualTo("경색 신호: 하이일드 스프레드 4.80%");
        assertThat(r.summary()).contains("하이일드 스프레드 4.80%");
    }

    @Test
    void stressNeverDividesByZero() {
        assertThat(MacroRegimeService.stress(5, 3, 3)).isZero();
        assertThat(MacroRegimeService.stress(3, 3, 3)).isZero();
        assertThat(MacroRegimeService.stress(Double.NaN, 1, 3)).isZero();
        assertThat(MacroRegimeService.stress(2, 1, 3)).isEqualTo(0.5);
        assertThat(MacroRegimeService.stress(99.75, 100.5, 99.0)).isEqualTo(0.5); // 낮을수록 나쁜 지표
        // 무역 분포가 모두 0이어도 점수가 NaN이 되지 않습니다.
        RegimeAssessment flat = service.assess(
                new Inputs(CALM_2026_02_10, new MacroThresholds.TradeBands(0, 0), 1.0));
        assertThat(flat.riskScore()).isBetween(0, 100);
    }

    @Test
    void staleTradeDataLosesItsInfluence() {
        Map<Factor, Double> tense = with(with(CALM_2026_02_10, Factor.TRADE, 3500.0), Factor.BRENT, 95.0);
        RegimeAssessment fresh = service.assess(new Inputs(tense, BANDS, 1.0));
        RegimeAssessment stale = service.assess(new Inputs(tense, BANDS, 0.25));

        assertThat(fresh.title()).isEqualTo("고유가·관세 부담");
        assertThat(stale.code()).isEqualTo("REFLATION");
        assertThat(stale.riskScore()).isLessThan(fresh.riskScore());
    }

    private RegimeAssessment assess(Map<Factor, Double> values) {
        return service.assess(new Inputs(values, BANDS, 0.6));
    }

    private static Map<Factor, Double> with(Map<Factor, Double> base, Factor factor, Double value) {
        Map<Factor, Double> copy = new EnumMap<>(base);
        copy.put(factor, value);
        return copy;
    }

    private static Map<Factor, Double> values(double... v) {
        Factor[] order = {
            Factor.REAL_YIELD, Factor.CREDIT, Factor.FINANCIAL_CONDITIONS, Factor.VIX, Factor.BOND_VOLATILITY,
            Factor.CORE_PCE, Factor.CPI, Factor.DOLLAR, Factor.BRENT, Factor.LEADING_INDEX,
            Factor.UNEMPLOYMENT_RISE, Factor.PAYROLLS, Factor.TERM_SPREAD, Factor.TRADE
        };
        Map<Factor, Double> map = new EnumMap<>(Factor.class);
        for (int i = 0; i < order.length; i++) {
            map.put(order[i], v[i]);
        }
        return map;
    }
}
