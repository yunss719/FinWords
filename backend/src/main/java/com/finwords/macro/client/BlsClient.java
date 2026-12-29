package com.finwords.macro.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 미국 노동통계국의 CPI·실업률·비농업 고용(모두 계절조정) 수집.
 * 키 없는 v1은 IP마다 하루 요청 수가 제한되므로 세 지표를 한 번에 요청합니다.
 */
@Component
public class BlsClient {

    private static final Logger log = LoggerFactory.getLogger(BlsClient.class);

    static final String URL = "https://api.bls.gov/publicAPI/v1/timeseries/data/";

    /** 노동통계국 코드 -> 기존 지표 키 */
    private static final Map<String, String> SERIES = Map.of(
            "CUSR0000SA0", "CPIAUCSL",
            "LNS14000000", "UNRATE",
            "CES0000000001", "PAYEMS");

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public BlsClient(RestClient.Builder builder, ObjectMapper objectMapper) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
    }

    /** 월간 원자료(지수·%·천 명)입니다. 전년비 같은 가공은 하지 않습니다. 실패하면 빈 맵을 반환합니다. */
    public Map<String, List<IndicatorPoint>> fetch(LocalDate start) {
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "seriesid", SERIES.keySet(),
                    "startyear", String.valueOf(start.getYear()),
                    "endyear", String.valueOf(LocalDate.now(NEW_YORK).getYear())));
            String json = restClient.post()
                    .uri(URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return json == null ? Map.of() : parse(objectMapper.readTree(json), start.withDayOfMonth(1).toString());
        } catch (Exception e) {
            log.warn("BLS fetch failed: {}", e.getMessage());
            return Map.of();
        }
    }

    /** 한도 초과 같은 오류도 HTTP 200으로 오므로 상태값을 확인합니다. */
    private static Map<String, List<IndicatorPoint>> parse(JsonNode root, String from) {
        if (!"REQUEST_SUCCEEDED".equals(root.path("status").asText())) {
            throw new IllegalStateException(root.path("status").asText() + " " + root.path("message"));
        }
        Map<String, List<IndicatorPoint>> result = new HashMap<>();
        for (JsonNode series : root.path("Results").path("series")) {
            String key = SERIES.get(series.path("seriesID").asText());
            List<IndicatorPoint> points = new ArrayList<>();
            for (JsonNode node : series.path("data")) {
                String period = node.path("period").asText();
                String value = node.path("value").asText();
                // M13은 연평균이고, "-"는 정부 셧다운처럼 조사가 없던 달입니다.
                if (!period.matches("M(0[1-9]|1[0-2])") || value.isBlank() || "-".equals(value)) {
                    continue;
                }
                String date = node.path("year").asText() + "-" + period.substring(1) + "-01";
                if (date.compareTo(from) >= 0) {
                    points.add(new IndicatorPoint(date, Double.parseDouble(value)));
                }
            }
            if (key != null && !points.isEmpty()) {
                points.sort(Comparator.comparing(IndicatorPoint::date));
                result.put(key, points);
            }
        }
        return result;
    }
}
