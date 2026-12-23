package com.javenture.ai;

import java.util.concurrent.CompletableFuture;

/**
 * Async client interface for calling Gemini LLM API without blocking the Netty game loop.
 */
public interface GeminiClient {

    CompletableFuture<String> generateContentAsync(String prompt);
}
