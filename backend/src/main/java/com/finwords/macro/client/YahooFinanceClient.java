package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class YahooFinanceClient {

    private static final Logger log = LoggerFactory.getLogger(YahooFinanceClient.class);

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

            return parse(objectMapper.readTree(json));
        } catch (Exception e) {
            log.warn("Yahoo Finance fetch failed for {}: {}", symbol, e.getMessage());
            return Collections.emptyList();
        }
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
        ZoneId exchangeZone = ZoneId.of(meta.path("exchangeTimezoneName").asText("Asia/Seoul"));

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

    private static LocalDate localDate(JsonNode epochSecond, ZoneId zone) {
        return Instant.ofEpochSecond(epochSecond.asLong()).atZone(zone).toLocalDate();
    }
}
