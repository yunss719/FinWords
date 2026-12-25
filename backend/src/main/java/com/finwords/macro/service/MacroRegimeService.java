package com.finwords.macro.service;

import com.finwords.macro.model.RegimeAssessment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 거시 지표를 스트레스 점수(0~100)와 4국면으로 요약합니다.
 *
 * <p>점수는 지표마다 '평온' 값을 0, '스트레스' 값을 1로 놓고 직선으로 환산한 뒤, 실제로 수집된 지표의 비중으로만 가중
 * 평균한 값입니다. 기준값은 {@link MacroThresholds}의 주의·위험 경계가 0.4~0.75 부근에 오도록 잡고 2025-12 ~ 2026-12
 * 실제 자료로 확인했습니다.
 */
@Service
public class MacroRegimeService {

    /** 이 점수부터는 개별 경고와 무관하게 위험 회피 국면으로 봅니다. */
    static final double HIGH_STRESS = 65;

    /** '안정 · 성장'으로 볼 수 있는 최대 점수 */
    static final double LOW_STRESS = 35;

    /** 관세 부담은 발표 후 한 반감기(30일) 이내의 자료일 때만 국면 규칙에 씁니다. */
    private static final double FRESH_TRADE_WEIGHT = 0.5;

    /** 판정에 필요한 최소 수집률(%). 가중치 기준입니다. */
    static final int MIN_COVERAGE_PCT = 60;

    /** 이 가운데 둘 이상을 확인하지 못하면 국면을 말하지 않습니다. */
    private static final List<Factor> CORE_AXES = List.of(Factor.REAL_YIELD, Factor.CORE_PCE, Factor.CREDIT);

    private static final String TRADE_BURDEN = "관세";

    enum Factor {
        REAL_YIELD("실질금리", "%.2f%%", 14, 1.0, 3.0),
        CREDIT("하이일드 스프레드", "%.2f%%", 16, 3.0, 5.0),
        FINANCIAL_CONDITIONS("금융여건 NFCI", "%+.2f", 10, -0.6, 0.2),
        VIX("VIX", "%.1f", 12, 14, 30),
        BOND_VOLATILITY("채권 변동성 MOVE", "%.0f", 8, 70, 140),
        CORE_PCE("근원 PCE", "%.1f%%", 10, 2.0, 4.0),
        CPI("CPI", "%.1f%%", 6, 2.0, 4.5),
        DOLLAR("달러인덱스", "%.1f", 6, 98, 112),
        BRENT("브렌트유", "$%.1f", 6, 70, 120),
        LEADING_INDEX("OECD 선행지수", "%.1f", 5, 100.5, 99.0),
        /** 최근 1년 최저치보다 오른 폭(%p) */
        UNEMPLOYMENT_RISE("실업률 1년 저점 대비", "%+.1f%%p", 5, 0.0, 0.7),
        PAYROLLS("비농업 고용 3개월 평균", "%+.0fK", 4, 150, -100),
        TERM_SPREAD("장단기 금리차", "%+.2f%%p", 4, 1.0, -0.5),
        /** 평온·스트레스 값은 고정하지 않고 최근 10년 분포에서 가져옵니다. */
        TRADE("무역 불확실성", "%,.0f", 6, Double.NaN, Double.NaN),
        FEAR_GREED("CNN 공포·탐욕", "%.0f", 4, 50, 10);

        final String label;
        private final String format;
        private final double weight;
        private final double calm;
        private final double stressed;

        Factor(String label, String format, double weight, double calm, double stressed) {
            this.label = label;
            this.format = format;
            this.weight = weight;
            this.calm = calm;
            this.stressed = stressed;
        }

        String describe(double value) {
            return label + " " + String.format(Locale.US, format, value);
        }
    }

    /**
     * @param values 실제로 수집한 값. 미수집(샘플) 지표는 넣지 않거나 null로 둡니다.
     * @param tradeWeight 무역 불확실성 자료의 감쇠 비중(0~1). 발표 후 오래될수록 작아집니다.
     */
    record Inputs(Map<Factor, Double> values, MacroThresholds.TradeBands tradeBands, double tradeWeight) {
        Double get(Factor factor) {
            return values.get(factor);
        }
    }

    private record Contribution(Factor factor, double value, double points) {}

