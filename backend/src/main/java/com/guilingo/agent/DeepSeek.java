package com.guilingo.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.guilingo.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

@Component
class DeepSeek {
    private static final int MAX_ROUNDS = 6;
    private static final int MAX_CALLS = 24;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper mapper;
    private final String key;
    private final String model;
    private final URI endpoint;

    DeepSeek(ObjectMapper mapper, @Value("${DEEPSEEK_API_KEY:}") String key,
             @Value("${DEEPSEEK_MODEL:deepseek-flash}") String model,
             @Value("${DEEPSEEK_API_ORIGIN:https://api.deepseek.com}") String origin) {
        this.mapper = mapper;
        this.key = key;
        this.model = model;
        this.endpoint = URI.create(origin.replaceAll("/+$", "") + "/chat/completions");
    }

    boolean configured() {
        return !key.isBlank() && !model.isBlank();
    }

    JsonNode complete(String instructions, Object input, List<Object> tools,
                      BiFunction<String, JsonNode, Object> invoke, long deadline) {
        if (!configured()) {
            throw failure(503, "NOT_CONFIGURED", "规划模型尚未配置，请联系管理员", false);
        }
        var messages = mapper.createArrayNode();
        messages.addObject().put("role", "system").put("content", instructions);
        messages.addObject().put("role", "user").put("content", encode(input));
        var payload = mapper.createObjectNode();
        payload.put("model", model).put("max_tokens", 4096);
        payload.set("thinking", mapper.valueToTree(Map.of("type", "disabled")));
        payload.set("messages", messages);
        payload.set("response_format", mapper.valueToTree(Map.of("type", "json_object")));
        if (!tools.isEmpty()) {
            payload.set("tools", mapper.valueToTree(tools));
        }
        Set<String> seenIds = new HashSet<>();
        for (int round = 0; round < MAX_ROUNDS; round++) {
            JsonNode choice = send(payload, deadline).path("choices").path(0);
            JsonNode message = choice.path("message");
            JsonNode calls = message.path("tool_calls");
            if (calls.isArray() && !calls.isEmpty()) {
                if (seenIds.size() + calls.size() > MAX_CALLS) {
                    throw unavailable();
                }
                ObjectNode assistant = messages.addObject().put("role", "assistant");
                assistant.set("content", message.path("content").isTextual() ? message.path("content") : mapper.nullNode());
                assistant.set("tool_calls", calls);
                for (JsonNode call : calls) {
                    String id = call.path("id").asText("");
                    String name = call.path("function").path("name").asText("");
                    if (id.isBlank() || !seenIds.add(id) || !"function".equals(call.path("type").asText())) {
                        throw unavailable();
                    }
                    Object result;
                    try {
                        JsonNode args = mapper.readTree(call.path("function").path("arguments").asText(""));
                        if (args == null || !args.isObject()) {
                            throw new IllegalArgumentException();
                        }
                        requireTime(deadline);
                        result = invoke.apply(name, args);
                    } catch (JsonProcessingException | IllegalArgumentException error) {
                        result = Map.of("error", "INVALID_TOOL_ARGUMENTS");
                    }
                    messages.addObject().put("role", "tool").put("tool_call_id", id).put("content", encode(result));
                }
            } else if ("stop".equals(choice.path("finish_reason").asText()) && message.path("content").isTextual()) {
                try {
                    JsonNode output = mapper.readTree(message.path("content").asText());
                    if (output != null && output.isObject()) {
                        return output;
                    }
                } catch (JsonProcessingException ignored) {
                    // Retry the malformed response within the same request deadline.
                }
                messages.addObject().put("role", "user").put("content", "请按任务定义重新返回一个完整 JSON 对象。");
            } else {
                throw unavailable();
            }
        }
        throw unavailable();
    }

    static Duration requireTime(long deadline) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
            throw new ApiException(504, "REQUEST_TIMEOUT", "规划超时，请稍后重试", true, null);
        }
        return Duration.ofNanos(remaining);
    }

    static ApiException unavailable() {
        return failure(503, "INVALID_MODEL_RESPONSE", "规划模型暂未返回可用结果，请重试", true);
    }

    private static ApiException failure(int status, String reason, String message, boolean retryable) {
        String code = status == 504 ? "REQUEST_TIMEOUT" : "UPSTREAM_UNAVAILABLE";
        return new ApiException(status, code, message, retryable, Map.of("tool", "deepseek", "reason", reason));
    }

    private JsonNode send(JsonNode payload, long deadline) {
        String body = encode(payload);
        var response = sendRequest(body, deadline);
        int status = response.statusCode();
        if ((status == 502 || status == 503 || status == 504)
                && requireTime(deadline).compareTo(Duration.ofSeconds(2)) >= 0) {
            response = sendRequest(body, deadline);
            status = response.statusCode();
        }
        switch (status) {
            case 200 -> {
                try {
                    JsonNode result = mapper.readTree(response.body());
                    if (result != null && result.isObject()) {
                        return result;
                    }
                } catch (JsonProcessingException error) {
                    throw unavailable();
                }
                throw unavailable();
            }
            case 401 -> throw failure(503, "HTTP_401", "规划模型鉴权失败，请联系管理员检查 DeepSeek 配置", false);
            case 402 -> throw failure(503, "HTTP_402", "规划模型余额不足，请联系管理员", false);
            case 429 -> throw failure(503, "HTTP_429", "规划模型请求过多，请稍后重试", true);
            default -> throw failure(503, "HTTP_" + status, "规划模型暂不可用，请稍后重试", true);
        }
    }

    private HttpResponse<String> sendRequest(String body, long deadline) {
        Duration remaining = requireTime(deadline);
        var request = HttpRequest.newBuilder(endpoint)
                .timeout(remaining.compareTo(Duration.ofSeconds(15)) < 0 ? remaining : Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException timeout) {
            throw failure(504, "HTTP_TIMEOUT", "规划模型响应超时，请稍后重试", true);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure(503, "INTERRUPTED", "规划请求已中断，请重试", true);
        } catch (IOException error) {
            throw failure(503, "CONNECTION_ERROR", "暂时无法连接规划模型，请稍后重试", true);
        }
    }

    private String encode(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException error) {
            throw unavailable();
        }
    }
}
