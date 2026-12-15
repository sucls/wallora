package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IngestBatchRepository extends JpaRepository<IngestBatch, Long> {
}
