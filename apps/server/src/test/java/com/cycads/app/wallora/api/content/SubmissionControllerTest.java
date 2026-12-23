package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.account.security.AuthContext;
import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.pipeline.domain.ImageSubmission;
import com.cycads.app.wallora.pipeline.service.UgcSubmissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SubmissionControllerTest {

    private UgcSubmissionService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(UgcSubmissionService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                        new PublicSubmissionController(service),
                        new AdminSubmissionController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        AuthContext.set(new AuthPrincipal(3L, "fp", AuthPrincipal.ROLE_USER));
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private static UgcSubmissionService.SubmissionView view() {
        return new UgcSubmissionService.SubmissionView(1L, 3L, "我的投稿", null, "",
                1000, "image/jpeg", "a".repeat(64), 800, 600,
                ImageSubmission.STATUS_PENDING, null, null, "/files/signed.jpg",
                OffsetDateTime.now(), null);
    }

    @Test
    void submitAndListOwnSubmissions() throws Exception {
        when(service.submit(any())).thenReturn(view());
        when(service.listByUser(3L)).thenReturn(List.of(view()));

        mvc.perform(multipart("/api/v1/submissions")
                        .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", "bytes".getBytes()))
                        .param("title", "我的投稿"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        mvc.perform(get("/api/v1/submissions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("我的投稿"));

        mvc.perform(delete("/api/v1/submissions/1")).andExpect(status().isOk());
        verify(service).revoke(1L, 3L);
    }

    @Test
    void adminApproveRejectAndTakedown() throws Exception {
        when(service.approve(anyLong(), any(), any(), any())).thenReturn(view());
        when(service.reject(anyLong(), any(), any())).thenReturn(view());
        when(service.takedown(anyLong(), any(), any())).thenReturn(view());
        when(service.listForReview("PENDING")).thenReturn(List.of(view()));

        mvc.perform(get("/api/admin/submissions").param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(1));
        mvc.perform(post("/api/admin/submissions/1/approve").contentType("application/json").content("{}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/submissions/1/reject").contentType("application/json").content("{\"reason\":\"不合规\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/submissions/1/takedown").contentType("application/json").content("{\"reason\":\"投诉\"}"))
                .andExpect(status().isOk());
        verify(service).scheduleDerivatives(1L);
    }
}
