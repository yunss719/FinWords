package com.finwords.macro.leading;

import static com.finwords.macro.leading.LeadingFixtures.points;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.finwords.macro.client.FredClient;
import com.finwords.macro.client.YahooFinanceClient;
import com.finwords.macro.model.IndicatorPoint;
import com.finwords.macro.model.LeadingResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LeadingSignalServiceTest {

    private static final List<IndicatorPoint> HISTORY = points(400, i -> 100 + i * 0.1);
    /** KST 12/25 09:00 */
    private static final Instant MORNING = Instant.parse("2026-12-25T00:00:00Z");

    private final FredClient fred = mock(FredClient.class);
    private final YahooFinanceClient yahoo = mock(YahooFinanceClient.class);
    private final MovableClock clock = new MovableClock();
    private final LeadingSignalService service = new LeadingSignalService(fred, yahoo, clock);

    @BeforeEach
    void setUp() {
        when(yahoo.fetchAdjusted(anyString(), anyString())).thenReturn(HISTORY);
        when(fred.isConfigured()).thenReturn(true);
        when(fred.fetchSeries(eq("BAA10Y"), any())).thenReturn(points(400, i -> 1.8));
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void preparesInTheBackgroundThenServesTheCacheForTheDay() {
        LeadingResponse first = service.current();
        assertThat(first.status()).isEqualTo("PREPARING");
        assertThat(first.assessment()).isNull();
        verify(yahoo, never()).fetchChart(anyString(), anyString());

        LeadingResponse ready = settled();
        assertThat(ready.status()).isEqualTo("READY");
        assertThat(ready.assessment().asOfDate()).isEqualTo(HISTORY.get(399).date());
        assertThat(ready.collection().fetched()).isEqualTo(LeadingUniverse.yahooSymbols().size() + 1);
        assertThat(ready.validation().creditIncluded()).isTrue();

        clock.advance(Duration.ofHours(22)); // KST 다음 날 07:00
        assertThat(service.current().refreshing()).isFalse();
        verify(yahoo, times(1)).fetchAdjusted(eq("SPY"), anyString());

        clock.advance(Duration.ofHours(1)); // 08:00, 새 미국장 종가가 나온 뒤
        LeadingResponse stale = service.current();
        assertThat(stale.status()).isEqualTo("READY");
        assertThat(stale.refreshing()).isTrue();
        settled();
        verify(yahoo, times(2)).fetchAdjusted(eq("SPY"), anyString());
    }

    @Test
    void concurrentRequestsCollectOnlyOnceAndDoNotWait() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        when(yahoo.fetchAdjusted(anyString(), anyString())).thenAnswer(call -> {
            release.await();
            return HISTORY;
        });
        List<Thread> callers = IntStream.range(0, 20)
                .mapToObj(i -> Thread.ofPlatform().start(service::current))
                .toList();
        for (Thread caller : callers) {
            assertThat(caller.join(Duration.ofSeconds(5))).isTrue();
        }
        assertThat(service.current().status()).isEqualTo("PREPARING");
        release.countDown();
        assertThat(settled().status()).isEqualTo("READY");
        verify(yahoo, times(1)).fetchAdjusted(eq("SPY"), anyString());
    }

    @Test
    void failureKeepsThePreviousResultAndIsRetriedSoon() {
        service.current();
        LeadingResponse good = settled();

        clock.advance(Duration.ofDays(1));
        when(yahoo.fetchAdjusted(anyString(), anyString())).thenReturn(List.of());
        when(fred.fetchSeries(anyString(), any())).thenReturn(List.of());
        service.current();
        LeadingResponse kept = settled();
        assertThat(kept.lastAttemptFailed()).isTrue();
        assertThat(kept.assessment()).isEqualTo(good.assessment());
        assertThat(kept.computedAt()).isEqualTo(good.computedAt());

        when(yahoo.fetchAdjusted(anyString(), anyString())).thenReturn(HISTORY);
        when(fred.fetchSeries(anyString(), any())).thenReturn(points(400, i -> 1.8));
        assertThat(service.current().refreshing()).isFalse(); // 1분 안에는 다시 부르지 않음
        clock.advance(LeadingSignalService.RETRY_AFTER_FAILURE);
        assertThat(service.current().refreshing()).isTrue();
        assertThat(settled().lastAttemptFailed()).isFalse();
    }

    @Test
    void firstFailureIsReportedAsFailedNotAsSampleData() {
        when(yahoo.fetchAdjusted(anyString(), anyString())).thenThrow(new IllegalStateException("down"));
        when(fred.fetchSeries(anyString(), any())).thenReturn(List.of());
        service.current();
        LeadingResponse failed = settled();
        assertThat(failed.status()).isEqualTo("FAILED");
        assertThat(failed.lastAttemptFailed()).isTrue();
        assertThat(failed.assessment()).isNull();
        assertThat(failed.sectors()).isEmpty();
    }

    @Test
    void partialCollectionNamesMissingAndCachedCompanies() {
        when(yahoo.fetchAdjusted(eq("NVDA"), anyString())).thenReturn(List.of());
        service.current();
        LeadingResponse partial = settled();
        assertThat(partial.status()).isEqualTo("PARTIAL");
        assertThat(partial.collection().missing()).containsExactly("엔비디아");
        assertThat(partial.sectors().get(0).companies().get(0).asOfDate()).isNull();
        assertThat(partial.assessment().signals().get(1).valid()).isEqualTo(13);

        clock.advance(LeadingSignalService.RETRY_AFTER_PARTIAL);
        when(yahoo.fetchAdjusted(eq("NVDA"), anyString())).thenReturn(HISTORY);
        when(yahoo.fetchAdjusted(eq("JPM"), anyString())).thenReturn(List.of());
        service.current();
        LeadingResponse next = settled();
        assertThat(next.collection().missing()).isEmpty();
        assertThat(next.collection().cached()).containsExactly("JP모건");
        assertThat(next.assessment().signals().get(1).valid()).isEqualTo(14);
    }

    @Test
    void withoutAFredKeyOnlyVixIsUsed() {
        when(fred.isConfigured()).thenReturn(false);
        service.current();
        LeadingResponse ready = settled();
        assertThat(ready.status()).isEqualTo("READY");
        assertThat(ready.validation().creditIncluded()).isFalse();
        verify(fred, never()).fetchSeries(anyString(), any());
    }

    private LeadingResponse settled() {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        LeadingResponse response = service.current();
        while (response.refreshing() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            response = service.current();
        }
        assertThat(response.refreshing()).isFalse();
        return response;
    }

    private static final class MovableClock extends Clock {
        private volatile Instant now = MORNING;

        void advance(Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }
    }
}
