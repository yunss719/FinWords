package com.finwords.macro.service;

import static com.finwords.macro.service.MacroThresholds.corePce;
import static com.finwords.macro.service.MacroThresholds.dollarIndex;
import static com.finwords.macro.service.MacroThresholds.employment;
import static com.finwords.macro.service.MacroThresholds.hySpread;
import static com.finwords.macro.service.MacroThresholds.leadingIndicator;
import static com.finwords.macro.service.MacroThresholds.nfci;
import static com.finwords.macro.service.MacroThresholds.realYield;
import static com.finwords.macro.service.MacroThresholds.tradeUncertainty;
import static com.finwords.macro.service.MacroThresholds.vix;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MacroThresholdsTest {

    @Test
    void badgeTextAtEachBoundary() {
        assertThat(realYield(1.99).text()).isEqualTo("안정");
        assertThat(realYield(2.0).text()).isEqualTo("주의");
        assertThat(dollarIndex(105.9).text()).isEqualTo("보통");
        assertThat(dollarIndex(106).text()).isEqualTo("주의");
        assertThat(hySpread(3.79).text()).isEqualTo("안정");
        assertThat(hySpread(3.8).text()).isEqualTo("주의");
        assertThat(hySpread(4.5).text()).isEqualTo("위험");
        assertThat(MacroThresholds.brent(89.9).text()).isEqualTo("보통");
        assertThat(MacroThresholds.brent(90).text()).isEqualTo("주의");
        assertThat(corePce(2.3).text()).isEqualTo("안정");
        assertThat(corePce(2.4).text()).isEqualTo("보통");
        assertThat(corePce(3.0).text()).isEqualTo("주의");
        assertThat(employment(0.1, 100).text()).isEqualTo("안정");
        assertThat(employment(0.1, 99).text()).isEqualTo("보통");
        assertThat(employment(0.1, -1).text()).isEqualTo("주의");
        assertThat(employment(0.5, 100).text()).isEqualTo("위험");
        assertThat(leadingIndicator(100, 0.1).text()).isEqualTo("확장");
        assertThat(leadingIndicator(100, -0.1).text()).isEqualTo("둔화");
        assertThat(leadingIndicator(99, 0.1).text()).isEqualTo("회복");
        assertThat(leadingIndicator(99, -0.1).text()).isEqualTo("위축");
        assertThat(vix(17.9).text()).isEqualTo("안정");
        assertThat(vix(18).text()).isEqualTo("주의");
        assertThat(vix(25).text()).isEqualTo("위험");
        assertThat(nfci(0).text()).isEqualTo("안정");
        assertThat(nfci(0.01).text()).isEqualTo("위험");
        assertThat(MacroThresholds.move(99.9).text()).isEqualTo("안정");
        assertThat(MacroThresholds.move(100).text()).isEqualTo("주의");
        assertThat(MacroThresholds.move(120).text()).isEqualTo("위험");
        assertThat(MacroThresholds.policyExpectation(0.24).text()).isEqualTo("동결 기대");
        assertThat(MacroThresholds.policyExpectation(0.25).text()).isEqualTo("인상 기대");
        assertThat(MacroThresholds.policyExpectation(-0.25).text()).isEqualTo("인하 기대");
        assertThat(MacroThresholds.none().text()).isEqualTo("참고");
    }

    @Test
    void tradeUncertaintyTextAndRuleUseTheSameWord() {
        MacroThresholds.TradeBands bands = new MacroThresholds.TradeBands(790, 2240);
        assertThat(tradeUncertainty(789, bands).text()).isEqualTo("보통");
        assertThat(tradeUncertainty(790, bands).text()).isEqualTo("보통");
        assertThat(tradeUncertainty(2240, bands).text()).isEqualTo("주의");
        assertThat(tradeUncertainty(2240, bands).rule()).isEqualTo("최근 10년 상위 10%(2,240) 이상이면 주의");
    }
}
