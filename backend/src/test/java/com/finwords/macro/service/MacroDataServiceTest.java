package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.finwords.macro.client.BlsClient;
import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.NyFedRateClient;
import com.finwords.macro.client.OecdCliClient;
import com.finwords.macro.client.TreasuryYieldClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.client.YahooFinanceClient.Rollover;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.IndicatorSnapshot;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.model.RegimeAssessment;
import com.finwords.macro.model.SimulatorFactor;
import com.finwords.macro.model.ThemeImpactItem;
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
    private final OecdCliClient oecd = mock(OecdCliClient.class);
    // 따로 정하지 않으면 빈 맵을 돌려주므로, 기존 테스트는 모두 FRED로 넘어가는 경로를 지납니다.
    private final TreasuryYieldClient treasury = mock(TreasuryYieldClient.class);
    private final NyFedRateClient nyFed = mock(NyFedRateClient.class);
    private final BlsClient bls = mock(BlsClient.class);
    private MacroDataService service;

    @BeforeEach
    void setUp() {
        when(fred.fetchSeries(anyString(), any())).thenReturn(List.of());
        when(yahoo.fetchChart(anyString(), anyString())).thenReturn(List.of());
        when(oecd.fetch(any())).thenReturn(Map.of());
        service = new MacroDataService(
                fred, yahoo, oecd, treasury, nyFed, bls, new MacroRegimeService(), new MacroSimulatorService());
    }

    @Test
    void fallsBackToSamplesWhenEverySourceFails() {
        MarketOverviewResponse overview = service.refreshAll(true);

        assertThat(overview.dataSource()).isEqualTo("DEMO");
        assertThat(overview.coreIndicators()).extracting(IndicatorSnapshot::key).containsExactly(
                "DFII10", "DX-Y.NYB", "BAMLH0A0HYM2", "BZ=F", "PCEPILFE", "UNRATE", "OECD_CLI_G20");
        assertThat(overview.auxiliaryIndicators()).extracting(IndicatorSnapshot::key)
                .contains("DGS10", "T10Y2Y", "^VIX", "NFCI", "ICSA", "EPUTRADE");
        assertThat(overview.coreIndicators()).allSatisfy(i -> {
            assertThat(i.demo()).isTrue();
            assertThat(i.asOfDate()).isNull();
            assertThat(i.help()).isNotNull();
        });
    }

    @Test
    void officialSourcesComeFirstAndOnlyGapsGoToFred() {
        List<IndicatorPoint> real = List.of(new IndicatorPoint("2026-12-24", 2.8), new IndicatorPoint("2026-12-28", 2.9));
        when(treasury.fetch(any())).thenReturn(Map.of("DFII10", real, "DGS2", List.of()));
        when(bls.fetch(any())).thenReturn(Map.of("CPIAUCSL", monthly(28, i -> 300 * Math.pow(1.002, i))));
        when(nyFed.fetch(any())).thenThrow(new IllegalStateException("down"));
        when(fred.fetchSeries(eq("DGS2"), any())).thenReturn(real);
        when(fred.fetchSeries(eq("DFEDTARU"), any())).thenReturn(real);
        MarketOverviewResponse overview = service.refreshAll(true);

        IndicatorSnapshot realYield = find(overview.coreIndicators(), "DFII10");
        assertThat(realYield.source()).isEqualTo("미국 재무부");
        assertThat(realYield.value()).isEqualTo(2.9);
        assertThat(realYield.demo()).isFalse();
        IndicatorSnapshot cpi = find(overview.auxiliaryIndicators(), "CPIAUCSL");
        assertThat(cpi.source()).isEqualTo("미국 노동통계국");
        assertThat(cpi.value()).isCloseTo((Math.pow(1.002, 12) - 1) * 100, within(1e-6)); // 원지수가 아니라 전년비
        IndicatorSnapshot twoYear = find(overview.auxiliaryIndicators(), "DGS2");
        assertThat(twoYear.source()).isEqualTo("FRED");
        assertThat(twoYear.demo()).isFalse(); // 보조 값인 기준금리도 FRED로 채워졌습니다.
        verify(fred, never()).fetchSeries(eq("DFII10"), any());
        verify(fred, never()).fetchSeries(eq("CPIAUCSL"), any());
        // 4개 성공(실질금리·CPI·2년·기준금리), 전체 시도 수는 소스를 바꾸기 전과 같습니다.
        assertThat(overview.refresh().succeeded()).isEqualTo(4);
        assertThat(overview.refresh().succeeded() + overview.refresh().missing()).isEqualTo(56);
    }

    @Test
    void cachedValueKeepsTheSourceItCameFrom() {
        List<IndicatorPoint> real = List.of(new IndicatorPoint("2026-12-24", 2.8), new IndicatorPoint("2026-12-28", 2.9));
        when(treasury.fetch(any())).thenReturn(Map.of("DFII10", real)).thenReturn(Map.of());
        service.refreshAll(true);
        IndicatorSnapshot cached = find(service.refreshAll(true).coreIndicators(), "DFII10");
        assertThat(cached.cached()).isTrue();
        assertThat(cached.source()).isEqualTo("미국 재무부");

        when(fred.fetchSeries(eq("DFII10"), any())).thenReturn(real);
        IndicatorSnapshot fallback = find(service.refreshAll(true).coreIndicators(), "DFII10");
        assertThat(fallback.cached()).isFalse();
        assertThat(fallback.source()).isEqualTo("FRED");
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
        quote("BZ=F", 89.5, 89.5);       // 90 미만, 보합
        quote("GC=F", 3500, 3700);       // MA20 대비 +2.8% -> 상승
        quote("JPY=X", 150, 152);        // MA20 대비 +0.66% -> 상승
        quote("RSP", 180, 174);          // RSP/SPY 하락
        quote("SPY", 600, 600);
        MarketOverviewResponse overview = service.refreshAll(true);

        assertThat(overview.globalIndices()).extracting(IndicatorSnapshot::role)
                .containsExactly("추세", "성장주", "수출·환율", "경기민감");
        assertThat(overview.macroFxCommodities()).extracting(IndicatorSnapshot::role)
                .containsExactly("환율", "캐리 관찰", "관세 민감", "물가 선행", "안전자산", "대형주 대비", "경기 vs 안전");
        assertThat(overview.globalIndices().subList(0, 3)).extracting(IndicatorSnapshot::signalText)
                .containsExactly("상승", "하락", "보합");
        assertThat(overview.macroFxCommodities().subList(0, 6)).extracting(IndicatorSnapshot::signalText)
                .containsExactly("고환율", "상승", "관세 주의", "보합", "상승", "하락");
        // 색은 임계값을 넘은 위험 신호에만 쓰고, 단순 방향은 중립입니다.
        assertThat(overview.globalIndices()).extracting(IndicatorSnapshot::signal).containsOnly("NEUTRAL");
        assertThat(overview.macroFxCommodities().subList(0, 6)).extracting(IndicatorSnapshot::signal)
                .containsExactly("WARNING", "NEUTRAL", "WARNING", "NEUTRAL", "NEUTRAL", "NEUTRAL");
        assertThat(overview.coreIndicators()).allSatisfy(i -> assertThat(i.role()).isNull());

        quote("KRW=X", 1399, 1399);
        quote("CNY=X", 7.24, 7.24);
        quote("BZ=F", 89, 90);
        List<IndicatorSnapshot> next = service.refreshAll(true).macroFxCommodities().subList(0, 4);
        assertThat(next).extracting(IndicatorSnapshot::signalText).containsExactly("보합", "상승", "보합", "주의");
        assertThat(next).extracting(IndicatorSnapshot::signal)
                .containsExactly("NEUTRAL", "NEUTRAL", "NEUTRAL", "WARNING");
    }

    @Test
    void changeLabelsShowTheRealBaseWhenObservationsAreMissing() {
        when(yahoo.fetchChart(eq("^KS11"), anyString())).thenReturn(List.of(
                new IndicatorPoint("2026-12-22", 5000), new IndicatorPoint("2026-12-24", 5050)));
        when(yahoo.fetchChart(eq("BZ=F"), anyString())).thenReturn(List.of(
                new IndicatorPoint("2026-12-22", 80), new IndicatorPoint("2026-12-24", 88)));
        when(yahoo.fetchChart(eq("XLK"), anyString())).thenReturn(List.of(
                new IndicatorPoint("2026-12-22", 100), new IndicatorPoint("2026-12-24", 101)));
        quote("^GSPC", 6000, 6060);
        when(fred.fetchSeries(eq("UNRATE"), any())).thenReturn(List.of(
                new IndicatorPoint("2026-09-01", 4.2), new IndicatorPoint("2026-11-01", 4.0)));
        MarketOverviewResponse overview = service.refreshAll(true);

        assertThat(find(overview.globalIndices(), "^KS11").changeLabel()).isEqualTo("+1.00% (12/22 대비)");
        assertThat(find(overview.globalIndices(), "^GSPC").changeLabel()).isEqualTo("+1.00% (1D)");
        assertThat(find(overview.coreIndicators(), "UNRATE").changeLabel()).isEqualTo("-0.20%p (9월 대비)");
        assertThat(overview.simulator().drivers()).filteredOn(d -> d.id().equals("OIL_SUPPLY"))
                .extracting(SimulatorFactor::changeLabel).containsExactly("+10.00% (12/22 대비)");
        assertThat(overview.simulator().themes()).filteredOn(t -> t.ticker().equals("XLK"))
                .extracting(ThemeImpactItem::changePeriod).containsExactly("12/22 대비");
    }

    @Test
    void historyRangesFollowTheCalendar() {
        LocalDate last = LocalDate.of(2026, 12, 18);
        List<IndicatorPoint> weekly = new ArrayList<>();
        for (int i = 52; i >= 0; i--) {
            weekly.add(new IndicatorPoint(last.minusWeeks(i).toString(), i));
        }
        when(fred.fetchSeries(eq("NFCI"), any())).thenReturn(weekly);
        when(fred.fetchSeries(eq("UNRATE"), any())).thenReturn(monthly(28, i -> 4.0)); // ~ 2026-11
        when(fred.fetchSeries(eq("PAYEMS"), any())).thenReturn(monthly(28, i -> i * 100.0).stream()
                .filter(p -> !p.date().equals("2026-10-01")).toList());
        service.refreshAll(true);

        assertThat(dates("NFCI", "1M")).hasSize(5).first().isEqualTo("2026-11-20");
        assertThat(dates("NFCI", "3M")).first().isEqualTo("2026-09-18");
        assertThat(dates("NFCI", "6M")).first().isEqualTo("2026-06-19");
        assertThat(dates("NFCI", "1Y")).first().isEqualTo("2025-12-19");
        assertThat(dates("UNRATE", "3M"))
                .containsExactly("2026-08-01", "2026-09-01", "2026-10-01", "2026-11-01");
        assertThat(dates("PAYEMS", "1M")).containsExactly("2026-09-01", "2026-11-01"); // 최소 두 점
        assertThat(dates("UNKNOWN", "1M")).isEmpty();
    }

    @Test
    void themeEtfsAreFetchedForOneYear() {
        service.refreshAll(true);
        verify(yahoo).fetchChart("XLK", "1y");
        verify(yahoo).fetchChart("466920.KS", "1y");
        verify(yahoo, never()).fetchChart(anyString(), eq("3mo"));
    }

    @Test
    void samplesNeverReachTheRegime() {
        assertThat(service.refreshAll(true).regime().code()).isEqualTo("INSUFFICIENT_DATA");

        fredValue("DFII10", 1.5);
        fredValue("BAMLH0A0HYM2", 3.0);
        fredValue("NFCI", -0.5);
        fredValue("EPUTRADE", 100);
        fredValue("T10Y2Y", 0.5);
        when(fred.fetchSeries(eq("PCEPILFE"), any())).thenReturn(monthly(28, i -> 100 * Math.pow(1.0018, i)));
        quote("^VIX", 14, 14);
        RegimeAssessment regime = service.refreshAll(true).regime();

        assertThat(regime.code()).isEqualTo("GOLDILOCKS");
        assertThat(regime.keyDrivers()).last().asString()
                .startsWith("일부 지표 미수집으로 판정에서 제외 (").contains("브렌트유", "비농업 고용")
                .doesNotContain("근원 PCE", "VIX");
    }

    @Test
    void brentIsTheOnlyOilPrice() {
        quote("BZ=F", 88, 92);
        MarketOverviewResponse overview = service.refreshAll(true);

        verify(yahoo, never()).fetchChart(eq("CL=F"), anyString());
        SimulatorFactor oil = overview.simulator().drivers().stream()
                .filter(d -> d.id().equals("OIL_SUPPLY")).findFirst().orElseThrow();
        assertThat(oil.indicatorKey()).isEqualTo("BZ=F");
        assertThat(oil.label()).contains("브렌트유");
        assertThat(oil.components().get(0).indicatorKey()).isEqualTo("BZ=F");
        assertThat(find(overview.coreIndicators(), "BZ=F").changeLabel())
                .isEqualTo(find(overview.macroFxCommodities(), "BZ=F").changeLabel()).isEqualTo(oil.changeLabel());
    }

    @Test
    void newRateAndVolatilityIndicators() {
        fredValue("DGS2", 4.85);
        fredValue("DFEDTARU", 4.25);
        quote("^MOVE", 95, 104);
        quote("GC=F", 3600, 3640);
        MarketOverviewResponse overview = service.refreshAll(true);

        IndicatorSnapshot dgs2 = find(overview.auxiliaryIndicators(), "DGS2");
        assertThat(dgs2.demo()).isFalse();
        assertThat(dgs2.signal()).isEqualTo("NEUTRAL");
        assertThat(dgs2.signalText()).isEqualTo("인상 기대");
        assertThat(dgs2.description()).startsWith("기준금리 상단보다 +60bp");
        assertThat(dgs2.detail().formattedValue()).isEqualTo("4.25%");
        assertThat(find(overview.auxiliaryIndicators(), "^MOVE").signal()).isEqualTo("WARNING");
        assertThat(find(overview.macroFxCommodities(), "GC=F").formattedValue()).isEqualTo("$3,640");
        verify(yahoo).fetchChart("GC=F", "1y"); // 구리/금 비율과 같은 자료를 한 번만 받습니다.
        verify(yahoo).fetchChart("^MOVE", "1y");
    }

    @Test
    void marketSummaryComesFromTheSameHistory() {
        List<IndicatorPoint> prices = new ArrayList<>();
        double[] closes = {120, 100, 101, 102, 103, 104, 105};
        for (int i = 0; i < closes.length; i++) {
            prices.add(new IndicatorPoint(LocalDate.of(2026, 12, 14).plusDays(i).toString(), closes[i]));
        }
        when(yahoo.fetchChart(eq("^GSPC"), anyString())).thenReturn(prices);
        MarketOverviewResponse overview = service.refreshAll(true);

        IndicatorSnapshot sp500 = find(overview.globalIndices(), "^GSPC");
        assertThat(sp500.change5DPct()).isEqualTo(5.0);
        assertThat(sp500.fromHigh1YPct()).isEqualTo(-12.5);
        assertThat(sp500.role()).isEqualTo("추세");
        assertThat(find(overview.globalIndices(), "^IXIC").change5DPct()).isNull(); // 샘플
        assertThat(find(overview.auxiliaryIndicators(), "DGS10").fromHigh1YPct()).isNull(); // 금리
        verify(yahoo).fetchChart("^GSPC", "1y");
    }

    @Test
    void refreshStatusSeparatesSuccessCacheAndMissing() {
        MarketOverviewResponse empty = service.refreshAll(true);
        assertThat(empty.dataSource()).isEqualTo("DEMO");
        assertThat(empty.refresh().lastSuccessAt()).isNull();
        assertThat(empty.refresh().succeeded()).isZero();

        everySourceWorks();
        MarketOverviewResponse live = service.refreshAll(true);
        assertThat(live.dataSource()).isEqualTo("LIVE");
        assertThat(live.refresh().lastSuccessAt()).isEqualTo(live.refresh().attemptedAt());
        assertThat(live.refresh().cached() + live.refresh().missing()).isZero();

        // 이후 전부 실패: 값은 남지만 실시간이 아니고, 성공 시각도 그대로입니다. (OECD는 6시간 안이라 호출하지 않음)
        everySourceFails();
        MarketOverviewResponse cached = service.refreshAll(true);
        assertThat(cached.dataSource()).isEqualTo("CACHED");
        assertThat(cached.refresh().succeeded()).isZero();
        assertThat(cached.refresh().cached()).isEqualTo(live.refresh().succeeded() - 2);
        assertThat(cached.refresh().lastSuccessAt()).isEqualTo(live.refresh().lastSuccessAt());
        assertThat(cached.refresh().attemptedAt()).isGreaterThan(live.refresh().attemptedAt());
        assertThat(find(cached.globalIndices(), "^GSPC").cached()).isTrue();
        assertThat(cached.simulator().drivers().get(0).components().get(0).excludedReason()).isNull(); // 실제 값

        quote("^GSPC", 6000, 6060);
        MarketOverviewResponse partial = service.refreshAll(true);
        assertThat(partial.dataSource()).isEqualTo("PARTIAL");
        assertThat(partial.refresh().succeeded()).isEqualTo(1);
    }

    @Test
    void outageStaysCachedEvenIfOneSourceNeverWorked() {
        everySourceWorks();
        when(fred.fetchSeries(eq("DGS10"), any())).thenReturn(List.of());
        assertThat(service.refreshAll(true).dataSource()).isEqualTo("PARTIAL");
        everySourceFails();
        MarketOverviewResponse r = service.refreshAll(true);
        assertThat(r.dataSource()).isEqualTo("CACHED");
        assertThat(r.refresh().missing()).isEqualTo(1);
    }

    @Test
    void cooldownSaysTheRefreshWasSkipped() {
        MarketOverviewResponse first = service.refreshAll(false);
        assertThat(first.refresh().skipped()).isFalse();
        MarketOverviewResponse second = service.refreshAll(false);
        assertThat(second.refresh().skipped()).isTrue();
        assertThat(second.generatedAt()).isEqualTo(first.generatedAt());
        assertThat(service.getOverview().refresh().skipped()).isFalse(); // 저장된 응답은 그대로
    }

    @Test
    void uncollectedCausesScoreZero() {
        assertThat(service.refreshAll(true).simulator().drivers()).allSatisfy(d -> {
            assertThat(d.liveShock()).isZero();
            assertThat(d.effectiveShock()).isZero();
            assertThat(d.dailyShock()).isZero();
            assertThat(d.components()).allSatisfy(c -> {
                assertThat(c.rawScore()).isZero();
                assertThat(c.effectiveScore()).isZero();
                assertThat(c.excludedReason()).isEqualTo("미수집");
            });
        });
    }

    @Test
    void contractRolloverIsNotAPriceShockButARealCrashIs() {
        List<IndicatorPoint> calm = daily(30, i -> 90 + (i % 2) * 0.3);
        List<IndicatorPoint> dropped = new ArrayList<>(calm.subList(0, 29));
        dropped.add(new IndicatorPoint(calm.get(29).date(), 85.5)); // -5%
        when(yahoo.fetchChart(eq("BZ=F"), anyString())).thenReturn(dropped);
        when(yahoo.checkRollover(eq("BZ=F"), any())).thenReturn(Rollover.SAME_CONTRACT);
        SimulatorFactor crash = oil(service.refreshAll(true));
        assertThat(crash.effectiveShock()).isEqualTo(-100);
        assertThat(crash.dailyShock()).isEqualTo(-100);
        assertThat(crash.changeLabel()).startsWith("-5");

        when(yahoo.checkRollover(eq("BZ=F"), any())).thenReturn(Rollover.ROLLED);
        MarketOverviewResponse overview = service.refreshAll(true);
        SimulatorFactor rolled = oil(overview);
        assertThat(rolled.effectiveShock()).isZero();
        assertThat(rolled.dailyShock()).isZero();
        assertThat(rolled.changeLabel()).isEqualTo("월물 교체");
        assertThat(rolled.formattedValue()).isEqualTo("$85.5");
        assertThat(rolled.components().get(0).excludedReason()).isEqualTo("월물 교체");
        assertThat(find(overview.coreIndicators(), "BZ=F").changeLabel()).isEqualTo("월물 교체");
        assertThat(find(overview.coreIndicators(), "BZ=F").changeValue()).isZero();

        // 다음 확인에 실패해도 같은 거래일이면 유지하고, 거래일이 넘어가면 풀립니다.
        when(yahoo.checkRollover(eq("BZ=F"), any())).thenReturn(Rollover.UNKNOWN);
        assertThat(oil(service.refreshAll(true)).changeLabel()).isEqualTo("월물 교체");
        dropped.add(new IndicatorPoint(LocalDate.parse(calm.get(29).date()).plusDays(1).toString(), 81));
        assertThat(oil(service.refreshAll(true)).effectiveShock()).isEqualTo(-100);
    }

    @Test
    void rolloverOfOneMetalAlsoExcludesTheRatio() {
        quote("HG=F", 5.41, 5.51);
        quote("GC=F", 3600, 3640);
        when(yahoo.checkRollover(eq("HG=F"), any())).thenReturn(Rollover.ROLLED);
        MarketOverviewResponse overview = service.refreshAll(true);
        assertThat(find(overview.macroFxCommodities(), "COPPER_GOLD").changeLabel()).isEqualTo("월물 교체");
        assertThat(find(overview.macroFxCommodities(), "GC=F").changeLabel()).isEqualTo("+1.11% (1D)");
        assertThat(overview.simulator().reactions()).filteredOn(r -> r.id().equals("RISK_APPETITE"))
                .singleElement().satisfies(r -> {
                    assertThat(r.statusText()).isEqualTo("월물 교체");
                    assertThat(r.changeDirection()).isEqualTo("FLAT");
                });
    }

    @Test
    void chartTitlesUseThemeNames() {
        MarketOverviewResponse overview = service.refreshAll(true);
        assertThat(service.getHistory("SOXX", "1M").label()).isEqualTo("반도체 · SOXX");
        assertThat(service.getHistory("466920.KS", "1M").label()).isEqualTo("국내 조선 (KR) · 466920.KS");
        assertThat(overview.simulator().themes()).hasSize(25).allSatisfy(t ->
                assertThat(service.getHistory(t.ticker(), "1M").label()).startsWith(t.name()));
    }

    @Test
    void oneFailingFetchDoesNotStopTheRest() {
        when(yahoo.fetchChart(eq("^KS11"), anyString())).thenThrow(new IllegalStateException("boom"));
        quote("^GSPC", 6000, 6060);
        MarketOverviewResponse overview = service.refreshAll(true);
        assertThat(find(overview.globalIndices(), "^KS11").demo()).isTrue();
        assertThat(find(overview.globalIndices(), "^GSPC").demo()).isFalse();
    }

    private void everySourceWorks() {
        when(fred.fetchSeries(anyString(), any())).thenReturn(monthly(28, i -> 100 + i));
        when(yahoo.fetchChart(anyString(), anyString())).thenReturn(daily(30, i -> 100 + i % 3));
        when(oecd.fetch(any())).thenReturn(Map.of(
                "G20", monthly(13, i -> 100), "CHN", monthly(13, i -> 100)));
    }

    private void everySourceFails() {
        when(fred.fetchSeries(anyString(), any())).thenReturn(List.of());
        when(yahoo.fetchChart(anyString(), anyString())).thenReturn(List.of());
        when(oecd.fetch(any())).thenReturn(Map.of());
    }

    private static SimulatorFactor oil(MarketOverviewResponse overview) {
        return overview.simulator().drivers().stream()
                .filter(d -> d.id().equals("OIL_SUPPLY")).findFirst().orElseThrow();
    }

    private static List<IndicatorPoint> daily(int count, IntToDoubleFunction value) {
        List<IndicatorPoint> points = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            points.add(new IndicatorPoint(LocalDate.of(2026, 11, 24).plusDays(i).toString(), value.applyAsDouble(i)));
        }
        return points;
    }

    private void fredValue(String id, double value) {
        when(fred.fetchSeries(eq(id), any())).thenReturn(List.of(
                new IndicatorPoint("2026-12-21", value), new IndicatorPoint("2026-12-22", value)));
    }

    private List<String> dates(String key, String range) {
        return service.getHistory(key, range).points().stream().map(IndicatorPoint::date).toList();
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
