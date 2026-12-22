package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.IngestPipeline;
import com.cycads.app.wallora.pipeline.service.PushIngestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminPushControllerTest {

    private PushIngestService pushService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        pushService = mock(PushIngestService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminPushController(pushService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        when(pushService.push(any())).thenReturn(new PushIngestService.PushResult(1, 1, 0,
                new IngestPipeline.BatchSummary(8L, "chrome-push", 1, 1, 0, 0),
                List.of(new PushIngestService.Failure("ext-fail", "分辨率不足: 长边 853 < 1200"))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void jsonPushForwardsUrlModeCommandsAndReturnsSummary() throws Exception {
        mvc.perform(post("/api/admin/push")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"originalUrl":"https://img.test/a.png","pageUrl":"https://site.test/p",
                                  "pageTitle":"Title","naturalWidth":1200,"naturalHeight":1800,
                                  "capturedAt":"2026-12-22T10:00:00Z","extensionVersion":"0.1.0"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.queued").value(1))
                .andExpect(jsonPath("$.data.batch.batchId").value(8))
                .andExpect(jsonPath("$.data.failures[0].externalId").value("ext-fail"))
                .andExpect(jsonPath("$.data.failures[0].error").value("分辨率不足: 长边 853 < 1200"));

        ArgumentCaptor<List<PushIngestService.PushItemCommand>> captor = ArgumentCaptor.forClass(List.class);
        verify(pushService).push(captor.capture());
        assertThat(captor.getValue()).singleElement().satisfies(cmd -> {
            assertThat(cmd.originalUrl()).isEqualTo("https://img.test/a.png");
            assertThat(cmd.pageUrl()).isEqualTo("https://site.test/p");
            assertThat(cmd.pageTitle()).isEqualTo("Title");
            assertThat(cmd.naturalWidth()).isEqualTo(1200);
            assertThat(cmd.extensionVersion()).isEqualTo("0.1.0");
            assertThat(cmd.bytes()).isNull();
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void multipartPushMapsFilesByIndexAndLeavesOthersAsUrlMode() throws Exception {
        String manifest = """
                {"items":[
                  {"originalUrl":"https://img.test/a.png","pageUrl":"https://site.test/p"},
                  {"originalUrl":"https://img.test/b.png","pageUrl":"https://site.test/p"}
                ]}
                """;
        byte[] png = new byte[]{1, 2, 3};
        mvc.perform(multipart("/api/admin/push")
                        .file(new MockMultipartFile("manifest", "manifest.json", MediaType.APPLICATION_JSON_VALUE,
                                manifest.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("file0", "a.png", "image/png", png)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queued").value(1));

        ArgumentCaptor<List<PushIngestService.PushItemCommand>> captor = ArgumentCaptor.forClass(List.class);
        verify(pushService).push(captor.capture());
        List<PushIngestService.PushItemCommand> commands = captor.getValue();
        assertThat(commands).hasSize(2);
        assertThat(commands.get(0).bytes()).containsExactly(1, 2, 3);
        assertThat(commands.get(0).contentType()).isEqualTo("image/png");
        assertThat(commands.get(1).bytes()).isNull();
        assertThat(commands.get(1).originalUrl()).isEqualTo("https://img.test/b.png");
    }

    @Test
    void businessErrorMapsToBadRequest() throws Exception {
        when(pushService.push(any())).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "items 不可为空"));

        mvc.perform(post("/api/admin/push")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("items 不可为空"));
    }
}
