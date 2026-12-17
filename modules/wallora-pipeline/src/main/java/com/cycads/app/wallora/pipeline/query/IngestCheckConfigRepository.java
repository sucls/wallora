package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestCheckConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IngestCheckConfigRepository extends JpaRepository<IngestCheckConfigEntity, String> {
}
