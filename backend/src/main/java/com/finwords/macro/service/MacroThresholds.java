package com.finwords.macro.service;

import com.finwords.macro.model.IndicatorPoint;
import java.util.List;
import java.util.Locale;

/**
 * 절대 위험 기준. 국면 판정, 지표 카드, 연쇄 반응 색이 모두 이 기준을 함께 써서 서로 어긋나지 않게 합니다.
 */
final class MacroThresholds {

    /** @param rule 화면에 표시할 판정 기준 설명 */
    record Signal(String level, String text, String rule) {
        boolean isRisk() {
            return "RISK".equals(level);
        }

        boolean isBurden() {
            return isRisk() || "WARNING".equals(level);
        }
    }

    static final double REAL_YIELD_BURDEN = 2.0;
    static final double HY_SPREAD_WIDE = 3.8;
    static final double HY_SPREAD_CRISIS = 4.5;
    static final double VIX_CAUTION = 18;
    static final double VIX_FEAR = 25;

    static final int TRADE_UNCERTAINTY_YEARS = 10;

    /**
     * 무역 불확실성 구간. 2025년 이후 지수 수준이 수십 배 뛰어 고정값은 금세 낡으므로 최근 10년 분포를 따라갑니다.
     *
     * @param elevated 상위 25% 경계. 평상시보다 높다는 표시만 하고 국면 판정에는 쓰지 않습니다.
     * @param alert 상위 10% 경계. 국면 판정에 반영됩니다.
     */
    record TradeBands(double elevated, double alert) {
        /** 10년 시계열을 받지 못했을 때의 값 (2016-11 ~ 2026-10 분포) */
        static final TradeBands FALLBACK = new TradeBands(790, 2240);

        static TradeBands from(List<IndicatorPoint> tenYears) {
            return new TradeBands(SeriesMath.quantile(tenYears, 0.75), SeriesMath.quantile(tenYears, 0.90));
        }
    }

    private MacroThresholds() {}

    static Signal realYield(double v) {
        String rule = "2% 이상이면 주의";
        return v >= REAL_YIELD_BURDEN
                ? new Signal("WARNING", "주의", rule)
                : new Signal("POSITIVE", "안정", rule);
    }

    static Signal hySpread(double v) {
        String rule = "3.8% 미만 안정 · 4.5% 이상 위험";
        if (v >= HY_SPREAD_CRISIS) {
            return new Signal("RISK", "위험", rule);
        }
        return v >= HY_SPREAD_WIDE
                ? new Signal("WARNING", "주의", rule)
                : new Signal("POSITIVE", "안정", rule);
    }

    static Signal nfci(double v) {
        String rule = "0 이하 안정(완화) · 0 초과 위험(긴축)";
        return v > 0 ? new Signal("RISK", "위험", rule) : new Signal("POSITIVE", "안정", rule);
    }

    static Signal vix(double v) {
        String rule = "18 이상 주의 · 25 이상 위험";
        if (v >= VIX_FEAR) {
            return new Signal("RISK", "위험", rule);
        }
        return v >= VIX_CAUTION
                ? new Signal("WARNING", "주의", rule)
                : new Signal("POSITIVE", "안정", rule);
    }

    static Signal dollarIndex(double v) {
        String rule = "106 이상이면 주의 (강달러 부담)";
        return v >= 106 ? new Signal("WARNING", "주의", rule) : new Signal("NEUTRAL", "보통", rule);
    }

    static Signal tradeUncertainty(double v, TradeBands bands) {
        String rule = String.format(Locale.US, "최근 10년 상위 10%%(%,.0f) 이상이면 주의", bands.alert());
        if (v >= bands.alert()) {
            return new Signal("WARNING", "주의", rule);
        }
        return new Signal("NEUTRAL", "보통", rule);
    }

    /** WTI 주의 기준 85달러에 통상적인 브렌트 프리미엄(약 5달러)을 더한 값입니다. */
    static Signal brent(double v) {
        String rule = "90달러 이상이면 주의 (물가 부담)";
        return v >= 90 ? new Signal("WARNING", "주의", rule) : new Signal("NEUTRAL", "보통", rule);
    }

    static Signal corePce(double yoy) {
        String rule = "연준 목표 2% · 2.3% 이하 안정 · 3% 이상 주의";
        if (yoy >= 3.0) {
            return new Signal("WARNING", "주의", rule);
        }
        return yoy > 2.3
                ? new Signal("NEUTRAL", "보통", rule)
                : new Signal("POSITIVE", "안정", rule);
    }

    /**
     * @param riseFromLow 실업률이 최근 1년 최저치보다 오른 폭(%p). 0.5%p 이상이면 침체 초입에 흔한 상승폭입니다.
     * @param payroll3m 비농업 고용 3개월 평균 증감(천 명)
     */
    static Signal employment(double riseFromLow, double payroll3m) {
        String rule = "실업률이 1년 최저보다 0.5%p 이상 오르면 위험 · 고용 감소 시 주의";
        if (riseFromLow >= 0.5 - 1e-9) {
            return new Signal("RISK", "위험", rule);
        }
        if (payroll3m < 0) {
            return new Signal("WARNING", "주의", rule);
        }
        return payroll3m >= 100
                ? new Signal("POSITIVE", "안정", rule)
                : new Signal("NEUTRAL", "보통", rule);
    }

    /** OECD가 쓰는 4국면(100 = 장기 추세, 방향 = 직전 달 대비)을 따릅니다. */
    static Signal leadingIndicator(double v, double change) {
        String rule = "100 = 장기 추세 · 100 미만에서 하락하면 위축";
        boolean rising = change > 0;
        if (v >= 100) {
            return rising ? new Signal("POSITIVE", "확장", rule) : new Signal("NEUTRAL", "둔화", rule);
        }
        return rising ? new Signal("NEUTRAL", "회복", rule) : new Signal("WARNING", "위축", rule);
    }

    static Signal none() {
        return new Signal("NEUTRAL", "참고", "합의된 절대 기준이 없어 색을 쓰지 않음");
    }
}
