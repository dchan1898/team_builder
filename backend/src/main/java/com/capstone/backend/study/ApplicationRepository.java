package com.capstone.backend.study;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.OffsetDateTime;
import java.util.*;
public interface ApplicationRepository extends JpaRepository<Application,Long> {
    boolean existsByPostIdAndApplicantId(Long postId,Long applicantId);
    long countByPostIdAndStatus(Long postId,Application.Status status);
    Optional<Application> findByPostIdAndApplicantId(Long postId,Long applicantId);
    List<Application> findByApplicantIdOrderByIdDesc(Long userId);
    List<Application> findByPostIdOrderByIdDesc(Long postId);
    @Query("select count(p) from Post p where p.startAt < :end and p.endAt > :start and " +
      "(p.author.id = :userId or exists (select a.id from Application a where a.post=p and a.applicant.id=:userId and a.status=:status))")
    long countScheduleConflicts(@Param("userId") Long userId,@Param("start") OffsetDateTime start,
       @Param("end") OffsetDateTime end,@Param("status") Application.Status status);
}
