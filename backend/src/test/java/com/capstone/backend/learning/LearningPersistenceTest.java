package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import static com.capstone.backend.learning.QuestionReview.Decision.*;
import static org.assertj.core.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DiagnosisItemStore.class)
class LearningPersistenceTest {
    @Autowired EntityManager em;
    @Autowired UserRepository users;
    @Autowired LearningConceptRepository concepts;
    @Autowired QuestionVersionRepository questions;
    @Autowired QuestionReviewRepository reviews;
    @Autowired DiagnosisRoundRepository rounds;
    @Autowired DiagnosisItemRepository items;
    @Autowired DiagnosisAnswerRepository answers;
    @Autowired DiagnosisConceptResultRepository results;
    @Autowired DiagnosisItemStore itemStore;

    @Test
    void storesSeparatePreAndPostRoundsAndPreservesHistoricalVersions() {
        String prefix = UUID.randomUUID().toString();
        User learner = user(prefix + "-learner");
        User reviewer = user(prefix + "-reviewer");
        LearningConcept concept = concepts.save(new LearningConcept(prefix, "Python functions"));
        LearningConcept weakConcept = concepts.save(new LearningConcept(prefix + "-weak", "Python lists"));
        QuestionVersion original = question(concept, prefix + "-first", "1");
        QuestionVersion second = question(weakConcept, prefix + "-second", "1");
        QuestionVersion revoked = question(concept, prefix + "-revoked", "1");
        QuestionVersion unreviewed = question(concept, prefix + "-draft", "1");
        review(revoked, reviewer, APPROVED);
        review(revoked, reviewer, REVOKED);
        review(original, reviewer, APPROVED);
        review(second, reviewer, APPROVED);

        DiagnosisRound pre = rounds.save(DiagnosisRound.startPre(learner, "test-bkt-pre"));
        assertThat(candidates(pre, learner, concept.getCode())).containsExactly(original.getId());
        assertThat(candidates(pre, reviewer, null)).isEmpty();
        assertThatThrownBy(() -> itemStore.issue(pre.getId(), learner.getId(), unreviewed.getId(), 1, null))
            .isInstanceOf(IllegalArgumentException.class);
        DiagnosisItem firstItem = itemStore.issue(pre.getId(), learner.getId(), original.getId(), 1, "test-selection");
        DiagnosisItem secondItem = itemStore.issue(pre.getId(), learner.getId(), second.getId(), 2, null);
        answers.save(new DiagnosisAnswer(secondItem, 1, "wrong", false));
        answers.save(new DiagnosisAnswer(firstItem, 2, "right", true));
        results.save(new DiagnosisConceptResult(pre, concept, new BigDecimal("0.75"), 1, false, Set.of()));
        results.save(new DiagnosisConceptResult(pre, weakConcept, null, 1, true, Set.of("TEST_LOW_EVIDENCE")));
        pre.complete();
        em.flush();
        em.clear();

        DiagnosisRound reloadedPre = rounds.findByIdAndUserId(pre.getId(), learner.getId()).orElseThrow();
        QuestionVersion revised = question(concept, original.getQuestionKey(), "2");
        QuestionVersion alternative = question(concept, prefix + "-alternative", "1");
        review(revised, reviewer, APPROVED);
        review(alternative, reviewer, APPROVED);
        review(original, reviewer, REVOKED);
        DiagnosisRound post = rounds.save(DiagnosisRound.startPost(reloadedPre, "test-bkt-post"));
        assertThat(candidates(post, learner, concept.getCode())).containsExactly(alternative.getId());
        DiagnosisItem postItem = itemStore.issue(post.getId(), learner.getId(), alternative.getId(), 1, null);
        answers.save(new DiagnosisAnswer(postItem, 1, "right", true));
        results.save(new DiagnosisConceptResult(post, concept, new BigDecimal("0.90"), 1, false, Set.of()));
        post.complete();
        em.flush();
        em.clear();

        long ownerId = learner.getId();
        assertThat(rounds.findByUserIdOrderByIdDesc(ownerId, PageRequest.of(0, 10)))
            .extracting(DiagnosisRound::getId).containsExactly(post.getId(), pre.getId());
        DiagnosisRound savedPost = rounds.findByIdAndUserId(post.getId(), ownerId).orElseThrow();
        assertThat(savedPost.getType()).isEqualTo(DiagnosisRound.Type.POST);
        assertThat(savedPost.getPreRound().getId()).isEqualTo(pre.getId());
        assertThat(savedPost.getParameterVersion()).isEqualTo("test-bkt-post");
        DiagnosisRound savedPre = rounds.findByIdAndUserId(pre.getId(), ownerId).orElseThrow();
        assertThat(savedPre.getStatus()).isEqualTo(DiagnosisRound.Status.COMPLETED);
        assertThat(savedPre.getType()).isEqualTo(DiagnosisRound.Type.PRE);
        assertThat(savedPre.getParameterVersion()).isEqualTo("test-bkt-pre");
        assertThat(savedPre.getPreRound()).isNull();
        assertThat(items.findByRoundIdAndRoundUserIdOrderByPositionAsc(pre.getId(), ownerId))
            .extracting(item -> item.getQuestionVersion().getId()).containsExactly(original.getId(), second.getId());
        assertThat(answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(pre.getId(), ownerId))
            .extracting(DiagnosisAnswer::isCorrect).containsExactly(false, true);
        assertThat(reviews.findByQuestionVersionIdOrderByIdAsc(original.getId()))
            .extracting(QuestionReview::getDecision).containsExactly(APPROVED, REVOKED);
        List<DiagnosisConceptResult> preResults = results.findByRoundIdAndRoundUserIdOrderByConceptCodeAsc(pre.getId(), ownerId);
        assertThat(preResults).hasSize(2);
        assertThat(preResults.get(0).getEstimate()).isEqualByComparingTo("0.75");
        assertThat(preResults.get(0).getEvidenceCount()).isEqualTo(1);
        assertThat(preResults.get(1).getEstimate()).isNull();
        assertThat(preResults.get(1).isDeferred()).isTrue();
        assertThat(preResults.get(1).getReasonCodes()).containsExactly("TEST_LOW_EVIDENCE");
        assertThat(results.findByRoundIdAndRoundUserIdOrderByConceptCodeAsc(post.getId(), ownerId).get(0).getEstimate())
            .isEqualByComparingTo("0.90");
        assertThat(results.findByRoundIdAndRoundUserIdOrderByConceptCodeAsc(pre.getId(), reviewer.getId())).isEmpty();
        assertThat(answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(pre.getId(), reviewer.getId())).isEmpty();
    }

