// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\OpenAiCompatibleClient.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * OpenAI 兼容端点客户端（chat completions + embeddings）。
 * 失败统一抛 {@link Ports.PortUnavailableException}，消息只含模型名/状态/截断响应体，
 * 绝不包含 API 密钥——密钥只进 Authorization 头。
 */
public final class OpenAiCompatibleClient {

    private static final int MAX_ERROR_BODY = 300;

    private final String baseUrl;
    private final String apiKey;
    private final Duration timeout;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();

    public OpenAiCompatibleClient(String baseUrl, String apiKey, Duration timeout) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey == null ? "" : apiKey;
        this.timeout = timeout == null ? Duration.ofSeconds(30) : timeout;
        this.http = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    /** 批量嵌入，返回顺序与输入一致。 */
    public List<double[]> embed(String model, List<String> texts) {
        ObjectNode body = json.createObjectNode();
        body.put("model", model);
        ArrayNode input = body.putArray("input");
        texts.forEach(input::add);
        JsonNode root = postJson("/embeddings", model, body);
        JsonNode data = root.path("data");
        List<double[]> vectors = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            JsonNode embedding = data.path(i).path("embedding");
            if (!embedding.isArray()) {
                throw new Ports.PortUnavailableException(
                        "embedding response missing vector for model " + model);
            }
            double[] vector = new double[embedding.size()];
            for (int j = 0; j < embedding.size(); j++) {
                vector[j] = embedding.path(j).asDouble();
            }
            vectors.add(vector);
        }
        return vectors;
    }

    /** 单轮对话补全，返回 choices[0].message.content。 */
    public String chat(String model, String systemPrompt, String userPrompt) {
        ObjectNode body = json.createObjectNode();
        body.put("model", model);
        body.put("temperature", 0);
        ArrayNode messages = body.putArray("messages");
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.addObject().put("role", "system").put("content", systemPrompt);
        }
        messages.addObject().put("role", "user").put("content", userPrompt);
        JsonNode root = postJson("/chat/completions", model, body);
        String content = root.path("choices").path(0).path("message").path("content").asText(null);
        if (content == null) {
            throw new Ports.PortUnavailableException(
                    "chat response missing content for model " + model);
        }
        return content;
    }

    /** 流式对话：解析上游 SSE 的 delta.content，逐块回调；失败统一抛不可用错误且不泄漏密钥。 */
    public java.util.List<String> chatStream(String model, String systemPrompt, String userPrompt) {
        ObjectNode body = json.createObjectNode();
        body.put("model", model);
        body.put("temperature", 0);
        body.put("stream", true);
        ArrayNode messages = body.putArray("messages");
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.addObject().put("role", "system").put("content", systemPrompt);
        }
        messages.addObject().put("role", "user").put("content", userPrompt);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (!apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        HttpResponse<java.util.stream.Stream<String>> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofLines());
        } catch (IOException e) {
            throw new Ports.PortUnavailableException(
                    "model endpoint unreachable for model " + model + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Ports.PortUnavailableException("model call interrupted for model " + model);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String snippet = response.body() == null ? "" : response.body().limit(3).reduce("", (a, b) -> a + b);
            if (snippet.length() > MAX_ERROR_BODY) {
                snippet = snippet.substring(0, MAX_ERROR_BODY);
            }
            throw new Ports.PortUnavailableException(
                    "model " + model + " failed: HTTP " + response.statusCode() + " " + snippet);
        }
        java.util.List<String> chunks = new ArrayList<>();
        try (var lines = response.body()) {
            lines.forEach(line -> {
                if (line == null || !line.startsWith("data:")) {
                    return;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) {
                    return;
                }
                try {
                    String delta = json.readTree(data).path("choices").path(0)
                            .path("delta").path("content").asText("");
                    if (!delta.isEmpty()) {
                        chunks.add(delta);
                    }
                } catch (IOException ignored) {
                    // 非 JSON 行忽略，不编造内容
                }
            });
        }
        return chunks;
    }

    /** 图片视觉描述：base64 image_url 内容部件。 */
    public String describeImage(String model, String fileName, byte[] bytes) {
        String mime = mimeOf(fileName);
        String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
        ObjectNode body = json.createObjectNode();
        body.put("model", model);
        body.put("temperature", 0);
        ArrayNode messages = body.putArray("messages");
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        ArrayNode content = user.putArray("content");
        content.addObject().put("type", "text")
                .put("text", "请详细描述这张图片中的可见内容、文字与结构，不要猜测不可见信息。");
        content.addObject().put("type", "image_url")
                .putObject("image_url").put("url", dataUrl);
        JsonNode root = postJson("/chat/completions", model, body);
        String text = root.path("choices").path(0).path("message").path("content").asText(null);
        if (text == null || text.isBlank()) {
            throw new Ports.PortUnavailableException(
                    "vision response missing description for model " + model);
        }
        return text;
    }

    private JsonNode postJson(String path, String model, ObjectNode body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (!apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new Ports.PortUnavailableException(
                    "model endpoint unreachable for model " + model + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Ports.PortUnavailableException("model call interrupted for model " + model);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String snippet = response.body() == null ? "" : response.body();
            if (snippet.length() > MAX_ERROR_BODY) {
                snippet = snippet.substring(0, MAX_ERROR_BODY);
            }
            throw new Ports.PortUnavailableException("model " + model + " failed: HTTP "
                    + response.statusCode() + " " + snippet);
        }
        try {
            return json.readTree(response.body());
        } catch (IOException e) {
            throw new Ports.PortUnavailableException(
                    "model " + model + " returned malformed JSON");
        }
    }

    private static String mimeOf(String fileName) {
        String lower = fileName == null ? "" : fileName.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".png")) { return "image/png"; }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) { return "image/jpeg"; }
        if (lower.endsWith(".gif")) { return "image/gif"; }
        if (lower.endsWith(".webp")) { return "image/webp"; }
        return "application/octet-stream";
    }
}
