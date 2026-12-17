package com.capstone.backend.grading;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShortAnswerGradingServiceTest {
    private static GradingQuestion exact() {
        return new GradingQuestion("Q-PY-BAS-02-004", "문제", "count += 1",
            "EXACT", List.of(), List.of(), "5.0.0");
    }

    private static GradingQuestion review() {
        return new GradingQuestion("Q-PY-BAS-01-003", "정수 설명", "int는 정수이다",
            "AI_REVIEW", List.of("int", "정수"),
            List.of("정수형 정의", "예의 적합성"), "5.0.0");
    }

    @Test void onlyEligibleAiReviewAnswersRequireExternalCall() {
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, true, false, "ok"));
        assertFalse(service.requiresExternalAi(exact(), "count += 1"));
        assertFalse(service.requiresExternalAi(review(), "int"));
        assertTrue(service.requiresExternalAi(review(), "int는 정수이다"));
        assertTrue(service.externalAiConfigured()); // Offline test double, not a real API adapter.
    }

    @Test void exactEndsAtStageTwoWithoutAi() {
        AtomicInteger calls = new AtomicInteger();
        var service = new ShortAnswerGradingService((q, a) -> {
            calls.incrementAndGet();
            throw new AssertionError("external AI must not be called for EXACT");
        });
        assertEquals("CORRECT", service.grade(exact(), "count += 1").status());
        assertEquals("INCORRECT", service.grade(exact(), "count += 2").status());
        assertEquals(2, service.grade(exact(), "count += 1").stage());
        assertEquals(0, calls.get());
    }

    @Test void missingKeywordRejectsWithoutAi() {
        var service = new ShortAnswerGradingService((q, a) -> {
            throw new AssertionError("no AI call should be made");
        });
        var result = service.grade(review(), "int만 언급한다");
        assertEquals("INCORRECT", result.status());
        assertEquals(3, result.stage());
        assertEquals(Boolean.FALSE, result.bktCorrect());
    }

    @Test void oneExternalCallAndTwoDistinctChecks() {
        AtomicInteger calls = new AtomicInteger();
        var service = new ShortAnswerGradingService((q, a) -> {
            calls.incrementAndGet();
            return new SemanticEvaluator.Evaluation(true, true, false, "두 기준 충족");
        });
        var result = service.grade(review(), "int는 정수이다");
        assertEquals("CORRECT", result.status());
        assertEquals(6, result.stage());
        assertEquals(Boolean.TRUE, result.bktCorrect());
        assertEquals(1, calls.get());
    }

    @Test void semanticAbsenceFailsStageFour() {
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(false, false, false, "필수 평가 요소 누락"));
        var result = service.grade(review(), "int는 정수가 아니다");
        assertEquals("INCORRECT", result.status());
        assertEquals(4, result.stage());
    }

    @Test void contradictoryExplanationFailsStageFive() {
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, false, false, "인과관계 오류"));
        var result = service.grade(review(), "int는 정수가 아니다");
        assertEquals("INCORRECT", result.status());
        assertEquals(5, result.stage());
    }

    @Test void timeoutAndUncertaintyHoldBkt() {
        var offline = new ShortAnswerGradingService((q, a) -> {throw new IllegalStateException("API unavailable");});
        var uncertain = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, true, true, "uncertain"));
        assertEquals("NEEDS_REVIEW", offline.grade(review(), "int는 정수이다").status());
        assertNull(offline.grade(review(), "int는 정수이다").bktCorrect());
        assertNull(uncertain.grade(review(), "int는 정수이다").bktCorrect());
    }

    @Test void fullyMatchingReferenceDoesNotBypassAiReview() {
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(false, false, false, "evaluation element missing"));
        assertEquals(4, service.grade(review(), "int는 정수이다").stage());
    }

    @Test void koreanCodeIdentifiersAreRejectedBeforeExternalAi() {
        AtomicInteger calls = new AtomicInteger();
        var service = new ShortAnswerGradingService((q, a) -> {
            calls.incrementAndGet();
            return new SemanticEvaluator.Evaluation(true, true, false, "ok");
        });
        var q = new GradingQuestion("Q-PY-BAS-02-019", "합계", "total = 600 * 2 + 1800 * 3",
            "AI_REVIEW", List.of("600", "2", "1800", "3", "+", "*"),
            List.of("합산"), "5.0.0");
        String korean = "총합 = 600 * 2 + 1800 * 3";
        assertFalse(service.requiresExternalAi(q, korean));
        assertEquals("INCORRECT", service.grade(q, korean).status());
        assertEquals(0, calls.get());
        for (String name : List.of("total", "sum", "total_amount")) {
            String answer = name + " = 600 * 2 + 1800 * 3";
            assertTrue(service.requiresExternalAi(q, answer));
            assertEquals("CORRECT", service.grade(q, answer).status());
        }
        assertEquals(3, calls.get());
    }

    @Test void koreanStringDataAndExplanationRemainValid() {
        var code = new GradingQuestion("Q-PY-INT-01-013", "추가", "tasks.append('정리')",
            "AI_REVIEW", List.of("append", "정리"), List.of("추가"), "5.0.0");
        assertFalse(CodeAnswerPolicy.rejects(code, code.answer()));
        assertTrue(CodeAnswerPolicy.rejects(code, "작업.append('정리')"));
        var mixed = new GradingQuestion("Q-PY-BAS-02-018", "대입", "a = a * 3 이며 실행 후 a는 12이다.",
            "AI_REVIEW", List.of("a", "*", "3", "12"), List.of("대입"), "5.0.0");
        assertFalse(CodeAnswerPolicy.rejects(mixed, mixed.answer()));
        assertTrue(CodeAnswerPolicy.rejects(mixed, "총합 = a * 3 이며 실행 후 a는 12이다."));
        var remainder = new GradingQuestion("Q-PY-BAS-02-013", "나머지", "%는 나눗셈의 나머지를 구한다. 남는 개수는 23 % 5이므로 3개다.",
            "AI_REVIEW", List.of("%", "23", "5", "3"), List.of("나머지"), "5.0.0");
        assertFalse(CodeAnswerPolicy.rejects(remainder, remainder.answer()));
        assertTrue(CodeAnswerPolicy.rejects(remainder, "나머지는 23 % 값으로 구한다."));
        assertFalse(CodeAnswerPolicy.rejects(review(), "int는 정수이다"));
    }

    @Test void reviewedCodeBankClassificationAndReferenceAnswersRemainValid() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("user.dir"));
        if (root.getFileName().toString().equals("backend")) root = root.getParent();
        var ai = root.resolve("AI");
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var rules = mapper.readTree(ai.resolve("data/grading/short_answer_rules.json").toFile()).path("questions");
        int codeCount = 0;
        var entries = rules.fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            var rule = entry.getValue();
            String[] source = entry.getKey().split("/");
            String id = "Q-" + source[0] + "-" + String.format("%03d", 10 + Integer.parseInt(source[1].substring(1)));
            var q = mapper.readTree(ai.resolve("data/approved").resolve(id + ".json").toFile());
            var answerRule = q.path("ANSWER_RULE");
            java.util.List<String> keywords = new java.util.ArrayList<>();
            answerRule.path("requiredKeywords").forEach(x -> keywords.add(x.asText()));
            java.util.List<String> elements = new java.util.ArrayList<>();
            answerRule.path("requiredEvaluationElements").forEach(x -> elements.add(x.asText()));
            var question = new GradingQuestion(id, q.path("stem").asText(), q.path("answer").asText(),
                answerRule.path("mode").asText(), keywords, elements, q.path("schemaVersion").asText());
            assertEquals(rule.path("ANSWER_RULE"), answerRule, id);
            for (String keyword : keywords) {
                assertTrue(question.answer().contains(keyword), id + ": " + keyword);
            }
            boolean code = List.of("SHORT_CODE", "LONG_CODE").contains(rule.path("shortAnswerKind").asText());
            assertEquals(code, CodeAnswerPolicy.applies(question), id);
            if (code) {
                codeCount++;
                assertFalse(CodeAnswerPolicy.rejects(question, question.answer()), id);
            }
            if (id.equals("Q-PY-BAS-01-016")) {
                assertEquals(List.of("자료형", "float"), keywords);
                var service = new ShortAnswerGradingService((g, a) ->
                    new SemanticEvaluator.Evaluation(true, true, false, "ok"));
                assertTrue(service.requiresExternalAi(question, "값의 자료형을 확인하며 결과는 float이다."));
                assertEquals("CORRECT", service.grade(question, "값의 자료형을 확인하며 결과는 float이다.").status());
                assertEquals("INCORRECT", service.grade(question, "type(2.5)는 float이다.").status());
            }
        }
        assertEquals(48, codeCount);
    }

    @Test void signedS10AcceptsAlternativesButRequiresEveryGroup() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("user.dir"));
        if (root.getFileName().toString().equals("backend")) root = root.getParent();
        var store = new ApprovedQuestionStore(new com.fasterxml.jackson.databind.ObjectMapper(),
            root.resolve("AI/data/approved").toString());
        var question = store.load("Q-PY-BAS-02-020");
        assertEquals(List.of("괄호", "곱셈", "+"), question.requiredKeywords());
        var calls = new AtomicInteger();
        var service = new ShortAnswerGradingService((q, a) -> {
            calls.incrementAndGet();
            return new SemanticEvaluator.Evaluation(true, true, false, "ok");
        });
        for (String answer : List.of(question.answer(),
                "괄호 안의 덧셈 우선, 이후 곱하기",
                "(a + b) * c는 +부터, a + b * c는 *부터",
                "( ) 안의 더하기와 곱셈")) {
            assertTrue(service.requiresExternalAi(question, answer), answer);
            assertEquals("CORRECT", service.grade(question, answer).status(), answer);
        }
        for (String answer : List.of("곱하기와 더하기", "괄호와 곱셈", "괄호와 덧셈", "(만 쓰고 *와 +")) {
            assertFalse(service.requiresExternalAi(question, answer), answer);
            assertEquals("INCORRECT", service.grade(question, answer).status(), answer);
        }
        assertEquals(4, calls.get());
    }

    @Test void signedCodeQuestionsAllowUnspecifiedIdentifierNames() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("user.dir"));
        if (root.getFileName().toString().equals("backend")) root = root.getParent();
        var store = new ApprovedQuestionStore(new com.fasterxml.jackson.databind.ObjectMapper(),
            root.resolve("AI/data/approved").toString());
        var condition = store.load("Q-PY-BEG-01-012");
        assertEquals(List.of(">=", "and", "70", "80"), condition.requiredKeywords());
        var calls = new AtomicInteger();
        var service = new ShortAnswerGradingService((q, a) -> {
            calls.incrementAndGet();
            return new SemanticEvaluator.Evaluation(true, true, false, "ok");
        });
        for (String answer : List.of(condition.answer(), "a >= 70 and b >= 80",
                "points >= 70 and rate >= 80")) {
            assertTrue(service.requiresExternalAi(condition, answer));
            assertEquals("CORRECT", service.grade(condition, answer).status());
        }
        assertFalse(service.requiresExternalAi(condition, "a >= 70 or b >= 80"));
        assertEquals("INCORRECT", service.grade(condition, "a >= 70 or b >= 80").status());
        assertEquals("INCORRECT", service.grade(condition, "\uC810\uC218 >= 70 and b >= 80").status());
        var constructor = store.load("Q-PY-ADV-01-011");
        assertTrue(constructor.requiredKeywords().contains("self"));
        assertTrue(constructor.requiredEvaluationElements().containsAll(List.of("self.name", "self.price")));
        String alternative = "class Product:\n    def __init__(instance, name, price):\n        instance.name = name\n        instance.price = price";
        assertFalse(service.requiresExternalAi(constructor, alternative));
        assertEquals("INCORRECT", service.grade(constructor, alternative).status());
        assertTrue(service.requiresExternalAi(constructor, constructor.answer()));
        assertEquals("CORRECT", service.grade(constructor, constructor.answer()).status());
        // A name explicitly specified by the question must remain in the keyword gate.
        var specified = store.load("Q-PY-BEG-01-013");
        assertTrue(specified.requiredKeywords().containsAll(List.of("is_student", "age", "or")));
        assertFalse(service.requiresExternalAi(specified, "student or years >= 65"));
        assertEquals(4, calls.get());
    }

    @Test void explanatoryQuestionsUseMeaningfulKeywordsInsteadOfRepeatingPrompt() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("user.dir"));
        if (root.getFileName().toString().equals("backend")) root = root.getParent();
        var store = new ApprovedQuestionStore(new com.fasterxml.jackson.databind.ObjectMapper(),
            root.resolve("AI/data/approved").toString());
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, true, false, "ok"));
        var naming = store.load("Q-PY-BAS-01-020");
        assertEquals(List.of("의미", "명확", "알 수 있"), naming.requiredKeywords());
        assertFalse(naming.requiredKeywords().contains("item_count"));
        assertTrue(service.requiresExternalAi(naming, naming.answer()));
        assertTrue(service.requiresExternalAi(naming, "변수명의 의미가 명확해서 저장된 내용을 알 수 있고 읽기 쉽다."));
        assertFalse(service.requiresExternalAi(naming, "item_count가 더 좋다."));
        var branches = store.load("Q-PY-BEG-02-012");
        assertTrue(service.requiresExternalAi(branches, "독립적인 조건은 모두 참이면 둘 다 실행되고 연결된 조건은 하나만 실행된다."));
        var defaults = store.load("Q-PY-INT-03-015");
        assertTrue(service.requiresExternalAi(defaults, "인자를 생략하면 함수 정의 시 설정한 값이 사용된다."));
        assertFalse(service.requiresExternalAi(defaults, "기본값을 사용한다."));
    }

    @Test void signedSymbolNamesAcceptEquivalentSymbols() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("user.dir"));
        if (root.getFileName().toString().equals("backend")) root = root.getParent();
        var store = new ApprovedQuestionStore(new com.fasterxml.jackson.databind.ObjectMapper(),
            root.resolve("AI/data/approved").toString());
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, true, false, "ok"));
        var quotes = store.load("Q-PY-BAS-01-014");
        assertEquals(List.of("문자", "정수", "따옴표"), quotes.requiredKeywords());
        for (String answer : List.of(quotes.answer(), "' ' 안은 문자이고 정수와 다르다",
                "\" \" 안은 문자이고 정수와 다르다", "'10'은 문자이고 10은 정수이다",
                "\"10\"은 문자이고 10은 정수이다")) {
            assertTrue(service.requiresExternalAi(quotes, answer), answer);
        }
        for (String answer : List.of("문자와 정수는 다르다", "' 문자와 정수", "\" 문자와 정수",
                "'10'은 문자이다")) {
            assertFalse(service.requiresExternalAi(quotes, answer), answer);
            assertEquals("INCORRECT", service.grade(quotes, answer).status());
        }
        var decimal = store.load("Q-PY-BAS-01-013");
        assertTrue(service.requiresExternalAi(decimal, "정수는 10, 실수는 3.5처럼 .이 포함될 수 있다"));
        assertFalse(service.requiresExternalAi(decimal, "정수는 10, 실수는 35"));
        var parens = store.load("Q-PY-BAS-02-020");
        assertTrue(service.requiresExternalAi(parens, "(a+b)*c의 +부터 계산한다"));
        assertFalse(service.requiresExternalAi(parens, "(a+b)c의 +부터 계산한다"));
    }

    @Test void invalidInputRejected() {
        var service = new ShortAnswerGradingService((q, a) ->
            new SemanticEvaluator.Evaluation(true, true, false, "ok"));
        assertThrows(IllegalArgumentException.class, () -> service.grade(review(), null));
        assertThrows(IllegalArgumentException.class, () -> service.grade(review(), "x".repeat(10001)));
        assertThrows(IllegalArgumentException.class, () ->
            new GradingQuestion("q", "s", "a", "AI_REVIEW", List.of("A"), List.of(), "5.0.0"));
    }
}
