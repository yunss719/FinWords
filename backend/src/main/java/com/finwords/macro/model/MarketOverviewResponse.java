package com.finwords.macro.model;

import java.util.List;

public record MarketOverviewResponse(
        String generatedAt,
        String dataSource, // LIVE(모두 이번에 수집), PARTIAL(일부만), CACHED(이번에는 모두 실패해 이전 값 유지), DEMO(수집한 값 없음)
        RefreshStatus refresh,
        RegimeAssessment regime,
        List<IndicatorSnapshot> coreIndicators,
        List<IndicatorSnapshot> auxiliaryIndicators,
        List<IndicatorSnapshot> globalIndices,
        List<IndicatorSnapshot> macroFxCommodities,
        SimulatorPayload simulator
) {
    public MarketOverviewResponse withRefreshSkipped() {
        return new MarketOverviewResponse(generatedAt, dataSource, refresh.asSkipped(), regime,
                coreIndicators, auxiliaryIndicators, globalIndices, macroFxCommodities, simulator);
    }
}
