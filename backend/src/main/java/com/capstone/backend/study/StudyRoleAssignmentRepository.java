package com.capstone.backend.study;

import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface StudyRoleAssignmentRepository extends JpaRepository<StudyRoleAssignment,Long> {
    List<StudyRoleAssignment> findByPostId(Long postId);
    @Modifying
    @Query("delete from StudyRoleAssignment a where a.post.id=:postId")
    void deleteForPost(@Param("postId") Long postId);
}
