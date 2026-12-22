package com.finwords.macro.model;

import java.util.List;
import java.util.Map;

public record SimulatorPreset(
        String id,
        String label,
        String description,
        Map<String, Integer> shocks
) {}
