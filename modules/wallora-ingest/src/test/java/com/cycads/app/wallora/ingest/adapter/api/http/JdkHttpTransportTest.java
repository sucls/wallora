package com.cycads.app.wallora.ingest.adapter.api.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdkHttpTransportTest {

    private static HttpServer server(AtomicInteger calls, boolean alwaysForbidden) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/data", exchange -> {
            int n = calls.incrementAndGet();
            if (alwaysForbidden) {
                exchange.sendResponseHeaders(403, -1);
            } else if (n == 1) {
                exchange.getResponseHeaders().add("Retry-After", "0");
                exchange.sendResponseHeaders(429, -1);
            } else {
                byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        return server;
    }

    @Test
    void retriesOn429UsingRetryAfterHeader() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(calls, false);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/data";
            HttpTransport.Response response = new JdkHttpTransport().get(url);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.text()).isEqualTo("{\"ok\":true}");
            assertThat(calls.get()).isEqualTo(2);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void other4xxStillFailWithoutRetry() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = server(calls, true);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/data";
            assertThatThrownBy(() -> new JdkHttpTransport().get(url))
                    .isInstanceOf(ApiHttpException.class)
                    .extracting(e -> ((ApiHttpException) e).status())
                    .isEqualTo(403);
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }
}
