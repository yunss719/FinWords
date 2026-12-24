package com.finwords.macro.model;

/** 카드 하나에 함께 보여 주는 보조 값 (예: 실업률 카드의 비농업 고용, G20 선행지수 카드의 중국) */
public record IndicatorDetail(
        String key,
        String label,
        String formattedValue,
        String changeLabel,
        String asOfDate // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
) {}
