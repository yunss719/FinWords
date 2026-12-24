package com.finwords.macro.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.model.IndicatorPoint;
import org.junit.jupiter.api.Test;

class OecdCliClientTest {

    @Test
    void parsesAndSortsByMonth() {
        var result = OecdCliClient.parse("""
                DATAFLOW,REF_AREA,TIME_PERIOD,OBS_VALUE,OBS_STATUS
                X,G20,2026-11,99.8069,A
                X,CHN,2026-11,96.49113,A
                X,G20,2026-10,99.91122,A
                X,G20,2026-09,,M
                """);
        assertThat(result.get("G20")).containsExactly(
                new IndicatorPoint("2026-10-01", 99.91122), new IndicatorPoint("2026-11-01", 99.8069));
        assertThat(result.get("CHN")).hasSize(1);
    }
}