    @Test
    void databaseRejectsTwoVersionsOfSameQuestionInOneRound() {
        String key = UUID.randomUUID().toString();
        User learner = user(key);
        LearningConcept concept = concepts.save(new LearningConcept(key, "Test concept"));
        DiagnosisRound round = rounds.save(DiagnosisRound.startPre(learner, "test"));
        items.save(new DiagnosisItem(round, question(concept, key, "1"), 1, null));
        QuestionVersion second = question(concept, key, "2");
        assertThatThrownBy(() -> items.saveAndFlush(new DiagnosisItem(round, second, 2, null)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsSecondAnswerForSameItem() {
        String key = UUID.randomUUID().toString();
        User learner = user(key);
        LearningConcept concept = concepts.save(new LearningConcept(key, "Test concept"));
        QuestionVersion question = question(concept, key, "1");
        review(question, learner, APPROVED);
        DiagnosisRound round = rounds.save(DiagnosisRound.startPre(learner, "test"));
        DiagnosisItem item = itemStore.issue(round.getId(), learner.getId(), question.getId(), 1, null);
        answers.save(new DiagnosisAnswer(item, 1, "first", true));
        assertThatThrownBy(() -> answers.saveAndFlush(new DiagnosisAnswer(item, 2, "second", false)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private List<Long> candidates(DiagnosisRound round, User learner, String conceptCode) {
        return questions.findApprovedCandidates(round.getId(), learner.getId(), conceptCode, null, PageRequest.of(0, 20))
            .stream().map(QuestionVersion::getId).toList();
    }

    private User user(String key) {
        return users.save(new User(key + "@example.test", "unused-test-password"));
    }

    private QuestionVersion question(LearningConcept concept, String key, String revision) {
        return questions.save(new QuestionVersion(key, revision, concept, "test-difficulty", "test-group",
            "Prompt " + revision, "Answer " + revision, "Explanation " + revision));
    }

    private void review(QuestionVersion question, User reviewer, QuestionReview.Decision decision) {
        reviews.save(new QuestionReview(question, reviewer, decision, null));
    }
}
