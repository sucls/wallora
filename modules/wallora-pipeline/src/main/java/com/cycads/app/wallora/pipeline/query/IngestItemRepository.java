package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IngestItemRepository extends JpaRepository<IngestItem, Long> {

    Optional<IngestItem> findBySourceIdAndExternalId(Long sourceId, String externalId);
}
