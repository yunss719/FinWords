package com.finwords.macro.model;

import java.util.List;

/** 선행 신호 화면의 응답. 기존 지표 수집 상태({@link RefreshStatus})와 섞지 않습니다. */
public record LeadingResponse(
        String status,             // PREPARING 첫 계산 중 | READY | PARTIAL 일부 종목 미수집·이전 값 | FAILED 보여 줄 결과 없음
        boolean refreshing,        // 뒤에서 새로 계산하는 중인지
        boolean lastAttemptFailed, // 마지막 수집이 실패해 이전 결과를 보여 주는지
        String lastAttemptAt,      // 마지막 수집을 마친 시각 (ISO-8601 KST), 없으면 null
        String computedAt,         // 지금 보이는 결과를 계산한 시각 (ISO-8601 KST), 없으면 null
        Collection collection,
        Assessment assessment,
        List<Sector> sectors,
        Validation validation      // 검증할 자료가 모자라면 null
) {
    /** @param cached 이번에 받지 못해 이전 값을 쓴 종목 @param missing 한 번도 받지 못한 종목 */
    public record Collection(int total, int fetched, List<String> cached, List<String> missing) {}

    /** @param verdict IMPROVING 개선 | STEADY 유지 | WORSENING 악화 | WITHHELD 판정 보류 */
    public record Assessment(String verdict, int score, String asOfDate, String rule, List<Signal> signals) {}

    public record Signal(
            String id,
            String name,
            String question,
            String state,
            Double value,
            String unit,
            String rule,
            int valid,
            int total
    ) {}

    public record Sector(String name, Double aboveAveragePct, List<Company> companies) {}

    /** @param asOfDate 이 종목의 마지막 확정 거래일. 자료가 없으면 null @param averageGapPct 200일 평균과의 차이 */
    public record Company(
            String symbol,
            String name,
            String country,
            Double change1MPct,
            Double change3MPct,
            Boolean aboveAverage,
            Double averageGapPct,
            String asOfDate
    ) {}

    /**
     * @param grade VERIFIED 검증됨 | REFERENCE 참고용
     * @param gradeReasons 검증됨 조건 중 채우지 못한 것
     * @param creditIncluded 악화 정의에 회사채 금리차를 넣었는지. 아니면 VIX만으로 본 결과입니다.
     */
    public record Validation(
            String grade,
            List<String> gradeReasons,
            boolean creditIncluded,
            String stressRule,
            String alternativeName,
            List<Horizon> horizons
    ) {}

    /**
     * 신호 뒤 {@code days}거래일 안의 결과. 비율은 모두 0~100(%), 차이는 %p입니다.
     *
     * @param primary 신뢰 등급을 정하는 기간인지
     * @param advantage 대표 기업 신호의 차이에서 단순 대안의 차이를 뺀 값
     */
    public record Horizon(
            int days,
            String label,
            boolean primary,
            String from,
            String to,
            int evaluatedDays,
            double baselinePct,
            Score signal,
            Score alternative,
            Interval advantage
    ) {}

    /**
     * @param hitPct 신호가 켜진 날 뒤에 악화가 온 비율. 신호가 없었으면 null
     * @param lift 기준선과의 차이
     * @param episodes 이어진 신호를 묶은 사건 수
     * @param episodeHits 사건이 시작된 날 뒤에 악화가 온 사건 수
     * @param missedPct 악화가 뒤따른 날 중 신호가 꺼져 있던 비율
     */
    public record Score(
            int signalDays,
            Double hitPct,
            Interval lift,
            int episodes,
            int episodeHits,
            Double missedPct,
            Half firstHalf,
            Half secondHalf
    ) {}

    public record Half(String from, String to, int signalDays, Double hitPct, Double baselinePct, Double lift) {}

    /** 95% 구간. 계산할 수 없으면 값이 null입니다. */
    public record Interval(Double value, Double low, Double high) {}
}
