package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.finwords.macro.client.CnnFearGreedClient;
import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.OecdCliClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.IndicatorSnapshot;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.model.SimulatorFactor;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MacroDataServiceTest {

    private final FredClient fred = mock(FredClient.class);
    private final YahooFinanceClient yahoo = mock(YahooFinanceClient.class);
    private final CnnFearGreedClient cnn = mock(CnnFearGreedClient.class);
    private final OecdCliClient oecd = mock(OecdCliClient.class);
    private MacroDataService service;

    @BeforeEach
    void setUp() {
        when(fred.fetchSeries(anyString(), any())).thenReturn(List.of());
        when(yahoo.fetchChart(anyString(), anyString())).thenReturn(List.of());
        when(cnn.fetchCurrent()).thenReturn(Optional.empty());
        when(oecd.fetch(any())).thenReturn(Map.of());
        service = new MacroDataService(
                fred, yahoo, cnn, oecd, new MacroRegimeService(), new MacroSimulatorService());
    }

    @Test
    void fallsBackToSamplesWhenEverySourceFails() {
        MarketOverviewResponse overview = service.refreshAll(true);

        assertThat(overview.dataSource()).isEqualTo("DEMO");
        assertThat(overview.coreIndicators()).extracting(IndicatorSnapshot::key).containsExactly(
                "DFII10", "DX-Y.NYB", "BAMLH0A0HYM2", "BZ=F", "PCEPILFE", "UNRATE", "OECD_CLI_G20");
        assertThat(overview.auxiliaryIndicators()).extracting(IndicatorSnapshot::key)
                .contains("DGS10", "T10Y2Y", "CNN_FG", "^VIX", "NFCI", "ICSA", "EPUTRADE");
        assertThat(overview.coreIndicators()).allSatisfy(i -> {
            assertThat(i.demo()).isTrue();
            assertThat(i.asOfDate()).isNull();
            assertThat(i.help()).isNotNull();
        });
        assertThat(find(overview.auxiliaryIndicators(), "CNN_FG").percentile1Y()).isNull();
    }

    @Test
    void cpiPositionComparesYearOverYearValues() {
        // 지수는 계속 오르지만 상승률은 최근 달이 가장 높은 경우: 위치는 0이 아니라 100이어야 합니다.
        when(fred.fetchSeries(eq("CPIAUCSL"), any()))
                .thenReturn(monthly(28, i -> i < 27 ? 300 * Math.pow(1.002, i) : 330));
        IndicatorSnapshot cpi = find(service.refreshAll(true).auxiliaryIndicators(), "CPIAUCSL");
        assertThat(cpi.value()).isBetween(5.0, 10.0);
        assertThat(cpi.percentile1Y()).isEqualTo(100);
    }

    @Test
    void keepsLastOecdValueAsCachedWhenPartOfItFails() {
        when(oecd.fetch(any()))
                .thenReturn(Map.of("G20", monthly(13, i -> 100 - i * 0.1)))
                .thenReturn(Map.of());
        service.refreshAll(true);
        IndicatorSnapshot cli = find(service.refreshAll(true).coreIndicators(), "OECD_CLI_G20");

        assertThat(cli.cached()).isTrue();
        assertThat(cli.demo()).isTrue(); // 중국은 아직 샘플
        assertThat(cli.asOfDate()).isNotNull();
        assertThat(cli.value()).isCloseTo(98.8, within(1e-9));
        assertThat(cli.signalText()).isEqualTo("위축");
    }

    @Test
    void weeklyShockDecaysAndStaysOutOfTheDailyScore() {
        LocalDate asOf = LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(12); // 발표 후 7일
        List<IndicatorPoint> claims = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            double value = i == 29 ? 180_000 : 200_000 + (i % 2) * 1000;
            claims.add(new IndicatorPoint(asOf.minusWeeks(29 - i).toString(), value));
        }
        when(fred.fetchSeries(eq("ICSA"), any())).thenReturn(claims);
        SimulatorFactor labor = service.refreshAll(true).simulator().drivers().stream()
                .filter(d -> d.id().equals("LABOR_STRESS")).findFirst().orElseThrow();

        assertThat(labor.liveShock()).isEqualTo(-100);
        assertThat(labor.effectiveShock()).isEqualTo(-50);
        assertThat(labor.dailyShock()).isZero();
        assertThat(labor.components().get(0).decayWeight()).isEqualTo(0.5);
    }

    @Test
    void marketTablesSeparateRoleFromCurrentStatus() {
        quote("^GSPC", 6000, 6200);      // MA20 대비 +1.6% -> 상승
        quote("^IXIC", 20000, 19400);    // MA20 대비 -1.5% -> 하락
        quote("^KS11", 2500, 2505);      // MA20 대비 +0.1% -> 보합
        quote("KRW=X", 1390, 1400);      // 1400 이상 -> 고환율
        quote("CNY=X", 7.20, 7.25);      // 7.25 이상 -> 관세 주의
        quote("CL=F", 84.5, 84.5);       // 85 미만, 보합
        quote("JPY=X", 150, 152);        // MA20 대비 +0.66% -> 상승
        quote("RSP", 180, 174);          // RSP/SPY 하락
        quote("SPY", 600, 600);
        MarketOverviewResponse overview = service.refreshAll(true);

        assertThat(overview.globalIndices()).extracting(IndicatorSnapshot::role)
                .containsExactly("추세", "성장주", "수출·환율", "경기민감");
        assertThat(overview.macroFxCommodities()).extracting(IndicatorSnapshot::role)
                .containsExactly("환율", "캐리 관찰", "관세 민감", "물가 선행", "대형주 대비", "경기 vs 안전");
        assertThat(overview.globalIndices().subList(0, 3)).extracting(IndicatorSnapshot::signalText)
                .containsExactly("상승", "하락", "보합");
        assertThat(overview.macroFxCommodities().subList(0, 5)).extracting(IndicatorSnapshot::signalText)
                .containsExactly("고환율", "상승", "관세 주의", "보합", "하락");
        assertThat(overview.coreIndicators()).allSatisfy(i -> assertThat(i.role()).isNull());

        quote("KRW=X", 1399, 1399);
        quote("CNY=X", 7.24, 7.24);
        quote("CL=F", 84, 85);
        assertThat(service.refreshAll(true).macroFxCommodities().subList(0, 4))
                .extracting(IndicatorSnapshot::signalText)
                .containsExactly("보합", "상승", "보합", "주의");
    }

    private void quote(String symbol, double previous, double last) {
        when(yahoo.fetchChart(eq(symbol), anyString())).thenReturn(List.of(
                new IndicatorPoint("2026-12-21", previous), new IndicatorPoint("2026-12-22", last)));
    }

    private static IndicatorSnapshot find(List<IndicatorSnapshot> items, String key) {
        return items.stream().filter(i -> i.key().equals(key)).findFirst().orElseThrow();
    }

    private static List<IndicatorPoint> monthly(int count, IntToDoubleFunction value) {
        LocalDate start = LocalDate.of(2024, 8, 1);
        List<IndicatorPoint> points = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            points.add(new IndicatorPoint(start.plusMonths(i).toString(), value.applyAsDouble(i)));
        }
        return points;
    }
}
