package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.model.IndicatorPoint;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** 시각은 2026-12-22~24 실제 SPY 응답에서 가져왔습니다. 12/24는 13:00(EST)에 일찍 끝난 날입니다. */
class YahooAdjustedCloseTest {

    private static final String END_24TH = "1798135200";
    private static final Instant DURING_24TH = Instant.ofEpochSecond(1798130000L);
    private static final Instant JUST_CLOSED = Instant.ofEpochSecond(1798135200L + 60);
    private static final Instant AFTER_24TH = Instant.ofEpochSecond(1798135200L + 3600);

    @Test
    void readsAdjustedCloseWhileTheExistingParserKeepsTheRawClose() throws Exception {
        JsonNode root = response("728.70,734.44,740.23", "714.0,727.0,740.23", END_24TH);
        assertThat(YahooFinanceClient.parseAdjusted(root, AFTER_24TH)).containsExactly(
                new IndicatorPoint("2026-12-22", 714.0),
                new IndicatorPoint("2026-12-23", 727.0),
                new IndicatorPoint("2026-12-24", 740.23));
        assertThat(YahooFinanceClient.parse(root)).extracting(IndicatorPoint::value)
                .containsExactly(728.70, 734.44, 740.23);
    }

    @Test
    void dropsTheBarOfASessionThatHasNotSettled() throws Exception {
        JsonNode root = response("728.70,734.44,735.0", "714.0,727.0,735.0", END_24TH);
        assertThat(YahooFinanceClient.parseAdjusted(root, DURING_24TH)).hasSize(2);
        assertThat(YahooFinanceClient.parseAdjusted(root, JUST_CLOSED)).hasSize(2);
        assertThat(YahooFinanceClient.parseAdjusted(root, AFTER_24TH)).hasSize(3);
    }

    @Test
    void withoutTradingHoursTodayIsNotConfirmed() throws Exception {
        JsonNode root = response("728.70,734.44,735.0", "714.0,727.0,735.0", "null");
        assertThat(YahooFinanceClient.parseAdjusted(root, AFTER_24TH)).hasSize(2);
        assertThat(YahooFinanceClient.parseAdjusted(root, AFTER_24TH.plusSeconds(86_400))).hasSize(3);
    }

    @Test
    void fillsOnlyTheLastMissingValue() throws Exception {
        JsonNode root = response("728.70,734.44,null", "714.0,null,null", END_24TH);
        assertThat(YahooFinanceClient.parseAdjusted(root, AFTER_24TH)).containsExactly(
                new IndicatorPoint("2026-12-22", 714.0),
                new IndicatorPoint("2026-12-24", 741.5));
    }

    @Test
    void missingAdjustedCloseGivesNoPoints() throws Exception {
        assertThat(YahooFinanceClient.parseAdjusted(
                new ObjectMapper().readTree("{\"chart\":{\"result\":null}}"), AFTER_24TH)).isEmpty();
    }

    private static JsonNode response(String closes, String adjusted, String sessionEnd) throws Exception {
        return new ObjectMapper().readTree("""
                {"chart":{"result":[{
                  "meta":{"instrumentType":"ETF","exchangeTimezoneName":"America/New_York",
                    "regularMarketPrice":741.5,"regularMarketTime":1798135200,
                    "currentTradingPeriod":{"regular":{"start":1798122600,"end":%s}}},
                  "timestamp":[1797949800,1798036200,1798122600],
                  "indicators":{"quote":[{"close":[%s]}],"adjclose":[{"adjclose":[%s]}]}}]}}
                """.formatted(sessionEnd, closes, adjusted));
    }
}
