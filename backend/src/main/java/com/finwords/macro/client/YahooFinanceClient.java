package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

            JsonNode result = objectMapper.readTree(json).path("chart").path("result");
            if (!result.isArray() || result.isEmpty()) {
                return Collections.emptyList();
            }

            JsonNode first = result.get(0);
            // 장중 봉은 현재 시각으로 찍히므로 KST로 변환하면 미국장이 다음 날로 밀립니다. 거래소 현지 날짜를 씁니다.
            ZoneId exchangeZone = ZoneId.of(
                    first.path("meta").path("exchangeTimezoneName").asText("Asia/Seoul"));
            JsonNode timestamps = first.path("timestamp");
            JsonNode closes = first.path("indicators").path("quote").path(0).path("close");
            if (!timestamps.isArray() || !closes.isArray()) {
                return Collections.emptyList();
            }

            List<IndicatorPoint> points = new ArrayList<>();
            int size = Math.min(timestamps.size(), closes.size());
            for (int i = 0; i < size; i++) {
                JsonNode closeNode = closes.get(i);
                if (closeNode == null || closeNode.isNull()) {
                    continue;
                }
                LocalDate date = Instant.ofEpochSecond(timestamps.get(i).asLong())
                        .atZone(exchangeZone)
                        .toLocalDate();
                points.add(new IndicatorPoint(date.toString(), closeNode.asDouble()));
            }
            return points;
        } catch (Exception e) {
            log.warn("Yahoo Finance fetch failed for {}: {}", symbol, e.getMessage());
            return Collections.emptyList();
        }
    }
}
