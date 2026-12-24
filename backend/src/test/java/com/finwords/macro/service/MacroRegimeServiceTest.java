package com.finwords.macro.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.model.RegimeAssessment;
import org.junit.jupiter.api.Test;

class MacroRegimeServiceTest {

    private static final MacroThresholds.TradeBands BANDS = new MacroThresholds.TradeBands(787, 2244);

    private final MacroRegimeService service = new MacroRegimeService();

    @Test
    void tradeUncertaintyCountsOnlyAboveItsThreshold() {
        RegimeAssessment calm = service.assess(2.87, 3.57, -0.43, 1274, BANDS, 16, 50, 0.5);
        RegimeAssessment tense = service.assess(2.87, 3.57, -0.43, 3000, BANDS, 16, 50, 0.5);

        assertThat(calm.code()).isNotEqualTo("STAGFLATION_WATCH");
        assertThat(calm.keyDrivers()).noneMatch(d -> d.contains("EPUTRADE"));
        assertThat(tense.code()).isEqualTo("STAGFLATION_WATCH");
        assertThat(tense.riskScore()).isEqualTo(calm.riskScore() + 12);
    }

    @Test
    void highRealYieldIsNeverGoldilocks() {
        assertThat(service.assess(2.87, 3.0, -0.5, 100, BANDS, 14, 60, 0.5).code()).isEqualTo("REFLATION");
        assertThat(service.assess(1.5, 3.0, -0.5, 100, BANDS, 14, 60, 0.5).code()).isEqualTo("GOLDILOCKS");
    }

    @Test
    void titlesUsePlainWords() {
        assertThat(service.assess(1.5, 3.0, -0.5, 100, BANDS, 14, 60, 0.5).title()).isEqualTo("안정 · 성장");
        assertThat(service.assess(2.87, 3.0, -0.5, 100, BANDS, 14, 60, 0.5).title()).isEqualTo("중립 · 혼조");
        assertThat(service.assess(2.87, 3.0, -0.5, 3000, BANDS, 14, 60, 0.5).title()).isEqualTo("물가·관세 부담");
        assertThat(service.assess(2.87, 4.5, -0.5, 100, BANDS, 14, 60, 0.5).title()).isEqualTo("위험 회피 · 경계");
    }
}
