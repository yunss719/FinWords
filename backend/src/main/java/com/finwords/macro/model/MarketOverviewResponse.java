package com.finwords.macro.model;

import java.util.List;

public record MarketOverviewResponse(
        String generatedAt,
        String dataSource, // LIVE, PARTIAL, DEMO
        RegimeAssessment regime,
        List<IndicatorSnapshot> coreIndicators,
        List<IndicatorSnapshot> auxiliaryIndicators,
        List<IndicatorSnapshot> globalIndices,
        List<IndicatorSnapshot> macroFxCommodities,
        SimulatorPayload simulator
) {}
