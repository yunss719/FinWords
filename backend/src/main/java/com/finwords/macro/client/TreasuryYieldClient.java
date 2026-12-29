package com.finwords.macro.client;

import com.finwords.macro.model.IndicatorPoint;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.DoubleBinaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** 미국 재무부가 매일 공표하는 국채 금리(명목·실질) 수집. 키가 필요 없고 연도별 CSV로 받습니다. */
@Component
public class TreasuryYieldClient {

    private static final Logger log = LoggerFactory.getLogger(TreasuryYieldClient.class);

    static final String BASE_URL = "https://home.treasury.gov/resource-center/data-chart-center/interest-rates"
            + "/daily-treasury-rates.csv";
    static final String NOMINAL = "daily_treasury_yield_curve";
    static final String REAL = "daily_treasury_real_yield_curve";

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("MM/dd/yyyy");

    private final RestClient restClient;

    public TreasuryYieldClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    /**
     * 10년·2년 금리, 10년 실질금리와 두 값의 차이로 구한 금리차·기대인플레이션을 기존 지표 키로 돌려줍니다.
     * 한 해라도 받지 못하면 중간이 빈 시계열이 되므로 빈 맵을 반환합니다.
     */
    public Map<String, List<IndicatorPoint>> fetch(LocalDate start) {
        return fetch(start, LocalDate.now(NEW_YORK));
    }

    Map<String, List<IndicatorPoint>> fetch(LocalDate start, LocalDate today) {
        try {
            TreeMap<String, Double> ten = new TreeMap<>();
            TreeMap<String, Double> two = new TreeMap<>();
            TreeMap<String, Double> real = new TreeMap<>();
            for (int year = start.getYear(); year <= today.getYear(); year++) {
                boolean mayBeUnpublished = year == today.getYear() && today.getDayOfYear() <= 7;
                String nominalCsv = download(NOMINAL, year, mayBeUnpublished);
                ten.putAll(column(nominalCsv, "10 Yr"));
                two.putAll(column(nominalCsv, "2 Yr"));
                real.putAll(column(download(REAL, year, mayBeUnpublished), "10 YR"));
            }
            String from = start.toString();
            return Map.of(
                    "DGS10", points(ten, from),
                    "DGS2", points(two, from),
                    "DFII10", points(real, from),
                    "T10Y2Y", points(combine(ten, two, (a, b) -> a - b), from),
                    "T10YIE", points(combine(ten, real, (a, b) -> a - b), from));
        } catch (Exception e) {
            log.warn("Treasury yield fetch failed: {}", e.getMessage());
            return Map.of();
        }
    }

    /** 그해 첫 자료가 나오기 전에는 404가 오므로, 연초에만 빈 자료로 봅니다. */
    private String download(String type, int year, boolean mayBeUnpublished) {
        try {
            return restClient.get()
                    .uri(URI.create(BASE_URL + "/" + year + "/all?type=" + type
                            + "&field_tdr_date_value=" + year + "&page&_format=csv"))
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            if (mayBeUnpublished) {
                return "";
            }
            throw e;
        }
    }

    /** 만기 열 하나를 날짜별 값으로 읽습니다. */
    static Map<String, Double> column(String csv, String maturity) {
        if (csv == null || csv.isBlank()) {
            return Map.of();
        }
        String[] lines = csv.strip().split("\\R");
        List<String> header = List.of(lines[0].replace("\"", "").split(",", -1));
        int index = header.indexOf(maturity);
        if (!"Date".equals(header.getFirst()) || index < 0) {
            throw new IllegalArgumentException("Unexpected Treasury CSV header");
        }
        Map<String, Double> values = new TreeMap<>();
        for (int i = 1; i < lines.length; i++) {
            String[] cols = lines[i].split(",", -1);
            if (cols.length > index && !cols[index].isBlank()) {
                values.put(LocalDate.parse(cols[0], US_DATE).toString(), Double.parseDouble(cols[index]));
            }
        }
        return values;
    }

    /** 두 값이 모두 있는 날만 계산하고, 원자료와 같은 소수 둘째 자리로 맞춥니다. */
    private static TreeMap<String, Double> combine(
            Map<String, Double> a, Map<String, Double> b, DoubleBinaryOperator op) {
        TreeMap<String, Double> result = new TreeMap<>();
        a.forEach((date, value) -> {
            Double other = b.get(date);
            if (other != null) {
                result.put(date, Math.round(op.applyAsDouble(value, other) * 100.0) / 100.0);
            }
        });
        return result;
    }

    private static List<IndicatorPoint> points(TreeMap<String, Double> values, String from) {
        List<IndicatorPoint> points = new ArrayList<>();
        values.tailMap(from).forEach((date, value) -> points.add(new IndicatorPoint(date, value)));
        return points;
    }
}
