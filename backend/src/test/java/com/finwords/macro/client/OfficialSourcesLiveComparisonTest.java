package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.CorsConfig;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;

/**
 * 원 기관 값과 현재 소스(FRED·Yahoo) 값을 실제로 받아 비교합니다. 외부에 접속하므로 평소에는 건너뜁니다.
 * {@code COMPARE_OFFICIAL_SOURCES=true FRED_API_KEY=... gradle test --rerun --tests '*LiveComparison*' -i}
 */
@EnabledIfEnvironmentVariable(named = "COMPARE_OFFICIAL_SOURCES", matches = "true")
class OfficialSourcesLiveComparisonTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 고시 시각이 달라 값이 같을 수 없는 환율은 상대 오차로, 나머지는 같은 통계이므로 거의 0이어야 합니다. */
    private static final double FX_TOLERANCE = 0.02;
    private static final double SAME_SERIES_TOLERANCE = 0.0101;

    private static RestClient.Builder builder() {
        return RestClient.builder()
                .requestFactory(CorsConfig.requestFactory(Duration.ofSeconds(5), Duration.ofSeconds(20)));
    }

    @Test
    void officialValuesMatchCurrentSources() {
        LocalDate start = LocalDate.now().minusMonths(27);
        List<Supplier<Map<String, List<IndicatorPoint>>>> clients = List.of(
                () -> new TreasuryYieldClient(builder()).fetch(start),
                () -> new NyFedRateClient(builder(), MAPPER).fetch(start),
                () -> new BlsClient(builder(), MAPPER).fetch(start),
                () -> new EcbFxClient(builder()).fetch(start));
        Map<String, List<IndicatorPoint>> official = new TreeMap<>();
        clients.stream().map(CompletableFuture::supplyAsync).toList().forEach(f -> official.putAll(f.join()));

        MacroProperties properties = new MacroProperties(
                new MacroProperties.FredProperties(System.getenv("FRED_API_KEY"), null), null, null, null, null);
        FredClient fred = new FredClient(builder(), MAPPER, properties);
        YahooFinanceClient yahoo = new YahooFinanceClient(builder(), MAPPER, properties);

        assertThat(official).containsOnlyKeys("DGS10", "DGS2", "DFII10", "T10Y2Y", "T10YIE", "DFEDTARU",
                "CPIAUCSL", "UNRATE", "PAYEMS", "KRW=X", "JPY=X", "CNY=X");
        official.forEach((key, points) -> {
            boolean fx = key.endsWith("=X");
            Map<String, Double> current = (fx ? yahoo.fetchChart(key, "1y") : fred.fetchSeries(key, start)).stream()
                    .collect(Collectors.toMap(IndicatorPoint::date, IndicatorPoint::value, (a, b) -> b, TreeMap::new));
            List<Double> gaps = points.stream().filter(p -> current.containsKey(p.date()))
                    .map(p -> Math.abs(p.value() - current.get(p.date())) / (fx ? current.get(p.date()) : 1.0))
                    .sorted().toList();
            assertThat(gaps).as("%s 겹치는 날짜", key).hasSizeGreaterThan(12);
            double median = gaps.get(gaps.size() / 2);
            double max = gaps.getLast();
            long different = gaps.stream().filter(g -> g > 1e-6).count();
            System.out.printf("COMPARE %-9s n=%d different=%d median=%.5f max=%.5f official=%s current=%s%n",
                    key, gaps.size(), different, median, max, points.getLast(), ((TreeMap<String, Double>) current).lastEntry());
            assertThat(fx ? median : max).as("%s 차이", key)
                    .isLessThanOrEqualTo(fx ? FX_TOLERANCE : SAME_SERIES_TOLERANCE);
        });
    }
}
