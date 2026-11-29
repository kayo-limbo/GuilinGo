package com.guilingo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeepSeekTest {
    @Test
    void retriesTransientProviderFailureOnce() throws Exception {
        var mapper = new ObjectMapper();
        var attempts = new AtomicInteger();
        var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/chat/completions", exchange -> {
            try (exchange) {
                if (attempts.incrementAndGet() == 1) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                byte[] body = """
                        {"choices":[{"finish_reason":"stop","message":{"content":"{\\"visits\\":[]}"}}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        http.start();
        try {
            var client = new DeepSeek(mapper, "fake-key", "test-model", "http://127.0.0.1:" + http.getAddress().getPort());
            var output = client.complete("返回 JSON", Map.of("prompt", "象鼻山"), List.of(),
                    (tool, args) -> { throw new AssertionError("Unexpected tool call"); },
                    System.nanoTime() + Duration.ofSeconds(10).toNanos());
            assertEquals(2, attempts.get());
            assertEquals(mapper.createArrayNode(), output.path("visits"));
        } finally {
            http.stop(0);
        }
    }

    @Test
    void forwardsToolCallResultUsingTheMatchingId() throws Exception {
        var mapper = new ObjectMapper();
        var requests = new CopyOnWriteArrayList<JsonNode>();
        var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/chat/completions", exchange -> {
            try (exchange) {
                requests.add(mapper.readTree(exchange.getRequestBody()));
                String response = requests.size() == 1 ? """
                        {"choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[
                          {"id":"call_1","type":"function","function":{"name":"searchPlaces","arguments":"{\\"query\\":\\"象鼻山\\"}"}}
                        ]}}]}
                        """ : """
                        {"choices":[{"finish_reason":"stop","message":{"content":"{\\"visits\\":[]}"}}]}
                        """;
                byte[] body = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        http.start();
        try {
            var client = new DeepSeek(mapper, "fake-key", "test-model", "http://127.0.0.1:" + http.getAddress().getPort());
            var output = client.complete("返回 JSON", Map.of("prompt", "象鼻山"), AgentTools.DISCOVERY, (tool, args) -> {
                assertEquals("searchPlaces", tool);
                assertEquals("象鼻山", args.path("query").asText());
                return List.of(Map.of("id", "place_elephant_hill"));
            }, System.nanoTime() + Duration.ofSeconds(10).toNanos());
            assertEquals(0, output.path("visits").size());
            var messages = requests.get(1).path("messages");
            assertEquals("call_1", messages.path(2).path("tool_calls").path(0).path("id").asText());
            assertEquals("call_1", messages.path(3).path("tool_call_id").asText());
            assertEquals("place_elephant_hill", mapper.readTree(messages.path(3).path("content").asText()).path(0).path("id").asText());
        } finally {
            http.stop(0);
        }
    }
}
