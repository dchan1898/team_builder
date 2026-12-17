package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine;
import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.AssessmentSession;
import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.DifficultyEngine;
import com.capstone.ai.assessment.PromotionEngine;
import com.capstone.ai.assessment.QuestionPlanEngine;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.assessment.Stage;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.capstone.backend.grading.ShortAnswerGradingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.capstone.backend.learning.DiagnosisGradeAttempt.Verdict;
import com.capstone.backend.learning.DiagnosisRound.Status;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The actual learning-assessment workflow. A round has a pinned random plan,
 * and every issued version must match a signed, non-revoked approved JSON.
 * AI is called only after the transaction reserving the grading attempt commits.
 */
@Service
public class LiveAssessmentService {
    private static final Logger LOG = LoggerFactory.getLogger(LiveAssessmentService.class);

    public record StageAccess(String stageId, boolean levelUnlocked, boolean promotionUnlocked,
                              long levelCompleted, long promotionCompleted, Long activeRoundId,
                              String activeMode) {}
    public record Started(long diagnosisId, String stageId, String assessmentMode,
                          int runNumber, int questionCount) {}
    public record Question(long diagnosisId, long itemId, int position, int total, String questionId,
                           String conceptId, String difficulty, String type, String stem,
                           String code, List<String> choices, boolean needsReview,
                           int reviewAttemptsRemaining) {}
    public record Next(boolean finished, Question question) {}
    public record Graded(long diagnosisId, long itemId, String status, Boolean correct,
                         String reason, Double observedPosterior, String nextDifficulty,
                         int reviewAttemptsRemaining) {}
    public record ItemOutcome(int position, String difficulty, Boolean correct) {}
    public record UnlockProgress(String target, int completed, boolean unlocked) {}
    public record AssessmentDetails(double beforePosterior, Double afterPosterior,
                                    List<ItemOutcome> items, UnlockProgress unlock) {}
    public record History(long diagnosisId, String timing, String assessmentMode, String stageId,
                          String status, String completedAt, AssessmentDetails details) {}
    public record StageResult(String stageId, Double observedPosterior, Double nextQuestionPrior,
                              int evidenceCount, String status, List<String> reasonCodes) {}
    public record Result(long diagnosisId, String timing, String assessmentMode, String stageId,
                         String parameterVersion, List<StageResult> stages, AssessmentDetails details) {}

    private final com.capstone.backend.user.UserRepository users;
    private final DiagnosisAssessmentStore assessments;
    private final LearningStateService learning;
    private final SignedQuestionCatalog signed;
    private final DiagnosisItemStore issuing;
    private final DiagnosisQuestionBank questions;
    private final DiagnosisRoundRepository rounds;
    private final DiagnosisItemRepository items;
    private final DiagnosisAnswerRepository answers;
    private final DiagnosisGradeAttemptRepository attempts;
    private final DiagnosisStageResultRepository results;
    private final ApprovedQuestionStore approved;
    private final ShortAnswerGradingService shortGrader;
    private final boolean aiEnabled;
    private final String gradingModel;

    public LiveAssessmentService(com.capstone.backend.user.UserRepository users,
            DiagnosisAssessmentStore assessments, LearningStateService learning, SignedQuestionCatalog signed,
            DiagnosisItemStore issuing, DiagnosisQuestionBank questions,
            DiagnosisRoundRepository rounds, DiagnosisItemRepository items,
            DiagnosisAnswerRepository answers, DiagnosisGradeAttemptRepository attempts,
            DiagnosisStageResultRepository results, ApprovedQuestionStore approved,
            ShortAnswerGradingService shortGrader,
            @Value("${ai.grading.enabled:false}") boolean aiEnabled,
            @Value("${AI_GRADING_MODEL:}") String gradingModel) {
        this.users = users;
        this.assessments = assessments;
        this.learning = learning;
        this.signed = signed;
        this.issuing = issuing;
        this.questions = questions;
        this.rounds = rounds;
        this.items = items;
        this.answers = answers;
        this.attempts = attempts;
        this.results = results;
        this.approved = approved;
        this.shortGrader = shortGrader;
        this.aiEnabled = aiEnabled;
        this.gradingModel = gradingModel;
    }

