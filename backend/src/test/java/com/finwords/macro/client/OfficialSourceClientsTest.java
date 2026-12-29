package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OfficialSourceClientsTest {

    private static final MediaType CSV = MediaType.parseMediaType("text/csv");
    private static final LocalDate START = LocalDate.of(2026, 12, 23);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final ObjectMapper mapper = new ObjectMapper();

    private void treasury(int year, String type, String csv) {
        server.expect(requestTo(Matchers.allOf(
                        Matchers.containsString("/" + year + "/all"), Matchers.containsString("type=" + type + "&"))))
                .andRespond(withSuccess(csv, CSV));
    }

    @Test
    void treasuryJoinsYearsAndDerivesSpreads() {
        treasury(2026, TreasuryYieldClient.NOMINAL, """
                Date,"1 Mo","2 Yr","10 Yr"
                12/28/2026,4.36,4.85,5.04
                12/24/2026,4.35,4.85,5.04
                12/23/2026,4.35,,5.01
                12/22/2026,4.35,4.80,5.00
                """);
        treasury(2026, TreasuryYieldClient.REAL, """
                Date,"5 YR","10 YR"
                12/28/2026,2.70,2.87
                12/23/2026,2.70,2.85
                """);
        // 새해 첫 자료가 나오기 전에는 404가 옵니다.
        server.expect(requestTo(Matchers.containsString("/2027/all"))).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(Matchers.containsString("/2027/all"))).andRespond(withStatus(HttpStatus.NOT_FOUND));

        var result = new TreasuryYieldClient(builder).fetch(START, LocalDate.of(2027, 1, 1));

        assertThat(result.get("DGS10")).containsExactly(new IndicatorPoint("2026-12-23", 5.01),
                new IndicatorPoint("2026-12-24", 5.04), new IndicatorPoint("2026-12-28", 5.04));
        assertThat(result.get("DGS2")).extracting(IndicatorPoint::date).containsExactly("2026-12-24", "2026-12-28");
        assertThat(result.get("T10Y2Y")).containsExactly(
                new IndicatorPoint("2026-12-24", 0.19), new IndicatorPoint("2026-12-28", 0.19));
        assertThat(result.get("T10YIE")).containsExactly(
                new IndicatorPoint("2026-12-23", 2.16), new IndicatorPoint("2026-12-28", 2.17));
        server.verify();
    }

    @Test
    void treasuryDropsEverythingWhenOneYearIsMissingOrNotCsv() {
        treasury(2026, TreasuryYieldClient.NOMINAL, "<html>maintenance</html>");
        assertThat(new TreasuryYieldClient(builder).fetch(START, START)).isEmpty();
    }

    @Test
    void treasuryNotFoundOutsideEarlyJanuaryIsAFailure() {
        server.expect(requestTo(Matchers.containsString("/2026/all"))).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(new TreasuryYieldClient(builder).fetch(START, START)).isEmpty();
    }

    @Test
    void nyFedReadsUpperTargetInDateOrder() {
        server.expect(requestTo(Matchers.containsString("startDate=2026-12-23"))).andRespond(withSuccess("""
                {"refRates":[
                  {"effectiveDate":"2026-12-24","targetRateFrom":4.00,"targetRateTo":4.25},
                  {"effectiveDate":"2026-12-23","percentRate":4.14},
                  {"effectiveDate":"2026-12-22","targetRateFrom":4.00,"targetRateTo":4.50}]}
                """, MediaType.APPLICATION_JSON));
        assertThat(new NyFedRateClient(builder, mapper).fetch(START).get("DFEDTARU")).containsExactly(
                new IndicatorPoint("2026-12-22", 4.5), new IndicatorPoint("2026-12-24", 4.25));
    }

    @Test
    void blsSkipsAnnualAveragesMissingMonthsAndEarlierMonths() {
        server.expect(requestTo(BlsClient.URL))
                .andExpect(content().string(Matchers.containsString("\"startyear\":\"2025\"")))
                .andRespond(withSuccess("""
                        {"status":"REQUEST_SUCCEEDED","message":[],"Results":{"series":[
                          {"seriesID":"LNS14000000","data":[
                            {"year":"2025","period":"M13","value":"4.2"},
                            {"year":"2025","period":"M11","value":"4.5"},
                            {"year":"2025","period":"M10","value":"-"},
                            {"year":"2025","period":"M09","value":"4.4"},
                            {"year":"2025","period":"M08","value":"4.3"}]}]}}
                        """, MediaType.APPLICATION_JSON));
        var result = new BlsClient(builder, mapper).fetch(LocalDate.of(2025, 9, 29));
        assertThat(result).containsOnlyKeys("UNRATE");
        assertThat(result.get("UNRATE")).containsExactly(
                new IndicatorPoint("2025-09-01", 4.4), new IndicatorPoint("2025-11-01", 4.5));
    }

    @Test
    void blsQuotaErrorWithHttp200IsAFailure() {
        server.expect(requestTo(BlsClient.URL)).andRespond(withSuccess("""
                {"status":"REQUEST_NOT_PROCESSED","message":["daily threshold"],"Results":{}}
                """, MediaType.APPLICATION_JSON));
        assertThat(new BlsClient(builder, mapper).fetch(START)).isEmpty();
    }

    @Test
    void ecbConvertsEuroRatesToRatesPerDollar() {
        server.expect(requestTo(Matchers.startsWith(EcbFxClient.BASE_URL))).andRespond(withSuccess("""
                KEY,FREQ,CURRENCY,CURRENCY_DENOM,EXR_TYPE,EXR_SUFFIX,TIME_PERIOD,OBS_VALUE
                K,D,KRW,EUR,SP00,A,2026-12-24,1500
                K,D,KRW,EUR,SP00,A,2026-12-28,1430
                K,D,JPY,EUR,SP00,A,2026-12-28,NaN
                K,D,USD,EUR,SP00,A,2026-12-28,1.1
                """, CSV));
        var result = new EcbFxClient(builder).fetch(START);
        assertThat(result).containsOnlyKeys("KRW=X");
        assertThat(result.get("KRW=X")).singleElement().satisfies(p -> {
            assertThat(p.date()).isEqualTo("2026-12-28");
            assertThat(p.value()).isCloseTo(1300.0, within(1e-9));
        });
    }

    @Test
    void serverErrorsBecomeEmptyResults() {
        server.expect(requestTo(Matchers.startsWith(EcbFxClient.BASE_URL))).andRespond(withServerError());
        assertThat(new EcbFxClient(builder).fetch(START)).isEmpty();
    }
}
