package com.finwords.macro.leading;

import com.finwords.macro.leading.LeadingSignals.State;
import com.finwords.macro.model.LeadingResponse.Half;
import com.finwords.macro.model.LeadingResponse.Horizon;
import com.finwords.macro.model.LeadingResponse.Interval;
import com.finwords.macro.model.LeadingResponse.Score;
import com.finwords.macro.model.LeadingResponse.Validation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * {@code 악화} 신호가 과거에 시장 불안보다 앞섰는지 확인합니다.
 *
 * <p>정의와 상수는 성적을 보기 전에 정했습니다. 하루 단위 표본은 앞날 구간이 서로 겹치므로, 구간 추정은 블록
 * 부트스트랩으로 하고 표본 수는 이어진 신호를 묶은 사건 수로 판단합니다.
 */
final class LeadingValidation {

    /** 악화 정의 1: VIX가 신호일보다 5 이상 올라 25 이상(이 앱의 VIX 위험 기준)이 됨 */
    static final double VIX_LEVEL = 25.0;
    static final double VIX_RISE = 5.0;

    /** 악화 정의 2: Baa 회사채 금리차가 신호일보다 0.25%p 이상 벌어짐 */
    static final double CREDIT_RISE = 0.25;

    /** 이 거래일 수 안에 다시 켜진 신호는 새 사건이 아니라 같은 사건으로 봅니다. */
    static final int EPISODE_GAP = LeadingSignals.MONTH;

    /** 신호가 3개월 변화를 보므로 3개월 뒤 결과로 신뢰 등급을 정합니다. */
    static final int PRIMARY_HORIZON = LeadingSignals.QUARTER;

    /** 앞날 구간이 겹치는 길이(최대 63거래일)의 두 배를 한 블록으로 묶어 다시 뽑습니다. */
    static final int BLOCK = 2 * LeadingSignals.QUARTER;
    static final int RESAMPLES = 5000;
    static final long SEED = 20261225L;

    /** 사건이 이보다 적으면 우연과 구분하기 어렵다고 봅니다. */
    static final int MIN_EPISODES = 10;

    /** 하루의 신호와 그 뒤의 결과. {@code day}는 달력상 위치입니다. */
    record Sample(int day, LocalDate date, boolean signal, boolean alternative, boolean stress) {}

    private LeadingValidation() {}

    /** @param credit 비어 있으면 VIX만으로 판단합니다. @return 평가할 날이 없으면 null */
    static Validation validate(LeadingSignals signals, PriceSeries vix, PriceSeries credit) {
        if (vix.isEmpty()) {
            return null;
        }
        List<Horizon> horizons = new ArrayList<>();
        for (int days : List.of(LeadingSignals.MONTH, LeadingSignals.QUARTER)) {
            List<Sample> samples = samples(signals, vix, credit, days);
            if (samples.isEmpty()) {
                return null;
            }
            horizons.add(horizon(samples, days));
        }
        Horizon primary = horizons.stream().filter(Horizon::primary).findFirst().orElseThrow();
        List<String> reasons = shortfalls(primary.signal());
        return new Validation(
                reasons.isEmpty() ? "VERIFIED" : "REFERENCE",
                reasons,
                !credit.isEmpty(),
                "VIX가 신호일보다 %.0f 이상 올라 %.0f 이상이 됨".formatted(VIX_RISE, VIX_LEVEL)
                        + (credit.isEmpty() ? "" : ", 또는 회사채(Baa)와 국채의 금리차가 %.2f%%p 이상 벌어짐".formatted(CREDIT_RISE)),
                "S&P 500(SPY)이 200일 평균 아래",
                horizons);
    }

    static List<Sample> samples(LeadingSignals signals, PriceSeries vix, PriceSeries credit, int horizon) {
        List<Sample> samples = new ArrayList<>();
        for (int day = 0; day + horizon < signals.days(); day++) {
            Boolean marketAbove = signals.aboveAverage(LeadingUniverse.MARKET, day);
            State verdict = signals.assess(day).verdict();
            Boolean stress = stressWithin(signals.date(day), signals.date(day + horizon), vix, credit);
            if (marketAbove != null && verdict != State.WITHHELD && stress != null) {
                samples.add(new Sample(day, signals.date(day), verdict == State.WORSENING, !marketAbove, stress));
            }
        }
        return samples;
    }

