package com.finwords.macro.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finwords.macro.leading.LeadingSignalService;
import com.finwords.macro.model.HistoryResponse;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.LeadingResponse;
import com.finwords.macro.model.MarketOverviewResponse;
import com.finwords.macro.service.MacroDataService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

class StaticSnapshotExporterTest {

    @TempDir
    Path tempDir;

    @Test
    void sanitizesSpecialTickerCharactersForStaticPaths() {
        assertThat(StaticSnapshotExporter.sanitizeKey("^GSPC")).isEqualTo("_GSPC");
        assertThat(StaticSnapshotExporter.sanitizeKey("DX-Y.NYB")).isEqualTo("DX-Y.NYB");
        assertThat(StaticSnapshotExporter.sanitizeKey("BZ=F")).isEqualTo("BZ_F");
        assertThat(StaticSnapshotExporter.sanitizeKey("KRW=X")).isEqualTo("KRW_X");
    }

    @Test
    void writesOverviewLeadingAndHistoryFiles() throws Exception {
        MacroDataService macro = mock(MacroDataService.class);
        LeadingSignalService leading = mock(LeadingSignalService.class);
        MarketOverviewResponse overview = new MarketOverviewResponse(
                "2026-12-26T00:00:00+09:00", "LIVE", null, null,
                List.of(), List.of(), List.of(), List.of(), null);
        when(macro.getOverview()).thenReturn(overview);
        when(macro.historyKeys()).thenReturn(Set.of("^VIX", "DGS10"));
        when(macro.getHistory(anyString(), anyString())).thenAnswer(inv -> new HistoryResponse(
                inv.getArgument(0), "label", "%", inv.getArgument(1), false,
                List.of(new IndicatorPoint("2026-12-24", 18.0))));
        when(leading.refreshSync()).thenReturn(new LeadingResponse(
                "READY", false, false, "2026-12-26T00:00:00+09:00", "2026-12-26T00:00:00+09:00",
                null, null, List.of(), null));

        StaticSnapshotExporter exporter = new StaticSnapshotExporter(
                macro, leading, new ObjectMapper(), mock(ConfigurableApplicationContext.class),
                tempDir.toString(), true);

        int code = exporter.export(tempDir);

        assertThat(code).isZero();
        assertThat(tempDir.resolve("overview.json")).exists();
        assertThat(tempDir.resolve("leading.json")).exists();
        assertThat(tempDir.resolve("history/_VIX_1Y.json")).exists();
        assertThat(tempDir.resolve("history/DGS10_1M.json")).exists();
        assertThat(Files.list(tempDir.resolve("history")).count()).isEqualTo(8);
    }

    @Test
    void abortsWithNonZeroCodeWhenDemoAndFailOnDemoEnabled() throws Exception {
        MacroDataService macro = mock(MacroDataService.class);
        LeadingSignalService leading = mock(LeadingSignalService.class);
        MarketOverviewResponse demo = new MarketOverviewResponse(
                "2026-12-26T00:00:00+09:00", "DEMO", null, null,
                List.of(), List.of(), List.of(), List.of(), null);
        when(macro.getOverview()).thenReturn(demo);

        StaticSnapshotExporter exporter = new StaticSnapshotExporter(
                macro, leading, new ObjectMapper(), mock(ConfigurableApplicationContext.class),
                tempDir.toString(), true);

        int code = exporter.export(tempDir);

        assertThat(code).isEqualTo(1);
        assertThat(tempDir.resolve("overview.json")).doesNotExist();
        verifyNoInteractions(leading);
    }
}
