package com.finwords.macro.leading;

import static com.finwords.macro.leading.LeadingFixtures.flatMarket;
import static com.finwords.macro.leading.LeadingFixtures.series;
import static com.finwords.macro.leading.LeadingFixtures.weekdays;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.finwords.macro.leading.LeadingValidation.Sample;
import com.finwords.macro.model.LeadingResponse.Half;
import com.finwords.macro.model.LeadingResponse.Horizon;
import com.finwords.macro.model.LeadingResponse.Interval;
import com.finwords.macro.model.LeadingResponse.Score;
import com.finwords.macro.model.LeadingResponse.Validation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

class LeadingValidationTest {

    private static final List<LocalDate> DATES = weekdays(3000);

    private static List<Sample> samples(int count, IntPredicate signal, IntPredicate alternative, IntPredicate stress) {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            samples.add(new Sample(i, DATES.get(i), signal.test(i), alternative.test(i), stress.test(i)));
        }
        return samples;
    }

    @Test
    void ratesMatchAHandCalculation() {
        // 10일 중 신호 4일(0,1,2,3), 악화 5일(2,3,4,5,6) -> 적중 2/4, 평소 5/10, 놓침 3/5
        Horizon h = LeadingValidation.horizon(samples(10, i -> i < 4, i -> i == 9, i -> i >= 2 && i <= 6), 21);
        assertThat(h.evaluatedDays()).isEqualTo(10);
        assertThat(h.baselinePct()).isEqualTo(50.0);
        assertThat(h.signal().signalDays()).isEqualTo(4);
        assertThat(h.signal().hitPct()).isEqualTo(50.0);
        assertThat(h.signal().lift().value()).isZero();
        assertThat(h.signal().missedPct()).isEqualTo(60.0);
        assertThat(h.signal().episodes()).isEqualTo(1);
        assertThat(h.signal().episodeHits()).isZero(); // 신호가 켜진 첫날 뒤에는 악화가 없었음
        assertThat(h.alternative().hitPct()).isZero();
        assertThat(h.advantage().value()).isEqualTo(50.0);
        assertThat(h.primary()).isFalse();
    }

    @Test
    void signalsWithinAMonthAreOneEpisode() {
        // 0~2일, 21거래일 뒤인 23일(같은 사건), 22거래일 뒤인 45일(새 사건)
        IntPredicate signal = i -> i <= 2 || i == 23 || i == 45;
        Score score = LeadingValidation.horizon(samples(60, signal, i -> false, i -> i == 45), 21).signal();
        assertThat(score.signalDays()).isEqualTo(5);
        assertThat(score.episodes()).isEqualTo(2);
        assertThat(score.episodeHits()).isEqualTo(1);
    }

    @Test
    void halvesLeaveAGapSoOutcomeWindowsDoNotOverlap() {
        // 전반부에는 신호가 맞고 후반부에는 틀림
        List<Sample> samples = samples(400, i -> i % 100 < 20, i -> false, i -> i < 200 && i % 100 < 20);
        Score score = LeadingValidation.horizon(samples, 63).signal();
        assertThat(score.firstHalf().to()).isEqualTo(DATES.get(200 - 63 - 1).toString());
        assertThat(score.secondHalf().from()).isEqualTo(DATES.get(200).toString());
        assertThat(score.firstHalf().hitPct()).isEqualTo(100.0);
        assertThat(score.firstHalf().lift()).isPositive();
        assertThat(score.secondHalf().hitPct()).isZero();
        assertThat(LeadingValidation.shortfalls(score)).anyMatch(r -> r.contains("전반부와 후반부"));
    }

    @Test
    void bootstrapIsDeterministicAndBracketsTheEstimate() {
        List<Sample> samples = samples(2000, i -> i % 200 < 40, i -> i % 300 < 50, i -> i % 200 < 30 || i % 170 < 10);
        Horizon first = LeadingValidation.horizon(samples, 63);
        assertThat(LeadingValidation.horizon(samples, 63)).isEqualTo(first);
        Interval lift = first.signal().lift();
        assertThat(lift.low()).isPositive().isLessThan(lift.value());
        assertThat(lift.high()).isGreaterThan(lift.value());
        assertThat(first.advantage().value())
                .isCloseTo(lift.value() - first.alternative().lift().value(), within(1e-9));
    }

    /** 블록으로 뽑으면 하루씩 독립으로 볼 때보다 구간이 훨씬 넓어야 합니다. */
    @Test
    void overlappingDaysAreNotTreatedAsIndependent() {
        // 신호 덩어리 5개, 그중 3개 뒤에만 악화
        IntPredicate signal = i -> i % 400 < 60;
        IntPredicate stress = i -> signal.test(i) && i / 400 < 3;
        Interval lift = LeadingValidation.horizon(samples(2000, signal, i -> false, stress), 63).signal().lift();
        double independentError = 100 * Math.sqrt(0.6 * 0.4 / 300);
        assertThat(lift.high() - lift.low()).isGreaterThan(3 * 2 * 1.96 * independentError);
    }

    @Test
    void neverFiringSignalHasNoHitRate() {
        Score score = LeadingValidation.horizon(samples(100, i -> false, i -> false, i -> i < 10), 21).signal();
        assertThat(score.hitPct()).isNull();
        assertThat(score.lift()).isEqualTo(new Interval(null, null, null));
        assertThat(score.missedPct()).isEqualTo(100.0);
        assertThat(LeadingValidation.shortfalls(score)).hasSize(3);
    }

    @Test
    void verifiedOnlyWhenEveryConditionHolds() {
        assertThat(LeadingValidation.shortfalls(score(10, 0.1, 1.0, 1.0))).isEmpty();
        assertThat(LeadingValidation.shortfalls(score(9, 0.1, 1.0, 1.0))).hasSize(1);
        assertThat(LeadingValidation.shortfalls(score(10, 0.0, 1.0, 1.0))).hasSize(1);
        assertThat(LeadingValidation.shortfalls(score(10, null, 1.0, 1.0))).hasSize(1);
        assertThat(LeadingValidation.shortfalls(score(10, 0.1, 0.0, 1.0))).hasSize(1);
        assertThat(LeadingValidation.shortfalls(score(10, 0.1, 1.0, null))).hasSize(1);
    }

    private static Score score(int episodes, Double low, Double firstLift, Double secondLift) {
        return new Score(100, 50.0, new Interval(5.0, low, 10.0), episodes, 5, 50.0,
                new Half("a", "b", 50, 50.0, 40.0, firstLift), new Half("c", "d", 50, 50.0, 40.0, secondLift));
    }

    @Test
    void stressNeedsBothTheVixLevelAndTheRise() {
        LocalDate from = DATES.get(0);
        LocalDate to = DATES.get(3);
        PriceSeries none = PriceSeries.EMPTY;
        assertThat(LeadingValidation.stressWithin(from, to, vix(20, 18, 25, 19), none)).isTrue();
        assertThat(LeadingValidation.stressWithin(from, to, vix(20, 18, 24.9, 19), none)).isFalse();
        assertThat(LeadingValidation.stressWithin(from, to, vix(30, 32, 34.9, 19), none)).isFalse();
        // 신호 당일 값은 결과로 치지 않습니다.
        assertThat(LeadingValidation.stressWithin(from, to, vix(40, 20, 20, 20), none)).isFalse();
        // 마지막 날까지 자료가 없으면 판단하지 않습니다.
        assertThat(LeadingValidation.stressWithin(from, DATES.get(4), vix(20, 40, 40, 40), none)).isNull();
    }

    @Test
    void creditWideningAlsoCountsAsStress() {
        LocalDate from = DATES.get(0);
        LocalDate to = DATES.get(3);
        PriceSeries calm = vix(15, 15, 15, 15);
        assertThat(LeadingValidation.stressWithin(from, to, calm, vix(1.80, 1.9, 2.05, 2.0))).isTrue();
        assertThat(LeadingValidation.stressWithin(from, to, calm, vix(1.80, 1.9, 2.04, 2.0))).isFalse();
        assertThat(LeadingValidation.stressWithin(from, DATES.get(4), vix(15, 15, 15, 15, 15), vix(1.8, 1.9)))
                .isNull();
    }

    private static PriceSeries vix(double... values) {
        return series(values.length, i -> values[i]);
    }

    @Test
    void usesOnlyDaysWithACompleteOutcomeWindow() {
        int days = 400;
        Map<String, PriceSeries> prices = flatMarket(days);
        LeadingSignals signals = new LeadingSignals(prices);
        PriceSeries vix = series(days, i -> 15);
        List<Sample> samples = LeadingValidation.samples(signals, vix, PriceSeries.EMPTY, 63);
        assertThat(samples.get(0).day()).isEqualTo(LeadingSignals.LONG_AVERAGE - 1);
        assertThat(samples.get(samples.size() - 1).day()).isEqualTo(days - 1 - 63);

        Validation validation = LeadingValidation.validate(signals, vix, PriceSeries.EMPTY);
        assertThat(validation.creditIncluded()).isFalse();
        assertThat(validation.stressRule()).doesNotContain("회사채");
        assertThat(validation.grade()).isEqualTo("REFERENCE");
        assertThat(LeadingValidation.validate(signals, PriceSeries.EMPTY, PriceSeries.EMPTY)).isNull();
    }
}
