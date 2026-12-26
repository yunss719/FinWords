package com.finwords.macro.model;

import java.util.List;

public record SimulatorPayload(
        List<SimulatorFactor> drivers,
        List<CoupledReaction> reactions,
        List<ThemeImpactItem> themes,
        List<SimulatorPreset> presets
) {}
