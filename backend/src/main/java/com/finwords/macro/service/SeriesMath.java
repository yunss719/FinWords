package com.finwords.macro.service;

import com.finwords.macro.model.IndicatorPoint;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 날짜 오름차순 시계열에 대한 순수 계산 함수 모음입니다. */
final class SeriesMath {

    enum Direction { UP, DOWN, FLAT }

    private static final int CHANGE_WINDOW = 60;

    private SeriesMath() {}

    /** 전년 동월 대비 변화율(%). 발표가 빠진 달이 있어도 어긋나지 않도록 개수가 아니라 날짜로 짝을 맞춥니다. */
    static List<IndicatorPoint> yearOverYear(List<IndicatorPoint> points) {
        Map<String, Double> byDate = byDate(points);
        List<IndicatorPoint> result = new ArrayList<>();
        for (IndicatorPoint p : points) {
            Double base = byDate.get(LocalDate.parse(p.date()).minusYears(1).toString());
            if (base != null && base > 0) {
                result.add(new IndicatorPoint(p.date(), (p.value() - base) / base * 100.0));
            }
        }
        return result;
    }

    /** 월간 수준 시계열을 최근 {@code months}개월 평균 증감으로 바꿉니다. */
    static List<IndicatorPoint> averageMonthlyChange(List<IndicatorPoint> points, int months) {
        Map<String, Double> byDate = byDate(points);
        List<IndicatorPoint> result = new ArrayList<>();
        for (IndicatorPoint p : points) {
            Double base = byDate.get(LocalDate.parse(p.date()).minusMonths(months).toString());
            if (base != null) {
                result.add(new IndicatorPoint(p.date(), (p.value() - base) / months));
            }
        }
        return result;
    }

    /**
     * 두 시계열이 모두 있는 날짜만 골라 {@code a / b * scale} 비율 시계열을 만듭니다. 같은 날짜가 여러 번 있으면 그
     * 안에서는 순서대로 짝을 맞춥니다.
     */
    static List<IndicatorPoint> ratio(List<IndicatorPoint> a, List<IndicatorPoint> b, double scale) {
        Map<String, List<Double>> denominators = new HashMap<>();
        for (IndicatorPoint p : b) {
            denominators.computeIfAbsent(p.date(), k -> new ArrayList<>()).add(p.value());
        }
        Map<String, Integer> seen = new HashMap<>();
        List<IndicatorPoint> result = new ArrayList<>();
        for (IndicatorPoint p : a) {
            int nth = seen.merge(p.date(), 1, Integer::sum) - 1;
            List<Double> sameDay = denominators.getOrDefault(p.date(), List.of());
            if (nth < sameDay.size() && sameDay.get(nth) > 0) {
                result.add(new IndicatorPoint(p.date(), p.value() * scale / sameDay.get(nth)));
            }
        }
        return result;
    }

    /** 마지막 관측일로부터 1년 이내의 값만 남깁니다. */
    static List<IndicatorPoint> lastYear(List<IndicatorPoint> points) {
        return lastMonths(points, 12);
    }

    /** 마지막 관측일로부터 달력 기준 {@code months}개월 이내의 값만 남깁니다. */
    static List<IndicatorPoint> lastMonths(List<IndicatorPoint> points, int months) {
        if (points.isEmpty()) {
            return points;
        }
        String from = LocalDate.parse(points.get(points.size() - 1).date()).minusMonths(months).toString();
        return points.stream().filter(p -> p.date().compareTo(from) >= 0).toList();
    }

    /** {@code count}개 관측 전 대비 변화율(%). 자료가 모자라면 null입니다. */
    static Double changePct(List<IndicatorPoint> points, int count) {
        if (points.size() <= count) {
            return null;
        }
        double base = points.get(points.size() - 1 - count).value();
        return base > 0 ? (points.get(points.size() - 1).value() / base - 1) * 100.0 : null;
    }

    /** 최근 1년 최고 종가 대비 현재값의 차이(%, 0 이하). 자료가 모자라면 null입니다. */
    static Double fromHighPct(List<IndicatorPoint> points) {
        double high = lastYear(points).stream().mapToDouble(IndicatorPoint::value).max().orElse(0);
        return points.size() > 1 && high > 0
                ? (points.get(points.size() - 1).value() / high - 1) * 100.0
                : null;
    }

