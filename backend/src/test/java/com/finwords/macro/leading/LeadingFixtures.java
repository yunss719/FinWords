package com.finwords.macro.leading;

import com.finwords.macro.model.IndicatorPoint;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** 평일마다 값이 하나씩 있는 시험용 시계열 */
final class LeadingFixtures {

    static final LocalDate START = LocalDate.of(2020, 1, 1);

    private LeadingFixtures() {}

    static List<LocalDate> weekdays(int count) {
        return Stream.iterate(START, d -> d.plusDays(1))
                .filter(d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY)
                .limit(count)
                .toList();
    }

    static List<IndicatorPoint> points(int count, IntToDoubleFunction value) {
        List<LocalDate> days = weekdays(count);
        return IntStream.range(0, count)
                .mapToObj(i -> new IndicatorPoint(days.get(i).toString(), value.applyAsDouble(i)))
                .toList();
    }

    static PriceSeries series(int count, IntToDoubleFunction value) {
        return PriceSeries.of(points(count, value));
    }

    /** 마지막 날에만 {@code last}가 되고 그 전에는 100인 시계열 */
    static PriceSeries endsAt(int count, double last) {
        return series(count, i -> i == count - 1 ? last : 100);
    }

    /** 모든 종목이 100으로 평평한 시장. 평평하면 평균 '위'가 아니므로 확산도는 0입니다. */
    static Map<String, PriceSeries> flatMarket(int count) {
        Map<String, PriceSeries> prices = new HashMap<>();
        LeadingUniverse.yahooSymbols().forEach(s -> prices.put(s, series(count, i -> 100)));
        return prices;
    }
}
