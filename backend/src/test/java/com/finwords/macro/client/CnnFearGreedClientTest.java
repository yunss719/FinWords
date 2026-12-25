package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.client.CnnFearGreedClient.FearGreedSnapshot;
import com.finwords.macro.config.MacroProperties;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CnnFearGreedClientTest {

    private static final String URL = "https://cnn.test/fg";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final CnnFearGreedClient client = new CnnFearGreedClient(builder, new ObjectMapper(), new MacroProperties(
            null, null, new MacroProperties.CnnProperties(URL), null, null, null));

    @Test
    void readsTheScoreWithItsKstDate() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                {"fear_and_greed":{"score":41.6,"previous_close":44.1,"rating":"fear",
                 "timestamp":"2026-12-23T20:59:57+00:00"}}
                """, MediaType.APPLICATION_JSON));
        assertThat(client.fetchCurrent())
                .contains(new FearGreedSnapshot(41.6, 44.1, "fear", LocalDate.of(2026, 12, 24)));
    }

    @Test
    void botBlockIsAcceptedAsMissingWithoutRetry() {
        server.expect(ExpectedCount.once(), requestTo(URL)).andRespond(withStatus(HttpStatus.I_AM_A_TEAPOT));
        assertThat(client.fetchCurrent()).isEmpty();
        server.verify();
    }

    @Test
    void bodyWithoutAScoreIsMissing() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"fear_and_greed\":{}}", MediaType.APPLICATION_JSON));
        assertThat(client.fetchCurrent()).isEmpty();
    }
}
