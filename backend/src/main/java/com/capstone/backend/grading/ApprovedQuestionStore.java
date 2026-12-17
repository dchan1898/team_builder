package com.capstone.backend.grading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reads server-side APPROVED_CODE questions only, checking the original
 * Python approval ledger's SHA-256 and HMAC before admitting a question.
 * No client-supplied answer key, rubric, or approval state is ever accepted.
 * No directory or secret is created by this class.
 */
@Component
public final class ApprovedQuestionStore {
    private final ObjectMapper mapper;
    private final Path approvedDir;
    private final byte[] configuredVerificationKey;

    @Autowired
    public ApprovedQuestionStore(ObjectMapper mapper,
                                 @Value("${ai.grading.approved-dir:}") String path) {
        this(mapper, path, null);
    }

    ApprovedQuestionStore(ObjectMapper mapper, String path, byte[] verificationKey) {
        this.mapper = mapper;
        this.approvedDir = path == null || path.isBlank() ? null : Path.of(path);
        this.configuredVerificationKey = verificationKey == null ? null : verificationKey.clone();
    }

    public record VerifiedQuestion(JsonNode document, String contentSha256) {}

    public GradingQuestion load(String questionId) {
        JsonNode q = readVerified(questionId).document();
        try {
            JsonNode rule = q.path("ANSWER_RULE");
            if (!"SHORT_ANSWER".equals(q.path("type").asText()) || !rule.isObject() || !rule.path("mode").isTextual()) {
                throw new IllegalStateException("missing trusted short-answer rule");
            }
            return new GradingQuestion(questionId, requiredText(q, "stem"), requiredText(q, "answer"),
                rule.get("mode").asText(), strings(rule.path("requiredKeywords")),
                strings(rule.path("requiredEvaluationElements")), q.get("schemaVersion").asText(),
                keywordAlternatives(rule.path("keywordAlternatives")));
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "question grading criteria could not be verified");
        }
    }

    public VerifiedQuestion readVerified(String questionId) {
        if (questionId == null
            || !questionId.matches("Q-PY-(BAS|BEG|INT|ADV)-[0-9]{2}-[0-9]{3,}")) {
            throw new IllegalArgumentException("invalid question ID");
        }
        if (approvedDir == null || !Files.isDirectory(approvedDir)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "approved question bank not configured");
        }
        try {
            Path source = approvedDir.resolve(questionId + ".json");
            if (!Files.isRegularFile(source)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "approved question not found");
            }
            JsonNode q = mapper.readTree(Files.readString(source, StandardCharsets.UTF_8));
            if (!questionId.equals(q.path("questionId").asText())
                || !List.of("SHORT_ANSWER", "MULTIPLE_CHOICE").contains(q.path("type").asText())
                || !"APPROVED_CODE".equals(q.path("approvalStatus").asText())
                || !"5.0.0".equals(q.path("schemaVersion").asText())) {
                throw new IllegalStateException("question does not meet trusted grading schema");
            }
            return new VerifiedQuestion(q, verifyApproval(q, approvedDir.getParent().resolve("approvals/ledger.json")));
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            // Failure must never be interpreted as a valid approval.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "question approval or grading criteria could not be verified");
        }
    }

    private static String requiredText(JsonNode node, String field) {
        String text = node.path(field).asText("");
        if (text.isBlank()) throw new IllegalStateException("missing " + field);
        return text;
    }

    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node.isMissingNode()) return values;
        if (!node.isArray()) throw new IllegalStateException("invalid list");
        for (JsonNode value : node) {
            if (!value.isTextual() || value.asText().isBlank())
                throw new IllegalStateException("invalid list element");
            values.add(value.asText());
        }
        return values;
    }

    private static Map<String, List<String>> keywordAlternatives(JsonNode node) {
        if (node.isMissingNode()) return Map.of();
        if (!node.isObject()) throw new IllegalStateException("invalid keyword alternatives");
        Map<String, List<String>> values = new TreeMap<>();
        node.fields().forEachRemaining(entry -> {
            List<String> alternatives = strings(entry.getValue());
            if (alternatives.isEmpty()) throw new IllegalStateException("empty keyword alternatives");
            values.put(entry.getKey(), alternatives);
        });
        return values;
    }

    private String verifyApproval(JsonNode question, Path ledgerPath) throws Exception {
        byte[] key = configuredVerificationKey == null ? approvalKey() : configuredVerificationKey;
        if (!Files.isRegularFile(ledgerPath)) {
            throw new IllegalStateException("approval ledger missing");
        }
        JsonNode ledger = mapper.readTree(Files.readString(ledgerPath, StandardCharsets.UTF_8));
        JsonNode entries = ledger.path("entries");
        if (!entries.isArray()) throw new IllegalStateException("invalid ledger");
        String questionId = question.path("questionId").asText("");
        String code = question.path("APPROVED_CODE").asText("");
        if (!code.matches("[0-9]{6}")) throw new IllegalStateException("bad code");
        JsonNode match = null;
        int duplicateCodes = 0, matchingQuestions = 0;
        for (JsonNode entry : entries) {
            if (code.equals(entry.path("APPROVED_CODE").asText())) duplicateCodes++;
            if (questionId.equals(entry.path("questionId").asText())) {
                match = entry;
                matchingQuestions++;
            }
        }
        if (matchingQuestions != 1 || duplicateCodes != 1 || match == null
            || !code.equals(match.path("APPROVED_CODE").asText())
            || !question.path("schemaVersion").asText().equals(match.path("schemaVersion").asText())) {
            throw new IllegalStateException("approval record mismatch");
        }

        TreeMap<String, Object> content = new TreeMap<>();
        question.fields().forEachRemaining(field -> {
            if (!"approvalStatus".equals(field.getKey())
                && !"APPROVED_CODE".equals(field.getKey())) {
                content.put(field.getKey(), canonicalObject(field.getValue()));
            }
        });
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(
            mapper.writeValueAsBytes(content));
        String expectedHash = HexFormat.of().formatHex(hash);
        if (!expectedHash.equals(match.path("contentSha256").asText(""))) {
            throw new IllegalStateException("question contents changed after approval");
        }
        TreeMap<String, Object> signed = new TreeMap<>();
        match.fields().forEachRemaining(field -> {
            if (!"signature".equals(field.getKey())) {
                signed.put(field.getKey(), canonicalObject(field.getValue()));
            }
        });
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(key, "HmacSHA256"));
        byte[] actual = hmac.doFinal(mapper.writeValueAsBytes(signed));
        String signature = match.path("signature").asText("");
        byte[] signedBytes;
        try { signedBytes = HexFormat.of().parseHex(signature); }
        catch (IllegalArgumentException ex) { throw new IllegalStateException("invalid signature"); }
        if (!MessageDigest.isEqual(actual, signedBytes)) {
            throw new IllegalStateException("approval ledger signature mismatch");
        }
        return expectedHash;
    }

    /** Recursively sorted dictionaries; compatible with Python json.dumps(sort_keys=True,separators). */
    private static Object canonicalObject(JsonNode node) {
        if (node.isObject()) {
            Map<String, Object> map = new TreeMap<>();
            node.fields().forEachRemaining(item -> map.put(item.getKey(), canonicalObject(item.getValue())));
            return map;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            for (JsonNode item : node) list.add(canonicalObject(item));
            return list;
        }
        if (node.isTextual()) return node.asText();
        if (node.isBoolean()) return node.asBoolean();
        if (node.isNull()) return null;
        if (node.isIntegralNumber()) return node.bigIntegerValue();
        if (node.isNumber()) return node.decimalValue();
        throw new IllegalArgumentException("unsupported JSON value");
    }

    private static byte[] approvalKey() throws Exception {
        String hex = System.getenv("AI_APPROVAL_HMAC_KEY");
        if (hex == null || hex.isBlank()) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                Path keyPath = Path.of(localAppData, "CapstoneAI", "approval-key.hex");
                if (Files.isRegularFile(keyPath)) {
                    hex = Files.readString(keyPath, StandardCharsets.US_ASCII).strip();
                }
            }
        }
        if (hex == null || !hex.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalStateException("missing 32-byte approval verification key");
        }
        return HexFormat.of().parseHex(hex);
    }
}
