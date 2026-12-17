package com.capstone.backend.grading;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenAiResponsesEvaluatorTest {
    private final OpenAiResponsesEvaluator evaluator =
        new OpenAiResponsesEvaluator(new ObjectMapper());

    @Test void parsesStrictCompletedEnvelope() throws Exception {
        String response = """
          {"status":"completed","output":[{"type":"message","content":[
            {"type":"output_text","text":"{\\"stage4Pass\\":true,\\"stage5Pass\\":false,\\"uncertain\\":false,\\"reason\\":\\"wrong meaning\\"}"}
          ]}]}
          """;
        var result = evaluator.parseResponse(response);
        assertTrue(result.stage4Pass());
        assertFalse(result.stage5Pass());
        assertFalse(result.uncertain());
    }

    @Test void rejectsMissingOrNonBooleanFlags() {
        String missing = """
          {"status":"completed","output":[{"content":[{"type":"output_text",
          "text":"{\\"stage4Pass\\":true,\\"stage5Pass\\":true,\\"reason\\":\\"ok\\"}"}]}]}
          """;
        assertThrows(Exception.class, () -> evaluator.parseResponse(missing));
        assertThrows(Exception.class, () -> evaluator.parseResponse("{\"status\":\"incomplete\"}"));
        assertThrows(Exception.class, () -> evaluator.parseResponse("{\"status\":\"completed\",\"output\":[]}"));
    }

    @Test void noCredentialsPreventsAnHttpRequest() throws Exception {
        HttpClient http = mock(HttpClient.class);
        var offline = new OpenAiResponsesEvaluator(new ObjectMapper(), http, () -> "", () -> "gpt-6-luna");
        assertFalse(offline.isConfigured());
        var question = new GradingQuestion("Q-PY-BAS-01-011", "test", "a = 85", "AI_REVIEW",
            List.of("85"), List.of("integer 85"), "5.0.0");
        assertThrows(IllegalStateException.class, () -> offline.evaluate(question, "b = 85"));
        verifyNoInteractions(http);
    }

    @Test void realResponsesHttpAdapterWaitsForReplyBeforeItReturnsVerdict() throws Exception {
        HttpClient http = mock(HttpClient.class);
        @SuppressWarnings("unchecked")
        HttpResponse<String> reply = (HttpResponse<String>) mock(HttpResponse.class);
        String grade = "{\"stage4Pass\":true,\"stage5Pass\":true,\"uncertain\":false,\"reason\":\"ok\"}";
        String payload = new ObjectMapper().writeValueAsString(Map.of(
            "status", "completed",
            "output", List.of(Map.of("content",
                List.of(Map.of("type", "output_text", "text", grade))))));
        when(reply.statusCode()).thenReturn(200);
        when(reply.body()).thenReturn(payload);
        CountDownLatch requestReceived = new CountDownLatch(1);
        CountDownLatch responseReleased = new CountDownLatch(1);
        AtomicReference<HttpRequest> actualRequest = new AtomicReference<>();
        when(http.send(any(HttpRequest.class), any())).thenAnswer(invocation -> {
            actualRequest.set(invocation.getArgument(0));
            requestReceived.countDown();
            if (!responseReleased.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("HTTP response was not released");
            }
            return reply;
        });
        var online = new OpenAiResponsesEvaluator(new ObjectMapper(), http,
            () -> "test-api-key", () -> "gpt-6-luna");
        var question = new GradingQuestion("Q-PY-BAS-01-011", "test", "a = 85", "AI_REVIEW",
            List.of("85"), List.of("integer 85"), "5.0.0");
        var worker = Executors.newSingleThreadExecutor();
        try {
            var future = worker.submit(() -> online.evaluate(question, "b = 85"));
            assertTrue(requestReceived.await(3, TimeUnit.SECONDS));
            assertFalse(future.isDone(), "grading must not finish before the HTTP response");
            assertEquals("https://api.openai.com/v1/responses",
                actualRequest.get().uri().toString());
            assertEquals(java.time.Duration.ofSeconds(8), actualRequest.get().timeout().orElseThrow(),
                "overall grading HTTP request must be limited to 8 seconds");
            assertEquals("Bearer test-api-key",
                actualRequest.get().headers().firstValue("Authorization").orElse(null));
            responseReleased.countDown();
            var result = future.get(3, TimeUnit.SECONDS);
            assertTrue(result.stage4Pass());
            assertTrue(result.stage5Pass());
            assertFalse(result.uncertain());
            verify(http, times(1)).send(any(HttpRequest.class), any());
        } finally {
            responseReleased.countDown();
            worker.shutdownNow();
        }
    }
}
