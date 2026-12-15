package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IngestBatchRepository extends JpaRepository<IngestBatch, Long> {

    List<IngestBatch> findTop50ByOrderByIdDesc();
}
