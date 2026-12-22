package com.finwords.macro.service;

import com.finwords.macro.client.CnnFearGreedClient;
import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.model.HistoryResponse;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.IndicatorSnapshot;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.model.RegimeAssessment;
import com.finwords.macro.model.SimulatorPayload;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MacroDataService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter ISO_KST = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final long MANUAL_REFRESH_COOLDOWN_MS = 60_000L;

    private static final Map<String, Double> THEME_ETF_DEFAULTS = new LinkedHashMap<>();

    static {
        // GICS 11
        THEME_ETF_DEFAULTS.put("XLK", 232.0);
        THEME_ETF_DEFAULTS.put("XLF", 48.5);
        THEME_ETF_DEFAULTS.put("XLV", 145.0);
        THEME_ETF_DEFAULTS.put("XLY", 214.0);
        THEME_ETF_DEFAULTS.put("XLP", 81.2);
        THEME_ETF_DEFAULTS.put("XLE", 91.4);
        THEME_ETF_DEFAULTS.put("XLI", 136.0);
        THEME_ETF_DEFAULTS.put("XLB", 92.8);
        THEME_ETF_DEFAULTS.put("XLU", 78.5);
        THEME_ETF_DEFAULTS.put("XLRE", 42.1);
        THEME_ETF_DEFAULTS.put("XLC", 96.4);
        // Core Themes 14
        THEME_ETF_DEFAULTS.put("SOXX", 224.0);
        THEME_ETF_DEFAULTS.put("AIQ", 39.2);
        THEME_ETF_DEFAULTS.put("BOTZ", 32.8);
        THEME_ETF_DEFAULTS.put("BOAT", 29.5);
        THEME_ETF_DEFAULTS.put("466920.KS", 16800.0);
        THEME_ETF_DEFAULTS.put("KIE", 56.2);
        THEME_ETF_DEFAULTS.put("ITA", 152.0);
        THEME_ETF_DEFAULTS.put("XBI", 94.5);
        THEME_ETF_DEFAULTS.put("LIT", 41.2);
        THEME_ETF_DEFAULTS.put("GRID", 124.0);
        THEME_ETF_DEFAULTS.put("URA", 30.8);
        THEME_ETF_DEFAULTS.put("JETS", 23.4);
        THEME_ETF_DEFAULTS.put("GLD", 248.0);
        THEME_ETF_DEFAULTS.put("TLT", 92.4);
    }

    private final FredClient fredClient;
    private final YahooFinanceClient yahooClient;
    private final CnnFearGreedClient cnnClient;
    private final MacroRegimeService regimeService;
    private final MacroSimulatorService simulatorService;

    private final Map<String, List<IndicatorPoint>> historyCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> liveFlag = new ConcurrentHashMap<>();
    private volatile MarketOverviewResponse latestOverview;
    private volatile long lastRefreshEpochMs = 0L;

    public MacroDataService(
            FredClient fredClient,
            YahooFinanceClient yahooClient,
            CnnFearGreedClient cnnClient,
            MacroRegimeService regimeService,
            MacroSimulatorService simulatorService
    ) {
        this.fredClient = fredClient;
        this.yahooClient = yahooClient;
        this.cnnClient = cnnClient;
        this.regimeService = regimeService;
        this.simulatorService = simulatorService;
    }

    @PostConstruct
    public void init() {
        refreshAll(true);
    }

    @Scheduled(cron = "${macro.refresh-cron:0 */30 * * * *}", zone = "Asia/Seoul")
    public void scheduledRefresh() {
        refreshAll(true);
    }

    public MarketOverviewResponse refreshAll() {
        return refreshAll(false);
    }

    public synchronized MarketOverviewResponse refreshAll(boolean force) {
        long nowMs = Instant.now().toEpochMilli();
        if (!force && latestOverview != null && (nowMs - lastRefreshEpochMs) < MANUAL_REFRESH_COOLDOWN_MS) {
            return latestOverview;
        }

        LocalDate oneYearAgo = LocalDate.now(KST).minusYears(1);
        String now = OffsetDateTime.now(KST).format(ISO_KST);

        // FRED series
        double dgs10 = loadFred("DGS10", oneYearAgo, 4.38, 0.04, 1.0);
        double dgs2 = loadFred("DGS2", oneYearAgo, 4.12, 0.03, 1.0);
        double dfii10 = loadFred("DFII10", oneYearAgo, 2.04, 0.03, 1.0);
        double t10y2y = loadFred("T10Y2Y", oneYearAgo, 0.26, 0.04, 1.0);
        double t10yie = loadFred("T10YIE", oneYearAgo, 2.34, 0.03, 1.0);
        double hySpread = loadFred("BAMLH0A0HYM2", oneYearAgo, 3.12, 0.06, 1.0);
        double nfci = loadFred("NFCI", oneYearAgo, -0.48, 0.02, 1.0);
        double icsa = loadFred("ICSA", oneYearAgo, 218000, 3500, 1.0);
        double eputrade = loadFred("EPUTRADE", oneYearAgo, 284.0, 18.0, 1.0);
        double cpiYoY = loadFredYoY("CPIAUCSL", oneYearAgo.minusYears(1), 2.7);
        double pceYoY = loadFredYoY("PCEPILFE", oneYearAgo.minusYears(1), 2.6);

        // Yahoo Finance core indices & FX/Commodities
        double sp500 = loadYahoo("^GSPC", "1y", 5980.0, 38.0);
        double nasdaq = loadYahoo("^IXIC", "1y", 19240.0, 140.0);
        double kospi = loadYahoo("^KS11", "1y", 2540.0, 22.0);
        double sox = loadYahoo("^SOX", "1y", 5120.0, 65.0);
        double vix = loadYahoo("^VIX", "1y", 19.4, 1.1);
        double dxy = loadYahoo("DX-Y.NYB", "1y", 106.4, 0.45);
        double usdKrw = loadYahoo("KRW=X", "1y", 1412.0, 6.0);
        double usdJpy = loadYahoo("JPY=X", "1y", 154.2, 0.8);
        double usdCny = loadYahoo("CNY=X", "1y", 7.24, 0.02);
        double wti = loadYahoo("CL=F", "1y", 71.8, 1.2);
        double copper = loadYahoo("HG=F", "1y", 4.18, 0.06);
        double gold = loadYahoo("GC=F", "1y", 2685.0, 20.0);
        double rsp = loadYahoo("RSP", "1y", 178.4, 1.1);
        double spy = loadYahoo("SPY", "1y", 596.0, 3.6);

        // Yahoo Finance GICS 11 + Core Themes 14 ETFs (3mo is lightweight and covers 1D + MA20)
        for (Map.Entry<String, Double> entry : THEME_ETF_DEFAULTS.entrySet()) {
            double base = entry.getValue();
            loadYahoo(entry.getKey(), "3mo", base, Math.max(0.25, base * 0.012));
        }

        double rspSpy = spy > 0 ? rsp / spy : 0.299;
        double copperGold = gold > 0 ? (copper * 1000.0) / gold : 1.56;

        // CNN Fear & Greed (직전 종가 대비 1D)
        Optional<CnnFearGreedClient.FearGreedSnapshot> fgOpt = cnnClient.fetchCurrent();
        boolean fgLive = fgOpt.isPresent();
        double fgScore = fgOpt.map(CnnFearGreedClient.FearGreedSnapshot::score).orElse(42.0);
        double fgDelta = fgOpt.map(s -> s.score() - s.previousClose()).orElse(-2.0);
        String fgRating = fgOpt.map(CnnFearGreedClient.FearGreedSnapshot::rating).orElse("fear");

        long liveCount = liveFlag.values().stream().filter(Boolean::booleanValue).count() + (fgLive ? 1 : 0);
        long totalCount = liveFlag.size() + 1L;
        String dataSource = liveCount == 0 ? "DEMO" : (liveCount == totalCount ? "LIVE" : "PARTIAL");

        RegimeAssessment regime = regimeService.assess(dfii10, hySpread, nfci, eputrade, vix, fgScore, t10y2y);

        List<IndicatorSnapshot> core = List.of(
                snapshot("DGS10", "미 10년물 금리", "금리", "FRED", dgs10, "%", "%.2f%%",
                        prevDelta("DGS10", 0.04), "bp", 100.0, "1D",
                        dgs10 >= 4.5 ? "WARNING" : "NEUTRAL", dgs10 >= 4.5 ? "높음" : "관찰",
                        "주식 밸류에이션 할인율의 핵심 기준", now),
                snapshot("DFII10", "실질금리 (TIPS)", "금리", "FRED", dfii10, "%", "%.2f%%",
                        prevDelta("DFII10", 0.03), "bp", 100.0, "1D",
                        dfii10 >= 2.0 ? "WARNING" : "POSITIVE", dfii10 >= 2.0 ? "부담" : "우호",
                        "성장주·기술주에 가장 민감한 실질 할인율", now),
                snapshot("T10Y2Y", "장단기 금리차 (10Y-2Y)", "금리", "FRED", t10y2y, "%p", "%+.2f%%p",
                        prevDelta("T10Y2Y", 0.02), "bp", 100.0, "1D",
                        t10y2y < 0 ? "WARNING" : "POSITIVE", t10y2y < 0 ? "역전" : "정상화",
                        "경기 침체 우려와 정책 전환 신호", now),
                new IndicatorSnapshot(
                        "CNN_FG", "CNN Fear & Greed", "심리", "CNN",
                        fgScore, String.format(Locale.US, "%.0f", fgScore),
                        fgDelta, String.format(Locale.US, "%+.0fpt (1D)", fgDelta), "pt",
                        fgScore < 30 ? "RISK" : (fgScore < 48 ? "WARNING" : (fgScore > 75 ? "WARNING" : "POSITIVE")),
                        translateFg(fgRating),
                        (int) Math.round(Math.max(0, Math.min(100, fgScore))),
                        "시장 참여자의 공포·탐욕 종합 심리 지수",
                        now, !fgLive,
                        simulatorService.helpFor("CNN_FG"),
                        fgOpt.map(s -> s.asOfDate().toString()).orElse(null)
                )
        );

        List<IndicatorSnapshot> riskSignals = List.of(
                snapshot("BAMLH0A0HYM2", "하이일드 스프레드", "신용", "FRED", hySpread, "%", "%.2f%%",
                        prevDelta("BAMLH0A0HYM2", -0.02), "bp", 100.0, "1D",
                        hySpread >= 4.5 ? "RISK" : (hySpread >= 3.8 ? "WARNING" : "POSITIVE"),
                        hySpread >= 4.5 ? "경색" : (hySpread >= 3.8 ? "확대" : "안정"),
                        "단순 조정 vs 진짜 신용 위기 판별 지표", now),
                snapshot("NFCI", "금융여건지수 (NFCI)", "유동성", "FRED", nfci, "", "%+.2f",
                        prevDelta("NFCI", -0.02), "pt", 1.0, "주간",
                        nfci > 0 ? "RISK" : "POSITIVE", nfci > 0 ? "긴축" : "완화",
                        "주간 발표 · 0 미만이면 완화, 이상이면 긴축", now),
                snapshot("EPUTRADE", "무역정책 불확실성", "관세", "FRED", eputrade, "", "%.0f",
                        prevPct("EPUTRADE", 12.0), "%", 1.0, "월간",
                        eputrade >= 250 ? "WARNING" : "NEUTRAL", eputrade >= 250 ? "경계" : "보통",
                        "월간 발표 · 관세·무역분쟁 불확실성 지수", now),
                snapshot("^VIX", "VIX 변동성 지수", "변동성", "Yahoo", vix, "", "%.1f",
                        prevPct("^VIX", 2.8), "%", 1.0, "1D",
                        vix >= 25 ? "RISK" : (vix >= 18 ? "WARNING" : "POSITIVE"),
                        vix >= 25 ? "공포" : (vix >= 18 ? "주의" : "안정"),
                        "S&P 500 옵션 가격 기반 30일 예상 변동성", now),
                snapshot("ICSA", "주간 신규 실업수당", "고용", "FRED", icsa / 1000.0, "K", "%.0fK",
                        prevDelta("ICSA", 3000.0) / 1000.0, "K", 1.0, "주간",
                        icsa >= 260000 ? "WARNING" : "POSITIVE", icsa >= 260000 ? "둔화" : "견조",
                        "주간 발표 · 경기 전환 선행지표", now),
                new IndicatorSnapshot(
                        "CPIAUCSL", "소비자물가 (CPI YoY)", "물가", "FRED",
                        cpiYoY, String.format(Locale.US, "%.1f%%", cpiYoY),
                        0.0, "전년 대비 (월간)", "%",
                        cpiYoY >= 3.2 ? "WARNING" : "NEUTRAL", cpiYoY >= 3.2 ? "높음" : "안정권",
                        percentile("CPIAUCSL", cpiYoY),
                        "소비자 물가 상승률 (근원 PCE " + String.format(Locale.US, "%.1f%%", pceYoY) + ")",
                        now, !liveFlag.getOrDefault("CPIAUCSL", false),
                        simulatorService.helpFor("CPIAUCSL"),
                        asOfDate("CPIAUCSL")
                )
        );

        List<IndicatorSnapshot> globalIndices = List.of(
                snapshot("^GSPC", "S&P 500", "미국", "Yahoo", sp500, "", "%,.0f",
                        prevPct("^GSPC", 0.5), "%", 1.0, "1D",
                        prevPct("^GSPC", 0.5) >= 0 ? "POSITIVE" : "WARNING", "추세",
                        "미국 대형주 대표 지수", now),
                snapshot("^IXIC", "나스닥 종합", "미국", "Yahoo", nasdaq, "", "%,.0f",
                        prevPct("^IXIC", 0.8), "%", 1.0, "1D",
                        prevPct("^IXIC", 0.8) >= 0 ? "POSITIVE" : "WARNING", "성장주",
                        "기술·성장주 심리 반영", now),
                snapshot("^KS11", "코스피", "한국", "Yahoo", kospi, "", "%,.0f",
                        prevPct("^KS11", -0.4), "%", 1.0, "1D",
                        prevPct("^KS11", -0.4) >= 0 ? "POSITIVE" : "NEUTRAL", "수출·환율",
                        "한국 대표 지수 (달러·반도체 민감)", now),
                snapshot("^SOX", "필라델피아 반도체", "반도체", "Yahoo", sox, "", "%,.0f",
                        prevPct("^SOX", 0.9), "%", 1.0, "1D",
                        prevPct("^SOX", 0.9) >= 0 ? "POSITIVE" : "WARNING", "경기민감",
                        "글로벌 AI·제조업 수출 선행 지표", now)
        );

        double rspSpyDelta = prevPct("RSP", 0.2) - prevPct("SPY", 0.5);
        double copperGoldDelta = prevPct("HG=F", 0.3) - prevPct("GC=F", 0.1);

        List<IndicatorSnapshot> macroFx = List.of(
                snapshot("DX-Y.NYB", "DXY 달러인덱스", "환율", "Yahoo", dxy, "", "%.1f",
                        prevPct("DX-Y.NYB", 0.2), "%", 1.0, "1D",
                        dxy >= 106 ? "WARNING" : "NEUTRAL", dxy >= 106 ? "강달러" : "중립",
                        "급등 시 신흥국·한국 증시 외국인 이탈 압력", now),
                snapshot("KRW=X", "USD / KRW", "환율", "Yahoo", usdKrw, "원", "%,.0f원",
                        prevPct("KRW=X", 0.3), "%", 1.0, "1D",
                        usdKrw >= 1400 ? "WARNING" : "NEUTRAL", usdKrw >= 1400 ? "고환율" : "보통",
                        "원·달러 환율 및 외국인 수급 압력", now),
                snapshot("JPY=X", "USD / JPY", "환율", "Yahoo", usdJpy, "엔", "%.1f",
                        prevPct("JPY=X", -0.2), "%", 1.0, "1D",
                        "NEUTRAL", "캐리 관찰",
                        "급격한 엔화 강세 시 엔 캐리 청산 변동성 주의", now),
                snapshot("CNY=X", "USD / CNY", "환율", "Yahoo", usdCny, "위안", "%.2f",
                        prevPct("CNY=X", 0.1), "%", 1.0, "1D",
                        usdCny >= 7.25 ? "WARNING" : "NEUTRAL", "관세 민감",
                        "미·중 관세 갈등의 실시간 환율 프록시", now),
                snapshot("CL=F", "WTI 유가", "원자재", "Yahoo", wti, "$", "$%.1f",
                        prevPct("CL=F", 0.4), "%", 1.0, "1D",
                        wti >= 85 ? "WARNING" : "NEUTRAL", "물가 선행",
                        "지정학 리스크와 인플레이션 재자극 여부", now),
                new IndicatorSnapshot(
                        "RSP_SPY", "시장 폭 (RSP / SPY)", "내부체력", "Yahoo",
                        rspSpy, String.format(Locale.US, "%.3f", rspSpy),
                        rspSpyDelta,
                        String.format(Locale.US, "%+.2f%%p (1D)", rspSpyDelta),
                        "ratio",
                        rspSpy < 0.295 ? "NEUTRAL" : "POSITIVE",
                        "대형주 대비",
                        percentile("RSP", rsp),
                        "하락 시 소수 빅테크 쏠림, 상승 시 건강한 확산",
                        now, !liveFlag.getOrDefault("RSP", false),
                        simulatorService.helpFor("RSP_SPY"),
                        asOfDate("RSP_SPY")
                ),
                new IndicatorSnapshot(
                        "COPPER_GOLD", "구리 / 금 비율", "원자재", "Yahoo",
                        copperGold, String.format(Locale.US, "%.2f", copperGold),
                        copperGoldDelta,
                        String.format(Locale.US, "%+.2f%%p (1D)", copperGoldDelta),
                        "ratio",
                        "NEUTRAL",
                        "경기 vs 안전",
                        percentile("HG=F", copper),
                        "상승 시 경기 확장 기대, 하락 시 안전자산 선호",
                        now, !liveFlag.getOrDefault("HG=F", false),
                        simulatorService.helpFor("COPPER_GOLD"),
                        asOfDate("COPPER_GOLD")
                )
        );

        // 시뮬레이터용 라이브 60일 Z-score(-100 ~ +100) 및 상대 레벨 계산
        int dgs2Shock = zScoreShock("DGS2", 12);
        int wtiShock = zScoreShock("CL=F", 18);
        int tariffShock = clampInt((int) Math.round(zScoreShock("EPUTRADE", 25) * 0.6 + zScoreShock("CNY=X", 10) * 0.4));
        int laborShock = zScoreShock("ICSA", 5);
        int fearShock = zScoreShock("^VIX", 15);

        MacroSimulatorService.LiveMacroInputs simInputs = new MacroSimulatorService.LiveMacroInputs(
                dgs2, String.format(Locale.US, "%+.0fbp (1D)", prevDelta("DGS2", 0.02) * 100.0), dgs2Shock,
                wti, String.format(Locale.US, "%+.2f%% (1D)", prevPct("CL=F", 0.4)), wtiShock,
                eputrade, String.format(Locale.US, "%+.1f%% (월간)", prevPct("EPUTRADE", 12.0)), tariffShock,
                icsa / 1000.0, String.format(Locale.US, "%+.0fK (주간)", prevDelta("ICSA", 3000.0) / 1000.0), laborShock,
                vix, String.format(Locale.US, "%+.2f%% (1D)", prevPct("^VIX", 2.8)), fearShock,
                // Reactions live levels (-100 ~ +100 centered around 1Y percentile)
                nfci, String.format(Locale.US, "%+.2f (주간)", prevDelta("NFCI", -0.02)), -(percentile("NFCI", nfci) * 2 - 100),
                dfii10, String.format(Locale.US, "%+.0fbp (1D)", prevDelta("DFII10", 0.03) * 100.0), percentile("DFII10", dfii10) * 2 - 100,
                t10yie, String.format(Locale.US, "%+.0fbp (1D)", prevDelta("T10YIE", 0.02) * 100.0), percentile("T10YIE", t10yie) * 2 - 100,
                dxy, String.format(Locale.US, "%+.2f%% (1D)", prevPct("DX-Y.NYB", 0.2)), percentile("DX-Y.NYB", dxy) * 2 - 100,
                hySpread, String.format(Locale.US, "%+.0fbp (1D)", prevDelta("BAMLH0A0HYM2", -0.02) * 100.0), percentile("BAMLH0A0HYM2", hySpread) * 2 - 100,
                copperGold, String.format(Locale.US, "%+.2f%%p (1D)", copperGoldDelta), percentile("HG=F", copper) * 2 - 100
        );

        SimulatorPayload simulator = simulatorService.buildPayload(simInputs, this::etfMetric, this::asOfDate);

        MarketOverviewResponse response = new MarketOverviewResponse(
                now, dataSource, regime, core, riskSignals, globalIndices, macroFx, simulator
        );
        this.latestOverview = response;
        this.lastRefreshEpochMs = nowMs;
        return response;
    }

    public MarketOverviewResponse getOverview() {
        MarketOverviewResponse current = latestOverview;
        if (current == null) {
            return refreshAll(true);
        }
        return current;
    }

    public HistoryResponse getHistory(String key, String range) {
        String normalizedRange = range == null ? "1Y" : range.toUpperCase(Locale.US);
        List<IndicatorPoint> all = historyCache.getOrDefault(key, List.of());
        int limit = switch (normalizedRange) {
            case "1M" -> 22;
            case "3M" -> 66;
            case "6M" -> 130;
            default -> all.size();
        };
        List<IndicatorPoint> sliced = all.size() > limit
                ? all.subList(all.size() - limit, all.size())
                : all;

        return new HistoryResponse(
                key,
                labelFor(key),
                unitFor(key),
                normalizedRange,
                !liveFlag.getOrDefault(key, false),
                sliced
        );
    }

    private MacroSimulatorService.EtfMetric etfMetric(String ticker) {
        List<IndicatorPoint> pts = historyCache.get(ticker);
        double fallbackPrice = THEME_ETF_DEFAULTS.getOrDefault(ticker, 100.0);
        if (pts == null || pts.isEmpty()) {
            return new MacroSimulatorService.EtfMetric(fallbackPrice, 0.0, 0.0, true, null);
        }
        double latest = pts.get(pts.size() - 1).value();
        double chg1D = prevPct(ticker, 0.0);
        double ma20 = movingAverage(pts, 20);
        double ma20Gap = ma20 > 0 ? ((latest - ma20) / ma20) * 100.0 : 0.0;
        return new MacroSimulatorService.EtfMetric(
                latest,
                Math.round(chg1D * 100.0) / 100.0,
                Math.round(ma20Gap * 100.0) / 100.0,
                !liveFlag.getOrDefault(ticker, false),
                asOfDate(ticker)
        );
    }

    private double movingAverage(List<IndicatorPoint> pts, int window) {
        if (pts.isEmpty()) {
            return 0.0;
        }
        int start = Math.max(0, pts.size() - window);
        double sum = 0.0;
        for (int i = start; i < pts.size(); i++) {
            sum += pts.get(i).value();
        }
        return sum / (pts.size() - start);
    }

    /**
     * 최근 60개 관측치의 직전 대비 변화량 표준편차로 오늘 변화량을 표준화해 -100 ~ +100 범위로 변환합니다.
     */
    private int zScoreShock(String key, int fallback) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 10) {
            return fallback;
        }
        int start = Math.max(1, pts.size() - 60);
        List<Double> diffs = new ArrayList<>();
        for (int i = start; i < pts.size(); i++) {
            diffs.add(pts.get(i).value() - pts.get(i - 1).value());
        }
        double mean = diffs.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double variance = diffs.stream()
                .mapToDouble(v -> (v - mean) * (v - mean))
                .average()
                .orElse(0.0);
        double std = Math.sqrt(variance);
        if (std < 1e-9) {
            return 0;
        }
        double latestDiff = diffs.get(diffs.size() - 1);
        double z = Math.max(-2.0, Math.min(2.0, (latestDiff - mean) / std));
        return clampInt((int) Math.round(z * 50.0));
    }

    private int clampInt(int v) {
        return Math.max(-100, Math.min(100, v));
    }

    private double loadFred(String seriesId, LocalDate start, double demoBase, double demoVol, double scale) {
        List<IndicatorPoint> points = fredClient.fetchSeries(seriesId, start);
        if (!points.isEmpty()) {
            historyCache.put(seriesId, points);
            liveFlag.put(seriesId, true);
            return points.get(points.size() - 1).value() * scale;
        }
        List<IndicatorPoint> demo = buildDemoSeries(seriesId, demoBase, demoVol, 240);
        historyCache.put(seriesId, demo);
        liveFlag.put(seriesId, false);
        return demo.get(demo.size() - 1).value() * scale;
    }

    private double loadFredYoY(String seriesId, LocalDate start, double demoYoY) {
        List<IndicatorPoint> points = fredClient.fetchSeries(seriesId, start);
        if (points.size() >= 13) {
            historyCache.put(seriesId, points);
            liveFlag.put(seriesId, true);
            double latest = points.get(points.size() - 1).value();
            double prevYear = points.get(points.size() - 13).value();
            return prevYear > 0 ? ((latest - prevYear) / prevYear) * 100.0 : demoYoY;
        }
        historyCache.put(seriesId, buildDemoSeries(seriesId, 315.0, 0.8, 24));
        liveFlag.put(seriesId, false);
        return demoYoY;
    }

    private double loadYahoo(String symbol, String range, double demoBase, double demoVol) {
        List<IndicatorPoint> points = yahooClient.fetchChart(symbol, range);
        if (!points.isEmpty()) {
            historyCache.put(symbol, points);
            liveFlag.put(symbol, true);
            return points.get(points.size() - 1).value();
        }
        List<IndicatorPoint> demo = buildDemoSeries(symbol, demoBase, demoVol, 120);
        historyCache.put(symbol, demo);
        liveFlag.put(symbol, false);
        return demo.get(demo.size() - 1).value();
    }

    private IndicatorSnapshot snapshot(
            String key,
            String label,
            String category,
            String source,
            double value,
            String unit,
            String format,
            double change,
            String changeUnit,
            double changeScale,
            String periodLabel,
            String signal,
            String signalText,
            String description,
            String updatedAt
    ) {
        String formatted = String.format(Locale.US, format, value);
        String changeLabel = "bp".equals(changeUnit)
                ? String.format(Locale.US, "%+.0fbp (%s)", change * changeScale, periodLabel)
                : ("K".equals(changeUnit)
                        ? String.format(Locale.US, "%+.0fK (%s)", change * changeScale, periodLabel)
                        : ("pt".equals(changeUnit)
                                ? String.format(Locale.US, "%+.2f (%s)", change * changeScale, periodLabel)
                                : String.format(Locale.US, "%+.2f%% (%s)", change, periodLabel)));

        return new IndicatorSnapshot(
                key, label, category, source,
                value, formatted, change, changeLabel, unit,
                signal, signalText, percentile(key, value),
                description, updatedAt, !liveFlag.getOrDefault(key, false),
                simulatorService.helpFor(key),
                asOfDate(key)
        );
    }

    /**
     * 해당 시리즈의 마지막 관측일. 샘플 데이터는 날짜가 임의 생성되므로 null을 반환합니다.
     * 두 시리즈로 계산하는 비율 지표는 더 오래된 쪽을 기준일로 삼습니다.
     */
    private String asOfDate(String key) {
        return switch (key) {
            case "RSP_SPY" -> olderAsOfDate("RSP", "SPY");
            case "COPPER_GOLD" -> olderAsOfDate("HG=F", "GC=F");
            default -> {
                List<IndicatorPoint> pts = historyCache.get(key);
                yield pts == null || pts.isEmpty() || !liveFlag.getOrDefault(key, false)
                        ? null
                        : pts.get(pts.size() - 1).date();
            }
        };
    }

    private String olderAsOfDate(String keyA, String keyB) {
        String a = asOfDate(keyA);
        String b = asOfDate(keyB);
        if (a == null || b == null) {
            return null;
        }
        return a.compareTo(b) <= 0 ? a : b;
    }

    private double prevDelta(String key, double fallback) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 2) {
            return fallback;
        }
        return pts.get(pts.size() - 1).value() - pts.get(pts.size() - 2).value();
    }

    private double prevPct(String key, double fallback) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 2) {
            return fallback;
        }
        double prev = pts.get(pts.size() - 2).value();
        double last = pts.get(pts.size() - 1).value();
        return prev != 0 ? ((last - prev) / prev) * 100.0 : fallback;
    }

    private int percentile(String key, double current) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.isEmpty()) {
            return 50;
        }
        long countBelow = pts.stream().filter(p -> p.value() <= current).count();
        return (int) Math.round((countBelow * 100.0) / pts.size());
    }

    private List<IndicatorPoint> buildDemoSeries(String seedKey, double endValue, double stepVol, int count) {
        int seed = seedKey.hashCode();
        java.util.Random rnd = new java.util.Random(seed);
        List<IndicatorPoint> list = new ArrayList<>(count);
        double[] values = new double[count];
        values[count - 1] = endValue;
        for (int i = count - 2; i >= 0; i--) {
            double delta = (rnd.nextDouble() - 0.48) * stepVol;
            values[i] = values[i + 1] - delta;
        }
        LocalDate today = LocalDate.now(KST);
        for (int i = 0; i < count; i++) {
            LocalDate date = today.minusDays((count - 1L - i));
            list.add(new IndicatorPoint(date.toString(), Math.round(values[i] * 1000.0) / 1000.0));
        }
        return list;
    }

    private String translateFg(String rating) {
        if (rating == null) {
            return "중립";
        }
        return switch (rating.toLowerCase(Locale.US)) {
            case "extreme fear" -> "극단적 공포";
            case "fear" -> "공포";
            case "neutral" -> "중립";
            case "greed" -> "탐욕";
            case "extreme greed" -> "극단적 탐욕";
            default -> rating;
        };
    }

    private String labelFor(String key) {
        return switch (key) {
            case "DGS10" -> "미 10년물 국채금리";
            case "DGS2" -> "미 2년물 국채금리";
            case "DFII10" -> "미 10년물 실질금리 (TIPS)";
            case "T10Y2Y" -> "장단기 금리차 (10Y-2Y)";
            case "T10YIE" -> "미 10년 기대인플레이션";
            case "BAMLH0A0HYM2" -> "하이일드 신용스프레드";
            case "NFCI" -> "시카고연은 금융여건지수 (NFCI)";
            case "EPUTRADE" -> "무역정책 불확실성 (EPUTRADE)";
            case "ICSA" -> "주간 신규 실업수당 청구건수";
            case "^GSPC" -> "S&P 500";
            case "^IXIC" -> "나스닥 종합";
            case "^KS11" -> "코스피";
            case "^SOX" -> "필라델피아 반도체";
            case "^VIX" -> "VIX 변동성 지수";
            case "DX-Y.NYB" -> "DXY 달러인덱스";
            case "KRW=X" -> "USD / KRW";
            default -> key;
        };
    }

    private String unitFor(String key) {
        return switch (key) {
            case "DGS10", "DGS2", "DFII10", "T10Y2Y", "T10YIE", "BAMLH0A0HYM2" -> "%";
            case "KRW=X" -> "원";
            case "CL=F", "GC=F" -> "$";
            default -> "";
        };
    }
}
