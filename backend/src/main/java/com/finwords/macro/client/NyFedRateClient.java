package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.model.IndicatorPoint;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** 뉴욕 연은의 실효 연방기금금리 자료에 함께 실리는 기준금리 목표 상단 수집. 키가 필요 없습니다. */
@Component
public class NyFedRateClient {

    private static final Logger log = LoggerFactory.getLogger(NyFedRateClient.class);

    static final String BASE_URL = "https://markets.newyorkfed.org/api/rates/unsecured/effr/search.json";

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public NyFedRateClient(RestClient.Builder builder, ObjectMapper objectMapper) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
    }

    /** 영업일별 기준금리 상단({@code DFEDTARU}). 실패하면 빈 맵을 반환합니다. */
    public Map<String, List<IndicatorPoint>> fetch(LocalDate start) {
        try {
            String json = restClient.get()
                    .uri(URI.create(BASE_URL + "?type=rate&startDate=" + start
                            + "&endDate=" + LocalDate.now(NEW_YORK)))
                    .retrieve()
                    .body(String.class);
            List<IndicatorPoint> points = json == null ? List.of() : parse(objectMapper.readTree(json));
            return points.isEmpty() ? Map.of() : Map.of("DFEDTARU", points);
        } catch (Exception e) {
            log.warn("New York Fed fetch failed: {}", e.getMessage());
            return Map.of();
        }
    }

    private static List<IndicatorPoint> parse(JsonNode root) {
        List<IndicatorPoint> points = new ArrayList<>();
        for (JsonNode rate : root.path("refRates")) {
            if (rate.path("targetRateTo").isNumber()) {
                points.add(new IndicatorPoint(
                        rate.path("effectiveDate").asText(), rate.path("targetRateTo").asDouble()));
            }
        }
        points.sort(Comparator.comparing(IndicatorPoint::date));
        return points;
    }
}