    /**
     * 마지막 두 관측치 사이의 비교 기간 표기. 정상 간격이면 {@code cadence}("1D"·"주간"·"월간")를 그대로 쓰고, 중간
     * 관측이 빠졌으면 "12/22 대비"·"9월 대비"처럼 실제 비교 대상을 적습니다.
     */
    static String comparisonPeriod(List<IndicatorPoint> points, String cadence) {
        if (points == null || points.size() < 2) {
            return cadence;
        }
        LocalDate prev = LocalDate.parse(points.get(points.size() - 2).date());
        LocalDate last = LocalDate.parse(points.get(points.size() - 1).date());
        String prevDay = prev.getMonthValue() + "/" + prev.getDayOfMonth() + " 대비";
        long days = ChronoUnit.DAYS.between(prev, last);
        return switch (cadence) {
            case "월간" -> ChronoUnit.MONTHS.between(prev.withDayOfMonth(1), last.withDayOfMonth(1)) > 1
                    ? prev.getMonthValue() + "월 대비"
                    : cadence;
            case "주간" -> days > 10 ? cadence + ", " + prevDay : cadence;
            default -> days > 4 || skipsMidweekDay(prev, last) ? prevDay : cadence;
        };
    }

    /** 주말을 끼지 않았는데 평일이 빠졌는지. 주말에 붙은 휴장(4일 이하)은 정상 간격으로 봅니다. */
    private static boolean skipsMidweekDay(LocalDate prev, LocalDate last) {
        return prev.plusDays(1).isBefore(last)
                && prev.plusDays(1).datesUntil(last).noneMatch(d ->
                        d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY);
    }

    /** {@code current} 이하인 관측치의 비율(0~100). 값이 없으면 50입니다. */
    static int percentile(List<IndicatorPoint> points, double current) {
        if (points == null || points.isEmpty()) {
            return 50;
        }
        long below = points.stream().filter(p -> p.value() <= current).count();
        return (int) Math.round(below * 100.0 / points.size());
    }

    /** 선형 보간 분위수. {@code q}는 0~1입니다. */
    static double quantile(List<IndicatorPoint> points, double q) {
        double[] sorted = points.stream().mapToDouble(IndicatorPoint::value).sorted().toArray();
        double pos = q * (sorted.length - 1);
        int lower = (int) Math.floor(pos);
        int upper = (int) Math.ceil(pos);
        return sorted[lower] + (sorted[upper] - sorted[lower]) * (pos - lower);
    }

    /** 최근 60회 변화의 표준편차로 마지막 변화를 표준화해 -100 ~ +100으로 바꿉니다(±2σ = ±100). */
    static int changeScore(List<IndicatorPoint> points, int fallback) {
        if (points == null || points.size() < 10) {
            return fallback;
        }
        double[] diffs = recentChanges(points);
        double mean = 0.0;
        for (double d : diffs) {
            mean += d / diffs.length;
        }
        double variance = 0.0;
        for (double d : diffs) {
            variance += (d - mean) * (d - mean) / diffs.length;
        }
        double std = Math.sqrt(variance);
        if (std < 1e-9) {
            return 0;
        }
        double z = (diffs[diffs.length - 1] - mean) / std;
        return (int) Math.round(Math.max(-2.0, Math.min(2.0, z)) * 50.0);
    }

    /** 마지막 변화의 방향. 최근 60회 변화폭의 중간값보다 작으면 평소보다 작은 변화이므로 FLAT입니다. */
    static Direction changeDirection(List<IndicatorPoint> points) {
        if (points == null || points.size() < 2) {
            return Direction.FLAT;
        }
        double[] diffs = recentChanges(points);
        double latest = diffs[diffs.length - 1];
        double[] sizes = Arrays.stream(diffs).map(Math::abs).sorted().toArray();
        int mid = sizes.length / 2;
        double typical = sizes.length % 2 == 1 ? sizes[mid] : (sizes[mid - 1] + sizes[mid]) / 2;
        // 2.87 - 2.84 같은 뺄셈의 부동소수점 오차로 같은 폭이 더 작게 판정되지 않도록 여유를 둡니다.
        if (Math.abs(latest) < 1e-9 || Math.abs(latest) < typical - 1e-9) {
            return Direction.FLAT;
        }
        return latest > 0 ? Direction.UP : Direction.DOWN;
    }

    private static double[] recentChanges(List<IndicatorPoint> points) {
        int start = Math.max(1, points.size() - CHANGE_WINDOW);
        double[] diffs = new double[points.size() - start];
        for (int i = start; i < points.size(); i++) {
            diffs[i - start] = points.get(i).value() - points.get(i - 1).value();
        }
        return diffs;
    }

    private static Map<String, Double> byDate(List<IndicatorPoint> points) {
        return points.stream().collect(Collectors.toMap(
                IndicatorPoint::date, IndicatorPoint::value, (first, last) -> last));
    }
}
