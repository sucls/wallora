package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestPushInbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IngestPushInboxRepository extends JpaRepository<IngestPushInbox, Long> {

    List<IngestPushInbox> findByStatusOrderByIdAsc(String status, Pageable pageable);

    boolean existsByExternalId(String externalId);

    Optional<IngestPushInbox> findByExternalId(String externalId);

    long countByStatus(String status);
}
