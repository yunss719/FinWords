package com.finwords.macro.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.leading.LeadingSignalService;
import com.finwords.macro.model.LeadingResponse;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.service.MacroDataService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * {@code --macro.export-dir=<경로>}가 지정되면 HTTP 서버 대신 정적 JSON 스냅샷을 한 번 추출하고 종료합니다.
 * Cloudflare Pages + GitHub Actions 서버리스 배포에서 사용합니다.
 */
@Component
@ConditionalOnExpression("!'${macro.export-dir:}'.trim().isEmpty()")
public class StaticSnapshotExporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaticSnapshotExporter.class);
    static final List<String> RANGES = List.of("1M", "3M", "6M", "1Y");

    private final MacroDataService macroDataService;
    private final LeadingSignalService leadingSignalService;
    private final ObjectMapper objectMapper;
    private final ConfigurableApplicationContext context;
    private final String exportDir;
    private final boolean failOnDemo;

    public StaticSnapshotExporter(
            MacroDataService macroDataService,
            LeadingSignalService leadingSignalService,
            ObjectMapper objectMapper,
            ConfigurableApplicationContext context,
            @Value("${macro.export-dir}") String exportDir,
            @Value("${macro.export-fail-on-demo:true}") boolean failOnDemo
    ) {
        this.macroDataService = macroDataService;
        this.leadingSignalService = leadingSignalService;
        this.objectMapper = objectMapper;
        this.context = context;
        this.exportDir = exportDir;
        this.failOnDemo = failOnDemo;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        int exitCode = export(Path.of(exportDir));
        int finalExit = SpringApplication.exit(context, () -> exitCode);
        System.exit(finalExit);
    }

    int export(Path outputDir) throws IOException {
        MarketOverviewResponse overview = macroDataService.getOverview();
        if (failOnDemo && "DEMO".equalsIgnoreCase(overview.dataSource())) {
            log.error("Export aborted: dataSource is DEMO (no live data collected)");
            return 1;
        }

        Path historyDir = outputDir.resolve("history");
        Files.createDirectories(historyDir);

        writeJson(outputDir.resolve("overview.json"), overview);

        Set<String> keys = macroDataService.historyKeys();
        int historyCount = 0;
        for (String key : keys) {
            String safeKey = sanitizeKey(key);
            for (String range : RANGES) {
                writeJson(historyDir.resolve(safeKey + "_" + range + ".json"), macroDataService.getHistory(key, range));
                historyCount++;
            }
        }

        LeadingResponse leading = leadingSignalService.refreshSync();
        writeJson(outputDir.resolve("leading.json"), leading);

        log.info("Exported static snapshot to {}: overview(dataSource={}), historyFiles={}, leading(status={})",
                outputDir, overview.dataSource(), historyCount, leading.status());
        return 0;
    }

    public static String sanitizeKey(String key) {
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private void writeJson(Path target, Object value) throws IOException {
        Files.write(target, objectMapper.writeValueAsBytes(value));
    }
}
