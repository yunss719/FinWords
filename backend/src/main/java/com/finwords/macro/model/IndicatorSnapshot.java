package com.finwords.macro.model;

public record IndicatorSnapshot(
        String key,
        String label,
        String category,
        String source,
        double value,
        String formattedValue,
        double changeValue,
        String changeLabel,
        String unit,
        String signal,       // POSITIVE, NEUTRAL, WARNING, RISK
        String signalText,
        Integer percentile1Y, // 최근 1년 중 위치 0 ~ 100. 값 자체가 0~100 점수인 지표는 null
        String positionBasis, // PERCENTILE_1Y(최근 1년 중 위치), SCORE_0_100(지표 점수 그대로)
        String description,
        String updatedAt,
        boolean demo,
        IndicatorHelp help,
        String asOfDate, // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
        boolean cached,  // 이번 호출 실패/차단으로 직전 정상 캐시를 유지 중인지 여부
        IndicatorDetail detail, // 함께 보여 줄 보조 값, 없으면 null
        String role, // 지수·환율 테이블에 표시할 지표의 고정 성격 태그, 해당 없으면 null
        Double change5DPct,  // 5거래일 전 대비 변화율(%). 가격 지표가 아니거나 샘플이면 null
        Double fromHigh1YPct // 최근 1년 최고 종가 대비(%, 0 이하). 가격 지표가 아니거나 샘플이면 null
) {}
