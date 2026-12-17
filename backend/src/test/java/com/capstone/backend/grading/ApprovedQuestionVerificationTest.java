package com.capstone.backend.grading;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.*;

class ApprovedQuestionVerificationTest {
    @TempDir Path root;

    @Test
    void verifiesBothQuestionTypesAndRejectsTamperedContent() throws Exception {
        var mapper = new ObjectMapper();
        byte[] testKey = new byte[32];
        Path directory = Files.createDirectory(root.resolve("approved"));
        Path ledger = Files.createDirectory(root.resolve("approvals")).resolve("ledger.json");
        var store = new ApprovedQuestionStore(mapper, directory.toString(), testKey);
        var shortAnswer = writeSigned(mapper, directory, testKey, "Q-PY-BAS-01-001", "000001", "SHORT_ANSWER");
        var choice = writeSigned(mapper, directory, testKey, "Q-PY-BAS-01-002", "000002", "MULTIPLE_CHOICE");
        mapper.writeValue(ledger.toFile(), Map.of("entries", List.of(shortAnswer, choice)));
        assertThat(store.load("Q-PY-BAS-01-001").answer()).isEqualTo("Expected answer");
        assertThat(store.readVerified("Q-PY-BAS-01-002").contentSha256()).isEqualTo(choice.get("contentSha256"));

        Path file = directory.resolve("Q-PY-BAS-01-002.json");
        Files.writeString(file, Files.readString(file).replace("Original question", "Changed question"));
        assertThatThrownBy(() -> store.readVerified("Q-PY-BAS-01-002"))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    private Map<String, Object> writeSigned(ObjectMapper mapper, Path directory, byte[] key,
                                             String id, String code, String type) throws Exception {
        var question = new TreeMap<String, Object>();
        question.put("questionId", id);
        question.put("type", type);
        question.put("schemaVersion", "5.0.0");
        question.put("stem", "Original question");
        question.put("answer", "Expected answer");
        if ("SHORT_ANSWER".equals(type)) question.put("ANSWER_RULE", Map.of("mode", "EXACT"));
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(question)));
        var record = new TreeMap<String, Object>();
        record.put("questionId", id);
        record.put("APPROVED_CODE", code);
        record.put("schemaVersion", "5.0.0");
        record.put("contentSha256", hash);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        record.put("signature", HexFormat.of().formatHex(mac.doFinal(mapper.writeValueAsBytes(record))));
        question.put("approvalStatus", "APPROVED_CODE");
        question.put("APPROVED_CODE", code);
        mapper.writeValue(directory.resolve(id + ".json").toFile(), question);
        return record;
    }
}
