package com.capstone.backend.learning;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserStageStateRepository extends JpaRepository<UserStageState,Long> {
    Optional<UserStageState> findByUserIdAndStageOrder(Long userId,int stageOrder);
    List<UserStageState> findByUserId(Long userId);
}
