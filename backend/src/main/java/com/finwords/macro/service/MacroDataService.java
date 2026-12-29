package com.finwords.macro.service;

import com.finwords.macro.client.FetchLimiter;
import com.finwords.macro.client.BlsClient;
import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.NyFedRateClient;
import com.finwords.macro.client.OecdCliClient;
import com.finwords.macro.client.TreasuryYieldClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.model.HistoryResponse;
import com.finwords.macro.model.IndicatorDetail;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.IndicatorSnapshot;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.model.RefreshStatus;
import com.finwords.macro.model.RegimeAssessment;
import com.finwords.macro.model.ShockComponent;
import com.finwords.macro.model.SimulatorPayload;
import com.finwords.macro.service.MacroRegimeService.Factor;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MacroDataService {

    private static final Logger log = LoggerFactory.getLogger(MacroDataService.class);

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter ISO_KST = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final long MANUAL_REFRESH_COOLDOWN_MS = 60_000L;

    /** 월 1회 갱신되는 OECD 자료는 호출 제한(시간당 60회)을 피하려고 하루 몇 번만 다시 받습니다. */
    private static final long OECD_REFETCH_MS = 6 * 60 * 60_000L;

    private static final int FETCH_THREADS = FetchLimiter.MAX_CONCURRENT;

    static final String NOT_COLLECTED = "미수집";
    static final String CONTRACT_ROLLED = "월물 교체";

    private static final List<String> FRED_SERIES = List.of("BAMLH0A0HYM2", "NFCI", "ICSA");

    /** 발표 기관에서 먼저 받고, 받지 못한 것만 FRED에서 받는 지표 -> 기관 이름 */
    private static final Map<String, String> OFFICIAL_SOURCES = Map.of(
            "DGS10", "미국 재무부", "DGS2", "미국 재무부", "DFII10", "미국 재무부",
            "T10Y2Y", "미국 재무부", "T10YIE", "미국 재무부",
            "DFEDTARU", "뉴욕 연은",
            "CPIAUCSL", "미국 노동통계국", "UNRATE", "미국 노동통계국", "PAYEMS", "미국 노동통계국");

    /** 위 지표 중 전년비·3개월 평균을 계산하느라 더 길게 받는 월간 지표 */
    private static final Set<String> DERIVED_SERIES = Set.of("CPIAUCSL", "UNRATE", "PAYEMS");

    private static final List<String> FUTURES = List.of("BZ=F", "GC=F", "HG=F");

    private static final List<String> YAHOO_SYMBOLS = List.of(
            "^GSPC", "^IXIC", "^KS11", "^SOX", "^VIX", "^MOVE", "DX-Y.NYB", "KRW=X", "JPY=X", "CNY=X", "RSP", "SPY");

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
    private final OecdCliClient oecdClient;
    private final TreasuryYieldClient treasuryClient;
    private final NyFedRateClient nyFedClient;
    private final BlsClient blsClient;
    private final MacroRegimeService regimeService;
    private final MacroSimulatorService simulatorService;

    private final Map<String, List<IndicatorPoint>> historyCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> liveFlag = new ConcurrentHashMap<>();
    private final Map<String, Boolean> cachedFlag = new ConcurrentHashMap<>();
    private final Map<String, String> lastFetchedAt = new ConcurrentHashMap<>();
    /** 지금 보관 중인 값을 실제로 받아 온 곳. 원 기관 대신 FRED에서 받았으면 FRED입니다. */
    private final Map<String, String> sourceOf = new ConcurrentHashMap<>();
    /** 마지막 1일 변화가 월물 교체 갭인 선물(과 그 비율) -> 교체가 확인된 거래일 */
    private final Map<String, String> rolledOver = new ConcurrentHashMap<>();
    /** 이번 갱신에서 실제로 시도한 시리즈의 결과. 파생 비율과 호출을 건너뛴 OECD는 넣지 않습니다. */
    private final Map<String, FetchResult> cycle = new ConcurrentHashMap<>();
    private volatile String lastSuccessAt;
    private volatile MarketOverviewResponse latestOverview;
    private volatile long lastRefreshEpochMs = 0L;
    private volatile long lastOecdFetchEpochMs = 0L;
    private volatile MacroThresholds.TradeBands tradeBands = MacroThresholds.TradeBands.FALLBACK;

    private enum FetchResult { SUCCEEDED, CACHED, MISSING }

    /** 한 번의 갱신에서 외부로부터 받은 원자료 */
    private record Fetched(
            Map<String, List<IndicatorPoint>> series,
            Map<String, YahooFinanceClient.Rollover> rollovers,
            Set<String> official) {}

    public MacroDataService(
            FredClient fredClient,
            YahooFinanceClient yahooClient,
            OecdCliClient oecdClient,
            TreasuryYieldClient treasuryClient,
            NyFedRateClient nyFedClient,
            BlsClient blsClient,
            MacroRegimeService regimeService,
            MacroSimulatorService simulatorService
    ) {
        this.fredClient = fredClient;
        this.yahooClient = yahooClient;
        this.oecdClient = oecdClient;
        this.treasuryClient = treasuryClient;
        this.nyFedClient = nyFedClient;
        this.blsClient = blsClient;
        this.regimeService = regimeService;
        this.simulatorService = simulatorService;
    }

    @PostConstruct
    public void init() {
        refreshAll(true);
    }

    /**
     * KST 기준 실제 마감·발표 시간대만 감시합니다 (기본: 화~토 06:30/07:30 미장 마감,
     * 09:30 FRED 일간 반영, 평일 16:30 한국장 마감, 22:30 미국 거시지표 발표 직후).
     */
    @Scheduled(cron = "${macro.refresh-cron:0 30 6,7,9,16,22 * * MON-SAT}", zone = "Asia/Seoul")
    public void scheduledRefresh() {
        refreshAll(true);
    }

    public MarketOverviewResponse refreshAll() {
        return refreshAll(false);
    }

    public synchronized MarketOverviewResponse refreshAll(boolean force) {
        long nowMs = Instant.now().toEpochMilli();
        if (!force && latestOverview != null && (nowMs - lastRefreshEpochMs) < MANUAL_REFRESH_COOLDOWN_MS) {
            return latestOverview.withRefreshSkipped();
        }

        LocalDate oneYearAgo = LocalDate.now(KST).minusYears(1);
        String now = OffsetDateTime.now(KST).format(ISO_KST);

        LocalDate derivedStart = oneYearAgo.minusMonths(15);
        Fetched fetched = fetchAll(oneYearAgo, derivedStart);
        cycle.clear();
        OFFICIAL_SOURCES.forEach((key, agency) -> {
            if (fetched.official().contains(key)) {
                sourceOf.put(key, agency);
            } else if (!fetched.series().get(key).isEmpty()) {
                sourceOf.put(key, "FRED");
            }
        });

        // 발표 기관(재무부·뉴욕 연은·노동통계국)과 FRED 통계
        double dgs10 = loadStat("DGS10", fetched, 4.38, 0.04, now);
        double dgs2 = loadStat("DGS2", fetched, 4.12, 0.03, now);
        double fedUpper = loadStat("DFEDTARU", fetched, 4.25, 0.0, now);
        double dfii10 = loadStat("DFII10", fetched, 2.04, 0.03, now);
        double t10y2y = loadStat("T10Y2Y", fetched, 0.26, 0.04, now);
        double t10yie = loadStat("T10YIE", fetched, 2.34, 0.03, now);
        double hySpread = loadStat("BAMLH0A0HYM2", fetched, 3.12, 0.06, now);
        double nfci = loadStat("NFCI", fetched, -0.48, 0.02, now);
        double icsa = loadStat("ICSA", fetched, 218000, 3500, now);
        double eputrade = loadSeries("EPUTRADE", fetched.series().get("EPUTRADE"),
                points -> {
                    tradeBands = MacroThresholds.TradeBands.from(points);
                    return SeriesMath.lastYear(points);
                },
                monthlyDemo("EPUTRADE", 1300.0, 180.0), now);

        // 전년비·3개월 평균은 비교할 과거 달이 필요해 더 길게 받은 뒤 최근 1년만 남깁니다.
        double cpiYoY = loadSeries("CPIAUCSL", fetched.series().get("CPIAUCSL"),
                points -> SeriesMath.lastYear(SeriesMath.yearOverYear(points)),
                monthlyDemo("CPIAUCSL", 2.7, 0.2), now);
        double pceYoY = loadSeries("PCEPILFE", fetched.series().get("PCEPILFE"),
                points -> SeriesMath.lastYear(SeriesMath.yearOverYear(points)),
                monthlyDemo("PCEPILFE", 2.6, 0.15), now);
        double unrate = loadSeries("UNRATE", fetched.series().get("UNRATE"),
                SeriesMath::lastYear, monthlyDemo("UNRATE", 4.2, 0.15), now);
        double payroll3m = loadSeries("PAYEMS", fetched.series().get("PAYEMS"),
                points -> SeriesMath.lastYear(SeriesMath.averageMonthlyChange(points, 3)),
                monthlyDemo("PAYEMS", 110.0, 40.0), now);

        loadOecdCli(derivedStart, nowMs, now);
        double cliG20 = latest("OECD_CLI_G20");

        // Yahoo Finance core indices & FX/Commodities
        double sp500 = loadYahoo("^GSPC", fetched, 5980.0, 38.0, now);
        double nasdaq = loadYahoo("^IXIC", fetched, 19240.0, 140.0, now);
        double kospi = loadYahoo("^KS11", fetched, 2540.0, 22.0, now);
        double sox = loadYahoo("^SOX", fetched, 5120.0, 65.0, now);
        double vix = loadYahoo("^VIX", fetched, 19.4, 1.1, now);
        double move = loadYahoo("^MOVE", fetched, 85.0, 3.0, now);
        double dxy = loadYahoo("DX-Y.NYB", fetched, 106.4, 0.45, now);
        double usdKrw = loadYahoo("KRW=X", fetched, 1412.0, 6.0, now);
        double usdJpy = loadYahoo("JPY=X", fetched, 154.2, 0.8, now);
        double usdCny = loadYahoo("CNY=X", fetched, 7.24, 0.02, now);
        double brent = loadYahoo("BZ=F", fetched, 76.0, 1.2, now);
        loadYahoo("HG=F", fetched, 4.18, 0.06, now);
        double gold = loadYahoo("GC=F", fetched, 2685.0, 20.0, now);
        loadYahoo("RSP", fetched, 178.4, 1.1, now);
        loadYahoo("SPY", fetched, 596.0, 3.6, now);

        // Yahoo Finance GICS 11 + Core Themes 14 ETFs (1Y 차트와 고점 대비를 실제 1년으로 계산)
        for (Map.Entry<String, Double> entry : THEME_ETF_DEFAULTS.entrySet()) {
            double base = entry.getValue();
            loadYahoo(entry.getKey(), fetched, base, Math.max(0.25, base * 0.012), now);
        }

        double rspSpy = loadRatio("RSP_SPY", "RSP", "SPY", 1.0);
        double copperGold = loadRatio("COPPER_GOLD", "HG=F", "GC=F", 1000.0);

        RefreshStatus refresh = refreshStatus(now);
        String dataSource = dataSource(refresh);

        LocalDate today = LocalDate.now(KST);
        double unrateRise = unrate
                - historyCache.get("UNRATE").stream().mapToDouble(IndicatorPoint::value).min().orElse(unrate);
        Map<Factor, Double> regimeInputs = new EnumMap<>(Factor.class);
        regimeInputs.put(Factor.REAL_YIELD, liveOrNull("DFII10", dfii10));
        regimeInputs.put(Factor.CREDIT, liveOrNull("BAMLH0A0HYM2", hySpread));
        regimeInputs.put(Factor.FINANCIAL_CONDITIONS, liveOrNull("NFCI", nfci));
        regimeInputs.put(Factor.VIX, liveOrNull("^VIX", vix));
        regimeInputs.put(Factor.BOND_VOLATILITY, liveOrNull("^MOVE", move));
        regimeInputs.put(Factor.CORE_PCE, liveOrNull("PCEPILFE", pceYoY));
        regimeInputs.put(Factor.CPI, liveOrNull("CPIAUCSL", cpiYoY));
        regimeInputs.put(Factor.DOLLAR, liveOrNull("DX-Y.NYB", dxy));
        regimeInputs.put(Factor.BRENT, liveOrNull("BZ=F", brent));
        regimeInputs.put(Factor.LEADING_INDEX, liveOrNull("OECD_CLI_G20", cliG20));
        regimeInputs.put(Factor.UNEMPLOYMENT_RISE, liveOrNull("UNRATE", unrateRise));
        regimeInputs.put(Factor.PAYROLLS, liveOrNull("PAYEMS", payroll3m));
        regimeInputs.put(Factor.TERM_SPREAD, liveOrNull("T10Y2Y", t10y2y));
        regimeInputs.put(Factor.TRADE, liveOrNull("EPUTRADE", eputrade));
        double tradeWeight = StalenessDecay.weight(StalenessDecay.Cadence.MONTHLY, StalenessDecay.daysSinceRelease(
                asOfDate("EPUTRADE"), StalenessDecay.EPUTRADE_RELEASE_LAG_DAYS, today));
        RegimeAssessment regime = regimeService.assess(
                new MacroRegimeService.Inputs(regimeInputs, tradeBands, tradeWeight));

        MacroThresholds.Signal realYieldSignal = MacroThresholds.realYield(dfii10);
        MacroThresholds.Signal creditSignal = MacroThresholds.hySpread(hySpread);
        MacroThresholds.Signal nfciSignal = MacroThresholds.nfci(nfci);
        MacroThresholds.Signal dollarSignal = MacroThresholds.dollarIndex(dxy);
        MacroThresholds.Signal moveSignal = MacroThresholds.move(move);
        MacroThresholds.Signal policySignal = MacroThresholds.policyExpectation(dgs2 - fedUpper);
        MacroThresholds.Signal vixSignal = MacroThresholds.vix(vix);
        MacroThresholds.Signal tradeSignal = MacroThresholds.tradeUncertainty(eputrade, tradeBands);
        MacroThresholds.Signal brentSignal = MacroThresholds.brent(brent);
        MacroThresholds.Signal pceSignal = MacroThresholds.corePce(pceYoY);
        MacroThresholds.Signal laborSignal = MacroThresholds.employment(
                unrateRise, payroll3m);
        MacroThresholds.Signal cliSignal = MacroThresholds.leadingIndicator(cliG20, prevDelta("OECD_CLI_G20", 0.0));

        List<IndicatorSnapshot> core = List.of(
                snapshot("DFII10", "미 10년 실질금리", "금리", source("DFII10"), dfii10, "%", "%.2f%%",
                        prevDelta("DFII10", 0.03), "bp", 100.0, "1D",
                        realYieldSignal.level(), realYieldSignal.text(),
                        "세계 자산 가격의 할인율 · 성장주에 가장 민감", now),
                snapshot("DX-Y.NYB", "달러인덱스 (DXY)", "환율", "Yahoo", dxy, "", "%.1f",
                        prevPct("DX-Y.NYB", 0.2), "%", 1.0, "1D",
                        dollarSignal.level(), dollarSignal.text(),
                        "급등 시 신흥국·한국 증시 외국인 이탈 압력", now),
                snapshot("BAMLH0A0HYM2", "하이일드 스프레드", "신용", "FRED", hySpread, "%", "%.2f%%",
                        prevDelta("BAMLH0A0HYM2", -0.02), "bp", 100.0, "1D",
                        creditSignal.level(), creditSignal.text(),
                        "단순 조정 vs 진짜 신용 위기 판별 지표", now),
                snapshot("BZ=F", "브렌트유", "원자재", "Yahoo", brent, "$", "$%.1f",
                        prevPct("BZ=F", 0.4), "%", 1.0, "1D",
                        brentSignal.level(), brentSignal.text(),
                        "세계 에너지 비용과 공급 차질을 함께 반영", now),
                snapshot("PCEPILFE", "근원 PCE 물가 (전년비)", "물가", "FRED", pceYoY, "%", "%.1f%%",
                        prevDelta("PCEPILFE", 0.0), "%p", 1.0, "월간",
                        pceSignal.level(), pceSignal.text(),
                        "연준이 가장 중시하는 물가 · 목표는 2%", now),
                withDetail(snapshot("UNRATE", "미국 고용 (실업률)", "고용", source("UNRATE"), unrate, "%", "%.1f%%",
                        prevDelta("UNRATE", 0.0), "%p", 1.0, "월간",
                        laborSignal.level(), laborSignal.text(),
                        "실업률과 비농업 고용 증감으로 보는 실물 경기", now),
                        "PAYEMS", "비농업 고용 3개월 평균 증감", signed("%+.0fK/월", payroll3m),
                        changeLabel("PAYEMS", "월간", "%+.0fK", prevDelta("PAYEMS", 0.0))),
                withDetail(snapshot("OECD_CLI_G20", "OECD 경기선행지수 (G20)", "성장", "OECD", cliG20, "", "%.2f",
                        prevDelta("OECD_CLI_G20", 0.0), "pt", 1.0, "월간",
                        cliSignal.level(), cliSignal.text(),
                        "세계 성장 방향 · 100이 장기 추세 (추세 확인용)", now),
                        "OECD_CLI_CHN", "중국", String.format(Locale.US, "%.2f", latest("OECD_CLI_CHN")),
                        changeLabel("OECD_CLI_CHN", "월간", "%+.2f", prevDelta("OECD_CLI_CHN", 0.0)))
        );

        List<IndicatorSnapshot> auxiliary = List.of(
                snapshot("DGS10", "미 10년물 금리", "금리", source("DGS10"), dgs10, "%", "%.2f%%",
                        prevDelta("DGS10", 0.04), "bp", 100.0, "1D",
                        dgs10 >= 4.5 ? "WARNING" : "NEUTRAL", dgs10 >= 4.5 ? "주의" : "보통",
                        "주식 밸류에이션 할인율의 핵심 기준", now),
                withDetail(snapshot("DGS2", "미 2년물 금리", "금리", source("DGS2"), dgs2, "%", "%.2f%%",
                        prevDelta("DGS2", 0.02), "bp", 100.0, "1D",
                        policySignal.level(), policySignal.text(),
                        signed("기준금리 상단보다 %+.0fbp", (dgs2 - fedUpper) * 100.0) + " · 1~2년 정책 기대", now),
                        "DFEDTARU", "연준 기준금리 상단", String.format(Locale.US, "%.2f%%", fedUpper),
                        changeLabel("DFEDTARU", "1D", "%+.0fbp", prevDelta("DFEDTARU", 0.0) * 100.0)),
                snapshot("T10Y2Y", "장단기 금리차 (10Y-2Y)", "금리", source("T10Y2Y"), t10y2y, "%p", "%+.2f%%p",
                        prevDelta("T10Y2Y", 0.02), "bp", 100.0, "1D",
                        t10y2y < 0 ? "WARNING" : "POSITIVE", t10y2y < 0 ? "역전" : "안정",
                        "경기 침체 우려와 정책 전환 신호", now),
                snapshot("^VIX", "VIX 변동성 지수", "변동성", "Yahoo", vix, "", "%.1f",
                        prevPct("^VIX", 2.8), "%", 1.0, "1D",
                        vixSignal.level(), vixSignal.text(),
                        "S&P 500 옵션 가격 기반 30일 예상 변동성", now),
                snapshot("^MOVE", "MOVE 채권 변동성", "변동성", "Yahoo", move, "", "%.1f",
                        prevPct("^MOVE", 1.0), "%", 1.0, "1D",
                        moveSignal.level(), moveSignal.text(),
                        "미 국채 옵션 가격 기반 예상 변동성 · 100 이상 주의", now),
                snapshot("NFCI", "금융여건지수 (NFCI)", "유동성", "FRED", nfci, "", "%+.2f",
                        prevDelta("NFCI", -0.02), "pt", 1.0, "주간",
                        nfciSignal.level(), nfciSignal.text(),
                        "주간 발표 · 0 이하 안정(완화) · 0 초과 위험(긴축)", now),
                snapshot("ICSA", "주간 신규 실업수당", "고용", "FRED", icsa / 1000.0, "K", "%.0fK",
                        prevDelta("ICSA", 3000.0) / 1000.0, "K", 1.0, "주간",
                        icsa >= 260000 ? "WARNING" : "POSITIVE", icsa >= 260000 ? "주의" : "안정",
                        "주간 발표 · 경기 전환 선행지표", now),
                snapshot("EPUTRADE", "무역정책 불확실성", "관세", "FRED", eputrade, "", "%,.0f",
                        prevPct("EPUTRADE", 12.0), "%", 1.0, "월간",
                        tradeSignal.level(), tradeSignal.text(),
                        tradeSignal.rule(), now),
                snapshot("CPIAUCSL", "소비자물가 (CPI 전년비)", "물가", source("CPIAUCSL"), cpiYoY, "%", "%.1f%%",
                        prevDelta("CPIAUCSL", 0.0), "%p", 1.0, "월간",
                        cpiYoY >= MacroThresholds.CPI_HIGH ? "WARNING" : "POSITIVE", cpiYoY >= MacroThresholds.CPI_HIGH ? "주의" : "안정",
                        "월간 발표 · 소비자가 체감하는 물가 상승률", now)
        );

        double sp500Trend = ma20GapPct("^GSPC", prevPct("^GSPC", 0.5));
        double nasdaqTrend = ma20GapPct("^IXIC", prevPct("^IXIC", 0.8));
        double kospiTrend = ma20GapPct("^KS11", prevPct("^KS11", -0.4));
        double soxTrend = ma20GapPct("^SOX", prevPct("^SOX", 0.9));
        List<IndicatorSnapshot> globalIndices = List.of(
                withRole("추세", snapshot("^GSPC", "S&P 500", "미국", "Yahoo", sp500, "", "%,.0f",
                        prevPct("^GSPC", 0.5), "%", 1.0, "1D",
                        "NEUTRAL", trendText(sp500Trend, 1.0),
                        "미국 대형주 대표 지수", now)),
                withRole("성장주", snapshot("^IXIC", "나스닥 종합", "미국", "Yahoo", nasdaq, "", "%,.0f",
                        prevPct("^IXIC", 0.8), "%", 1.0, "1D",
                        "NEUTRAL", trendText(nasdaqTrend, 1.0),
                        "기술·성장주 심리 반영", now)),
                withRole("수출·환율", snapshot("^KS11", "코스피", "한국", "Yahoo", kospi, "", "%,.0f",
                        prevPct("^KS11", -0.4), "%", 1.0, "1D",
                        "NEUTRAL", trendText(kospiTrend, 1.0),
                        "한국 대표 지수 (달러·반도체 민감)", now)),
                withRole("경기민감", snapshot("^SOX", "필라델피아 반도체", "반도체", "Yahoo", sox, "", "%,.0f",
                        prevPct("^SOX", 0.9), "%", 1.0, "1D",
                        "NEUTRAL", trendText(soxTrend, 1.0),
                        "글로벌 AI·제조업 수출 선행 지표", now))
        );

        double krwTrend = ma20GapPct("KRW=X", prevPct("KRW=X", 0.3));
        double jpyTrend = ma20GapPct("JPY=X", prevPct("JPY=X", -0.2));
        double cnyTrend = ma20GapPct("CNY=X", prevPct("CNY=X", 0.1));
        double brentTrend = ma20GapPct("BZ=F", prevPct("BZ=F", 0.4));
        double goldTrend = ma20GapPct("GC=F", prevPct("GC=F", 0.3));
        double rspSpyTrend = ma20GapPct("RSP_SPY", prevPct("RSP_SPY", 0.0));
        double copperGoldTrend = ma20GapPct("COPPER_GOLD", prevPct("COPPER_GOLD", 0.0));
        List<IndicatorSnapshot> macroFx = List.of(
                withRole("환율", snapshot("KRW=X", "USD / KRW", "환율", "Yahoo", usdKrw, "원", "%,.0f원",
                        prevPct("KRW=X", 0.3), "%", 1.0, "1D",
                        usdKrw >= 1400 ? "WARNING" : "NEUTRAL",
                        usdKrw >= 1400 ? "고환율" : trendText(krwTrend, 0.5),
                        "원·달러 환율 및 외국인 수급 압력", now)),
                withRole("캐리 관찰", snapshot("JPY=X", "USD / JPY", "환율", "Yahoo", usdJpy, "엔", "%.1f",
                        prevPct("JPY=X", -0.2), "%", 1.0, "1D",
                        "NEUTRAL", trendText(jpyTrend, 0.5),
                        "급격한 엔화 강세 시 엔 캐리 청산 변동성 주의", now)),
                withRole("관세 민감", snapshot("CNY=X", "USD / CNY", "환율", "Yahoo", usdCny, "위안", "%.2f",
                        prevPct("CNY=X", 0.1), "%", 1.0, "1D",
                        usdCny >= 7.25 ? "WARNING" : "NEUTRAL",
                        usdCny >= 7.25 ? "관세 주의" : trendText(cnyTrend, 0.5),
                        "미·중 관세 갈등의 실시간 환율 프록시", now)),
                withRole("물가 선행", snapshot("BZ=F", "브렌트유", "원자재", "Yahoo", brent, "$", "$%.1f",
                        prevPct("BZ=F", 0.4), "%", 1.0, "1D",
                        brentSignal.level(),
                        brentSignal.isBurden() ? brentSignal.text() : trendText(brentTrend, 1.0),
                        "지정학 리스크와 인플레이션 재자극 여부", now)),
                withRole("안전자산", snapshot("GC=F", "금", "원자재", "Yahoo", gold, "$", "$%,.0f",
                        prevPct("GC=F", 0.3), "%", 1.0, "1D",
                        "NEUTRAL", trendText(goldTrend, 1.0),
                        "실질금리·달러와 반대로 움직이는 대표 안전자산", now)),
                withRole("대형주 대비", snapshot("RSP_SPY", "시장 폭 (RSP / SPY)", "내부체력", "Yahoo", rspSpy, "ratio", "%.3f",
                        prevPct("RSP_SPY", 0.0), "%", 1.0, "1D",
                        "NEUTRAL", trendText(rspSpyTrend, 1.0),
                        "하락 시 소수 빅테크 쏠림, 상승 시 건강한 확산", now)),
                withRole("경기 vs 안전", snapshot("COPPER_GOLD", "구리 / 금 비율", "원자재", "Yahoo", copperGold, "ratio", "%.2f",
                        prevPct("COPPER_GOLD", 0.0), "%", 1.0, "1D",
                        "NEUTRAL", trendText(copperGoldTrend, 1.0),
                        "상승 시 경기 확장 기대, 하락 시 안전자산 선호", now))
        );

        // 원인 점수: 최근 60회 변화 대비 표준화(-100 ~ +100) 후, 오래된 주간·월간 자료의 비중을 줄입니다.
        MacroSimulatorService.LiveMacroInputs simInputs = new MacroSimulatorService.LiveMacroInputs(
                dgs2, changeLabel("DGS2", "1D", "%+.0fbp", prevDelta("DGS2", 0.02) * 100.0),
                List.of(dailyShock("DGS2", "미 2년물", 1.0, 12)),
                brent, changeLabel("BZ=F", "1D", "%+.2f%%", prevPct("BZ=F", 0.4)),
                List.of(dailyShock("BZ=F", "브렌트유", 1.0, 18)),
                eputrade, changeLabel("EPUTRADE", "월간", "%+.1f%%", prevPct("EPUTRADE", 12.0)),
                List.of(
                        shock("EPUTRADE", "무역 불확실성", StalenessDecay.Cadence.MONTHLY,
                                StalenessDecay.EPUTRADE_RELEASE_LAG_DAYS, 0.6, 25, today),
                        dailyShock("CNY=X", "위안화", 0.4, 10)),
                icsa / 1000.0, changeLabel("ICSA", "주간", "%+.0fK", prevDelta("ICSA", 3000.0) / 1000.0),
                List.of(shock("ICSA", "신규 실업수당", StalenessDecay.Cadence.WEEKLY,
                        StalenessDecay.ICSA_RELEASE_LAG_DAYS, 1.0, 5, today)),
                vix, changeLabel("^VIX", "1D", "%+.2f%%", prevPct("^VIX", 2.8)),
                List.of(dailyShock("^VIX", "VIX", 1.0, 15)),
                // 연쇄 반응 6축의 현재 상태
                nfci, changeLabel("NFCI", "주간", "%+.2f", prevDelta("NFCI", -0.02)),
                reactionState("NFCI", nfci, nfciSignal),
                dfii10, changeLabel("DFII10", "1D", "%+.0fbp", prevDelta("DFII10", 0.03) * 100.0),
                reactionState("DFII10", dfii10, realYieldSignal),
                t10yie, changeLabel("T10YIE", "1D", "%+.0fbp", prevDelta("T10YIE", 0.02) * 100.0),
                reactionState("T10YIE", t10yie, MacroThresholds.none()),
                dxy, changeLabel("DX-Y.NYB", "1D", "%+.2f%%", prevPct("DX-Y.NYB", 0.2)),
                reactionState("DX-Y.NYB", dxy, dollarSignal),
                hySpread, changeLabel("BAMLH0A0HYM2", "1D", "%+.0fbp", prevDelta("BAMLH0A0HYM2", -0.02) * 100.0),
                reactionState("BAMLH0A0HYM2", hySpread, creditSignal),
                copperGold, changeLabel("COPPER_GOLD", "1D", "%+.2f%%", prevPct("COPPER_GOLD", 0.0)),
                reactionState("COPPER_GOLD", copperGold, MacroThresholds.none())
        );

        SimulatorPayload simulator = simulatorService.buildPayload(simInputs, this::etfMetric, this::fetchMeta);

        MarketOverviewResponse response = new MarketOverviewResponse(
                now, dataSource, refresh, regime, core, auxiliary, globalIndices, macroFx, simulator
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

    public Set<String> historyKeys() {
        return Set.copyOf(historyCache.keySet());
    }

    public HistoryResponse getHistory(String key, String range) {
        String normalizedRange = range == null ? "1Y" : range.toUpperCase(Locale.US);
        List<IndicatorPoint> all = historyCache.getOrDefault(key, List.of());
        int months = switch (normalizedRange) {
            case "1M" -> 1;
            case "3M" -> 3;
            case "6M" -> 6;
            default -> 12;
        };
        List<IndicatorPoint> sliced = SeriesMath.lastMonths(all, months);
        if (sliced.size() < 2) {
            // 월간 지표에 빠진 달이 있어도 선을 그릴 수 있게 최소 두 점은 남깁니다.
            sliced = all.subList(Math.max(0, all.size() - 2), all.size());
        }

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
            return new MacroSimulatorService.EtfMetric(fallbackPrice, 0.0, "1D", 0.0, true, null, false, null);
        }
        double latest = pts.get(pts.size() - 1).value();
        double chg1D = prevPct(ticker, 0.0);
        double ma20 = movingAverage(pts, 20);
        double ma20Gap = ma20 > 0 ? ((latest - ma20) / ma20) * 100.0 : 0.0;
        return new MacroSimulatorService.EtfMetric(
                latest,
                Math.round(chg1D * 100.0) / 100.0,
                SeriesMath.comparisonPeriod(pts, "1D"),
                Math.round(ma20Gap * 100.0) / 100.0,
                !liveFlag.getOrDefault(ticker, false),
                asOfDate(ticker),
                cachedFlag.getOrDefault(ticker, false),
                lastFetchedAt.get(ticker)
        );
    }

    private MacroSimulatorService.FetchMeta fetchMeta(String key) {
        return new MacroSimulatorService.FetchMeta(
                asOfDate(key),
                cachedFlag.getOrDefault(key, false),
                lastFetchedAt.get(key)
        );
    }

    private MacroSimulatorService.ReactionState reactionState(
            String key, double value, MacroThresholds.Signal signal) {
        List<IndicatorPoint> points = historyCache.get(key);
        boolean rolled = rolledOver.containsKey(key);
        return new MacroSimulatorService.ReactionState(
                SeriesMath.percentile(points, value),
                rolled ? SeriesMath.Direction.FLAT : SeriesMath.changeDirection(points),
                signal, rolled ? CONTRACT_ROLLED : null);
    }

    private ShockComponent dailyShock(String key, String label, double share, int fallback) {
        return shock(key, label, StalenessDecay.Cadence.DAILY, 0, share, fallback, null);
    }

    private ShockComponent shock(
            String key, String label, StalenessDecay.Cadence cadence, int releaseLagDays,
            double share, int fallback, LocalDate today) {
        String asOf = asOfDate(key);
        Integer age = cadence == StalenessDecay.Cadence.DAILY
                ? null
                : StalenessDecay.daysSinceRelease(asOf, releaseLagDays, today);
        double weight = StalenessDecay.weight(cadence, age);
        // 샘플 값이나 월물 교체 갭은 실제 충격이 아니므로 점수에 넣지 않습니다.
        String excluded = !liveFlag.getOrDefault(key, false) ? NOT_COLLECTED
                : rolledOver.containsKey(key) ? CONTRACT_ROLLED : null;
        if (excluded != null) {
            return new ShockComponent(key, label, cadence.label, asOf, age,
                    Math.round(weight * 100.0) / 100.0, 0, 0, excluded);
        }
        double raw = SeriesMath.changeScore(historyCache.get(key), fallback) * share;
        return new ShockComponent(key, label, cadence.label, asOf, age,
                Math.round(weight * 100.0) / 100.0, raw, raw * weight, null);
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
     * 서로 독립적인 외부 호출만 동시에 실행합니다. 결과를 모두 모은 뒤 호출한 스레드가 순서대로 캐시에 반영하므로
     * 화면용 상태는 여러 스레드가 함께 고치지 않습니다.
     */
    private Fetched fetchAll(LocalDate oneYearAgo, LocalDate derivedStart) {
        List<Supplier<Map<String, List<IndicatorPoint>>>> agencies = List.of(
                () -> treasuryClient.fetch(oneYearAgo),
                () -> nyFedClient.fetch(oneYearAgo),
                () -> blsClient.fetch(derivedStart));
        Map<String, Supplier<List<IndicatorPoint>>> jobs = new LinkedHashMap<>();
        FRED_SERIES.forEach(id -> jobs.put(id, () -> fredClient.fetchSeries(id, oneYearAgo)));
        jobs.put("PCEPILFE", () -> fredClient.fetchSeries("PCEPILFE", derivedStart));
        jobs.put("EPUTRADE", () -> fredClient.fetchSeries(
                "EPUTRADE", oneYearAgo.minusYears(MacroThresholds.TRADE_UNCERTAINTY_YEARS - 1L)));
        YAHOO_SYMBOLS.forEach(symbol -> jobs.put(symbol, () -> yahooClient.fetchChart(symbol, "1y")));
        THEME_ETF_DEFAULTS.keySet().forEach(symbol -> jobs.put(symbol, () -> yahooClient.fetchChart(symbol, "1y")));
        Map<String, YahooFinanceClient.Rollover> rollovers = new ConcurrentHashMap<>();
        FUTURES.forEach(symbol -> jobs.put(symbol, () -> {
            List<IndicatorPoint> points = yahooClient.fetchChart(symbol, "1y");
            YahooFinanceClient.Rollover rollover =
                    points.isEmpty() ? null : yahooClient.checkRollover(symbol, points);
            if (rollover != null) {
                rollovers.put(symbol, rollover);
            }
            return points;
        }));

        Map<String, List<IndicatorPoint>> series = new LinkedHashMap<>();
        Set<String> official = new HashSet<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(FETCH_THREADS)) {
            List<Future<Map<String, List<IndicatorPoint>>>> agencyFutures = agencies.stream()
                    .map(job -> pool.submit(() -> FetchLimiter.call(job))).toList();
            Map<String, Future<List<IndicatorPoint>>> futures = new LinkedHashMap<>();
            jobs.forEach((key, job) -> futures.put(key, pool.submit(() -> FetchLimiter.call(job))));

            agencyFutures.forEach(future -> resultOf("official source", future, Map.<String, List<IndicatorPoint>>of())
                    .forEach((key, points) -> {
                        if (OFFICIAL_SOURCES.containsKey(key) && !points.isEmpty()) {
                            series.put(key, points);
                            official.add(key);
                        }
                    }));
            OFFICIAL_SOURCES.keySet().stream().filter(key -> !official.contains(key)).forEach(key -> {
                log.warn("{} unavailable from {}, falling back to FRED", key, OFFICIAL_SOURCES.get(key));
                LocalDate start = DERIVED_SERIES.contains(key) ? derivedStart : oneYearAgo;
                futures.put(key, pool.submit(() -> FetchLimiter.call(() -> fredClient.fetchSeries(key, start))));
            });
            futures.forEach((key, future) -> series.put(key, resultOf(key, future, List.of())));
        }
        return new Fetched(series, rollovers, official);
    }

    private static <T> T resultOf(String key, Future<T> future, T fallback) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (ExecutionException e) {
            log.warn("Fetch failed for {}: {}", key, e.getCause().toString());
            return fallback;
        }
    }

    private String source(String key) {
        return sourceOf.getOrDefault(key, OFFICIAL_SOURCES.get(key));
    }

    private RefreshStatus refreshStatus(String now) {
        int succeeded = count(FetchResult.SUCCEEDED);
        if (succeeded > 0) {
            lastSuccessAt = now;
        }
        return new RefreshStatus(
                now, lastSuccessAt, succeeded, count(FetchResult.CACHED), count(FetchResult.MISSING), false);
    }

    private int count(FetchResult result) {
        return (int) cycle.values().stream().filter(r -> r == result).count();
    }

    /** 이번에 하나도 받지 못했다면 일부가 미수집이어도 '부분 실시간'이 아니라 캐시입니다. */
    private static String dataSource(RefreshStatus refresh) {
        if (refresh.succeeded() == 0) {
            return refresh.cached() > 0 ? "CACHED" : "DEMO";
        }
        return refresh.cached() + refresh.missing() == 0 ? "LIVE" : "PARTIAL";
    }

    /** 확인하지 못했을 때는 같은 거래일에 이미 확정한 교체만 유지합니다. 그 외에는 실제 변화로 봅니다. */
    private void updateRollover(String symbol, YahooFinanceClient.Rollover rollover) {
        List<IndicatorPoint> points = historyCache.get(symbol);
        String lastDate = points.get(points.size() - 1).date();
        if (rollover == YahooFinanceClient.Rollover.ROLLED) {
            rolledOver.put(symbol, lastDate);
        } else if (rollover == YahooFinanceClient.Rollover.SAME_CONTRACT
                || !lastDate.equals(rolledOver.get(symbol))) {
            rolledOver.remove(symbol);
        }
    }

    private double loadStat(String seriesId, Fetched fetched, double demoBase, double demoVol, String now) {
        return loadSeries(seriesId, fetched.series().get(seriesId), UnaryOperator.identity(),
                buildDemoSeries(seriesId, demoBase, demoVol, 240), now);
    }

    private double loadYahoo(String symbol, Fetched fetched, double demoBase, double demoVol, String now) {
        double latest = loadSeries(symbol, fetched.series().get(symbol), UnaryOperator.identity(),
                buildDemoSeries(symbol, demoBase, demoVol, 120), now);
        if (FUTURES.contains(symbol) && cycle.get(symbol) == FetchResult.SUCCEEDED) {
            updateRollover(symbol, fetched.rollovers().get(symbol));
        }
        return latest;
    }

    private void loadOecdCli(LocalDate start, long nowMs, String now) {
        if (lastOecdFetchEpochMs > 0 && nowMs - lastOecdFetchEpochMs < OECD_REFETCH_MS) {
            return;
        }
        Map<String, List<IndicatorPoint>> cli = oecdClient.fetch(start);
        List<IndicatorPoint> g20 = cli.getOrDefault("G20", List.of());
        List<IndicatorPoint> china = cli.getOrDefault("CHN", List.of());
        loadSeries("OECD_CLI_G20", g20, SeriesMath::lastYear, monthlyDemo("OECD_CLI_G20", 100.2, 0.1), now);
        loadSeries("OECD_CLI_CHN", china, SeriesMath::lastYear, monthlyDemo("OECD_CLI_CHN", 99.6, 0.2), now);
        if (!g20.isEmpty() && !china.isEmpty()) {
            lastOecdFetchEpochMs = nowMs;
        }
    }

    /**
     * 받은 시계열을 변환해 저장하고 최신값을 돌려줍니다. 수집에 실패하면 직전 정상 값을 유지하고, 한 번도 받은 적이
     * 없으면 샘플을 씁니다.
     */
    private double loadSeries(
            String key, List<IndicatorPoint> fetched, UnaryOperator<List<IndicatorPoint>> transform,
            List<IndicatorPoint> demo, String now) {
        List<IndicatorPoint> points = fetched.isEmpty() ? fetched : transform.apply(fetched);
        if (!points.isEmpty()) {
            historyCache.put(key, points);
            liveFlag.put(key, true);
            cachedFlag.put(key, false);
            lastFetchedAt.put(key, now);
            cycle.put(key, FetchResult.SUCCEEDED);
        } else if (liveFlag.getOrDefault(key, false)) {
            cachedFlag.put(key, true);
            cycle.put(key, FetchResult.CACHED);
        } else {
            historyCache.put(key, demo);
            liveFlag.put(key, false);
            cachedFlag.put(key, false);
            cycle.put(key, FetchResult.MISSING);
        }
        return latest(key);
    }

    /** 두 시계열로 비율 시계열을 만들어 저장합니다. 위치·변화·기준일이 모두 이 비율에서 계산됩니다. */
    private double loadRatio(String key, String numerator, String denominator, double scale) {
        historyCache.put(key, SeriesMath.ratio(historyCache.get(numerator), historyCache.get(denominator), scale));
        liveFlag.put(key, liveFlag.get(numerator) && liveFlag.get(denominator));
        cachedFlag.put(key, cachedFlag.get(numerator) || cachedFlag.get(denominator));
        String rolledDate = rolledOver.getOrDefault(numerator, rolledOver.get(denominator));
        if (rolledDate != null) {
            rolledOver.put(key, rolledDate);
        } else {
            rolledOver.remove(key);
        }
        String fetchedAt = olderFetchedAt(numerator, denominator);
        if (fetchedAt != null) {
            lastFetchedAt.put(key, fetchedAt);
        }
        return latest(key);
    }

    private String olderFetchedAt(String keyA, String keyB) {
        String a = lastFetchedAt.get(keyA);
        String b = lastFetchedAt.get(keyB);
        if (a == null || b == null) {
            return null;
        }
        return a.compareTo(b) <= 0 ? a : b;
    }

    private double latest(String key) {
        List<IndicatorPoint> points = historyCache.getOrDefault(key, List.of());
        return points.isEmpty() ? 0.0 : points.get(points.size() - 1).value();
    }

    /** 카드에 보조 값을 붙입니다. 둘 중 하나라도 캐시·샘플이면 카드 전체를 그렇게 표시합니다. */
    private IndicatorSnapshot withDetail(
            IndicatorSnapshot s, String detailKey, String label, String formattedValue, String changeLabel) {
        String fetchedAt = olderFetchedAt(s.key(), detailKey);
        return new IndicatorSnapshot(
                s.key(), s.label(), s.category(), s.source(), s.value(), s.formattedValue(),
                s.changeValue(), s.changeLabel(), s.unit(), s.signal(), s.signalText(),
                s.percentile1Y(), s.positionBasis(), s.description(),
                fetchedAt != null ? fetchedAt : s.updatedAt(),
                s.demo() || !liveFlag.getOrDefault(detailKey, false),
                s.help(), s.asOfDate(),
                s.cached() || cachedFlag.getOrDefault(detailKey, false),
                new IndicatorDetail(detailKey, label, formattedValue, changeLabel, asOfDate(detailKey)),
                s.role(), s.change5DPct(), s.fromHigh1YPct());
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
        String changeFormat = switch (changeUnit) {
            case "bp" -> "%+.0fbp";
            case "K" -> "%+.0fK";
            case "pt" -> "%+.2f";
            case "%p" -> "%+.2f%%p";
            default -> "%+.2f%%";
        };
        String changeLabel = changeLabel(key, periodLabel, changeFormat, change * changeScale);

        // 5거래일 수익률과 고점 대비는 가격 시계열(Yahoo)에만 뜻이 있습니다.
        boolean priced = "Yahoo".equals(source) && liveFlag.getOrDefault(key, false);

        return new IndicatorSnapshot(
                key, label, category, source,
                value, formatted, change, changeLabel, unit,
                signal, signalText, SeriesMath.percentile(historyCache.get(key), value * seriesScale(key)), "PERCENTILE_1Y",
                description, lastFetchedAt.getOrDefault(key, updatedAt), !liveFlag.getOrDefault(key, false),
                simulatorService.helpFor(key),
                asOfDate(key),
                cachedFlag.getOrDefault(key, false),
                null,
                null,
                priced && !rolledOver.containsKey(key) ? round2(SeriesMath.changePct(historyCache.get(key), 5)) : null,
                priced ? round2(SeriesMath.fromHighPct(historyCache.get(key))) : null
        );
    }

    private static Double round2(Double value) {
        return value == null ? null : Math.round(value * 100.0) / 100.0;
    }

    /** 지표의 고정 성격 태그를 붙입니다. 현재 상태(signalText)와 섞이지 않게 따로 둡니다. */
    private static IndicatorSnapshot withRole(String role, IndicatorSnapshot s) {
        return new IndicatorSnapshot(
                s.key(), s.label(), s.category(), s.source(), s.value(), s.formattedValue(),
                s.changeValue(), s.changeLabel(), s.unit(), s.signal(), s.signalText(),
                s.percentile1Y(), s.positionBasis(), s.description(), s.updatedAt(), s.demo(),
                s.help(), s.asOfDate(), s.cached(), s.detail(), role,
                s.change5DPct(), s.fromHigh1YPct());
    }

    /** 최근 20거래일(약 1개월) 이동평균 대비 이격도(%). 데이터가 부족하면 fallback을 반환합니다. */
    private double ma20GapPct(String key, double fallback) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 2) {
            return fallback;
        }
        double latest = pts.get(pts.size() - 1).value();
        double ma20 = movingAverage(pts, 20);
        return ma20 != 0 ? ((latest - ma20) / ma20) * 100.0 : fallback;
    }

    /** 최근 1개월(MA20) 대비 추세 방향. ±bandPct 이내면 보합으로 봅니다. 위험 신호가 아니라 방향이므로 배지는 항상 NEUTRAL입니다. */
    private static String trendText(double gapPct, double bandPct) {
        if (Math.abs(gapPct) < bandPct) {
            return "보합";
        }
        return gapPct > 0 ? "상승" : "하락";
    }

    /** 해당 시리즈의 마지막 관측일. 샘플 데이터는 날짜가 임의 생성되므로 null을 반환합니다. */
    private String asOfDate(String key) {
        List<IndicatorPoint> pts = historyCache.get(key);
        return pts == null || pts.isEmpty() || !liveFlag.getOrDefault(key, false)
                ? null
                : pts.get(pts.size() - 1).date();
    }

    /** 국면 판정 입력값. 한 번도 받지 못해 샘플을 쓰는 지표는 null로 넘겨 판정에서 제외합니다. */
    private Double liveOrNull(String key, double value) {
        return liveFlag.getOrDefault(key, false) ? value : null;
    }

    /** 변화량 뒤에 비교 기간을 붙입니다. 중간 관측이 빠졌으면 실제 비교 대상 날짜를, 월물이 바뀌었으면 그 사실만 적습니다. */
    private String changeLabel(String key, String cadence, String format, double change) {
        if (rolledOver.containsKey(key)) {
            return CONTRACT_ROLLED;
        }
        return signed(format, change) + " (" + SeriesMath.comparisonPeriod(historyCache.get(key), cadence) + ")";
    }

    private double prevDelta(String key, double fallback) {
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 2) {
            return fallback;
        }
        return pts.get(pts.size() - 1).value() - pts.get(pts.size() - 2).value();
    }

    private double prevPct(String key, double fallback) {
        if (rolledOver.containsKey(key)) {
            return 0.0;
        }
        List<IndicatorPoint> pts = historyCache.get(key);
        if (pts == null || pts.size() < 2) {
            return fallback;
        }
        double prev = pts.get(pts.size() - 2).value();
        double last = pts.get(pts.size() - 1).value();
        return prev != 0 ? ((last - prev) / prev) * 100.0 : fallback;
    }

    /** 반올림해 0이 되는 값에 "-0.00"처럼 부호가 남지 않게 합니다. */
    private static String signed(String format, double value) {
        return String.format(Locale.US, format, value).replaceFirst("^[+-](?=0(\\.0+)?(?![.\\d]))", "");
    }

    /** 표시 단위를 시계열 원값 단위로 되돌리는 배율 (실업수당 카드는 천 건 단위로 표시) */
    private static double seriesScale(String key) {
        return "ICSA".equals(key) ? 1000.0 : 1.0;
    }

    private List<IndicatorPoint> monthlyDemo(String key, double endValue, double stepVol) {
        List<IndicatorPoint> daily = buildDemoSeries(key, endValue, stepVol, 13);
        LocalDate thisMonth = LocalDate.now(KST).withDayOfMonth(1);
        List<IndicatorPoint> monthly = new ArrayList<>(daily.size());
        for (int i = 0; i < daily.size(); i++) {
            monthly.add(new IndicatorPoint(
                    thisMonth.minusMonths(daily.size() - i).toString(), daily.get(i).value()));
        }
        return monthly;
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
            case "JPY=X" -> "USD / JPY";
            case "CNY=X" -> "USD / CNY";
            case "BZ=F" -> "브렌트유";
            case "GC=F" -> "금 선물";
            case "^MOVE" -> "MOVE 채권 변동성 지수";
            case "DFEDTARU" -> "연준 기준금리 상단";
            case "PCEPILFE" -> "근원 PCE 물가 (전년비)";
            case "CPIAUCSL" -> "소비자물가 (CPI 전년비)";
            case "UNRATE" -> "미국 실업률";
            case "PAYEMS" -> "비농업 고용 3개월 평균 증감 (천 명)";
            case "OECD_CLI_G20" -> "OECD 경기선행지수 (G20)";
            case "OECD_CLI_CHN" -> "OECD 경기선행지수 (중국)";
            case "RSP_SPY" -> "시장 폭 (RSP / SPY)";
            case "COPPER_GOLD" -> "구리 / 금 비율";
            default -> themeLabel(key);
        };
    }

    /** 테마·GICS ETF는 테마 카드와 같은 한글 이름에 티커를 붙입니다. */
    private String themeLabel(String ticker) {
        MarketOverviewResponse overview = latestOverview;
        return overview == null ? ticker : overview.simulator().themes().stream()
                .filter(t -> t.ticker().equals(ticker))
                .map(t -> t.name() + " · " + ticker)
                .findFirst()
                .orElse(ticker);
    }

    private String unitFor(String key) {
        return switch (key) {
            case "DGS10", "DGS2", "DFII10", "T10Y2Y", "T10YIE", "BAMLH0A0HYM2", "DFEDTARU",
                    "PCEPILFE", "CPIAUCSL", "UNRATE" -> "%";
            case "KRW=X" -> "원";
            case "BZ=F", "GC=F" -> "$";
            default -> "";
        };
    }
}