    public RegimeAssessment assess(Inputs in) {
        List<Factor> missing = Arrays.stream(Factor.values()).filter(f -> in.get(f) == null).toList();
        List<Contribution> contributions = contributions(in);
        double coverage = coverage(in);
        int coveragePct = (int) Math.floor(coverage + 1e-9); // 59.9%가 60%로 보이지 않게 내림합니다.
        double score = contributions.stream().mapToDouble(Contribution::points).sum();
        int riskScore = (int) Math.round(score);
        if (coverage < MIN_COVERAGE_PCT || CORE_AXES.stream().filter(missing::contains).count() >= 2) {
            return insufficient(in, missing, riskScore, coveragePct);
        }

        List<String> drivers = new ArrayList<>(contributions.stream()
                .filter(c -> Math.round(c.points()) > 0)
                .sorted(Comparator.comparingDouble(Contribution::points).reversed())
                .limit(4)
                .map(c -> c.factor().describe(c.value()) + " (+" + Math.round(c.points()) + "점)")
                .toList());
        if (!missing.isEmpty()) {
            drivers.add(exclusionNote(missing));
        }

        List<String> squeeze = squeezeSignals(in);
        boolean severe = atLeast(in, Factor.CREDIT, MacroThresholds.HY_SPREAD_CRISIS)
                || atLeast(in, Factor.FINANCIAL_CONDITIONS, 0.25);
        if (score >= HIGH_STRESS || severe || squeeze.size() >= 2) {
            String evidence = squeeze.isEmpty()
                    ? "여러 지표의 부담이 동시에 높습니다."
                    : "경색 신호: " + String.join(", ", squeeze) + ".";
            return new RegimeAssessment("RECESSION_RISK", "위험 회피 · 경계",
                    evidence + " 방어적 자산 배분과 현금 비중 점검이 필요한 구간입니다.",
                    "RISK", riskScore, drivers, coveragePct);
        }

        List<Burden> burdens = burdens(in);
        if (burdens.size() >= 2) {
            return new RegimeAssessment("STAGFLATION_WATCH",
                    burdens.stream().map(Burden::name).collect(Collectors.joining("·")) + " 부담",
                    "기준을 넘은 부담: " + burdens.stream().map(Burden::evidence).collect(Collectors.joining(", "))
                            + ". 금리 인하 여력과 자산 가격 상단을 함께 누르는 구간입니다."
                            + (squeeze.isEmpty() ? " 신용·변동성 경색 신호는 없습니다." : " 경색 신호: " + squeeze.get(0) + "."),
                    "WARNING", riskScore, drivers, coveragePct);
        }

        // 관세만 높은 때는 금리·물가·신용·변동성이 실제로 안정이므로 국면을 막지 않고 문구로 알립니다.
        boolean onlyTrade = burdens.stream().allMatch(b -> TRADE_BURDEN.equals(b.name()));
        if (score <= LOW_STRESS && onlyTrade && squeeze.isEmpty() && stabilityConfirmed(in)) {
            return new RegimeAssessment("GOLDILOCKS", "안정 · 성장",
                    "금리·물가·신용·변동성이 모두 안정 범위 안에 있어 위험자산에 우호적인 구간입니다."
                            + (burdens.isEmpty() ? "" : " 다만 " + burdens.get(0).evidence() + " 수준은 높습니다."),
                    "POSITIVE", riskScore, drivers, coveragePct);
        }

        String single = Stream.concat(burdens.stream().map(Burden::evidence), squeeze.stream())
                .collect(Collectors.joining(", "));
        return new RegimeAssessment("REFLATION", "중립 · 혼조",
                (single.isEmpty() ? "뚜렷한 위험 신호는 없지만" : "부담 신호가 일부에 그치고(" + single + ")")
                        + " 지표별 온도 차가 있어 금리 방향과 경기 흐름을 함께 확인해야 합니다.",
                "NEUTRAL", riskScore, drivers, coveragePct);
    }

    /** 자료가 모자라면 국면 이름은 붙이지 않되, 실제로 확인한 경색·부담 신호는 숨기지 않습니다. */
    private static RegimeAssessment insufficient(
            Inputs in, List<Factor> missing, int riskScore, int coveragePct) {
        List<String> squeeze = squeezeSignals(in);
        List<String> drivers = new ArrayList<>();
        squeeze.forEach(s -> drivers.add("경색 신호: " + s));
        burdens(in).forEach(b -> drivers.add("부담 신호: " + b.evidence()));
        drivers.add(exclusionNote(missing));
        String summary = coveragePct == 0
                ? "국면 판정에 필요한 지표를 아직 수집하지 못했습니다."
                : "판정에 쓰는 지표의 " + coveragePct + "%만 수집했거나 금리·물가·신용 중 둘 이상이 빠져 국면을 판정하지 않습니다."
                        + (squeeze.isEmpty() ? "" : " 다만 수집된 자료에 경색 신호가 있습니다: "
                                + String.join(", ", squeeze) + ".");
        return new RegimeAssessment(
                "INSUFFICIENT_DATA", "판정 보류", summary, "NEUTRAL", riskScore, drivers, coveragePct);
    }

    private static double coverage(Inputs in) {
        double total = Arrays.stream(Factor.values()).mapToDouble(f -> f.weight).sum();
        return 100 * Arrays.stream(Factor.values())
                .filter(f -> in.get(f) != null).mapToDouble(f -> f.weight).sum() / total;
    }

