package com.finwords.macro.client;

import static com.finwords.macro.client.YahooFinanceClient.Rollover.ROLLED;
import static com.finwords.macro.client.YahooFinanceClient.Rollover.SAME_CONTRACT;
import static com.finwords.macro.client.YahooFinanceClient.Rollover.UNKNOWN;
import static org.assertj.core.api.Assertions.assertThat;

import com.finwords.macro.client.YahooFinanceClient.Rollover;
import com.finwords.macro.model.IndicatorPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 별도 설명이 없는 값은 2026-12-25에 받은 실제 Yahoo 종가입니다. */
class FuturesRolloverTest {

    private final List<String> requested = new ArrayList<>();

    private Rollover detect(String symbol, List<IndicatorPoint> continuous, Map<String, List<IndicatorPoint>> contracts) {
        return YahooFinanceClient.detectRollover(symbol, continuous, contract -> {
            requested.add(contract);
            return contracts.getOrDefault(contract, List.of());
        });
    }

    private static List<IndicatorPoint> days(String d1, double v1, String d2, double v2) {
        return List.of(new IndicatorPoint(d1, v1), new IndicatorPoint(d2, v2));
    }

    @Test
    void brentMovingToTheNextContractIsARollover() {
        // 연속물 -0.9%, 실제 2월물은 +4.8% (90.44 -> 94.79). 1월물은 11/30 만기로 자료가 끝납니다.
        assertThat(detect("BZ=F", days("2026-11-30", 95.66, "2026-12-01", 94.79), Map.of(
                "BZF27.NYM", List.of(new IndicatorPoint("2026-11-30", 95.66)),
                "BZG27.NYM", days("2026-11-30", 90.44, "2026-12-01", 94.79),
                "BZH27.NYM", days("2026-11-30", 87.96, "2026-12-01", 92.18)))).isEqualTo(ROLLED);
    }

    @Test
    void rolloverWithinTheMonthIsFoundByPriceAlone() {
        // 90.65(2월물) -> 88.45(3월물): 가짜 -2.43%
        assertThat(detect("BZ=F", days("2026-12-22", 90.65, "2026-12-23", 88.45), Map.of(
                "BZG27.NYM", days("2026-12-22", 90.65, "2026-12-23", 90.80),
                "BZH27.NYM", days("2026-12-22", 88.30, "2026-12-23", 88.45)))).isEqualTo(ROLLED);
        // 금: 12월물에서 1월물을 건너뛰고 2월물로
        assertThat(detect("GC=F", days("2026-11-27", 3639.6, "2026-11-30", 3665.8), Map.of(
                "GCZ26.CMX", days("2026-11-27", 3639.6, "2026-11-30", 3637.7),
                "GCF27.CMX", days("2026-11-27", 3655.3, "2026-11-30", 3652.6),
                "GCG27.CMX", days("2026-11-27", 3668.5, "2026-11-30", 3665.8)))).isEqualTo(ROLLED);
    }

    @Test
    void realCrashInsideOneContractIsKept() {
        // 2026-12-11 브렌트 -6.0%: 2월물 안에서 실제로 움직인 날. 첫 후보에서 바로 확인됩니다.
        assertThat(detect("BZ=F", days("2026-12-10", 90.18, "2026-12-11", 84.77), Map.of(
                "BZG27.NYM", days("2026-12-10", 90.18, "2026-12-11", 84.77),
                "BZH27.NYM", days("2026-12-10", 88.17, "2026-12-11", 83.04)))).isEqualTo(SAME_CONTRACT);
        assertThat(requested).containsExactly("BZG27.NYM");
        // 급락폭이 두 월물의 가격 차이와 비슷해도 같은 월물이면 실제 변화입니다. (가상 값)
        assertThat(detect("BZ=F", days("2026-12-22", 90.65, "2026-12-23", 88.45), Map.of(
                "BZG27.NYM", days("2026-12-22", 90.65, "2026-12-23", 88.45),
                "BZH27.NYM", days("2026-12-22", 88.45, "2026-12-23", 86.20)))).isEqualTo(SAME_CONTRACT);
    }

    @Test
    void smallQuoteDriftDuringTheSessionIsNotARollover() {
        // 구리: 12월물과 1월물은 0.12%밖에 차이 나지 않습니다. 몇 초 사이 움직인 값(가상)은 교체가 아닙니다.
        assertThat(detect("HG=F", days("2026-12-23", 5.411, "2026-12-24", 5.459), Map.of(
                "HGZ26.CMX", days("2026-12-23", 5.411, "2026-12-24", 5.455),
                "HGF27.CMX", days("2026-12-23", 5.419, "2026-12-24", 5.4615)))).isEqualTo(SAME_CONTRACT);
    }

    @Test
    void unverifiableChangesAreNotBlockedExceptWhenBrentMustHaveRolled() {
        assertThat(detect("BZ=F", days("2026-12-10", 90.18, "2026-12-11", 84.77), Map.of())).isEqualTo(UNKNOWN);
        assertThat(detect("GC=F", days("2026-11-30", 3665.8, "2026-12-01", 3627.7), Map.of())).isEqualTo(UNKNOWN);
        assertThat(detect("BZ=F", days("2026-11-30", 95.66, "2026-12-01", 94.79), Map.of())).isEqualTo(ROLLED);
        assertThat(detect("^GSPC", days("2026-11-30", 1, "2026-12-01", 2), Map.of())).isEqualTo(UNKNOWN);
    }
}
