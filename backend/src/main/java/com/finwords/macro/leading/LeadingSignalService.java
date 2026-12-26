package com.finwords.macro.leading;

import com.finwords.macro.client.FetchLimiter;
import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.LeadingResponse;
import com.finwords.macro.model.LeadingResponse.Assessment;
import com.finwords.macro.model.LeadingResponse.Collection;
import com.finwords.macro.model.LeadingResponse.Company;
import com.finwords.macro.model.LeadingResponse.Sector;
import com.finwords.macro.model.LeadingResponse.Signal;
import com.finwords.macro.model.LeadingResponse.Validation;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 선행 신호의 수집·계산·캐시. 요청이 올 때만 시작하고 계산은 뒤에서 하므로 응답과 기존 지표 수집을 막지 않습니다.
 */
@Service
public class LeadingSignalService {

    private static final Logger log = LoggerFactory.getLogger(LeadingSignalService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static final String HISTORY_RANGE = "15y";
    private static final int HISTORY_YEARS = 15;

    /** 미국장 종가가 확정된 뒤(겨울 06:00, 여름 05:00 마감) 하루 한 번 새로 계산할 시각 */
    private static final LocalTime DAILY_CUTOFF = LocalTime.of(7, 30);

    /** 하나도 받지 못했을 때와 일부만 받았을 때 다시 시도하기까지의 간격 */
    static final Duration RETRY_AFTER_FAILURE = Duration.ofMinutes(1);
    static final Duration RETRY_AFTER_PARTIAL = Duration.ofMinutes(30);

    /** 전체 상한({@link FetchLimiter})의 절반만 써서 기존 지표 수집이 겹쳐도 밀리지 않게 합니다. */
    private static final int FETCH_THREADS = FetchLimiter.MAX_CONCURRENT / 2;

    private final FredClient fredClient;
    private final YahooFinanceClient yahooClient;
    private final Clock clock;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("leading-signal").factory());

    /** 종목별 마지막 성공 자료. {@link #worker}만 읽고 씁니다. */
    private final Map<String, PriceSeries> lastGood = new HashMap<>();

    private enum Outcome { COMPLETE, PARTIAL, FAILED }

    private record Attempt(Instant at, Outcome outcome) {}

    // 아래 세 값은 this 잠금으로 함께 바꿉니다.
    private boolean running;
    private Attempt lastAttempt;
    private LeadingResponse result;

    @Autowired
    public LeadingSignalService(FredClient fredClient, YahooFinanceClient yahooClient) {
        this(fredClient, yahooClient, Clock.systemUTC());
    }

