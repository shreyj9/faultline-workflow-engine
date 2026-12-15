package com.shreyjain.faultline.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.*;

class HttpProbeHandlerTest {

    @Test
    void successfulHttpRequestReturnsMetrics() throws Exception {

        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/health", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        server.start();

        try {
            ObjectMapper mapper = new ObjectMapper();

            var handler = new HttpProbeHandler(
                    mapper,
                    "http://127.0.0.1:"
                    + server.getAddress().getPort()
                    + "/health");

            var result = mapper.readTree(handler.execute("{}"));

            assertThat(result.path("healthy").asBoolean()).isTrue();
            assertThat(result.path("statusCode").asInt()).isEqualTo(200);
            assertThat(result.path("latencyMs").asLong())
                    .isGreaterThanOrEqualTo(0);

        } finally {
            server.stop(0);
        }
    }

    @Test
    void failedHttpRequestRaisesExecutionError() throws Exception {

        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/health", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        server.start();

        try {
            var handler = new HttpProbeHandler(
                    new ObjectMapper(),
                    "http://127.0.0.1:"
                    + server.getAddress().getPort()
                    + "/health");

            assertThatThrownBy(() -> handler.execute("{}"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("503");

        } finally {
            server.stop(0);
        }
    }
}
