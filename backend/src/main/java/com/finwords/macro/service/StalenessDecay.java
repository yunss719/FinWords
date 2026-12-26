package com.finwords.macro.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 오래된 주간·월간 자료의 비중 축소. 발표일에 100%로 시작해 발표 주기(주간 7일, 월간 30일)가 지날 때마다 절반이
 * 됩니다. 일간 자료는 줄이지 않습니다.
 */
final class StalenessDecay {

    enum Cadence {
        DAILY("일간", 0),
        WEEKLY("주간", 7),
        MONTHLY("월간", 30);

        final String label;
        private final int halfLifeDays;

        Cadence(String label, int halfLifeDays) {
            this.label = label;
            this.halfLifeDays = halfLifeDays;
        }
    }

    /** FRED 관측일은 발표일이 아니라 대상 기간이라, 실제 발표 이력에서 확인한 시차를 더합니다. */
    static final int ICSA_RELEASE_LAG_DAYS = 5;      // 토요일 마감 주 -> 다음 목요일 발표
    static final int EPUTRADE_RELEASE_LAG_DAYS = 60; // 대상 월 1일 -> 다음 달 말일 무렵 반영

    private StalenessDecay() {}

    /** 발표 후 지난 날짜. 샘플 데이터(기준일 없음)면 null입니다. */
    static Integer daysSinceRelease(String asOfDate, int releaseLagDays, LocalDate today) {
        if (asOfDate == null) {
            return null;
        }
        LocalDate released = LocalDate.parse(asOfDate).plusDays(releaseLagDays);
        return (int) Math.max(0, ChronoUnit.DAYS.between(released, today));
    }

    static double weight(Cadence cadence, Integer daysSinceRelease) {
        if (cadence == Cadence.DAILY || daysSinceRelease == null) {
            return 1.0;
        }
        return Math.pow(0.5, (double) daysSinceRelease / cadence.halfLifeDays);
    }
}