    @Transactional(readOnly = true)
    public List<StageAccess> catalog(long userId) {
        List<DiagnosisRound> history = roundHistory(userId);
        int fixtureStage = learning.fixtureReachedStage(userId);
        List<StageAccess> access = new ArrayList<>();
        for (Stage stage : Stage.values()) {
            boolean unlocked = stageUnlocked(stage, history, fixtureStage);
            boolean promotion = unlocked && stage != Stage.ADVANCED
                && (stage.ordinal()+1 < fixtureStage || qualified(stage, Mode.LEVEL, history));
            DiagnosisRound active = history.stream()
                .filter(r -> r.getStageId() == stage && r.getStatus() == Status.IN_PROGRESS)
                .findFirst().orElse(null);
            access.add(new StageAccess(stage.name(), unlocked, promotion,
                completedCount(stage, Mode.LEVEL, history),
                completedCount(stage, Mode.PROMOTION, history),
                active == null ? null : active.getId(),
                active == null ? null : active.getAssessmentMode().name()));
        }
        return List.copyOf(access);
    }

    @Transactional
    public Started start(long userId, Stage stage, Mode mode) {
        users.lockById(userId).orElseThrow();
        if (stage == Stage.ADVANCED && mode == Mode.PROMOTION) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "고급 단계에는 승급평가가 없습니다.");
        }
        List<DiagnosisRound> history = roundHistory(userId);
        DiagnosisRound same = history.stream()
            .filter(r -> r.getStatus() == Status.IN_PROGRESS
                && r.getAssessmentMode() == mode && r.getStageId() == stage)
            .findFirst().orElse(null);
        if (same != null) return started(same);
        if (history.stream().anyMatch(r -> r.getStatus() == Status.IN_PROGRESS && r.getAssessmentMode() != null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "진행 중인 평가를 먼저 완료해주세요.");
        }
        int fixtureStage = learning.fixtureReachedStage(userId);
        if (!stageUnlocked(stage, history, fixtureStage)
            || (mode == Mode.PROMOTION && stage.ordinal()+1 >= fixtureStage && !qualified(stage, Mode.LEVEL, history))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "현재 평가 응시 자격이 없습니다.");
        }
        signed.ensureIndexed();
        long id = assessments.start(userId, DiagnosisRound.Type.PRE, mode, stage, null);
        DiagnosisRound round = rounds.findByIdAndUserId(id, userId).orElseThrow();
        // Fixed plans have to be feasible for *actual* signed concept/difficulty pools.
        if (AssessmentEngine.usesFixedDifficultyPlan(stage, mode)) {
            boolean feasible = false;
            for (int attempt = 0; attempt < 64; attempt++) {
                QuestionPlanEngine.Plan plan = plan(round);
                Map<String, Long> required = plan.slots().stream().collect(
                    Collectors.groupingBy(s -> s.conceptId() + "/" + s.difficulty().name(),
                        Collectors.counting()));
                feasible = required.entrySet().stream().allMatch(e -> {
                    String[] parts = e.getKey().split("/");
                    return signed.candidates(id, userId, parts[0], Difficulty.valueOf(parts[1]))
                        .size() >= e.getValue();
                });
                if (feasible) break;
                round.reseedSelection(ThreadLocalRandom.current().nextLong());
            }
            if (!feasible) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "승인 문항 구성으로 난이도별 출제 계획을 충족할 수 없습니다.");
            }
        }
        return started(round);
    }

    @Transactional
    public Next next(long userId, long roundId) {
        DiagnosisRound round = rounds.lockOwnedRound(roundId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "진단 회차를 찾을 수 없습니다."));
        if (round.getStatus() != Status.IN_PROGRESS) return new Next(true, null);
        var issued = items.findByRoundIdAndRoundUserIdOrderByPositionAsc(roundId, userId);
        int total = plan(round).questionCount();
        if (!issued.isEmpty()) {
            DiagnosisItem last = issued.get(issued.size() - 1);
            var submitted = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId)
                .stream().filter(a -> a.getItem().getId().equals(last.getId())).findFirst().orElse(null);
            if (submitted == null || submitted.isCorrect() == null) {
                int used = submitted == null ? 0 : attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(submitted.getId())
                    .map(DiagnosisGradeAttempt::getAttemptNumber).orElse(0);
                return new Next(false, question(userId, roundId, last.getId(), last.getPosition(), total,
                    submitted != null, 3 - used));
            }
        }
        if (issued.size() == total) return new Next(true, null);
        QuestionPlanEngine.Slot slot = plan(round).slots().get(issued.size());
        Difficulty difficulty = slot.difficulty();
        if (difficulty == null) {
            var history = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId);
            AssessmentSession session = DiagnosisAssessmentStore.resume(round, history);
            difficulty = session.nextLevelDifficulty();
        }
        List<QuestionVersion> candidates = signed.candidates(roundId, userId, slot.conceptId(), difficulty);
        if (candidates.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "현재 개념과 난이도에 사용할 미출제 승인 문항이 없습니다.");
        }
        Collections.shuffle(candidates, new Random(
            round.getSelectionSeed() ^ (0x9E3779B97F4A7C15L * (issued.size() + 1L))));
        QuestionVersion selected = candidates.get(0);
        String audit = "seed=" + round.getSelectionSeed() + ";concept=" + slot.conceptId()
            + ";difficulty=" + difficulty.name();
        DiagnosisItem item = issuing.issueSigned(roundId, userId, selected.getId(),
            issued.size() + 1, audit, signed);
        return new Next(false, question(userId, roundId, item.getId(), item.getPosition(), total,
            false, 3));
    }

    /** External grading occurs outside an encompassing transaction. */
    public Graded submit(long userId, long roundId, long itemId, String submissionKey, String answer) {
        DiagnosisQuestionBank.StudentQuestion student = questions.studentQuestion(userId, roundId, itemId);
        if ("MULTIPLE_CHOICE".equals(student.type())
            && (answer == null || !answer.matches("[1-5]")
                || Integer.parseInt(answer) > student.choices().size())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바른 객관식 보기 번호를 선택해주세요.");
        }
        // Fail before reserving an answer/attempt when the external AI cannot be called.
        // EXACT questions and local keyword rejections do not require an AI connection.
        requireExternalAiIfNeeded(student, answer);
        DiagnosisAssessmentStore.Submission submitted =
            assessments.submit(userId, roundId, itemId, submissionKey, answer);
        if (submitted.verdict() != Verdict.RUNNING) {
            return graded(userId, roundId, itemId, submitted);
        }
        return grade(userId, roundId, itemId, submitted.answerId());
    }

    /** Retries only a previously reserved, explicitly deferred answer. */
    public Graded retry(long userId, long roundId, long itemId) {
        DiagnosisRound round = ownedRound(userId, roundId);
        if (round.getStatus() != Status.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 종료된 평가입니다.");
        }
        var a = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId)
            .stream().filter(v -> v.getItem().getId().equals(itemId)).findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "제출된 답안이 없습니다."));
        var last = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(a.getId())
            .orElseThrow();
        if (last.getVerdict() != Verdict.NEEDS_REVIEW || last.getAttemptNumber() >= 3) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "현재 답안을 재채점할 수 없습니다.");
        }
        requireExternalAiIfNeeded(
            questions.studentQuestion(userId, roundId, itemId), a.getSubmittedAnswer());
        return grade(userId, roundId, itemId, a.getId());
    }

    private void requireExternalAiIfNeeded(DiagnosisQuestionBank.StudentQuestion student, String answer) {
        if (!"SHORT_ANSWER".equals(student.type())) return;
        var criteria = approved.load(student.questionId());
        if (!shortGrader.requiresExternalAi(criteria, answer)) return;
        if (!aiEnabled || !shortGrader.externalAiConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI 채점 호출을 시작할 수 없습니다. 백엔드의 AI 채점 활성화 및 OpenAI API 키·모델 설정을 확인해주세요.");
        }
    }

    private Graded grade(long userId, long roundId, long itemId, long answerId) {
        DiagnosisAssessmentStore.GradeWork work = assessments.beginGrade(
            userId, roundId, answerId, "SIX_STEP_V5", gradingModel.isBlank() ? null : gradingModel);
        Verdict verdict = Verdict.NEEDS_REVIEW;
        String reason = "EXTERNAL_UNAVAILABLE";
        try {
            var verified = approved.readVerified(work.questionId());
            if (!work.contentSha256().equals(verified.contentSha256())) {
                throw new IllegalStateException("Pinned approval has changed");
            }
            if ("MULTIPLE_CHOICE".equals(verified.document().path("type").asText())) {
                int chosen = Integer.parseInt(work.submittedAnswer());
                Integer right = work.correctChoicePosition();
                if (right == null) throw new IllegalStateException("Missing pinned correct choice");
                verdict = chosen == right ? Verdict.CORRECT : Verdict.INCORRECT;
                reason = "MULTIPLE_CHOICE";
            } else {
                ShortAnswerGradingService.Result output = shortGrader.grade(
                    approved.load(work.questionId()), work.submittedAnswer());
                verdict = switch (output.status()) {
                    case "CORRECT" -> Verdict.CORRECT;
                    case "INCORRECT" -> Verdict.INCORRECT;
                    default -> Verdict.NEEDS_REVIEW;
                };
                reason = verdict != Verdict.NEEDS_REVIEW
                    ? "SHORT_ANSWER_STAGE_" + output.stage()
                    : "external evaluator unavailable".equals(output.reason())
                        ? "AI_RESPONSE_UNAVAILABLE" : "AI_VERDICT_UNCERTAIN";
            }
        } catch (Exception ex) {
            // No answer, key or prompt text in logs. Do not turn transport errors into incorrect answers.
            LOG.warn("Grading pipeline failed: questionId={}, errorType={}",
                work.questionId(), ex.getClass().getSimpleName());
            verdict = Verdict.NEEDS_REVIEW;
            reason = "GRADING_UNAVAILABLE";
        }
        var recorded = assessments.recordGrade(userId, roundId, answerId,
            work.attemptId(), verdict, reason);
        return graded(userId, roundId, itemId, recorded);
    }

    @Transactional(readOnly = true)
    public Graded graded(long userId, long roundId, long itemId,
                         DiagnosisAssessmentStore.Submission submitted) {
        DiagnosisRound round = ownedRound(userId, roundId);
        var attemptsUsed = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(submitted.answerId())
            .map(DiagnosisGradeAttempt::getAttemptNumber).orElse(0);
        Double posterior = null;
        String nextDifficulty = null;
        if (submitted.correct() != null) {
            var history = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId);
            AssessmentSession session = DiagnosisAssessmentStore.resume(round, history);
            posterior = session.snapshot().observedPosterior();
            if (!AssessmentEngine.usesFixedDifficultyPlan(round.getStageId(), round.getAssessmentMode())) {
                nextDifficulty = session.nextLevelDifficulty().name();
            }
        }
        String code = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(submitted.answerId())
            .map(DiagnosisGradeAttempt::getReasonCode).orElse(null);
        String label = switch (submitted.verdict()) {
            case CORRECT -> "정답";
            case INCORRECT -> "오답";
            case NEEDS_REVIEW -> switch (code == null ? "" : code) {
                case "AI_RESPONSE_UNAVAILABLE" ->
                    "외부 AI 응답을 정상적으로 받지 못했습니다. 채점은 확정되지 않았습니다.";
                case "AI_VERDICT_UNCERTAIN" ->
                    "외부 AI가 답안을 확정적으로 판정하지 못했습니다.";
                default -> "채점 처리 오류로 답안 판정을 보류했습니다.";
            };
            case RUNNING -> "채점 진행 중";
        };
        return new Graded(roundId, itemId, submitted.verdict().name(), submitted.correct(),
            label, posterior, nextDifficulty, Math.max(0, 3 - attemptsUsed));
    }

    @Transactional
    public Result finish(long userId, long roundId) {
        DiagnosisRound round = ownedRound(userId, roundId);
        if (round.getStatus() == Status.IN_PROGRESS) assessments.finish(userId, roundId);
        return result(userId, roundId);
    }

    @Transactional(readOnly = true)
    public List<History> history(long userId) {
        List<DiagnosisRound> history = roundHistory(userId);
        return history.stream()
            .filter(r -> r.getAssessmentMode() != null)
            .map(r -> new History(r.getId(), r.getType().name(), r.getAssessmentMode().name(),
                r.getStageId().name(), r.getStatus().name(),
                r.getCompletedAt() == null ? null : r.getCompletedAt().toString(),
                r.getStatus() == Status.COMPLETED ? details(r, userId, history) : null))
            .toList();
    }

    @Transactional(readOnly = true)
    public Result result(long userId, long roundId) {
        DiagnosisRound round = ownedRound(userId, roundId);
        if (round.getStatus() != Status.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "아직 평가가 완료되지 않았습니다.");
        }
        List<StageResult> stages = results.findByRoundIdAndRoundUserId(roundId, userId).stream()
            .map(s -> new StageResult(round.getStageId().name(),
                s.getObservedPosterior(), s.getNextQuestionPrior(), s.getEvidenceCount(),
                s.getStatus().name(), s.getReasonCode() == null
                    ? List.of() : List.of(s.getReasonCode()))).toList();
        return new Result(roundId, round.getType().name(), round.getAssessmentMode().name(),
            round.getStageId().name(), round.getParameterVersion(), stages,
            details(round, userId, roundHistory(userId)));
    }

    private AssessmentDetails details(DiagnosisRound round, long userId, List<DiagnosisRound> history) {
        var stageResults = results.findByRoundIdAndRoundUserId(round.getId(), userId);
        Double after = stageResults.size() == 1 ? stageResults.get(0).getObservedPosterior() : null;
        var submitted = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(round.getId(), userId);
        List<ItemOutcome> outcomes = items.findByRoundIdAndRoundUserIdOrderByPositionAsc(round.getId(), userId)
            .stream().map(item -> new ItemOutcome(item.getPosition(), item.getQuestionVersion().getDifficulty(),
                submitted.stream().filter(a -> a.getItem().getId().equals(item.getId()))
                    .findFirst().map(DiagnosisAnswer::isCorrect).orElse(null))).toList();
        UnlockProgress unlock = null;
        Stage stage = round.getStageId();
        Mode mode = round.getAssessmentMode();
        if (stage != Stage.ADVANCED) {
            // A historical card shows the permanent eligibility at the end of that round.
            var asOf = history.stream().filter(r -> r.getId() <= round.getId()).toList();
            int progress = qualificationProgress(stage, mode, asOf);
            int fixtureStage = learning.fixtureReachedStage(userId);
            boolean unlocked = mode == Mode.LEVEL
                ? stageUnlocked(stage, asOf, fixtureStage) && (stage.ordinal()+1 < fixtureStage || progress == 3)
                : stageUnlocked(stage.next(), asOf, fixtureStage);
            unlock = new UnlockProgress(mode == Mode.LEVEL ? "PROMOTION" : stage.next().name(),
                unlocked ? 3 : Math.min(progress, 2), unlocked);
        }
        return new AssessmentDetails(round.getInitialPosterior(), after, outcomes, unlock);
    }

    private Question question(long userId, long roundId, long itemId, int position,
                              int total, boolean needsReview, int attemptsLeft) {
        var q = questions.studentQuestion(userId, roundId, itemId);
        return new Question(roundId, itemId, position, total, q.questionId(),
            q.conceptId(), q.difficulty(), q.type(), q.stem(), q.code(),
            q.choices(), needsReview, Math.max(0, attemptsLeft));
    }

    private Started started(DiagnosisRound round) {
        return new Started(round.getId(), round.getStageId().name(),
            round.getAssessmentMode().name(), round.getRunNumber(), plan(round).questionCount());
    }

    private QuestionPlanEngine.Plan plan(DiagnosisRound round) {
        return QuestionPlanEngine.create(round.getStageId(), round.getAssessmentMode(),
            round.getRunNumber(), signed.conceptIdsForStage(round.getStageId()),
            new Random(round.getSelectionSeed()));
    }

    private DiagnosisRound ownedRound(long userId, long roundId) {
        return rounds.findByIdAndUserId(roundId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "진단 회차를 찾을 수 없습니다."));
    }

    private List<DiagnosisRound> roundHistory(long userId) {
        return rounds.findByUserIdOrderByIdDesc(userId, org.springframework.data.domain.Pageable.unpaged());
    }

    private static long completedCount(Stage stage, Mode mode, List<DiagnosisRound> history) {
        return history.stream().filter(r -> r.getStatus() == Status.COMPLETED
            && r.getStageId() == stage && r.getAssessmentMode() == mode).count();
    }

    private boolean stageUnlocked(Stage stage, List<DiagnosisRound> history, int fixtureStage) {
        if (stage.ordinal()+1 <= fixtureStage) return true;
        for (Stage lower : Stage.values()) {
            if (lower.ordinal() >= stage.ordinal()) break;
            if (lower.ordinal()+1 < fixtureStage) continue;
            if (!qualified(lower, Mode.LEVEL, history)
                || !qualified(lower, Mode.PROMOTION, history)) return false;
        }
        return true;
    }

    private boolean qualified(Stage stage, Mode mode, List<DiagnosisRound> history) {
        return qualificationProgress(stage, mode, history) == 3;
    }

    private int qualificationProgress(Stage stage, Mode mode, List<DiagnosisRound> history) {
        if (stage == Stage.ADVANCED) return 0;
        List<DiagnosisRound> completed = history.stream()
            .filter(r -> r.getStatus() == Status.COMPLETED
                && r.getStageId() == stage && r.getAssessmentMode() == mode)
            .toList();
        // Reconstruct the permanent unlock from the earliest qualifying window.
        var policy = AssessmentEngine.policy(stage, mode);
        List<AssessmentEngine.RunResult> runResults = new ArrayList<>();
        for (int i = completed.size() - 1; i >= 0; i--) {
            DiagnosisRound r = completed.get(i);
            var stageResults = results.findByRoundIdAndRoundUserId(r.getId(), r.getUser().getId());
            if (stageResults.size() != 1
                || stageResults.get(0).getStatus() != DiagnosisStageResult.Status.AVAILABLE) {
                runResults.clear(); // An unavailable completed run breaks the consecutive window.
                continue;
            }
            var responseHistory = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(
                r.getId(), r.getUser().getId());
            List<Difficulty> difficulties = responseHistory.stream()
                .map(a -> Difficulty.valueOf(a.getItem().getQuestionVersion().getDifficulty())).toList();
            int correct = (int) responseHistory.stream().filter(a -> Boolean.TRUE.equals(a.isCorrect())).count();
            try {
                runResults.add(new AssessmentEngine.RunResult(stage, mode, difficulties,
                    correct, DifficultyEngine.Trend.INSUFFICIENT,
                    stageResults.get(0).getObservedPosterior()));
            } catch (IllegalArgumentException ex) {
                runResults.clear();
                continue;
            }
            if (correct < policy.minimumCorrectPerRun()) {
                runResults.clear();
                continue;
            }
            if (runResults.size() > 3) runResults.remove(0);
            if (PromotionEngine.eligible(stage, mode, runResults)) return 3;
        }
        // A third qualifying slot is only awarded when the average gate is also met.
        return Math.min(runResults.size(), 2);
    }
}
