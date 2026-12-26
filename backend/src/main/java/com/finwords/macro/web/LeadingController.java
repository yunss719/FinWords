package com.finwords.macro.web;

import com.finwords.macro.leading.LeadingSignalService;
import com.finwords.macro.model.LeadingResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/macro")
public class LeadingController {

    private final LeadingSignalService leadingSignalService;

    public LeadingController(LeadingSignalService leadingSignalService) {
        this.leadingSignalService = leadingSignalService;
    }

    @GetMapping("/leading")
    public LeadingResponse leading() {
        return leadingSignalService.current();
    }
}
