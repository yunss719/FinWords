package com.finwords.macro.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "macro")
public record MacroProperties(
        FredProperties fred,
        YahooProperties yahoo,
        CnnProperties cnn,
        String refreshCron,
        List<String> corsAllowedOrigins
) {
    public record FredProperties(String apiKey, String baseUrl) {}
    public record YahooProperties(String baseUrl) {}
    public record CnnProperties(String fearGreedUrl) {}
}
