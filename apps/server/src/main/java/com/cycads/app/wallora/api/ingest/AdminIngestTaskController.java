package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import com.cycads.app.wallora.pipeline.service.IngestTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 采集任务（任务定义与执行）。
 *
 * <p>任务是一份可复用的采集配置（图源 / 检索词 / 归入分类 / 最多处理条数）；执行任务会同步跑一次采集，
 * 生成一条关联任务的执行日志（批次）。执行日志列表见 {@link AdminIngestController#batches()}。
 */
@RestController
@RequestMapping("/api/admin/ingest/tasks")
@RequiredArgsConstructor
public class AdminIngestTaskController {

    private final IngestTaskService taskService;

    @GetMapping
    @RequirePermission({"ingest:read", "ingest:run", "dashboard:view"})
    public ApiResponse<List<IngestTaskService.TaskView>> list() {
        return ApiResponse.ok(taskService.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("ingest:run")
    public ApiResponse<IngestTaskService.TaskView> create(@RequestBody IngestTaskService.CreateTaskCommand request) {
        return ApiResponse.ok(taskService.create(request));
    }

    @PutMapping("/{id}")
    @RequirePermission("ingest:run")
    public ApiResponse<IngestTaskService.TaskView> update(@PathVariable Long id,
                                                          @RequestBody IngestTaskService.UpdateTaskCommand request) {
        return ApiResponse.ok(taskService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @RequirePermission("ingest:run")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        taskService.delete(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/run")
    @RequirePermission("ingest:run")
    public ApiResponse<IngestPipeline.BatchSummary> run(@PathVariable Long id) {
        return ApiResponse.ok(taskService.run(id));
    }
}
