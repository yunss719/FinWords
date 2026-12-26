package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class FredClient {

    private static final Logger log = LoggerFactory.getLogger(FredClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;

    public FredClient(RestClient.Builder builder, ObjectMapper objectMapper, MacroProperties properties) {
        String baseUrl = properties.fred() != null && properties.fred().baseUrl() != null
                ? properties.fred().baseUrl()
                : "https://api.stlouisfed.org/fred";
        this.apiKey = properties.fred() != null ? properties.fred().apiKey() : "";
        this.restClient = builder.baseUrl(baseUrl).build();
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public List<IndicatorPoint> fetchSeries(String seriesId, LocalDate startDate) {
        if (!isConfigured()) {
            return Collections.emptyList();
        }
        try {
            String json = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/series/observations")
                            .queryParam("series_id", seriesId)
                            .queryParam("api_key", apiKey)
                            .queryParam("file_type", "json")
                            .queryParam("observation_start", startDate.toString())
                            .queryParam("sort_order", "asc")
                            .build())
                    .retrieve()
                    .body(String.class);

            if (json == null || json.isBlank()) {
                return Collections.emptyList();
            }

            JsonNode observations = objectMapper.readTree(json).path("observations");
            List<IndicatorPoint> points = new ArrayList<>();
            for (JsonNode node : observations) {
                String valueStr = node.path("value").asText();
                if (".".equals(valueStr) || valueStr.isBlank()) {
                    continue;
                }
                points.add(new IndicatorPoint(node.path("date").asText(), Double.parseDouble(valueStr)));
            }
            return points;
        } catch (Exception e) {
            log.warn("FRED fetch failed for {}: {}", seriesId, e.getMessage());
            return Collections.emptyList();
        }
    }
}
