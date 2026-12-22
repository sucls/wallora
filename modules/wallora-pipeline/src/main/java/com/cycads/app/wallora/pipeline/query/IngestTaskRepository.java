package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IngestTaskRepository extends JpaRepository<IngestTask, Long> {

    /** 任务列表：最新创建的在最前。 */
    List<IngestTask> findAllByOrderByIdDesc();
}
