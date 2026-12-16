package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.IngestAdminService;
import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import com.cycads.app.wallora.pipeline.service.SourceAdminService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminControllersTest {

    private SourceAdminService sourceAdminService;
    private IngestAdminService ingestAdminService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        sourceAdminService = mock(SourceAdminService.class);
        ingestAdminService = mock(IngestAdminService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                        new AdminSourceController(sourceAdminService),
                        new AdminIngestController(ingestAdminService, mock(StorageService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void listsSources() throws Exception {
        when(sourceAdminService.list()).thenReturn(List.of(new SourceAdminService.SourceView(
                1L, "demo-api", "api", "x", true, true, Map.of("name", "demo-api"), null)));

        mvc.perform(get("/api/admin/sources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].name").value("demo-api"))
                .andExpect(jsonPath("$.data[0].configured").value(true));
    }

    @Test
    void createsSourceWith201() throws Exception {
        when(sourceAdminService.create(any())).thenReturn(new SourceAdminService.SourceView(
                2L, "demo-api", "api", "x", true, true, Map.of("name", "demo-api"), null));

        mvc.perform(post("/api/admin/sources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"demo-api\",\"adapterType\":\"api\",\"config\":{\"base-url\":\"https://api.example.test\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(2));
    }

    @Test
    void updatesSource() throws Exception {
        when(sourceAdminService.update(eq(3L), any())).thenReturn(new SourceAdminService.SourceView(
                3L, "demo-api", "api", "x", false, true, Map.of("name", "demo-api"), null));

        mvc.perform(put("/api/admin/sources/3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
    }

    @Test
    void businessErrorMapsToItsHttpStatus() throws Exception {
        when(sourceAdminService.create(any())).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "api 配置不合法"));

        mvc.perform(post("/api/admin/sources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"bad\",\"adapterType\":\"api\",\"config\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.code()))
                .andExpect(jsonPath("$.message").value("api 配置不合法"));
    }

    @Test
    void triggersIngestWithDefaultLimit() throws Exception {
        when(ingestAdminService.trigger("demo", "space", 20, null))
                .thenReturn(new IngestPipeline.BatchSummary(9L, "demo", 5, 4, 1, 0));

        mvc.perform(post("/api/admin/ingest/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"demo\",\"query\":\"space\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batchId").value(9))
                .andExpect(jsonPath("$.data.stored").value(4));
    }
}