    LeadingSignalService(FredClient fredClient, YahooFinanceClient yahooClient, Clock clock) {
        this.fredClient = fredClient;
        this.yahooClient = yahooClient;
        this.clock = clock;
    }

    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }

    /** 지금 있는 결과를 바로 돌려주고, 필요하면 새 계산을 하나만 시작합니다. */
    public synchronized LeadingResponse current() {
        if (!running && isDue(clock.instant())) {
            running = true;
            worker.execute(this::refresh);
        }
        boolean failed = lastAttempt != null && lastAttempt.outcome() == Outcome.FAILED;
        String attemptedAt = lastAttempt == null ? null : kst(lastAttempt.at());
        if (result == null) {
            return new LeadingResponse(running ? "PREPARING" : "FAILED",
                    running, failed, attemptedAt, null, null, null, List.of(), null);
        }
        return new LeadingResponse(result.status(), running, failed, attemptedAt, result.computedAt(),
                result.collection(), result.assessment(), result.sectors(), result.validation());
    }

    private boolean isDue(Instant now) {
        if (lastAttempt == null) {
            return true;
        }
        Duration elapsed = Duration.between(lastAttempt.at(), now);
        return switch (lastAttempt.outcome()) {
            case FAILED -> elapsed.compareTo(RETRY_AFTER_FAILURE) >= 0;
            case PARTIAL -> elapsed.compareTo(RETRY_AFTER_PARTIAL) >= 0;
            case COMPLETE -> lastAttempt.at().isBefore(lastCutoff(now));
        };
    }

    private static Instant lastCutoff(Instant now) {
        ZonedDateTime local = now.atZone(KST);
        ZonedDateTime cutoff = local.with(DAILY_CUTOFF);
        return (cutoff.isAfter(local) ? cutoff.minusDays(1) : cutoff).toInstant();
    }

    /** 정적 배포 추출기 등에서 현재 스레드에서 바로 수집·계산해 결과를 돌려줍니다. */
    public LeadingResponse refreshSync() {
        synchronized (this) {
            running = true;
        }
        refresh();
        return current();
    }

    private void refresh() {
        long startedNs = System.nanoTime();
        LeadingResponse computed = null;
        try {
            computed = collectAndCompute();
        } catch (Exception e) {
            log.warn("Leading signal computation failed: {}", e.toString());
        } finally {
            finish(computed);
        }
        log.info("Leading signals {} in {} ms",
                computed == null ? "unavailable" : computed.status(), (System.nanoTime() - startedNs) / 1_000_000);
    }

    private synchronized void finish(LeadingResponse computed) {
        running = false;
        Outcome outcome = computed == null ? Outcome.FAILED
                : "PARTIAL".equals(computed.status()) ? Outcome.PARTIAL : Outcome.COMPLETE;
        lastAttempt = new Attempt(clock.instant(), outcome);
        if (computed != null) {
            result = computed;
        }
    }

    /** @return 새로 받은 것이 없거나 기준 달력(SPY)이 없으면 null. 이때는 이전 결과를 그대로 둡니다. */
    private LeadingResponse collectAndCompute() {
        Map<String, List<IndicatorPoint>> fetched = fetchAll();
        List<String> cached = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        int succeeded = 0;
        for (Map.Entry<String, List<IndicatorPoint>> entry : fetched.entrySet()) {
            String symbol = entry.getKey();
            if (!entry.getValue().isEmpty()) {
                lastGood.put(symbol, PriceSeries.of(entry.getValue()));
                succeeded++;
            } else {
                (lastGood.containsKey(symbol) ? cached : missing).add(LeadingUniverse.nameOf(symbol));
            }
        }
        if (succeeded == 0 || !lastGood.containsKey(LeadingUniverse.MARKET)) {
            return null;
        }
        Collection collection = new Collection(fetched.size(), succeeded, List.copyOf(cached), List.copyOf(missing));
        return compute(Map.copyOf(lastGood), collection, kst(clock.instant()));
    }

    private Map<String, List<IndicatorPoint>> fetchAll() {
        Map<String, Supplier<List<IndicatorPoint>>> jobs = new LinkedHashMap<>();
        LeadingUniverse.yahooSymbols().forEach(
                symbol -> jobs.put(symbol, () -> yahooClient.fetchAdjusted(symbol, HISTORY_RANGE)));
        LocalDate start = LocalDate.now(clock.withZone(KST)).minusYears(HISTORY_YEARS);
        // 키가 없으면 VIX만으로 검증합니다. 수집 실패가 아니므로 개수에 넣지 않습니다.
        if (fredClient.isConfigured()) {
            jobs.put(LeadingUniverse.CREDIT, () -> fredClient.fetchSeries(LeadingUniverse.CREDIT, start));
        }
        Map<String, List<IndicatorPoint>> series = new LinkedHashMap<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(FETCH_THREADS)) {
            Map<String, Future<List<IndicatorPoint>>> futures = new LinkedHashMap<>();
            jobs.forEach((key, job) -> futures.put(key, pool.submit(() -> FetchLimiter.call(job))));
            futures.forEach((key, future) -> series.put(key, resultOf(key, future)));
        }
        return series;
    }

    private static List<IndicatorPoint> resultOf(String key, Future<List<IndicatorPoint>> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (ExecutionException e) {
            log.warn("Fetch failed for {}: {}", key, e.getCause().toString());
            return List.of();
        }
    }

    static LeadingResponse compute(Map<String, PriceSeries> prices, Collection collection, String computedAt) {
        LeadingSignals signals = new LeadingSignals(prices);
        int today = signals.days() - 1;
        Validation validation = LeadingValidation.validate(
                signals,
                signals.series(LeadingUniverse.VIX),
                signals.series(LeadingUniverse.CREDIT));
        boolean partial = !collection.cached().isEmpty() || !collection.missing().isEmpty();
        return new LeadingResponse(partial ? "PARTIAL" : "READY", false, false, null, computedAt, collection,
                assessment(signals.assess(today)), sectors(signals, today), validation);
    }

    private static Assessment assessment(LeadingSignals.Assessment a) {
        String band = "%.0f%%".formatted(LeadingSignals.RELATIVE_BAND_PCT);
        String relativeRule = "+%s 이상 개선 · -%s 이하 악화".formatted(band, band);
        return new Assessment(a.verdict().name(), a.score(), a.date().toString(),
                "세 신호를 개선 +1 · 유지 0 · 악화 -1로 더해 +%d 이상이면 개선, -%d 이하면 악화"
                        .formatted(LeadingSignals.VERDICT_SCORE, LeadingSignals.VERDICT_SCORE),
                List.of(
                        signal("CYCLICAL_DEFENSIVE", "경기민감주 대 방어주",
                                "경기를 타는 업종이 덜 타는 업종보다 최근 3개월 동안 더 올랐는가",
                                a.cyclical(), relativeRule),
                        signal("BREADTH", "대표 기업 확산도",
                                "대표 기업 중 200일 평균 주가보다 높은 곳이 많은가 (분야별 비율의 평균)",
                                a.breadth(), "%.0f%% 이상 개선 · %.0f%% 이하 악화".formatted(
                                        LeadingSignals.BREADTH_STRONG_PCT, LeadingSignals.BREADTH_WEAK_PCT)),
                        signal("FINANCIAL_TRANSPORT", "금융·운송 대 시장",
                                "금융과 산업·운송 대표 기업이 S&P 500보다 최근 3개월 동안 더 올랐는가",
                                a.financials(), relativeRule)));
    }

    private static Signal signal(String id, String name, String question, LeadingSignals.Signal s, String rule) {
        return new Signal(id, name, question, s.state().name(), s.value(), "%", rule, s.valid(), s.total());
    }

    private static List<Sector> sectors(LeadingSignals signals, int day) {
        return LeadingUniverse.SECTORS.stream()
                .map(sector -> new Sector(sector.name(), signals.sharePct(sector, day),
                        sector.companies().stream().map(c -> company(signals, c, day)).toList()))
                .toList();
    }

    private static Company company(LeadingSignals signals, LeadingUniverse.Company c, int day) {
        PriceSeries series = signals.series(c.symbol());
        LocalDate today = signals.date(day);
        LocalDate observed = series.observedOn(today);
        Double average = series.average(today, LeadingSignals.LONG_AVERAGE);
        return new Company(c.symbol(), c.name(), c.country(),
                signals.changePct(c.symbol(), day, LeadingSignals.MONTH),
                signals.changePct(c.symbol(), day, LeadingSignals.QUARTER),
                signals.aboveAverage(c.symbol(), day),
                average == null ? null : (series.asOf(today) / average - 1) * 100,
                observed == null ? null : observed.toString());
    }

    private static String kst(Instant instant) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(KST).toOffsetDateTime().withNano(0));
    }
}
