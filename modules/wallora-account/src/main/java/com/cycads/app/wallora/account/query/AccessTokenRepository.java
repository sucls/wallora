package com.cycads.app.wallora.account.query;

import com.cycads.app.wallora.account.domain.AccessToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface AccessTokenRepository extends JpaRepository<AccessToken, Long> {

    Optional<AccessToken> findByTokenHash(String tokenHash);

    Optional<AccessToken> findByIdAndUserId(Long id, Long userId);

    List<AccessToken> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("select count(t) from AccessToken t where t.userId = :userId and t.revokedAt is null "
            + "and (t.expiresAt is null or t.expiresAt > :now)")
    long countActiveByUserId(@Param("userId") Long userId, @Param("now") OffsetDateTime now);
}
