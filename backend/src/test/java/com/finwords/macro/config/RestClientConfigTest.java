package com.finwords.macro.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class RestClientConfigTest {

    private static AnnotationConfigApplicationContext context() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(MacroProperties.class, () -> new MacroProperties(null, null, null, null, null, null));
        context.register(CorsConfig.class);
        context.refresh();
        return context;
    }

    @Test
    void everyInjectionGetsItsOwnBuilderWithCommonTimeouts() {
        try (var context = context()) {
            RestClient.Builder first = context.getBean(RestClient.Builder.class);
            RestClient.Builder second = context.getBean(RestClient.Builder.class);
            assertThat(first).isNotSameAs(second);
            for (RestClient.Builder builder : List.of(first, second)) {
                Object factory = ReflectionTestUtils.getField(builder, "requestFactory");
                assertThat(ReflectionTestUtils.getField(factory, "connectTimeout")).isEqualTo(5_000);
                assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(10_000);
            }
        }
    }

    @Test
    void headersOfOneClientDoNotLeakIntoAnother() throws Exception {
        List<List<String>> agents = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            agents.add(exchange.getRequestHeaders().getOrDefault("X-Client", List.of()));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try (var context = context()) {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            context.getBean(RestClient.Builder.class).defaultHeader("X-Client", "a").build()
                    .get().uri(url).retrieve().toBodilessEntity();
            context.getBean(RestClient.Builder.class).build().get().uri(url).retrieve().toBodilessEntity();
        } finally {
            server.stop(0);
        }
        assertThat(agents).containsExactly(List.of("a"), List.of());
    }

    @Test
    void stalledServerIsCutOffByTheReadTimeout() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        var executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        try {
            RestClient client = RestClient.builder()
                    .requestFactory(CorsConfig.requestFactory(Duration.ofMillis(200), Duration.ofMillis(200)))
                    .build();
            assertThatThrownBy(() -> client.get()
                    .uri("http://127.0.0.1:" + server.getAddress().getPort() + "/").retrieve().body(String.class))
                    .isInstanceOf(ResourceAccessException.class)
                    .hasMessageContaining("timed out");
        } finally {
            release.countDown();
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