    /** {@code from} 다음 날부터 {@code to}까지 악화가 있었는지. 결과를 끝까지 볼 수 없으면 null입니다. */
    static Boolean stressWithin(LocalDate from, LocalDate to, PriceSeries vix, PriceSeries credit) {
        Double vixNow = vix.asOf(from);
        if (vixNow == null || vix.lastDate().isBefore(to)) {
            return null;
        }
        double vixPeak = vix.maxAfter(from, to).orElse(vixNow);
        boolean stress = vixPeak >= VIX_LEVEL && vixPeak - vixNow >= VIX_RISE;
        if (credit.isEmpty()) {
            return stress;
        }
        Double creditNow = credit.asOf(from);
        if (creditNow == null || credit.lastDate().isBefore(to)) {
            return null;
        }
        // 2.05 - 1.80 같은 뺄셈의 부동소수점 오차로 경계값이 빠지지 않게 여유를 둡니다.
        return stress || credit.maxAfter(from, to).orElse(creditNow) - creditNow >= CREDIT_RISE - 1e-9;
    }

    static Horizon horizon(List<Sample> samples, int days) {
        boolean[] signal = new boolean[samples.size()];
        boolean[] alternative = new boolean[samples.size()];
        boolean[] stress = new boolean[samples.size()];
        for (int i = 0; i < samples.size(); i++) {
            signal[i] = samples.get(i).signal();
            alternative[i] = samples.get(i).alternative();
            stress[i] = samples.get(i).stress();
        }
        Interval[] intervals = bootstrap(signal, alternative, stress);
        return new Horizon(
                days,
                days == LeadingSignals.MONTH ? "1개월" : "3개월",
                days == PRIMARY_HORIZON,
                samples.get(0).date().toString(),
                samples.get(samples.size() - 1).date().toString(),
                samples.size(),
                pct(count(stress, stress), stress.length),
                score(samples, signal, stress, intervals[0], days),
                score(samples, alternative, stress, intervals[1], days),
                intervals[2]);
    }

    private static Score score(
            List<Sample> samples, boolean[] flags, boolean[] stress, Interval lift, int horizon) {
        int on = count(flags, flags);
        int hits = count(flags, stress);
        int stressed = count(stress, stress);
        int episodes = 0;
        int episodeHits = 0;
        int lastOn = Integer.MIN_VALUE / 2;
        for (int i = 0; i < flags.length; i++) {
            if (!flags[i]) {
                continue;
            }
            int day = samples.get(i).day();
            if (day - lastOn > EPISODE_GAP) {
                episodes++;
                episodeHits += stress[i] ? 1 : 0;
            }
            lastOn = day;
        }
        int middle = flags.length / 2;
        return new Score(on, on == 0 ? null : pct(hits, on), lift, episodes, episodeHits,
                stressed == 0 ? null : pct(stressed - hits, stressed),
                // 전반부 끝의 앞날 구간이 후반부에 걸치지 않도록 그만큼 비웁니다.
                half(samples, flags, stress, 0, Math.max(0, middle - horizon)),
                half(samples, flags, stress, middle, flags.length));
    }

    private static Half half(List<Sample> samples, boolean[] flags, boolean[] stress, int from, int to) {
        if (from >= to) {
            return new Half(null, null, 0, null, null, null);
        }
        boolean[] on = Arrays.copyOfRange(flags, from, to);
        boolean[] bad = Arrays.copyOfRange(stress, from, to);
        int days = count(on, on);
        Double hit = days == 0 ? null : pct(count(on, bad), days);
        double baseline = pct(count(bad, bad), bad.length);
        return new Half(samples.get(from).date().toString(), samples.get(to - 1).date().toString(),
                days, hit, baseline, hit == null ? null : hit - baseline);
    }

