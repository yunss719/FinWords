package com.finwords.macro.model;

import java.util.List;

public record RegimeAssessment(
        String code,          // GOLDILOCKS, REFLATION, STAGFLATION_WATCH, RECESSION_RISK
        String title,
        String summary,
        String tone,          // POSITIVE, WARNING, RISK, NEUTRAL
        int riskScore,        // 0 (안정) ~ 100 (경계)
        List<String> keyDrivers
) {}
