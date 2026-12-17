package com.capstone.backend.learning;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionVersionRepository extends JpaRepository<QuestionVersion, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QuestionVersion q where q.id = :id")
    Optional<QuestionVersion> lockVersion(@Param("id") long id);
    Optional<QuestionVersion> findByQuestionKeyAndContentSha256(String questionKey, String contentSha256);
    @Query("""
        select question
        from QuestionVersion question, DiagnosisRound diagnosis
        where diagnosis.id = :roundId and diagnosis.user.id = :userId
          and diagnosis.status = IN_PROGRESS
          and (diagnosis.assessmentMode is null or
               (question.contentSha256 is not null and question.stageId = diagnosis.stageId))
          and (:conceptCode is null or question.concept.code = :conceptCode)
          and (:versionId is null or question.id = :versionId)
          and exists (
            select review.id from QuestionReview review
            where review.questionVersion = question and review.decision = APPROVED
              and not exists (
                select newer.id from QuestionReview newer
                where newer.questionVersion = question and newer.id > review.id
              )
          )
          and not exists (
            select item.id from DiagnosisItem item
            where (item.round.id = diagnosis.id or item.round.id = diagnosis.preRoundId)
              and item.questionVersion.questionKey = question.questionKey
          )
        order by question.id
        """)
    List<QuestionVersion> findApprovedCandidates(@Param("roundId") long roundId, @Param("userId") long userId,
        @Param("conceptCode") String conceptCode, @Param("versionId") Long versionId, Pageable pageable);

    // Candidates imported from signed JSON. The issuing service re-verifies each signature
    // and SHA-256; no synthetic reviewer or unsigned question can grant eligibility.
    @Query("""
        select q from QuestionVersion q, DiagnosisRound d
        where d.id = :roundId and d.user.id = :userId and d.status = IN_PROGRESS
          and q.stageId = d.stageId and q.approvedPayload is not null
          and q.concept.code = :conceptCode and q.difficulty = :difficulty
          and not exists (
            select i.id from DiagnosisItem i
            where (i.round.id = d.id or i.round.id = d.preRoundId)
              and i.questionVersion.questionKey = q.questionKey
          )
          and not exists (
            select rev.id from QuestionReview rev
            where rev.questionVersion = q and rev.decision = REVOKED
              and not exists (select later.id from QuestionReview later
                              where later.questionVersion = q and later.id > rev.id)
          )
        order by q.id
        """)
    List<QuestionVersion> findSignedCandidates(@Param("roundId") long roundId,
        @Param("userId") long userId, @Param("conceptCode") String conceptCode,
        @Param("difficulty") String difficulty);
}
