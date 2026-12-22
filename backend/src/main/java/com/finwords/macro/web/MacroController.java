package com.finwords.macro.web;

import com.finwords.macro.model.HistoryResponse;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.service.MacroDataService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/macro")
public class MacroController {

    private final MacroDataService macroDataService;

    public MacroController(MacroDataService macroDataService) {
        this.macroDataService = macroDataService;
    }

    @GetMapping("/overview")
    public MarketOverviewResponse overview() {
        return macroDataService.getOverview();
    }

    @GetMapping("/history")
    public HistoryResponse history(
            @RequestParam String key,
            @RequestParam(defaultValue = "1Y") String range
    ) {
        return macroDataService.getHistory(key, range);
    }

    @PostMapping("/refresh")
    public MarketOverviewResponse refresh() {
        return macroDataService.refreshAll();
    }
}
