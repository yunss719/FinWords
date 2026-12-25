package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.config.MacroProperties;
import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FredClientTest {

    private static final LocalDate START = LocalDate.of(2025, 12, 25);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private FredClient client(String apiKey) {
        return new FredClient(builder, new ObjectMapper(), new MacroProperties(
                new MacroProperties.FredProperties(apiKey, "https://fred.test/fred"), null, null, null, null, null));
    }

    @Test
    void readsObservationsAndSkipsMissingMarks() {
        server.expect(requestTo(Matchers.startsWith("https://fred.test/fred/series/observations")))
                .andExpect(queryParam("series_id", "DGS10"))
                .andExpect(queryParam("observation_start", "2025-12-25"))
                .andRespond(withSuccess("""
                        {"observations":[
                          {"date":"2026-12-21","value":"4.38"},
                          {"date":"2026-12-22","value":"."},
                          {"date":"2026-12-23","value":""},
                          {"date":"2026-12-24","value":"-0.05"}]}
                        """, MediaType.APPLICATION_JSON));
        assertThat(client("key").fetchSeries("DGS10", START)).containsExactly(
                new IndicatorPoint("2026-12-21", 4.38), new IndicatorPoint("2026-12-24", -0.05));
        server.verify();
    }

    @Test
    void failuresBecomeAnEmptySeries() {
        server.expect(requestTo(Matchers.containsString("DGS10"))).andRespond(withServerError());
        server.expect(requestTo(Matchers.containsString("DGS2")))
                .andRespond(withSuccess("<html>", MediaType.TEXT_HTML));
        FredClient client = client("key");
        assertThat(client.fetchSeries("DGS10", START)).isEmpty();
        assertThat(client.fetchSeries("DGS2", START)).isEmpty();
    }

    @Test
    void withoutAKeyNothingIsRequested() {
        assertThat(client("").fetchSeries("DGS10", START)).isEmpty();
        server.verify(); // 기대한 요청이 없으므로 호출이 있었다면 fetchSeries 안에서 실패합니다.
        assertThat(client("").isConfigured()).isFalse();
    }
}
