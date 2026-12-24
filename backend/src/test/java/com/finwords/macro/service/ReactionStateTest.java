package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.service.MacroSimulatorService.ReactionState;
import com.finwords.macro.service.SeriesMath.Direction;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReactionStateTest {

    @ParameterizedTest
    @CsvSource({
            "90, UP, 상승",
            "90, DOWN, 하락",
            "10, UP, 상승",
            "10, DOWN, 하락",
            "50, UP, 상승",
            "90, FLAT, 보합",
            "50, FLAT, 보합",
    })
    void statusText(int percentile, Direction direction, String expected) {
        assertThat(new ReactionState(percentile, direction, MacroThresholds.none()).statusText())
                .isEqualTo(expected);
    }
}
