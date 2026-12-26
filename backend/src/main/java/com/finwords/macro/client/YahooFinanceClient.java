package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class YahooFinanceClient {

    private static final Logger log = LoggerFactory.getLogger(YahooFinanceClient.class);

    /** 연속물의 마지막 두 거래일이 같은 월물인지. 개별 월물 자료로 확인하지 못하면 UNKNOWN입니다. */
    public enum Rollover { SAME_CONTRACT, ROLLED, UNKNOWN }

    /**
     * 연속물이 가리킬 수 있는 월물의 범위.
     *
     * @param nearest 비교 기준일의 달에서 가장 가까운 월물까지의 개월 수
     * @param farthest 가장 먼 후보 월물까지의 개월 수
     * @param rollsAtMonthEnd 근월물이 매달 말 만기라 달이 바뀌면 반드시 월물도 바뀌는지
     */
    private record Futures(String root, String exchange, int nearest, int farthest, boolean rollsAtMonthEnd) {}

    private static final Map<String, Futures> FUTURES = Map.of(
            // 브렌트는 인도월 두 달 전 말일이 만기입니다 (12월에는 2월물이 근월물).
            "BZ=F", new Futures("BZ", "NYM", 2, 4, true),
            "GC=F", new Futures("GC", "CMX", 0, 3, false),
            "HG=F", new Futures("HG", "CMX", 0, 3, false));

    private static final String MONTH_CODES = "FGHJKMNQUVXZ";

    /** 정산이 끝난 날의 연속물 값은 그날의 월물 값과 같습니다. 반올림 차이만 허용합니다. */
    private static final double SETTLED_TOLERANCE = 0.0005;

    /** 장중에는 연속물과 개별 월물을 받는 몇 초 사이 값이 움직입니다. 이보다 작은 교체 갭은 무시해도 됩니다. */
    private static final double LIVE_TOLERANCE = 0.001;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public YahooFinanceClient(RestClient.Builder builder, ObjectMapper objectMapper, MacroProperties properties) {
        String baseUrl = properties.yahoo() != null && properties.yahoo().baseUrl() != null
                ? properties.yahoo().baseUrl()
                : "https://query1.finance.yahoo.com";
        this.restClient = builder
                .baseUrl(baseUrl)
                .defaultHeader("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36")
                .build();
        this.objectMapper = objectMapper;
    }

    public List<IndicatorPoint> fetchChart(String symbol, String range) {
        return fetch(symbol, range, YahooFinanceClient::parse);
    }

    /** 배당·분할을 조정한 종가 중 거래가 끝난 날의 값만 받습니다. 기간 수익률을 비교할 때 씁니다. */
    public List<IndicatorPoint> fetchAdjusted(String symbol, String range) {
        return fetch(symbol, range, root -> parseAdjusted(root, Instant.now()));
    }

    private List<IndicatorPoint> fetch(String symbol, String range, Function<JsonNode, List<IndicatorPoint>> parser) {
        try {
            String json = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v8/finance/chart/{symbol}")
                            .queryParam("range", range)
                            .queryParam("interval", "1d")
                            .build(symbol))
                    .retrieve()
                    .body(String.class);

            if (json == null || json.isBlank()) {
                return Collections.emptyList();
            }

            return parser.apply(objectMapper.readTree(json));
        } catch (Exception e) {
            log.warn("Yahoo Finance fetch failed for {}: {}", symbol, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 선물 연속물의 마지막 1일 변화가 월물 교체로 생긴 갭인지 확인합니다.
     *
     * <p>Yahoo 연속물 응답에는 봉마다 어느 월물인지가 없고 {@code meta.shortName}도 실제 봉과 다른 월물을 가리킬 때가
     * 있습니다. 대신 개별 월물(예: {@code BZG27.NYM})의 종가가 연속물과 같으므로 값으로 월물을 찾아냅니다. 변화폭의
     * 크기는 보지 않아 같은 월물 안의 실제 급등락은 막지 않습니다.
     */
    public Rollover checkRollover(String symbol, List<IndicatorPoint> continuous) {
        return detectRollover(symbol, continuous, contract -> fetchChart(contract, "1mo"));
    }

    static Rollover detectRollover(
            String symbol, List<IndicatorPoint> continuous, Function<String, List<IndicatorPoint>> loadContract) {
        Futures futures = FUTURES.get(symbol);
        if (futures == null || continuous.size() < 2) {
            return Rollover.UNKNOWN;
        }
        IndicatorPoint previous = continuous.get(continuous.size() - 2);
        IndicatorPoint last = continuous.get(continuous.size() - 1);
        YearMonth base = YearMonth.from(LocalDate.parse(previous.date()));

        boolean previousFound = false;
        double nearestGap = Double.MAX_VALUE;
        for (int offset = futures.nearest(); offset <= futures.farthest(); offset++) {
            YearMonth month = base.plusMonths(offset);
            List<IndicatorPoint> contract = loadContract.apply("%s%c%02d.%s".formatted(
                    futures.root(), MONTH_CODES.charAt(month.getMonthValue() - 1), month.getYear() % 100,
                    futures.exchange()));
            double lastGap = gap(contract, last);
            if (gap(contract, previous) <= SETTLED_TOLERANCE) {
                if (lastGap <= LIVE_TOLERANCE) {
                    return Rollover.SAME_CONTRACT;
                }
                previousFound = true;
            }
            nearestGap = Math.min(nearestGap, lastGap);
        }
        // 직전 월물은 오늘 값과 어긋나고(또는 만기로 사라지고) 다른 월물이 오늘 값과 맞을 때만 교체로 확정합니다.
        if (previousFound && nearestGap <= LIVE_TOLERANCE) {
            return Rollover.ROLLED;
        }
        boolean monthChanged = !base.equals(YearMonth.from(LocalDate.parse(last.date())));
        return futures.rollsAtMonthEnd() && monthChanged ? Rollover.ROLLED : Rollover.UNKNOWN;
    }

    /** 같은 날짜의 월물 종가와 연속물 값의 상대 차이. 그 날짜의 자료가 없으면 최댓값입니다. */
    private static double gap(List<IndicatorPoint> contract, IndicatorPoint point) {
        return contract.stream()
                .filter(p -> p.date().equals(point.date()) && p.value() != 0)
                .mapToDouble(p -> Math.abs(point.value() / p.value() - 1))
                .findFirst()
                .orElse(Double.MAX_VALUE);
    }

    /**
     * 거래일당 값 하나만 날짜 순서로 돌려줍니다. 마지막 봉의 종가가 아직 비어 있으면 같은 응답의 현재가로 채웁니다.
     *
     * <p>선물은 정산 뒤 열리는 야간 거래가 같은 날짜로 한 번 더 옵니다. 이 값은 다음 거래일 것이고 만기 교체기에는 다른
     * 월물 가격이라(예: 브렌트 2월물 정산가 90.65, 3월물 야간 88.15) 그날의 정산가를 남깁니다. 나머지는 나중 값을 씁니다.
     */
    static List<IndicatorPoint> parse(JsonNode root) {
        JsonNode result = root.path("chart").path("result").path(0);
        JsonNode meta = result.path("meta");
        JsonNode timestamps = result.path("timestamp");
        JsonNode closes = result.path("indicators").path("quote").path(0).path("close");
        if (!timestamps.isArray() || !closes.isArray()) {
            return List.of();
        }
        // 장중 봉은 현재 시각으로 찍히므로 KST로 변환하면 미국장이 다음 날로 밀립니다. 거래소 현지 날짜를 씁니다.
        ZoneId exchangeZone = exchangeZone(meta.path("exchangeTimezoneName"));

        boolean keepSettlement = "FUTURE".equals(meta.path("instrumentType").asText());
        BinaryOperator<Double> sameDay = (first, later) -> keepSettlement ? first : later;
        TreeMap<LocalDate, Double> byDate = new TreeMap<>();
        int size = Math.min(timestamps.size(), closes.size());
        for (int i = 0; i < size; i++) {
            if (closes.get(i).isNumber()) {
                byDate.merge(localDate(timestamps.get(i), exchangeZone), closes.get(i).asDouble(), sameDay);
            }
        }

        JsonNode price = meta.path("regularMarketPrice");
        JsonNode time = meta.path("regularMarketTime");
        boolean lastCloseMissing = size > 0 && !closes.get(size - 1).isNumber();
        if (lastCloseMissing && price.isNumber() && time.isNumber()) {
            LocalDate quoteDate = localDate(time, exchangeZone);
            if (byDate.isEmpty() || !quoteDate.isBefore(byDate.lastKey())) {
                byDate.merge(quoteDate, price.asDouble(), sameDay);
            }
        }
        return byDate.entrySet().stream()
                .map(e -> new IndicatorPoint(e.getKey().toString(), e.getValue()))
                .toList();
    }

    /** 지연 시세가 종가로 굳을 때까지 두는 여유 (한국장 시세는 20분 늦게 옵니다) */
    private static final Duration SETTLE_DELAY = Duration.ofMinutes(30);

    /**
     * 조정 종가({@code adjclose})를 거래일 순서로 돌려줍니다. 아직 끝나지 않은 거래일의 봉은 버립니다.
     *
     * <p>마지막 봉의 조정 종가가 비어 있으면 같은 봉의 종가나 현재가로 채웁니다. 마지막 거래일 뒤에는 배당·분할이 없어
     * 조정 종가와 종가가 같기 때문입니다. 중간에 빈 값은 채우지 않습니다.
     */
    static List<IndicatorPoint> parseAdjusted(JsonNode root, Instant now) {
        JsonNode result = root.path("chart").path("result").path(0);
        JsonNode meta = result.path("meta");
        JsonNode timestamps = result.path("timestamp");
        JsonNode adjusted = result.path("indicators").path("adjclose").path(0).path("adjclose");
        JsonNode closes = result.path("indicators").path("quote").path(0).path("close");
        if (!timestamps.isArray() || !adjusted.isArray()) {
            return List.of();
        }
        ZoneId zone = exchangeZone(meta.path("exchangeTimezoneName"));
        LocalDate openSession = openSession(meta.path("currentTradingPeriod").path("regular"), zone, now);

        TreeMap<LocalDate, Double> byDate = new TreeMap<>();
        int size = Math.min(timestamps.size(), adjusted.size());
        for (int i = 0; i < size; i++) {
            LocalDate date = localDate(timestamps.get(i), zone);
            JsonNode value = adjusted.get(i);
            if (i == size - 1 && !value.isNumber()) {
                value = closes.path(i);
                JsonNode time = meta.path("regularMarketTime");
                if (!value.isNumber() && time.isNumber() && localDate(time, zone).equals(date)) {
                    value = meta.path("regularMarketPrice");
                }
            }
            if (value.isNumber() && value.asDouble() > 0 && (openSession == null || date.isBefore(openSession))) {
                byDate.put(date, value.asDouble());
            }
        }
        return byDate.entrySet().stream()
                .map(e -> new IndicatorPoint(e.getKey().toString(), e.getValue()))
                .toList();
    }

    /** 아직 종가가 확정되지 않은 거래일. 거래 시간을 알 수 없으면 거래소의 오늘을 미확정으로 봅니다. */
    private static LocalDate openSession(JsonNode regular, ZoneId zone, Instant now) {
        if (!regular.path("end").isNumber()) {
            return now.atZone(zone).toLocalDate();
        }
        Instant settled = Instant.ofEpochSecond(regular.path("end").asLong()).plus(SETTLE_DELAY);
        return now.isBefore(settled) ? localDate(regular.path("end"), zone) : null;
    }

    /** 값이 없거나(JSON null 포함) 알 수 없는 시간대면 서울로 대체합니다. */
    private static ZoneId exchangeZone(JsonNode name) {
        try {
            return ZoneId.of(name.isTextual() ? name.asText() : "Asia/Seoul");
        } catch (DateTimeException e) {
            return ZoneId.of("Asia/Seoul");
        }
    }

    private static LocalDate localDate(JsonNode epochSecond, ZoneId zone) {
        return Instant.ofEpochSecond(epochSecond.asLong()).atZone(zone).toLocalDate();
    }
}