    /** 채우지 못한 조건. 비어 있을 때만 {@code 검증됨}입니다. */
    static List<String> shortfalls(Score score) {
        List<String> reasons = new ArrayList<>();
        if (score.episodes() < MIN_EPISODES) {
            reasons.add("신호 사건이 %d번뿐이라 표본이 부족합니다 (최소 %d번)".formatted(score.episodes(), MIN_EPISODES));
        }
        if (score.lift().low() == null || score.lift().low() <= 0) {
            reasons.add("평소와의 차이가 우연일 가능성을 배제하지 못합니다 (95% 구간이 0을 넘지 못함)");
        }
        Double first = score.firstHalf().lift();
        Double second = score.secondHalf().lift();
        if (first == null || second == null || first <= 0 || second <= 0) {
            reasons.add("전반부와 후반부 모두에서 평소보다 높지는 않았습니다");
        }
        return reasons;
    }

    /**
     * 원형 블록 부트스트랩. 신호와 대안을 같은 표본으로 다시 계산해 둘의 차이도 짝지어 비교합니다.
     *
     * @return 신호의 차이, 대안의 차이, 둘의 차이
     */
    static Interval[] bootstrap(boolean[] signal, boolean[] alternative, boolean[] stress) {
        int n = stress.length;
        int[][] sums = {
            cumulative(signal, signal), cumulative(signal, stress),
            cumulative(alternative, alternative), cumulative(alternative, stress),
            cumulative(stress, stress)
        };
        int block = Math.min(BLOCK, n);
        Random random = new Random(SEED);
        List<List<Double>> draws = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (int r = 0; r < RESAMPLES; r++) {
            int[] totals = new int[sums.length];
            for (int filled = 0; filled < n; filled += block) {
                int start = random.nextInt(n);
                int end = start + Math.min(block, n - filled);
                for (int k = 0; k < sums.length; k++) {
                    totals[k] += sums[k][end] - sums[k][start];
                }
            }
            collect(draws, lifts(totals, n));
        }
        int[] observed = new int[sums.length];
        for (int k = 0; k < sums.length; k++) {
            observed[k] = sums[k][n];
        }
        Double[] values = lifts(observed, n);
        Interval[] result = new Interval[values.length];
        for (int k = 0; k < values.length; k++) {
            result[k] = interval(values[k], draws.get(k));
        }
        return result;
    }

    private static Double[] lifts(int[] totals, int n) {
        double baseline = pct(totals[4], n);
        Double signal = totals[0] == 0 ? null : pct(totals[1], totals[0]) - baseline;
        Double alternative = totals[2] == 0 ? null : pct(totals[3], totals[2]) - baseline;
        return new Double[] {
            signal, alternative, signal == null || alternative == null ? null : signal - alternative
        };
    }

    private static void collect(List<List<Double>> draws, Double[] lifts) {
        for (int k = 0; k < lifts.length; k++) {
            if (lifts[k] != null) {
                draws.get(k).add(lifts[k]);
            }
        }
    }

    /** 신호가 한 번도 뽑히지 않은 표본이 10%를 넘으면 구간을 믿을 수 없어 내지 않습니다. */
    private static Interval interval(Double value, List<Double> draws) {
        if (value == null || draws.size() < RESAMPLES * 0.9) {
            return new Interval(value, null, null);
        }
        double[] sorted = draws.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return new Interval(value,
                sorted[(int) Math.floor(0.025 * (sorted.length - 1))],
                sorted[(int) Math.ceil(0.975 * (sorted.length - 1))]);
    }

    /** 끝을 넘으면 처음으로 이어지도록 두 바퀴를 누적한 {@code a && b}의 개수 */
    private static int[] cumulative(boolean[] a, boolean[] b) {
        int[] sums = new int[2 * a.length + 1];
        for (int i = 0; i < 2 * a.length; i++) {
            sums[i + 1] = sums[i] + (a[i % a.length] && b[i % a.length] ? 1 : 0);
        }
        return sums;
    }

    private static int count(boolean[] a, boolean[] b) {
        int count = 0;
        for (int i = 0; i < a.length; i++) {
            count += a[i] && b[i] ? 1 : 0;
        }
        return count;
    }

    private static double pct(int part, int whole) {
        return part * 100.0 / whole;
    }
}
