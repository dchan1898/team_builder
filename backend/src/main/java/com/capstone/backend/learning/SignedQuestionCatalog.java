package com.capstone.backend.learning;

import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.assessment.Stage;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A read-only database index of the original, HMAC-signed question bank.
 * No artificial approval review or invented content is introduced.
 * Every issued question is verified again against the source of truth.
 */
@Service
public class SignedQuestionCatalog {
    private final ApprovedQuestionStore approved;
    private final LearningConceptRepository concepts;
    private final QuestionVersionRepository versions;
    private final ObjectMapper mapper;
    private final Path approvedDir;

    public SignedQuestionCatalog(ApprovedQuestionStore approved, LearningConceptRepository concepts,
            QuestionVersionRepository versions, ObjectMapper mapper,
            @Value("${ai.grading.approved-dir:}") String path) {
        this.approved = approved;
        this.concepts = concepts;
        this.versions = versions;
        this.mapper = mapper;
        this.approvedDir = path == null || path.isBlank() ? null : Path.of(path);
    }

    @Transactional
    public void ensureIndexed() {
        if (approvedDir == null || !Files.isDirectory(approvedDir)) {
            throw new IllegalStateException("Signed approved question directory is not configured");
        }
        try {
            Path conceptsFile = approvedDir.getParent().getParent().resolve("specs/concepts.json");
            JsonNode conceptDocument = mapper.readTree(Files.readString(conceptsFile));
            for (JsonNode concept : conceptDocument.path("concepts")) {
                String id = required(concept, "id");
                String name = required(concept, "name");
                if (concepts.findById(id).isEmpty()) {
                    concepts.save(new LearningConcept(id, name));
                }
            }
            List<Path> files;
            try (var stream = Files.list(approvedDir)) {
                files = stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString()
                        .matches("Q-PY-(BAS|BEG|INT|ADV)-[0-9]{2}-[0-9]{3,}\\.json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            }
            if (files.isEmpty()) throw new IllegalStateException("No approved questions available");
            for (Path path : files) {
                String filename = path.getFileName().toString();
                String key = filename.substring(0, filename.length() - 5);
                var verified = approved.readVerified(key);
                if (versions.findByQuestionKeyAndContentSha256(key, verified.contentSha256()).isPresent()) {
                    continue;
                }
                JsonNode question = verified.document();
                String conceptId = required(question, "conceptId");
                LearningConcept concept = concepts.findById(conceptId)
                    .orElseThrow(() -> new IllegalStateException("Unknown approved concept " + conceptId));
                QuestionType type = QuestionType.valueOf(required(question, "type"));
                Stage stage = Stage.valueOf(required(question, "stageId"));
                Difficulty difficulty = Difficulty.valueOf(required(question, "difficulty"));
                int options = 0;
                Integer rightPosition = null;
                if (type == QuestionType.MULTIPLE_CHOICE) {
                    options = switch (required(question, "multipleChoiceKind")) {
                        case "THREE_CHOICE" -> 3;
                        case "FIVE_CHOICE" -> 5;
                        default -> throw new IllegalStateException("Invalid signed choice count");
                    };
                    JsonNode placement = question.path("optionPlacement");
                    String mode = placement.path("mode").asText("");
                    if ("DIRECT".equals(mode)) {
                        rightPosition = placement.path("rightPosition").asInt(0);
                        if (rightPosition < 1 || rightPosition > options) {
                            throw new IllegalStateException("Invalid signed answer position");
                        }
                    } else if (!"RANDOM".equals(mode)) {
                        throw new IllegalStateException("Invalid signed option placement mode");
                    }
                }
                var version = new QuestionVersion(key, verified.contentSha256(), concept, difficulty.name(),
                    required(question, "equivalenceGroupId"), required(question, "stem"),
                    required(question, "answer"), question.path("explanation").asText(null));
                version.pinApprovedContent(stage, type, options, rightPosition,
                    required(question, "schemaVersion"), question.toString());
                versions.save(version);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read signed bank metadata", ex);
        }
    }

    /** Ordered directly by the user's canonical concept prerequisite list. */
    public List<String> conceptIdsForStage(Stage stage) {
        if (approvedDir == null) throw new IllegalStateException("Signed bank is not configured");
        try {
            JsonNode doc = mapper.readTree(Files.readString(
                approvedDir.getParent().getParent().resolve("specs/concepts.json")));
            record Entry(String code, int order) {}
            List<Entry> entries = new ArrayList<>();
            for (JsonNode concept : doc.path("concepts")) {
                if (stage.name().equals(concept.path("stageId").asText())) {
                    entries.add(new Entry(required(concept, "id"),
                        concept.path("orderInStage").asInt(0)));
                }
            }
            entries.sort(Comparator.comparingInt(Entry::order));
            if (entries.isEmpty() || entries.stream().anyMatch(e -> e.order() < 1)) {
                throw new IllegalStateException("Missing ordered concepts for stage " + stage);
            }
            return entries.stream().map(Entry::code).toList();
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read canonical concepts", ex);
        }
    }

    /** Filters out revoked or stale revisions without revealing their contents. */
    @Transactional(readOnly = true)
    public List<QuestionVersion> candidates(long roundId, long userId, String conceptId,
                                            Difficulty difficulty) {
        List<QuestionVersion> result = new ArrayList<>();
        for (QuestionVersion version : versions.findSignedCandidates(roundId, userId, conceptId, difficulty.name())) {
            var verified = approved.readVerified(version.getQuestionKey());
            if (verified.contentSha256().equals(version.getContentSha256())
                && required(verified.document(), "difficulty").equals(difficulty.name())
                && required(verified.document(), "conceptId").equals(conceptId)) {
                result.add(version);
            }
        }
        return result;
    }

    private static String required(JsonNode object, String name) {
        String text = object.path(name).asText("");
        if (text.isBlank()) throw new IllegalStateException("Missing approved field " + name);
        return text;
    }
}
