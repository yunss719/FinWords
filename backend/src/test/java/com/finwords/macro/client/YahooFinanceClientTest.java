package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.model.IndicatorPoint;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 시각·종가는 2026-12-24 실제 응답에서 가져왔습니다. */
class YahooFinanceClientTest {

    @Test
    void fillsMissingLastCloseWithMarketPrice() throws Exception {
        // XLK: 12/23 봉의 종가만 null, regularMarketTime은 12/23 16:00 EST (KST로는 12/24)
        assertThat(parse("America/New_York", "166.81", "1798059600",
                "1797863400,1797949800,1798036200", "168.59,164.74,null")).containsExactly(
                new IndicatorPoint("2026-12-21", 168.59),
                new IndicatorPoint("2026-12-22", 164.74),
                new IndicatorPoint("2026-12-23", 166.81));
    }

    @Test
    void replacesSameDayCloseWhenMarketPriceFallsOnIt() throws Exception {
        assertThat(parse("America/New_York", "166.81", "1798059600",
                "1797949800,1798036200,1798036300", "164.74,166.0,null")).containsExactly(
                new IndicatorPoint("2026-12-22", 164.74),
                new IndicatorPoint("2026-12-23", 166.81));
    }

    @Test
    void ignoresMarketPriceWhenOlderOrMissing() throws Exception {
        List<IndicatorPoint> expected = List.of(new IndicatorPoint("2026-12-22", 164.74));
        assertThat(parse("America/New_York", "168.59", "1797886800", "1797949800,1798036200", "164.74,null"))
                .isEqualTo(expected);
        assertThat(parse("America/New_York", "null", "1798059600", "1797949800,1798036200", "164.74,null"))
                .isEqualTo(expected);
    }

    @Test
    void doesNotInventMissingMiddleClose() throws Exception {
        // 코스피: 12/23 종가 누락, 12/24는 정상
        assertThat(parse("Asia/Seoul", "5274.3", "1798076320",
                "1797897600,1797984000,1798070400", "5173.41,null,5274.3")).containsExactly(
                new IndicatorPoint("2026-12-22", 5173.41),
                new IndicatorPoint("2026-12-24", 5274.3));
    }

    @Test
    void futuresKeepTheSettlementOverTheNextSessionQuote() throws Exception {
        // BZ=F: 12/23 정산가 90.65(2월물) 뒤에 같은 날짜로 온 야간 값 88.25는 3월물 가격
        List<IndicatorPoint> expected = List.of(
                new IndicatorPoint("2026-12-22", 93.90), new IndicatorPoint("2026-12-23", 90.65));
        assertThat(parse("FUTURE", "America/New_York", "88.25", "1798080173",
                "1797915600,1798002000,1798080173", "93.90,90.65,88.25")).isEqualTo(expected);
        assertThat(parse("FUTURE", "America/New_York", "88.25", "1798080173",
                "1797915600,1798002000,1798080173", "93.90,90.65,null")).isEqualTo(expected);
    }

    @Test
    void otherSymbolsKeepTheLatestValueOfTheDay() throws Exception {
        assertThat(parse("CURRENCY", "Asia/Seoul", "1335.5", "1798080173",
                "1797984000,1798070400,1798080173", "1336.3,1335.0,1335.5")).containsExactly(
                new IndicatorPoint("2026-12-23", 1336.3), new IndicatorPoint("2026-12-24", 1335.5));
    }

    @Test
    void missingOrUnknownTimezoneFallsBackToSeoul() throws Exception {
        for (String zone : List.of("null", "\"null\"", "\"Mars/Base\"", "7")) {
            assertThat(YahooFinanceClient.parse(new ObjectMapper().readTree("""
                    {"chart":{"result":[{"meta":{"exchangeTimezoneName":%s},"timestamp":[1798070400],
                      "indicators":{"quote":[{"close":[5274.3]}]}}]}}
                    """.formatted(zone)))).containsExactly(new IndicatorPoint("2026-12-24", 5274.3));
        }
    }

    @Test
    void emptyResultGivesNoPoints() throws Exception {
        assertThat(YahooFinanceClient.parse(new ObjectMapper().readTree("{\"chart\":{\"result\":null}}"))).isEmpty();
    }

    private static List<IndicatorPoint> parse(
            String zone, String price, String time, String timestamps, String closes) throws Exception {
        return parse("INDEX", zone, price, time, timestamps, closes);
    }

    private static List<IndicatorPoint> parse(
            String type, String zone, String price, String time, String timestamps, String closes) throws Exception {
        return YahooFinanceClient.parse(new ObjectMapper().readTree("""
                {"chart":{"result":[{
                  "meta":{"instrumentType":"%s","exchangeTimezoneName":"%s","regularMarketPrice":%s,"regularMarketTime":%s},
                  "timestamp":[%s],
                  "indicators":{"quote":[{"close":[%s]}]}}]}}
                """.formatted(type, zone, price, time, timestamps, closes)));
    }
}
