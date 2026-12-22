package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class CnnFearGreedClient {

    private static final Logger log = LoggerFactory.getLogger(CnnFearGreedClient.class);

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public record FearGreedSnapshot(double score, double previousClose, String rating, LocalDate asOfDate) {}

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String url;

    public CnnFearGreedClient(RestClient.Builder builder, ObjectMapper objectMapper, MacroProperties properties) {
        this.url = properties.cnn() != null && properties.cnn().fearGreedUrl() != null
                ? properties.cnn().fearGreedUrl()
                : "https://production.dataviz.cnn.io/index/fearandgreed/graphdata";
        this.restClient = builder
                .defaultHeader("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36")
                .build();
        this.objectMapper = objectMapper;
    }

    public Optional<FearGreedSnapshot> fetchCurrent() {
        try {
            String json = restClient.get()
                    .uri(url)
                    .retrieve()
                    .body(String.class);

            if (json == null || json.isBlank()) {
                return Optional.empty();
            }

            JsonNode fg = objectMapper.readTree(json).path("fear_and_greed");
            if (fg.isMissingNode()) {
                return Optional.empty();
            }

            double score = fg.path("score").asDouble(Double.NaN);
            double prevClose = fg.path("previous_close").asDouble(
                    fg.path("previous_1_week").asDouble(score)
            );
            String rating = fg.path("rating").asText("neutral");
            if (Double.isNaN(score)) {
                return Optional.empty();
            }
            return Optional.of(new FearGreedSnapshot(
                    score, prevClose, rating, parseKstDate(fg.path("timestamp").asText(""))));
        } catch (Exception e) {
            log.warn("CNN Fear & Greed fetch failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** 응답 timestamp(ISO-8601)를 KST 날짜로 변환하며, 없거나 해석할 수 없으면 당일로 대체합니다. */
    private static LocalDate parseKstDate(String timestamp) {
        try {
            return OffsetDateTime.parse(timestamp).atZoneSameInstant(KST).toLocalDate();
        } catch (DateTimeParseException e) {
            return LocalDate.now(KST);
        }
    }
}
