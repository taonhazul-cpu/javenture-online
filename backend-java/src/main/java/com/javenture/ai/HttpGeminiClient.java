package com.javenture.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Async Gemini API client built on Java 21 HttpClient.sendAsync().
 */
public class HttpGeminiClient implements GeminiClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DEFAULT_MODEL = "gemini-2.0-flash";
    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final HttpClient httpClient;
    private final String apiKey;
    private final String model;

    public HttpGeminiClient(String apiKey, ExecutorService virtualExecutor) {
        this(apiKey, DEFAULT_MODEL, virtualExecutor);
    }

    public HttpGeminiClient(String apiKey, String model, ExecutorService virtualExecutor) {
        this.apiKey = apiKey;
        this.model = model;
        this.httpClient = HttpClient.newBuilder()
                .executor(virtualExecutor)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public CompletableFuture<String> generateContentAsync(String prompt) {
        if (apiKey == null || apiKey.isBlank()) {
            return CompletableFuture.completedFuture(
                    "{\"replyText\":\"(NPC đang suy nghĩ... Hãy cấu hình GEMINI_API_KEY để kích hoạt hội thoại AI.)\",\"mood\":\"NEUTRAL\",\"trustDelta\":0}");
        }

        try {
            ObjectNode root = MAPPER.createObjectNode();
            ArrayNode contents = root.putArray("contents");
            ObjectNode userMsg = contents.addObject();
            userMsg.put("role", "user");
            userMsg.putArray("parts").addObject().put("text", prompt);

            ObjectNode genConfig = root.putObject("generationConfig");
            genConfig.put("responseMimeType", "application/json");
            genConfig.put("temperature", 0.7);

            String body = MAPPER.writeValueAsString(root);
            URI uri = URI.create(BASE_URL + model + ":generateContent?key=" + apiKey);

            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() < 200 || response.statusCode() >= 300) {
                            throw new RuntimeException("Gemini API HTTP " + response.statusCode() + ": " + response.body());
                        }
                        return extractCandidateText(response.body());
                    });
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private String extractCandidateText(String rawResponse) {
        try {
            JsonNode root = MAPPER.readTree(rawResponse);
            JsonNode textNode = root.path("candidates").path(0)
                    .path("content").path("parts").path(0).path("text");
            return textNode.asText("");
        } catch (Exception e) {
            return "";
        }
    }
}
