package com.finwords.macro.client;

import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** OECD 경기선행지수(CLI, 진폭조정) 수집. 공개 SDMX API라 키가 필요 없습니다. */
@Component
public class OecdCliClient {

    private static final Logger log = LoggerFactory.getLogger(OecdCliClient.class);

    private static final String DATA_PATH =
            "/data/OECD.SDD.STES,DSD_STES@DF_CLI,/G20+CHN.M.LI...AA...H";

    private final RestClient restClient;
    private final String baseUrl;

    public OecdCliClient(RestClient.Builder builder, MacroProperties properties) {
        this.baseUrl = properties.oecd() != null && properties.oecd().baseUrl() != null
                ? properties.oecd().baseUrl()
                : "https://sdmx.oecd.org/public/rest";
        // 응답이 느린 날에도 서버 기동과 전체 갱신이 멈추지 않도록 제한 시간을 둡니다.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        this.restClient = builder
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36")
                .build();
    }

    /** 지역 코드(G20, CHN)별 월간 시계열. 실패하면 빈 맵을 반환합니다. */
    public Map<String, List<IndicatorPoint>> fetch(LocalDate start) {
        try {
            String csv = restClient.get()
                    .uri(URI.create(baseUrl + DATA_PATH
                            + "?startPeriod=" + YearMonth.from(start)
                            + "&dimensionAtObservation=AllDimensions&format=csvfile"))
                    .retrieve()
                    .body(String.class);
            return csv == null ? Map.of() : parse(csv);
        } catch (Exception e) {
            log.warn("OECD CLI fetch failed: {}", e.getMessage());
            return Map.of();
        }
    }

    /** 응답은 날짜순이 아니므로 정렬합니다. 필요한 열에는 쉼표나 따옴표가 들어가지 않습니다. */
    static Map<String, List<IndicatorPoint>> parse(String csv) {
        String[] lines = csv.split("\\R");
        List<String> header = List.of(lines[0].split(",", -1));
        int area = header.indexOf("REF_AREA");
        int period = header.indexOf("TIME_PERIOD");
        int value = header.indexOf("OBS_VALUE");
        if (area < 0 || period < 0 || value < 0) {
            throw new IllegalArgumentException("Unexpected OECD CSV header");
        }
        Map<String, List<IndicatorPoint>> result = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            String[] cols = lines[i].split(",", -1);
            if (cols.length <= Math.max(area, Math.max(period, value)) || cols[value].isBlank()) {
                continue;
            }
            result.computeIfAbsent(cols[area], k -> new ArrayList<>()).add(new IndicatorPoint(
                    YearMonth.parse(cols[period]).atDay(1).toString(), Double.parseDouble(cols[value])));
        }
        result.values().forEach(points -> points.sort(Comparator.comparing(IndicatorPoint::date)));
        return result;
    }
}
