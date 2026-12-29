package com.finwords.macro.client;

import com.finwords.macro.model.IndicatorPoint;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** 유럽중앙은행 기준환율(영업일 하루 한 번 고시) 수집. 유로 기준 값을 1달러당 환율로 환산합니다. */
@Component
public class EcbFxClient {

    private static final Logger log = LoggerFactory.getLogger(EcbFxClient.class);

    static final String BASE_URL =
            "https://data-api.ecb.europa.eu/service/data/EXR/D.USD+KRW+JPY+CNY.EUR.SP00.A";

    /** 통화 -> 기존 지표 키 */
    private static final Map<String, String> KEYS = Map.of("KRW", "KRW=X", "JPY", "JPY=X", "CNY", "CNY=X");

    private final RestClient restClient;

    public EcbFxClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    /** 달러당 원·엔·위안. 실패하면 빈 맵을 반환합니다. */
    public Map<String, List<IndicatorPoint>> fetch(LocalDate start) {
        try {
            String csv = restClient.get()
                    .uri(URI.create(BASE_URL + "?startPeriod=" + start + "&format=csvdata&detail=dataonly"))
                    .retrieve()
                    .body(String.class);
            return csv == null ? Map.of() : parse(csv);
        } catch (Exception e) {
            log.warn("ECB FX fetch failed: {}", e.getMessage());
            return Map.of();
        }
    }

    static Map<String, List<IndicatorPoint>> parse(String csv) {
        String[] lines = csv.strip().split("\\R");
        List<String> header = List.of(lines[0].split(",", -1));
        int currency = header.indexOf("CURRENCY");
        int period = header.indexOf("TIME_PERIOD");
        int value = header.indexOf("OBS_VALUE");
        if (currency < 0 || period < 0 || value < 0) {
            throw new IllegalArgumentException("Unexpected ECB CSV header");
        }
        Map<String, TreeMap<String, Double>> perEuro = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            String[] cols = lines[i].split(",", -1);
            // 휴장일은 값이 비어 있거나 NaN으로 올 수 있습니다.
            if (cols.length <= Math.max(currency, Math.max(period, value))
                    || cols[value].isBlank() || "NaN".equals(cols[value])) {
                continue;
            }
            perEuro.computeIfAbsent(cols[currency], k -> new TreeMap<>())
                    .put(cols[period], Double.parseDouble(cols[value]));
        }
        Map<String, Double> usd = perEuro.getOrDefault("USD", new TreeMap<>());
        Map<String, List<IndicatorPoint>> result = new HashMap<>();
        KEYS.forEach((code, key) -> {
            List<IndicatorPoint> points = new ArrayList<>();
            perEuro.getOrDefault(code, new TreeMap<>()).forEach((date, rate) -> {
                Double dollars = usd.get(date);
                if (dollars != null) {
                    points.add(new IndicatorPoint(date, rate / dollars));
                }
            });
            if (!points.isEmpty()) {
                result.put(key, points);
            }
        });
        return result;
    }
}
