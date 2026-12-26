package com.finwords.macro.leading;

import com.finwords.macro.model.IndicatorPoint;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;

/**
 * 날짜 오름차순 시계열. 모든 조회는 기준일 이전 값만 봅니다.
 *
 * <p>한국과 미국은 휴장일이 달라 기준일에 값이 없을 수 있습니다. 그때는 직전 값을 {@link #MAX_CARRY_DAYS}일까지만
 * 이월하고, 그보다 오래된 값은 결측으로 봅니다. 같은 날짜라면 한국장이 미국장보다 먼저 끝나므로 미국 거래일을 기준으로
 * 맞춰도 미래 값이 섞이지 않습니다.
 */
final class PriceSeries {

    /** 주말을 낀 일반 연휴는 넘기고, 거래 정지나 수집 중단은 걸러내는 길이(달력 기준) */
    static final int MAX_CARRY_DAYS = 7;

    static final PriceSeries EMPTY = of(List.of());

    private final long[] days;
    private final double[] values;
    private final double[] cumulative;

    private PriceSeries(long[] days, double[] values) {
        this.days = days;
        this.values = values;
        this.cumulative = new double[values.length + 1];
        for (int i = 0; i < values.length; i++) {
            cumulative[i + 1] = cumulative[i] + values[i];
        }
    }

    static PriceSeries of(List<IndicatorPoint> points) {
        return new PriceSeries(
                points.stream().mapToLong(p -> LocalDate.parse(p.date()).toEpochDay()).toArray(),
                points.stream().mapToDouble(IndicatorPoint::value).toArray());
    }

    boolean isEmpty() {
        return days.length == 0;
    }

    int size() {
        return days.length;
    }

    LocalDate date(int index) {
        return LocalDate.ofEpochDay(days[index]);
    }

    LocalDate lastDate() {
        return date(days.length - 1);
    }

    /** 기준일에 쓸 수 있는 값의 날짜. 없거나 너무 오래됐으면 null입니다. */
    LocalDate observedOn(LocalDate date) {
        int i = indexAsOf(date);
        return i < 0 ? null : date(i);
    }

    Double asOf(LocalDate date) {
        int i = indexAsOf(date);
        return i < 0 ? null : values[i];
    }

    /** 기준일까지 자기 거래일 {@code window}개의 평균. 자료가 모자라면 null입니다. */
    Double average(LocalDate date, int window) {
        int i = indexAsOf(date);
        return i + 1 < window || i < 0 ? null : (cumulative[i + 1] - cumulative[i + 1 - window]) / window;
    }

    /** {@code from} 다음 날부터 {@code to}까지의 최댓값 */
    OptionalDouble maxAfter(LocalDate from, LocalDate to) {
        int start = lastIndex(from.toEpochDay()) + 1;
        int end = lastIndex(to.toEpochDay()) + 1;
        return Arrays.stream(values, start, Math.max(start, end)).max();
    }

    private int indexAsOf(LocalDate date) {
        int i = lastIndex(date.toEpochDay());
        return i >= 0 && date.toEpochDay() - days[i] <= MAX_CARRY_DAYS ? i : -1;
    }

    /** {@code day} 이하인 마지막 관측의 위치. 없으면 -1입니다. */
    private int lastIndex(long day) {
        int found = Arrays.binarySearch(days, day);
        return found >= 0 ? found : -found - 2;
    }
}
