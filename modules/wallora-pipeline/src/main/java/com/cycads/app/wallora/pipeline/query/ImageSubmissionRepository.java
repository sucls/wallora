package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.ImageSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface ImageSubmissionRepository extends JpaRepository<ImageSubmission, Long> {

    List<ImageSubmission> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<ImageSubmission> findByStatusOrderByCreatedAtDesc(String status);

    List<ImageSubmission> findByOrderByCreatedAtDesc();

    Optional<ImageSubmission> findByIdAndUserId(Long id, Long userId);

    @Query("select count(s) from ImageSubmission s where s.userId = :userId and s.createdAt >= :since")
    long countByUserSince(@Param("userId") Long userId, @Param("since") OffsetDateTime since);

    @Query("select count(s) from ImageSubmission s where s.userId = :userId and s.sha256 = :sha256 "
            + "and s.status in ('PENDING', 'APPROVED')")
    long countActiveByHash(@Param("userId") Long userId, @Param("sha256") String sha256);
}
