package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import com.cycads.app.wallora.pipeline.service.IngestTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminIngestTaskControllerTest {

    private IngestTaskService taskService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        taskService = mock(IngestTaskService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminIngestTaskController(taskService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void listReturnsTaskViews() throws Exception {
        IngestTaskService.TaskView view = new IngestTaskService.TaskView(
                1L, "动漫采集", 10L, "demo", "anime", 5L, "anime", "动漫",
                20, true, null, null, null,
                OffsetDateTime.parse("2026-12-22T10:00:00+08:00"), OffsetDateTime.parse("2026-12-22T10:00:00+08:00"));
        when(taskService.list()).thenReturn(List.of(view));

        mvc.perform(get("/api/admin/ingest/tasks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].name").value("动漫采集"))
                .andExpect(jsonPath("$.data[0].sourceName").value("demo"))
                .andExpect(jsonPath("$.data[0].categoryName").value("动漫"))
                .andExpect(jsonPath("$.data[0].maxItems").value(20));
    }

    @Test
    void createForwardsCommandAndReturnsCreated() throws Exception {
        IngestTaskService.TaskView view = new IngestTaskService.TaskView(
                1L, "动漫采集", 10L, "demo", "anime", 5L, "anime", "动漫",
                20, true, null, null, null,
                OffsetDateTime.parse("2026-12-22T10:00:00+08:00"), OffsetDateTime.parse("2026-12-22T10:00:00+08:00"));
        when(taskService.create(any())).thenReturn(view);

        mvc.perform(post("/api/admin/ingest/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"动漫采集","source":"demo","query":"anime",
                                 "categorySlug":"anime","maxItems":20,"enabled":true}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.name").value("动漫采集"))
                .andExpect(jsonPath("$.data.sourceName").value("demo"));

        verify(taskService).create(eq(new IngestTaskService.CreateTaskCommand(
                "动漫采集", "demo", "anime", "anime", 20, true)));
    }

    @Test
    void runReturnsBatchSummary() throws Exception {
        when(taskService.run(1L)).thenReturn(new IngestPipeline.BatchSummary(9L, "demo", 3, 2, 1, 0));

        mvc.perform(post("/api/admin/ingest/tasks/1/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batchId").value(9))
                .andExpect(jsonPath("$.data.stored").value(2));
    }

    @Test
    void deleteReturnsOk() throws Exception {
        mvc.perform(delete("/api/admin/ingest/tasks/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(taskService).delete(1L);
    }

    @Test
    void businessErrorMapsToBadRequest() throws Exception {
        when(taskService.create(any())).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "任务名称不可为空"));

        mvc.perform(post("/api/admin/ingest/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"source\":\"demo\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("任务名称不可为空"));
    }

    @Test
    void createCommandCarriesOptionalFieldsAsNullWhenOmitted() throws Exception {
        when(taskService.create(any())).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "stop"));

        mvc.perform(post("/api/admin/ingest/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"source\":\"demo\"}"))
                .andExpect(status().isBadRequest());

        org.mockito.ArgumentCaptor<IngestTaskService.CreateTaskCommand> captor =
                org.mockito.ArgumentCaptor.forClass(IngestTaskService.CreateTaskCommand.class);
        verify(taskService).create(captor.capture());
        assertThat(captor.getValue().categorySlug()).isNull();
        assertThat(captor.getValue().maxItems()).isNull();
        assertThat(captor.getValue().enabled()).isNull();
    }
}
