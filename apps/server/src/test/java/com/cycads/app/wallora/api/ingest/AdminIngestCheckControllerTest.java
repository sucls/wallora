package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.IngestCheckConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.util.ReflectionUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminIngestCheckControllerTest {

    private IngestCheckConfigService checkConfigService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        checkConfigService = mock(IngestCheckConfigService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminIngestCheckController(checkConfigService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static IngestCheckConfigService.CheckView viewOf(String key) {
        return new IngestCheckConfigService.CheckView(
                key, "最小长边", "描述", false, true,
                Map.of("min-long-side", 1200), Map.of("min-long-side", 1200),
                List.of(), OffsetDateTime.now());
    }

    @Test
    void listsChecks() throws Exception {
        when(checkConfigService.list()).thenReturn(List.of(viewOf("min-long-side")));

        mvc.perform(get("/api/admin/ingest/checks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].key").value("min-long-side"))
                .andExpect(jsonPath("$.data[0].enabled").value(true));
    }

    @Test
    void updatesCheck() throws Exception {
        when(checkConfigService.update(eq("min-long-side"), isNull(), any()))
                .thenReturn(viewOf("min-long-side"));

        mvc.perform(put("/api/admin/ingest/checks/min-long-side")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"params\":{\"min-long-side\":960}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("min-long-side"));
    }

    @Test
    void invalidPayloadMapsTo400() throws Exception {
        when(checkConfigService.update(anyString(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "缺少参数: min-long-side"));

        mvc.perform(put("/api/admin/ingest/checks/min-long-side")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"params\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    void endpointsAreGuardedByChecksManagePermission() {
        // standalone MockMvc 不注册 PermissionInterceptor，这里直接断言注解
        var listMethod = ReflectionUtils.findMethod(AdminIngestCheckController.class, "list");
        var updateMethod = ReflectionUtils.findMethod(AdminIngestCheckController.class,
                "update", String.class, AdminIngestCheckController.UpdateCheckRequest.class);
        assertThat(listMethod.getAnnotation(RequirePermission.class).value())
                .containsExactly("ingest:checks-manage");
        assertThat(updateMethod.getAnnotation(RequirePermission.class).value())
                .containsExactly("ingest:checks-manage");
    }
}