    /** 수집된 지표별 점수. 모두 더하면 0~100의 종합 스트레스가 됩니다. */
    private static List<Contribution> contributions(Inputs in) {
        double totalWeight = Arrays.stream(Factor.values())
                .filter(f -> in.get(f) != null).mapToDouble(f -> weight(f, in)).sum();
        if (totalWeight <= 0) {
            return List.of();
        }
        return Arrays.stream(Factor.values())
                .filter(f -> in.get(f) != null)
                .map(f -> new Contribution(f, in.get(f), 100 * weight(f, in) * stress(f, in) / totalWeight))
                .toList();
    }

    private static double weight(Factor f, Inputs in) {
        return f == Factor.TRADE ? f.weight * in.tradeWeight() : f.weight;
    }

    private static double stress(Factor f, Inputs in) {
        double calm = f == Factor.TRADE ? in.tradeBands().elevated() : f.calm;
        double stressed = f == Factor.TRADE ? in.tradeBands().alert() * 1.5 : f.stressed;
        // 무역은 분포에서 가져온 경계라 뒤집히거나 겹칠 수 있습니다. 그때는 판단 기준이 없는 것으로 봅니다.
        return f == Factor.TRADE && stressed <= calm ? 0 : stress(in.get(f), calm, stressed);
    }

    /** 평온 값은 0, 스트레스 값은 1. 낮을수록 나쁜 지표는 calm이 stressed보다 큽니다. 두 값이 같으면 0입니다. */
    static double stress(double value, double calm, double stressed) {
        double ratio = (value - calm) / (stressed - calm);
        return Double.isFinite(ratio) ? Math.max(0, Math.min(1, ratio)) : 0;
    }

    /** 신용·유동성·고용·주식 변동성·채권 변동성 경색 신호. 둘 이상 겹치면 위험 회피 국면입니다. */
    private static List<String> squeezeSignals(Inputs in) {
        return Stream.of(
                signal(in, Factor.CREDIT, MacroThresholds.HY_SPREAD_WIDE),
                signal(in, Factor.FINANCIAL_CONDITIONS, Math.nextUp(0.0)),
                signal(in, Factor.UNEMPLOYMENT_RISE, MacroThresholds.UNEMPLOYMENT_RISE_RISK),
                signal(in, Factor.VIX, MacroThresholds.VIX_FEAR),
                signal(in, Factor.BOND_VOLATILITY, MacroThresholds.MOVE_CAUTION)
        ).filter(Objects::nonNull).toList();
    }

    private record Burden(String name, String evidence) {}

    /** 금리·물가·유가·관세 부담. 둘 이상 겹치면 부담 국면입니다. PCE와 CPI는 같은 물가 하나로 셉니다. */
    private static List<Burden> burdens(Inputs in) {
        List<Burden> result = new ArrayList<>();
        String rate = signal(in, Factor.REAL_YIELD, MacroThresholds.REAL_YIELD_BURDEN);
        if (rate != null) {
            result.add(new Burden("고금리", rate));
        }
        String prices = Stream.of(
                signal(in, Factor.CORE_PCE, MacroThresholds.CORE_PCE_HIGH),
                signal(in, Factor.CPI, MacroThresholds.CPI_HIGH)
        ).filter(Objects::nonNull).collect(Collectors.joining(", "));
        if (!prices.isEmpty()) {
            result.add(new Burden("물가", prices));
        }
        String oil = signal(in, Factor.BRENT, MacroThresholds.BRENT_HIGH);
        if (oil != null) {
            result.add(new Burden("고유가", oil));
        }
        String trade = signal(in, Factor.TRADE, in.tradeBands().alert());
        if (trade != null && in.tradeWeight() >= FRESH_TRADE_WEIGHT) {
            result.add(new Burden(TRADE_BURDEN, trade));
        }
        return result;
    }

    /** '안정 · 성장'이라고 말하려면 네 축을 실제로 확인했고, 성장 지표가 약해지고 있지 않아야 합니다. */
    private static boolean stabilityConfirmed(Inputs in) {
        return in.get(Factor.REAL_YIELD) != null
                && in.get(Factor.CORE_PCE) != null
                && in.get(Factor.CREDIT) != null
                && in.get(Factor.VIX) != null
                && in.get(Factor.VIX) < MacroThresholds.VIX_CAUTION
                && (in.get(Factor.PAYROLLS) == null || in.get(Factor.PAYROLLS) >= 0)
                && (in.get(Factor.LEADING_INDEX) == null || in.get(Factor.LEADING_INDEX) >= 100);
    }

    private static boolean atLeast(Inputs in, Factor factor, double threshold) {
        return in.get(factor) != null && in.get(factor) >= threshold;
    }

    private static String signal(Inputs in, Factor factor, double threshold) {
        return atLeast(in, factor, threshold) ? factor.describe(in.get(factor)) : null;
    }

    private static String exclusionNote(List<Factor> missing) {
        return "일부 지표 미수집으로 판정에서 제외 ("
                + missing.stream().map(f -> f.label).collect(Collectors.joining(", ")) + ")";
    }
}
