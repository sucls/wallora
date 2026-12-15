package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SourceRepository extends JpaRepository<SourceEntity, Long> {

    Optional<SourceEntity> findByName(String name);

    boolean existsByName(String name);

    List<SourceEntity> findByEnabledTrue();
}
